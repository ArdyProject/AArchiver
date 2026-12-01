package com.aarchiver.ar.archive;

import android.app.Activity;

import com.aarchiver.ar.fs.FileConflictManager;
import com.aarchiver.ar.ui.OperationProgressManager;

import net.lingala.zip4j.ZipFile;
import net.lingala.zip4j.exception.ZipException;
import net.lingala.zip4j.model.FileHeader;

import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry;
import org.apache.commons.compress.archivers.sevenz.SevenZFile;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream;
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream;
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Safe selective and single-entry archive extractor reusing Phase 3 security checks
 * (Zip Slip prevention, path normalization, symlink rejection, 64 MiB codec caps,
 * conflict management, staged atomic writes, and cancellation).
 */
public final class ArchiveExtractor {

    private static final int BUFFER_SIZE = 64 * 1024;
    private static final long MIN_FREE_SPACE = 1024 * 1024;
    private static final int TEXT_PREVIEW_LIMIT_BYTES = 256 * 1024;

    public static final class ExtractionResult {
        public final ArchiveManager.Outcome outcome;
        public final String message;
        public final long bytes;
        public final int extractedCount;
        public final int skippedCount;
        public final int failedCount;
        public final boolean wrongPassword;
        public final List<String> failureDetails;

        private ExtractionResult(
                ArchiveManager.Outcome outcome,
                String message,
                long bytes,
                int extractedCount,
                int skippedCount,
                int failedCount,
                boolean wrongPassword,
                List<String> failureDetails) {
            this.outcome = outcome;
            this.message = message;
            this.bytes = bytes;
            this.extractedCount = extractedCount;
            this.skippedCount = skippedCount;
            this.failedCount = failedCount;
            this.wrongPassword = wrongPassword;
            this.failureDetails = failureDetails != null ? failureDetails : Collections.emptyList();
        }

        public static ExtractionResult success(long bytes, int extracted, int skipped, String message) {
            return new ExtractionResult(ArchiveManager.Outcome.SUCCESS, message, bytes, extracted, skipped, 0, false, null);
        }

        public static ExtractionResult partial(long bytes, int extracted, int skipped, int failed, List<String> details) {
            String msg = "Extracted " + extracted + " item(s), " + failed + " failed"
                    + (details != null && !details.isEmpty() ? ": " + details.get(0) : ".");
            return new ExtractionResult(ArchiveManager.Outcome.FAILED, msg, bytes, extracted, skipped, failed, false, details);
        }

        public static ExtractionResult cancelled(long bytes, int extracted, int skipped) {
            return new ExtractionResult(ArchiveManager.Outcome.CANCELLED, "Cancelled", bytes, extracted, skipped, 0, false, null);
        }

        public static ExtractionResult failed(String message, long bytes, boolean wrongPassword) {
            return new ExtractionResult(ArchiveManager.Outcome.FAILED, message, bytes, 0, 0, 1, wrongPassword,
                    message != null ? Collections.singletonList(message) : null);
        }
    }

    public static final class TempExtractResult {
        public final boolean success;
        public final File tempFile;
        public final boolean wrongPassword;
        public final boolean cancelled;
        public final String message;

        private TempExtractResult(boolean success, File tempFile, boolean wrongPassword, boolean cancelled, String message) {
            this.success = success;
            this.tempFile = tempFile;
            this.wrongPassword = wrongPassword;
            this.cancelled = cancelled;
            this.message = message;
        }
    }

    public static final class TextPreviewResult {
        public final boolean success;
        public final String text;
        public final boolean truncated;
        public final boolean wrongPassword;
        public final boolean cancelled;
        public final String message;

        private TextPreviewResult(boolean success, String text, boolean truncated,
                                  boolean wrongPassword, boolean cancelled, String message) {
            this.success = success;
            this.text = text;
            this.truncated = truncated;
            this.wrongPassword = wrongPassword;
            this.cancelled = cancelled;
            this.message = message;
        }
    }

    private ArchiveExtractor() {}

    public static ExtractionResult extractSelected(
            File archive,
            File destination,
            List<ArchiveEntryItem> selectedEntries,
            String basePrefix,
            char[] password,
            Activity activity,
            FileConflictManager conflicts,
            OperationProgressManager progress) {

        ArchiveFormatDetector.Format format = ArchiveFormatDetector.detect(archive);
        if (!format.canExtract) {
            if (password != null) Arrays.fill(password, '\0');
            return ExtractionResult.failed(
                    format == ArchiveFormatDetector.Format.RAR
                            ? "RAR extraction is unavailable: no compatible, legally suitable RAR library is included."
                            : "Unsupported archive format.",
                    0L, false);
        }
        if (destination == null || (!destination.exists() && !destination.mkdirs())) {
            if (password != null) Arrays.fill(password, '\0');
            return ExtractionResult.failed("Cannot create the extraction folder.", 0L, false);
        }

        Set<String> targetPaths = new LinkedHashSet<>();
        boolean extractAll = (selectedEntries == null || selectedEntries.isEmpty());
        if (!extractAll) {
            for (ArchiveEntryItem item : selectedEntries) {
                if (item != null && !item.getInternalPath().isEmpty()) {
                    targetPaths.add(item.getInternalPath());
                }
            }
            if (targetPaths.isEmpty()) {
                if (password != null) Arrays.fill(password, '\0');
                return ExtractionResult.failed("No valid archive entries selected.", 0L, false);
            }
        }

        String effectivePrefix = normalizePrefix(basePrefix);
        if (!effectivePrefix.isEmpty() && !extractAll) {
            String prefixSlash = effectivePrefix + "/";
            for (String path : targetPaths) {
                if (!path.equals(effectivePrefix) && !path.startsWith(prefixSlash)) {
                    effectivePrefix = "";
                    break;
                }
            }
        }

        AtomicBoolean cancel = progress == null ? new AtomicBoolean(false) : progress.getCancellationFlag();
        ExtractionStats stats = new ExtractionStats();
        try {
            switch (format) {
                case ZIP:
                    extractZipSelective(archive, destination, targetPaths, extractAll, effectivePrefix,
                            password, activity, conflicts, progress, cancel, stats);
                    break;
                case SEVEN_Z:
                    extract7zSelective(archive, destination, targetPaths, extractAll, effectivePrefix,
                            password, activity, conflicts, progress, cancel, stats);
                    break;
                case TAR:
                case TAR_GZ:
                    extractTarSelective(archive, destination, format == ArchiveFormatDetector.Format.TAR_GZ,
                            targetPaths, extractAll, effectivePrefix, activity, conflicts, progress, cancel, stats);
                    break;
                case GZIP:
                case BZIP2:
                case XZ:
                    extractSingleCompressed(archive, destination, format, activity, conflicts, progress, cancel, stats);
                    break;
                default:
                    return ExtractionResult.failed("Unsupported archive format.", 0L, false);
            }

            if (cancel.get()) {
                return ExtractionResult.cancelled(stats.bytes, stats.extractedCount, stats.skippedCount);
            }
            if (stats.failedCount > 0) {
                return ExtractionResult.partial(stats.bytes, stats.extractedCount, stats.skippedCount,
                        stats.failedCount, stats.failures);
            }
            if (!extractAll && stats.extractedCount == 0 && stats.skippedCount == 0) {
                // Handle synthetic empty directories if selected
                int createdFolders = createSelectedSyntheticDirs(destination, selectedEntries, effectivePrefix, cancel);
                if (createdFolders > 0) {
                    return ExtractionResult.success(0L, createdFolders, 0,
                            "Extracted to " + destination.getAbsolutePath());
                }
                if (stats.matchedAny) {
                    return ExtractionResult.success(0L, 0, 0,
                            "Folder is empty (0 items extracted).");
                }
                return ExtractionResult.failed("Selected entries were not found in the archive.", 0L, false);
            }
            return ExtractionResult.success(stats.bytes, stats.extractedCount, stats.skippedCount,
                    "Extracted to " + destination.getAbsolutePath());
        } catch (OperationCancelled e) {
            return ExtractionResult.cancelled(stats.bytes, stats.extractedCount, stats.skippedCount);
        } catch (ZipException e) {
            boolean wrongPwd = e.getType() == ZipException.Type.WRONG_PASSWORD
                    || ArchiveBrowserEngine.isPasswordError(e);
            return ExtractionResult.failed(messageFor(e, wrongPwd), stats.bytes, wrongPwd);
        } catch (Exception e) {
            boolean wrongPwd = ArchiveBrowserEngine.isPasswordError(e);
            return ExtractionResult.failed(messageFor(e, wrongPwd), stats.bytes, wrongPwd);
        } finally {
            if (password != null) {
                Arrays.fill(password, '\0');
            }
        }
    }

    public static TempExtractResult extractSingleToTemp(
            File archive,
            ArchiveEntryItem entry,
            char[] password,
            File cacheRootDir,
            OperationProgressManager progress,
            AtomicBoolean externalCancel) {

        if (archive == null || entry == null || entry.isDirectory()) {
            if (password != null) Arrays.fill(password, '\0');
            return new TempExtractResult(false, null, false, false, "Select a file entry to open.");
        }
        if (entry.isSymlink() || entry.isUnsafePath()) {
            if (password != null) Arrays.fill(password, '\0');
            return new TempExtractResult(false, null, false, false,
                    "Blocked unsafe or symbolic link entry for security.");
        }

        ArchiveFormatDetector.Format format = ArchiveFormatDetector.detect(archive);
        if (!format.canExtract) {
            if (password != null) Arrays.fill(password, '\0');
            return new TempExtractResult(false, null, false, false, "Unsupported archive format.");
        }

        File previewBase = new File(cacheRootDir, "archive_preview");
        File sessionDir = new File(previewBase, UUID.randomUUID().toString());
        if (!sessionDir.exists() && !sessionDir.mkdirs()) {
            if (password != null) Arrays.fill(password, '\0');
            return new TempExtractResult(false, null, false, false, "Unable to create temporary preview folder.");
        }

        String safeLeaf = sanitizeLeafFilename(entry.getName());
        File outputFile;
        try {
            outputFile = safeDestination(sessionDir, safeLeaf);
        } catch (IOException e) {
            if (password != null) Arrays.fill(password, '\0');
            deleteTree(sessionDir);
            return new TempExtractResult(false, null, false, false, e.getMessage());
        }

        AtomicBoolean cancel = progress != null ? progress.getCancellationFlag()
                : (externalCancel != null ? externalCancel : new AtomicBoolean(false));

        try {
            long[] bytes = {0L};
            boolean found = copySingleEntryToStream(archive, format, entry, password,
                    new BufferedOutputStream(new FileOutputStream(outputFile)),
                    progress, cancel, bytes, Long.MAX_VALUE);
            if (cancel.get()) {
                deleteTree(sessionDir);
                return new TempExtractResult(false, null, false, true, "Cancelled.");
            }
            if (!found || !outputFile.isFile()) {
                deleteTree(sessionDir);
                return new TempExtractResult(false, null, false, false, "Entry not found in archive.");
            }
            return new TempExtractResult(true, outputFile, false, false, null);
        } catch (OperationCancelled e) {
            deleteTree(sessionDir);
            return new TempExtractResult(false, null, false, true, "Cancelled.");
        } catch (ZipException e) {
            deleteTree(sessionDir);
            boolean wrongPwd = e.getType() == ZipException.Type.WRONG_PASSWORD
                    || ArchiveBrowserEngine.isPasswordError(e);
            return new TempExtractResult(false, null, wrongPwd, false, messageFor(e, wrongPwd));
        } catch (Exception e) {
            deleteTree(sessionDir);
            boolean wrongPwd = ArchiveBrowserEngine.isPasswordError(e);
            return new TempExtractResult(false, null, wrongPwd, false, messageFor(e, wrongPwd));
        } finally {
            if (password != null) Arrays.fill(password, '\0');
        }
    }

    public static TextPreviewResult readTextPreview(
            File archive,
            ArchiveEntryItem entry,
            char[] password,
            AtomicBoolean cancel) {
        if (archive == null || entry == null || entry.isDirectory()) {
            if (password != null) Arrays.fill(password, '\0');
            return new TextPreviewResult(false, null, false, false, false, "Invalid file entry.");
        }
        if (entry.isSymlink() || entry.isUnsafePath()) {
            if (password != null) Arrays.fill(password, '\0');
            return new TextPreviewResult(false, null, false, false, false,
                    "Blocked unsafe or symbolic link entry for security.");
        }

        ArchiveFormatDetector.Format format = ArchiveFormatDetector.detect(archive);
        if (!format.canExtract) {
            if (password != null) Arrays.fill(password, '\0');
            return new TextPreviewResult(false, null, false, false, false, "Unsupported archive format.");
        }

        ByteArrayOutputStream bufferOut = new ByteArrayOutputStream(8192);
        AtomicBoolean effectiveCancel = cancel != null ? cancel : new AtomicBoolean(false);
        try {
            long[] bytes = {0L};
            boolean found = copySingleEntryToStream(archive, format, entry, password,
                    bufferOut, null, effectiveCancel, bytes, TEXT_PREVIEW_LIMIT_BYTES + 1L);
            if (effectiveCancel.get()) {
                return new TextPreviewResult(false, null, false, false, true, "Cancelled.");
            }
            if (!found) {
                return new TextPreviewResult(false, null, false, false, false, "Entry not found in archive.");
            }
            byte[] raw = bufferOut.toByteArray();
            boolean truncated = raw.length > TEXT_PREVIEW_LIMIT_BYTES;
            int len = truncated ? TEXT_PREVIEW_LIMIT_BYTES : raw.length;
            String decoded = new String(raw, 0, len, StandardCharsets.UTF_8);
            return new TextPreviewResult(true, decoded, truncated, false, false, null);
        } catch (OperationCancelled e) {
            return new TextPreviewResult(false, null, false, false, true, "Cancelled.");
        } catch (ZipException e) {
            boolean wrongPwd = e.getType() == ZipException.Type.WRONG_PASSWORD
                    || ArchiveBrowserEngine.isPasswordError(e);
            return new TextPreviewResult(false, null, false, wrongPwd, false, messageFor(e, wrongPwd));
        } catch (Exception e) {
            boolean wrongPwd = ArchiveBrowserEngine.isPasswordError(e);
            return new TextPreviewResult(false, null, false, wrongPwd, false, messageFor(e, wrongPwd));
        } finally {
            if (password != null) Arrays.fill(password, '\0');
        }
    }

    public static void cleanupTempPreviews(File cacheRootDir) {
        if (cacheRootDir == null) return;
        File previewBase = new File(cacheRootDir, "archive_preview");
        if (previewBase.exists()) {
            deleteTree(previewBase);
        }
    }

    private static boolean copySingleEntryToStream(
            File archive,
            ArchiveFormatDetector.Format format,
            ArchiveEntryItem entry,
            char[] password,
            OutputStream output,
            OperationProgressManager progress,
            AtomicBoolean cancel,
            long[] processed,
            long maxBytesToCopy) throws Exception {

        String targetPath = entry.getInternalPath();
        try (OutputStream out = output) {
            if (format == ArchiveFormatDetector.Format.ZIP) {
                ZipFile zip = (password == null || password.length == 0)
                        ? new ZipFile(archive) : new ZipFile(archive, password);
                for (FileHeader header : zip.getFileHeaders()) {
                    checkCancelled(cancel);
                    if (header.isDirectory()) continue;
                    String rawName = header.getFileName();
                    ArchiveBrowserEngine.NormalizedEntryPath norm = ArchiveBrowserEngine.normalizeForIndex(rawName);
                    if (!norm.normalizedPath.equals(targetPath)) continue;
                    if (norm.unsafe) throw new IOException("Rejected unsafe archive path: " + rawName);
                    try (InputStream is = new BufferedInputStream(zip.getInputStream(header))) {
                        copyBounded(is, out, entry.getName(), archive.getAbsolutePath(), null,
                                progress, cancel, processed, Math.max(0L, header.getUncompressedSize()), maxBytesToCopy);
                    }
                    return true;
                }
                return false;
            }

            if (format == ArchiveFormatDetector.Format.SEVEN_Z) {
                SevenZFile.Builder builder = SevenZFile.builder()
                        .setFile(archive)
                        .setMaxMemoryLimitKiB(64 * 1024);
                if (password != null && password.length > 0) {
                    builder.setPassword(password);
                }
                try (SevenZFile seven = builder.get()) {
                    SevenZArchiveEntry szEntry;
                    while ((szEntry = seven.getNextEntry()) != null) {
                        checkCancelled(cancel);
                        if (szEntry.isDirectory() || szEntry.isAntiItem()) continue;
                        String rawName = szEntry.getName();
                        ArchiveBrowserEngine.NormalizedEntryPath norm = ArchiveBrowserEngine.normalizeForIndex(rawName);
                        if (!norm.normalizedPath.equals(targetPath)) continue;
                        if (norm.unsafe) throw new IOException("Rejected unsafe archive path: " + rawName);
                        byte[] buffer = new byte[BUFFER_SIZE];
                        long remaining = maxBytesToCopy;
                        int read;
                        while (remaining > 0) {
                            checkCancelled(cancel);
                            int toRead = (int) Math.min(buffer.length, remaining);
                            read = seven.read(buffer, 0, toRead);
                            if (read == -1) break;
                            out.write(buffer, 0, read);
                            processed[0] += read;
                            remaining -= read;
                            publish(progress, entry.getName(), archive.getAbsolutePath(), null,
                                    processed[0], Math.max(0L, szEntry.getSize()));
                        }
                        return true;
                    }
                }
                return false;
            }

            if (format == ArchiveFormatDetector.Format.TAR || format == ArchiveFormatDetector.Format.TAR_GZ) {
                boolean gzip = format == ArchiveFormatDetector.Format.TAR_GZ;
                try (InputStream raw = new BufferedInputStream(new FileInputStream(archive));
                     InputStream decoded = gzip ? new GzipCompressorInputStream(raw, true) : raw;
                     TarArchiveInputStream tar = new TarArchiveInputStream(decoded)) {
                    TarArchiveEntry tarEntry;
                    while ((tarEntry = tar.getNextEntry()) != null) {
                        checkCancelled(cancel);
                        if (tarEntry.isDirectory()) continue;
                        String rawName = tarEntry.getName();
                        ArchiveBrowserEngine.NormalizedEntryPath norm = ArchiveBrowserEngine.normalizeForIndex(rawName);
                        if (!norm.normalizedPath.equals(targetPath)) continue;
                        if (tarEntry.isSymbolicLink() || tarEntry.isLink()) {
                            throw new IOException("Symbolic links are not extracted for safety.");
                        }
                        if (norm.unsafe) throw new IOException("Rejected unsafe archive path: " + rawName);
                        if (!tar.canReadEntryData(tarEntry)) {
                            throw new IOException("Unsupported TAR entry method: " + rawName);
                        }
                        copyBounded(tar, out, entry.getName(), archive.getAbsolutePath(), null,
                                progress, cancel, processed, Math.max(0L, tarEntry.getSize()), maxBytesToCopy);
                        return true;
                    }
                }
                return false;
            }

            if (format.singleStream) {
                try (InputStream raw = new BufferedInputStream(new FileInputStream(archive));
                     InputStream decoded = wrapSingleStreamInput(raw, format)) {
                    copyBounded(decoded, out, entry.getName(), archive.getAbsolutePath(), null,
                            progress, cancel, processed, 0L, maxBytesToCopy);
                    return true;
                }
            }
            return false;
        }
    }

    private static void extractZipSelective(
            File archive,
            File destination,
            Set<String> targetPaths,
            boolean extractAll,
            String basePrefix,
            char[] password,
            Activity activity,
            FileConflictManager conflicts,
            OperationProgressManager progress,
            AtomicBoolean cancel,
            ExtractionStats stats) throws Exception {

        ZipFile zip = (password == null || password.length == 0)
                ? new ZipFile(archive) : new ZipFile(archive, password);
        List<FileHeader> headers = zip.getFileHeaders();

        long total = 0L;
        for (FileHeader header : headers) {
            ArchiveBrowserEngine.NormalizedEntryPath norm = ArchiveBrowserEngine.normalizeForIndex(header.getFileName());
            if (matchesSelection(norm.normalizedPath, targetPaths, extractAll) && !header.isDirectory()) {
                total = saturatedAdd(total, Math.max(0L, header.getUncompressedSize()));
            }
        }

        for (FileHeader header : headers) {
            checkCancelled(cancel);
            String rawName = header.getFileName();
            ArchiveBrowserEngine.NormalizedEntryPath norm = ArchiveBrowserEngine.normalizeForIndex(rawName);
            if (!matchesSelection(norm.normalizedPath, targetPaths, extractAll)) {
                continue;
            }
            stats.matchedAny = true;
            try {
                validateRawEntryPath(rawName);
                if (isZipSymlink(header)) {
                    throw new IOException("Symbolic links are not extracted for safety: " + rawName);
                }
                String relPath = stripBasePrefix(norm.normalizedPath, basePrefix);
                if (relPath.isEmpty()) continue;

                File target = safeDestination(destination, relPath);
                if (header.isDirectory()) {
                    if (!target.exists() && !target.mkdirs()) {
                        throw new IOException("Cannot create folder: " + relPath);
                    }
                    stats.extractedCount++;
                    continue;
                }

                File output = resolveConflict(activity, conflicts, target, relPath);
                if (output == null) {
                    stats.skippedCount++;
                    continue;
                }
                ensureParent(output);
                checkSpace(output.getParentFile(), header.getUncompressedSize());
                long[] entryBytes = {stats.bytes};
                try (InputStream input = new BufferedInputStream(zip.getInputStream(header))) {
                    extractEntry(input, output, norm.name, archive.getAbsolutePath(), progress, cancel, entryBytes, total);
                }
                stats.bytes = entryBytes[0];
                stats.extractedCount++;
            } catch (OperationCancelled e) {
                throw e;
            } catch (ZipException e) {
                if (e.getType() == ZipException.Type.WRONG_PASSWORD || ArchiveBrowserEngine.isPasswordError(e)) {
                    throw e;
                }
                if (extractAll) throw e;
                stats.recordFailure(rawName, e.getMessage());
            } catch (Exception e) {
                if (ArchiveBrowserEngine.isPasswordError(e)) {
                    throw e;
                }
                if (extractAll) throw e;
                stats.recordFailure(rawName, e.getMessage());
            }
        }
    }

    private static void extract7zSelective(
            File archive,
            File destination,
            Set<String> targetPaths,
            boolean extractAll,
            String basePrefix,
            char[] password,
            Activity activity,
            FileConflictManager conflicts,
            OperationProgressManager progress,
            AtomicBoolean cancel,
            ExtractionStats stats) throws Exception {

        SevenZFile.Builder builder = SevenZFile.builder()
                .setFile(archive)
                .setMaxMemoryLimitKiB(64 * 1024);
        if (password != null && password.length > 0) {
            builder.setPassword(password);
        }

        try (SevenZFile seven = builder.get()) {
            long total = 0L;
            for (SevenZArchiveEntry entry : seven.getEntries()) {
                if (entry.isAntiItem()) continue;
                ArchiveBrowserEngine.NormalizedEntryPath norm = ArchiveBrowserEngine.normalizeForIndex(entry.getName());
                if (matchesSelection(norm.normalizedPath, targetPaths, extractAll) && !entry.isDirectory()) {
                    total = saturatedAdd(total, Math.max(0L, entry.getSize()));
                }
            }

            SevenZArchiveEntry entry;
            byte[] buffer = new byte[BUFFER_SIZE];
            while ((entry = seven.getNextEntry()) != null) {
                checkCancelled(cancel);
                if (entry.isAntiItem()) continue;
                String rawName = entry.getName();
                ArchiveBrowserEngine.NormalizedEntryPath norm = ArchiveBrowserEngine.normalizeForIndex(rawName);
                if (!matchesSelection(norm.normalizedPath, targetPaths, extractAll)) {
                    continue;
                }
                stats.matchedAny = true;
                try {
                    validateRawEntryPath(rawName);
                    String relPath = stripBasePrefix(norm.normalizedPath, basePrefix);
                    if (relPath.isEmpty()) continue;

                    File target = safeDestination(destination, relPath);
                    if (entry.isDirectory()) {
                        if (!target.exists() && !target.mkdirs()) {
                            throw new IOException("Cannot create folder: " + relPath);
                        }
                        stats.extractedCount++;
                        continue;
                    }

                    File output = resolveConflict(activity, conflicts, target, relPath);
                    if (output == null) {
                        stats.skippedCount++;
                        continue;
                    }
                    ensureParent(output);
                    checkSpace(output.getParentFile(), entry.getSize());
                    File temporary = createTempSibling(output);
                    try {
                        try (OutputStream out = new BufferedOutputStream(new FileOutputStream(temporary))) {
                            int read;
                            while ((read = seven.read(buffer)) != -1) {
                                checkCancelled(cancel);
                                out.write(buffer, 0, read);
                                stats.bytes += read;
                                publish(progress, norm.name, archive.getAbsolutePath(),
                                        output.getParent(), stats.bytes, total);
                            }
                        }
                        commitTemp(temporary, output);
                        stats.extractedCount++;
                    } catch (Exception error) {
                        temporary.delete();
                        throw error;
                    }
                } catch (OperationCancelled e) {
                    throw e;
                } catch (Exception e) {
                    if (ArchiveBrowserEngine.isPasswordError(e)) {
                        throw e;
                    }
                    if (extractAll) throw e;
                    stats.recordFailure(rawName, e.getMessage());
                }
            }
        }
    }

    private static void extractTarSelective(
            File archive,
            File destination,
            boolean gzip,
            Set<String> targetPaths,
            boolean extractAll,
            String basePrefix,
            Activity activity,
            FileConflictManager conflicts,
            OperationProgressManager progress,
            AtomicBoolean cancel,
            ExtractionStats stats) throws Exception {

        try (InputStream raw = new BufferedInputStream(new FileInputStream(archive));
             InputStream decoded = gzip ? new GzipCompressorInputStream(raw, true) : raw;
             TarArchiveInputStream tar = new TarArchiveInputStream(decoded)) {
            TarArchiveEntry entry;
            long total = 0L;
            while ((entry = tar.getNextEntry()) != null) {
                checkCancelled(cancel);
                String rawName = entry.getName();
                ArchiveBrowserEngine.NormalizedEntryPath norm = ArchiveBrowserEngine.normalizeForIndex(rawName);
                if (!matchesSelection(norm.normalizedPath, targetPaths, extractAll)) {
                    continue;
                }
                stats.matchedAny = true;
                try {
                    validateRawEntryPath(rawName);
                    if (entry.isSymbolicLink() || entry.isLink()) {
                        throw new IOException("Symbolic links are not extracted for safety.");
                    }
                    String relPath = stripBasePrefix(norm.normalizedPath, basePrefix);
                    if (relPath.isEmpty()) continue;

                    File target = safeDestination(destination, relPath);
                    if (entry.isDirectory()) {
                        if (!target.exists() && !target.mkdirs()) {
                            throw new IOException("Cannot create folder: " + relPath);
                        }
                        stats.extractedCount++;
                        continue;
                    }
                    if (!tar.canReadEntryData(entry)) {
                        throw new IOException("Unsupported TAR entry method: " + rawName);
                    }
                    File output = resolveConflict(activity, conflicts, target, relPath);
                    if (output == null) {
                        stats.skippedCount++;
                        continue;
                    }
                    ensureParent(output);
                    checkSpace(output.getParentFile(), entry.getSize());
                    long[] entryBytes = {stats.bytes};
                    extractEntry(tar, output, norm.name, archive.getAbsolutePath(), progress, cancel, entryBytes, total);
                    stats.bytes = entryBytes[0];
                    stats.extractedCount++;
                } catch (OperationCancelled e) {
                    throw e;
                } catch (Exception e) {
                    if (extractAll) throw e;
                    stats.recordFailure(rawName, e.getMessage());
                }
            }
        }
    }

    private static void extractSingleCompressed(
            File archive,
            File destination,
            ArchiveFormatDetector.Format format,
            Activity activity,
            FileConflictManager conflicts,
            OperationProgressManager progress,
            AtomicBoolean cancel,
            ExtractionStats stats) throws Exception {

        String name = archive.getName();
        if (format == ArchiveFormatDetector.Format.BZIP2) name = strip(name, ".bz2");
        if (format == ArchiveFormatDetector.Format.GZIP) name = strip(name, ".gz");
        if (format == ArchiveFormatDetector.Format.XZ) name = strip(name, ".xz");
        File target = safeDestination(destination, name);
        File output = resolveConflict(activity, conflicts, target, name);
        if (output == null) {
            stats.skippedCount++;
            return;
        }
        ensureParent(output);
        long[] entryBytes = {stats.bytes};
        try (InputStream raw = new BufferedInputStream(new FileInputStream(archive));
             InputStream input = wrapSingleStreamInput(raw, format)) {
            extractEntry(input, output, name, archive.getAbsolutePath(), progress, cancel, entryBytes, 0);
        }
        stats.bytes = entryBytes[0];
        stats.extractedCount++;
    }

    private static int createSelectedSyntheticDirs(
            File destination,
            List<ArchiveEntryItem> selectedEntries,
            String basePrefix,
            AtomicBoolean cancel) throws IOException {
        int count = 0;
        if (selectedEntries == null) return 0;
        for (ArchiveEntryItem item : selectedEntries) {
            checkCancelled(cancel);
            if (item != null && item.isDirectory() && !item.isUnsafePath()) {
                String rel = stripBasePrefix(item.getInternalPath(), basePrefix);
                if (rel.isEmpty()) continue;
                File dir = safeDestination(destination, rel);
                if (dir.exists() || dir.mkdirs()) {
                    count++;
                }
            }
        }
        return count;
    }

    static boolean matchesSelection(String normalizedEntryPath, Set<String> targetPaths, boolean extractAll) {
        if (extractAll) return true;
        if (normalizedEntryPath == null || normalizedEntryPath.isEmpty()) return false;
        for (String target : targetPaths) {
            if (normalizedEntryPath.equals(target) || normalizedEntryPath.startsWith(target + "/")) {
                return true;
            }
        }
        return false;
    }

    static String normalizePrefix(String prefix) {
        if (prefix == null) return "";
        String trimmed = prefix.replace('\\', '/');
        while (trimmed.startsWith("/")) trimmed = trimmed.substring(1);
        while (trimmed.endsWith("/")) trimmed = trimmed.substring(0, trimmed.length() - 1);
        return trimmed;
    }

    static String stripBasePrefix(String normalizedEntryPath, String basePrefix) {
        if (basePrefix == null || basePrefix.isEmpty()) {
            return normalizedEntryPath;
        }
        if (normalizedEntryPath.equals(basePrefix)) {
            return "";
        }
        String withSlash = basePrefix + "/";
        if (normalizedEntryPath.startsWith(withSlash)) {
            return normalizedEntryPath.substring(withSlash.length());
        }
        return normalizedEntryPath;
    }

    static void validateRawEntryPath(String rawName) throws IOException {
        if (rawName == null || rawName.trim().isEmpty()) {
            throw new IOException("Archive contains an empty filename.");
        }
        if (rawName.indexOf('\0') >= 0) {
            throw new IOException("Rejected archive entry containing null byte.");
        }
        String normalized = rawName.replace('\\', '/');
        if (normalized.startsWith("/") || normalized.matches("^[A-Za-z]:.*")) {
            throw new IOException("Rejected absolute archive path: " + rawName);
        }
        for (String segment : normalized.split("/")) {
            if ("..".equals(segment)) {
                throw new IOException("Rejected path traversal entry: " + rawName);
            }
        }
    }

    public static File safeDestination(File root, String entryName) throws IOException {
        validateRawEntryPath(entryName);
        String normalizedName = entryName.replace('\\', '/');
        File rootCanonical = root.getCanonicalFile();
        File output = new File(rootCanonical, normalizedName).getCanonicalFile();
        String rootPath = rootCanonical.getPath();
        String outputPath = output.getPath();
        if (!outputPath.equals(rootPath) && !outputPath.startsWith(rootPath + File.separator)) {
            throw new IOException("Rejected unsafe archive path: " + entryName);
        }
        return output;
    }

    public static InputStream wrapSingleStreamInput(InputStream in, ArchiveFormatDetector.Format format) throws IOException {
        switch (format) {
            case GZIP:
                return new GzipCompressorInputStream(in, true);
            case BZIP2:
                return new BZip2CompressorInputStream(in, true);
            case XZ:
                return new XZCompressorInputStream(in, true, 64 * 1024);
            default:
                throw new IOException("Unsupported compressed format.");
        }
    }

    private static boolean isZipSymlink(FileHeader header) {
        byte[] extAttr = header.getExternalFileAttributes();
        if (extAttr == null || extAttr.length < 4) return false;
        int unixMode = ((extAttr[3] & 0xFF) << 8) | (extAttr[2] & 0xFF);
        return (unixMode & 0170000) == 0120000;
    }

    private static String sanitizeLeafFilename(String name) {
        if (name == null || name.trim().isEmpty()) return "entry.bin";
        String cleaned = name.replace('\\', '/');
        int idx = cleaned.lastIndexOf('/');
        if (idx >= 0) cleaned = cleaned.substring(idx + 1);
        cleaned = cleaned.replaceAll("[\\x00/\\\\]", "_").trim();
        if (cleaned.isEmpty() || ".".equals(cleaned) || "..".equals(cleaned)) {
            return "entry.bin";
        }
        return cleaned;
    }

    private static File resolveConflict(Activity activity, FileConflictManager manager, File target,
                                        String archiveEntryName) throws IOException {
        if (!target.exists()) return target;
        if (manager == null || activity == null) throw new IOException("Conflict: " + target.getName());
        FileConflictManager.Resolution resolution = manager.resolveConflict(
                activity, new File(archiveEntryName), target);
        switch (resolution) {
            case SKIP:
                return null;
            case RENAME_AUTO:
                return FileConflictManager.generateUniqueFile(target.getParentFile(), target.getName());
            case REPLACE:
                if (target.isDirectory()) throw new IOException("Cannot replace a folder with an archive file.");
                return target;
            default:
                throw new OperationCancelled();
        }
    }

    private static void checkSpace(File directory, long expected) throws IOException {
        if (expected < 0) expected = 0;
        long usable = directory.getUsableSpace();
        if (usable > 0 && (expected > usable || usable - expected < MIN_FREE_SPACE)) {
            throw new IOException("Not enough free storage to extract this entry.");
        }
    }

    private static void extractEntry(InputStream input, File output, String filename, String source,
                                     OperationProgressManager progress, AtomicBoolean cancel,
                                     long[] processed, long total) throws Exception {
        File temporary = createTempSibling(output);
        try {
            try (OutputStream out = new BufferedOutputStream(new FileOutputStream(temporary))) {
                copyBounded(input, out, filename, source, output.getParent(), progress, cancel,
                        processed, total, Long.MAX_VALUE);
            }
            commitTemp(temporary, output);
        } catch (Exception error) {
            temporary.delete();
            throw error;
        }
    }

    private static void copyBounded(InputStream input, OutputStream output, String filename, String source,
                                    String destination, OperationProgressManager progress, AtomicBoolean cancel,
                                    long[] processed, long total, long maxBytes) throws IOException {
        byte[] buffer = new byte[BUFFER_SIZE];
        long remaining = maxBytes;
        while (remaining > 0) {
            checkCancelled(cancel);
            int toRead = (int) Math.min(buffer.length, remaining);
            int read = input.read(buffer, 0, toRead);
            if (read == -1) break;
            output.write(buffer, 0, read);
            processed[0] += read;
            remaining -= read;
            publish(progress, filename, source, destination, processed[0], total);
        }
    }

    private static File createTempSibling(File output) throws IOException {
        File parent = output.getParentFile();
        if (parent == null || !parent.isDirectory()) throw new IOException("Extraction folder is unavailable.");
        return Files.createTempFile(parent.toPath(), ".aarchiver-", ".part").toFile();
    }

    private static void commitTemp(File temporary, File output) throws IOException {
        File backup = null;
        if (output.exists()) {
            backup = Files.createTempFile(output.getParentFile().toPath(),
                    ".aarchiver-backup-", ".part").toFile();
            if (!backup.delete() || !output.renameTo(backup)) {
                backup.delete();
                throw new IOException("Cannot safely replace " + output.getName());
            }
        }
        try {
            if (!temporary.renameTo(output)) {
                Files.copy(temporary.toPath(), output.toPath());
                temporary.delete();
            }
            if (backup != null) backup.delete();
        } catch (IOException error) {
            output.delete();
            if (backup != null && backup.exists() && !backup.renameTo(output)) {
                throw new IOException("Replacement failed and the previous file could not be restored.", error);
            }
            throw error;
        }
    }

    private static void publish(OperationProgressManager progress, String file, String source, String dest,
                                long processed, long total) {
        if (progress != null) progress.updateProgress(file, source, dest, processed, total, 0, 0);
    }

    private static void checkCancelled(AtomicBoolean cancel) throws OperationCancelled {
        if (Thread.currentThread().isInterrupted() || (cancel != null && cancel.get())) {
            throw new OperationCancelled();
        }
    }

    private static void ensureParent(File file) throws IOException {
        File parent = file.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
            throw new IOException("Cannot create output folder.");
        }
    }

    private static long saturatedAdd(long a, long b) {
        if (Long.MAX_VALUE - a < b) return Long.MAX_VALUE;
        return a + b;
    }

    private static String strip(String value, String suffix) {
        return value.toLowerCase(Locale.ROOT).endsWith(suffix)
                ? value.substring(0, value.length() - suffix.length()) : value;
    }

    private static String messageFor(Exception error, boolean wrongPwd) {
        if (wrongPwd) {
            return "Password is incorrect or the archive data is damaged.";
        }
        String message = error.getMessage();
        if (message == null || message.trim().isEmpty()) {
            return "Archive operation failed: " + error.getClass().getSimpleName();
        }
        String lower = message.toLowerCase(Locale.ROOT);
        if (lower.contains("no space") || lower.contains("space left") || lower.contains("storage")) {
            return "Not enough free storage to finish the archive operation.";
        }
        return message;
    }

    private static void deleteTree(File file) {
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) deleteTree(child);
        }
        file.delete();
    }

    private static final class ExtractionStats {
        long bytes = 0L;
        int extractedCount = 0;
        int skippedCount = 0;
        int failedCount = 0;
        boolean matchedAny = false;
        final List<String> failures = new ArrayList<>();

        void recordFailure(String entryName, String reason) {
            failedCount++;
            if (failures.size() < 5) {
                failures.add(entryName + (reason != null && !reason.isEmpty() ? " (" + reason + ")" : ""));
            }
        }
    }

    private static final class OperationCancelled extends IOException {}
}
