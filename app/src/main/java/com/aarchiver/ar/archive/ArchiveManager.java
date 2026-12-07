package com.aarchiver.ar.archive;

import android.app.Activity;

import com.aarchiver.ar.fs.FileConflictManager;
import com.aarchiver.ar.ui.OperationProgressManager;

import net.lingala.zip4j.ZipFile;
import net.lingala.zip4j.model.FileHeader;
import net.lingala.zip4j.model.ZipParameters;
import net.lingala.zip4j.model.enums.CompressionLevel;
import net.lingala.zip4j.model.enums.CompressionMethod;
import net.lingala.zip4j.model.enums.EncryptionMethod;
import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry;
import org.apache.commons.compress.archivers.sevenz.SevenZFile;
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream;
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream;
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream;
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream;
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream;
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream;
import org.apache.commons.compress.compressors.xz.XZCompressorOutputStream;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import org.apache.commons.compress.archivers.sevenz.SevenZMethod;

public final class ArchiveManager {
    public enum Level { STORE, FAST, NORMAL, MAXIMUM }
    public enum Outcome { SUCCESS, CANCELLED, FAILED }

    public static final class Result {
        public final Outcome outcome;
        public final String message;
        public final long bytes;
        private Result(Outcome outcome, String message, long bytes) {
            this.outcome = outcome;
            this.message = message;
            this.bytes = bytes;
        }
        static Result success(long bytes) { return new Result(Outcome.SUCCESS, "Completed", bytes); }
        static Result cancelled(long bytes) { return new Result(Outcome.CANCELLED, "Cancelled", bytes); }
        static Result failed(String message, long bytes) { return new Result(Outcome.FAILED, message, bytes); }
    }

    /** Message returned when a password is wrong or entry data fails its checksum. */
    public static final String PASSWORD_ERROR_MESSAGE = "Password is incorrect or the archive data is damaged.";

    private static final int BUFFER_SIZE = 64 * 1024;
    private static final long MIN_FREE_SPACE = 1024 * 1024;

    private ArchiveManager() {}

    /**
     * True only for a ZIP that contains at least one password-protected entry. Reads the ZIP central
     * directory only (no entry data). Every other case (another format, no encrypted entries, an unreadable
     * or damaged file) returns false, so the UI never offers a password input without a reason.
     */
    public static boolean isPasswordProtected(File archive) {
        if (archive == null || !archive.isFile() || archive.length() == 0) return false;
        if (ArchiveFormatDetector.detect(archive) != ArchiveFormatDetector.Format.ZIP) return false;
        try {
            return new ZipFile(archive).isEncrypted();
        } catch (Exception | OutOfMemoryError error) {
            return false;
        }
    }

    public static List<ArchiveFormatDetector.Format> creationFormats() {
        List<ArchiveFormatDetector.Format> formats = new ArrayList<>();
        for (ArchiveFormatDetector.Format format : ArchiveFormatDetector.Format.values()) {
            if (format.canCreate) formats.add(format);
        }
        return formats;
    }

    public static Result create(List<File> sources, File destination, ArchiveFormatDetector.Format format,
                                Level level, char[] password, OperationProgressManager progress) {
        if (sources == null || sources.isEmpty()) return failedAndClear("Select at least one file or folder.", password);
        if (format == null || !format.canCreate) return failedAndClear("This format cannot be created.", password);
        if (format != ArchiveFormatDetector.Format.ZIP && password != null && password.length > 0) {
            return failedAndClear("Password protection is supported only for ZIP archives.", password);
        }
        if ((format == ArchiveFormatDetector.Format.GZIP || format == ArchiveFormatDetector.Format.BZIP2
                || format == ArchiveFormatDetector.Format.XZ)
                && (sources.size() != 1 || !sources.get(0).isFile())) {
            return failedAndClear("GZIP, BZIP2 and XZ store one file per archive. Select exactly one regular file.", password);
        }
        if (destination == null || destination.getParentFile() == null) {
            return failedAndClear("Choose a valid output file path.", password);
        }
        for (File source : sources) {
            if (source == null || !source.exists() || !source.canRead()) {
                return failedAndClear("A selected source cannot be read.", password);
            }
            if (Files.isSymbolicLink(source.toPath())) {
                return failedAndClear("Symbolic links are not archived for safety.", password);
            }
        }
        long total = 0;
        for (File file : sources) total = saturatedAdd(total, treeSize(file));
        File temp = new File(destination.getParentFile(), destination.getName() + ".aarchiver-tmp");
        if (destination.exists() || temp.exists()) return failedAndClear("An output file already exists.", password);
        long processed = 0;
        AtomicBoolean cancel = progress == null ? new AtomicBoolean(false) : progress.getCancellationFlag();
        try {
            if (destination.getCanonicalPath().startsWith(commonParentPath(sources) + File.separator)) {
                for (File source : sources) if (isInside(source, destination)) {
                    return Result.failed("The archive cannot be created inside a selected source folder.", 0);
                }
            }
            switch (format) {
                case ZIP: processed = createZip(sources, temp, level, password, progress, cancel, total); break;
                case SEVEN_Z: processed = create7z(sources, temp, level, progress, cancel, total); break;
                case TAR: processed = createTar(sources, temp, false, progress, cancel, total); break;
                case TAR_GZ: processed = createTar(sources, temp, true, progress, cancel, total); break;
                case GZIP: processed = createSingleCompressed(sources.get(0), temp, format, level, progress, cancel, total); break;
                case BZIP2: processed = createSingleCompressed(sources.get(0), temp, format, level, progress, cancel, total); break;
                case XZ: processed = createSingleCompressed(sources.get(0), temp, format, level, progress, cancel, total); break;
                default: return Result.failed("Unsupported output format.", 0);
            }
            if (cancel.get()) { temp.delete(); return Result.cancelled(processed); }
            if (!temp.renameTo(destination)) {
                if (!Files.copy(temp.toPath(), destination.toPath()).toFile().exists()) {
                    throw new IOException("Unable to move the completed archive into place.");
                }
                temp.delete();
            }
            return Result.success(processed);
        } catch (OperationCancelled e) {
            temp.delete();
            return Result.cancelled(processed);
        } catch (Exception e) {
            temp.delete();
            if (cancel.get() || Thread.currentThread().isInterrupted()) return Result.cancelled(processed);
            return Result.failed(messageFor(e), processed);
        } finally {
            if (password != null) Arrays.fill(password, '\0');
        }
    }

    public static Result extract(File archive, File destination, char[] password, Activity activity,
                                FileConflictManager conflicts, OperationProgressManager progress) {
        ArchiveFormatDetector.Format format = ArchiveFormatDetector.detect(archive);
        if (!format.canExtract) return failedAndClear(format == ArchiveFormatDetector.Format.RAR
                ? "RAR extraction is unavailable: no compatible, legally suitable RAR library is included."
                : "Unsupported archive format.", password);
        if (destination == null || (!destination.exists() && !destination.mkdirs())) {
            return failedAndClear("Cannot create the extraction folder.", password);
        }
        AtomicBoolean cancel = progress == null ? new AtomicBoolean(false) : progress.getCancellationFlag();
        long[] bytes = {0L};
        try {
            if (format == ArchiveFormatDetector.Format.ZIP) {
                extractZip(archive, destination, password, activity, conflicts, progress, cancel, bytes);
            } else if (format == ArchiveFormatDetector.Format.SEVEN_Z) {
                extract7z(archive, destination, activity, conflicts, progress, cancel, bytes);
            } else if (format == ArchiveFormatDetector.Format.TAR || format == ArchiveFormatDetector.Format.TAR_GZ) {
                extractTar(archive, destination, format == ArchiveFormatDetector.Format.TAR_GZ,
                        activity, conflicts, progress, cancel, bytes);
            } else {
                extractSingleCompressed(archive, destination, format, activity, conflicts, progress, cancel, bytes);
            }
            return cancel.get() ? Result.cancelled(bytes[0]) : Result.success(bytes[0]);
        } catch (OperationCancelled e) {
            return Result.cancelled(bytes[0]);
        } catch (Exception e) {
            return Result.failed(messageFor(e), bytes[0]);
        } finally {
            if (password != null) Arrays.fill(password, '\0');
        }
    }

    public static Result test(File archive, char[] password, OperationProgressManager progress) {
        ArchiveFormatDetector.Format format = ArchiveFormatDetector.detect(archive);
        if (!format.canExtract) return failedAndClear("Archive integrity test is not available for this format.", password);
        File scratch = null;
        try {
            scratch = Files.createTempDirectory("aarchiver-test-").toFile();
            FileConflictManager conflicts = new FileConflictManager();
            Result result = extract(archive, scratch, password, null, conflicts, progress);
            if (result.outcome == Outcome.SUCCESS) return Result.success(result.bytes);
            return result;
        } catch (Exception e) {
            return Result.failed(messageFor(e), 0);
        } finally {
            if (scratch != null) deleteTree(scratch);
            if (password != null) Arrays.fill(password, '\0');
        }
    }

    private static long createZip(List<File> sources, File out, Level level, char[] password,
                                  OperationProgressManager progress, AtomicBoolean cancel, long total) throws Exception {
        boolean encrypted = password != null && password.length > 0;
        ZipFile zip = encrypted ? new ZipFile(out, password) : new ZipFile(out);
        ZipParameters params = new ZipParameters();
        params.setCompressionMethod(level == Level.STORE ? CompressionMethod.STORE : CompressionMethod.DEFLATE);
        params.setCompressionLevel(toZipLevel(level));
        params.setEncryptFiles(encrypted);
        if (encrypted) params.setEncryptionMethod(EncryptionMethod.AES);
        Set<String> names = new HashSet<>();
        long[] processed = {0};
        for (File source : sources) {
            addZipTree(zip, source, source.getName(), params, names, progress, cancel, processed, total,
                    out.getParent());
        }
        return processed[0];
    }

    private static void addZipTree(ZipFile zip, File source, String entryName, ZipParameters params,
                                   Set<String> names, OperationProgressManager progress, AtomicBoolean cancel,
                                   long[] processed, long total, String destinationPath) throws Exception {
        checkCancelled(cancel);
        if (Files.isSymbolicLink(source.toPath())) throw new IOException("Symbolic links are not archived for safety.");
        String safeName = entryName.replace(File.separatorChar, '/');
        if (!names.add(safeName)) throw new IOException("Duplicate archive entry: " + safeName);
        ZipParameters entryParams = new ZipParameters();
        entryParams.setCompressionMethod(params.getCompressionMethod());
        entryParams.setCompressionLevel(params.getCompressionLevel());
        entryParams.setEncryptFiles(params.isEncryptFiles() && !source.isDirectory());
        if (entryParams.isEncryptFiles()) entryParams.setEncryptionMethod(params.getEncryptionMethod());
        entryParams.setFileNameInZip(safeName + (source.isDirectory() && !safeName.endsWith("/") ? "/" : ""));
        if (source.isDirectory()) {
            zip.addStream(new java.io.ByteArrayInputStream(new byte[0]), entryParams);
            File[] children = source.listFiles();
            if (children == null) throw new IOException("Cannot read folder: " + source.getName());
            Arrays.sort(children, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
            for (File child : children) addZipTree(zip, child, safeName + "/" + child.getName(), params,
                    names, progress, cancel, processed, total, destinationPath);
            return;
        }
        if (!source.isFile() || !source.canRead()) throw new IOException("Cannot read: " + source.getName());
        try (InputStream input = new CheckpointInputStream(
                new BufferedInputStream(new FileInputStream(source)), cancel, progress, source, processed, total,
                destinationPath)) {
            zip.addStream(input, entryParams);
        }
    }

    private static CompressionLevel toZipLevel(Level level) {
        switch (level) {
            case FAST: return CompressionLevel.FAST;
            case MAXIMUM: return CompressionLevel.MAXIMUM;
            case STORE: return CompressionLevel.NO_COMPRESSION;
            default: return CompressionLevel.NORMAL;
        }
    }

    private static long createTar(List<File> sources, File output, boolean gzip, OperationProgressManager progress,
                                  AtomicBoolean cancel, long total) throws Exception {
        try (OutputStream raw = new BufferedOutputStream(new FileOutputStream(output));
             OutputStream wrapped = gzip ? new GzipCompressorOutputStream(raw) : raw;
             TarArchiveOutputStream tar = new TarArchiveOutputStream(wrapped)) {
            tar.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX);
            long[] processed = {0};
            Set<String> names = new HashSet<>();
            for (File source : sources) addTarTree(tar, source, source.getName(), names, progress, cancel,
                    processed, total, output.getParent());
            tar.finish();
            return processed[0];
        }
    }

    private static void addTarTree(TarArchiveOutputStream tar, File source, String name, Set<String> names,
                                   OperationProgressManager progress, AtomicBoolean cancel, long[] processed,
                                   long total, String destinationPath) throws Exception {
        checkCancelled(cancel);
        if (Files.isSymbolicLink(source.toPath())) throw new IOException("Symbolic links are not archived for safety.");
        if (!names.add(name)) throw new IOException("Duplicate archive entry: " + name);
        if (source.isDirectory()) {
            TarArchiveEntry entry = new TarArchiveEntry(name + "/");
            tar.putArchiveEntry(entry);
            tar.closeArchiveEntry();
            File[] children = source.listFiles();
            if (children == null) throw new IOException("Cannot read folder: " + source.getName());
            Arrays.sort(children, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
            for (File child : children) addTarTree(tar, child, name + "/" + child.getName(), names,
                    progress, cancel, processed, total, destinationPath);
        } else {
            TarArchiveEntry entry = new TarArchiveEntry(source, name);
            tar.putArchiveEntry(entry);
            try (InputStream in = new BufferedInputStream(new FileInputStream(source))) {
                copy(in, tar, source.getName(), source.getAbsolutePath(), progress, cancel,
                        processed, total, destinationPath);
            }
            tar.closeArchiveEntry();
        }
    }

    private static long createSingleCompressed(File source, File output, ArchiveFormatDetector.Format format,
                                              Level level, OperationProgressManager progress,
                                              AtomicBoolean cancel, long total) throws Exception {
        try (InputStream input = new BufferedInputStream(new FileInputStream(source));
             OutputStream fileOut = new BufferedOutputStream(new FileOutputStream(output));
             OutputStream compressed = wrapOutput(fileOut, format, level)) {
            long[] processed = {0};
            copy(input, compressed, source.getName(), source.getAbsolutePath(), progress, cancel,
                    processed, total, output.getParent());
            return processed[0];
        }
    }

    private static OutputStream wrapOutput(OutputStream out, ArchiveFormatDetector.Format format, Level level) throws IOException {
        switch (format) {
            case GZIP: return new GzipCompressorOutputStream(out);
            case BZIP2: return new BZip2CompressorOutputStream(out, level == Level.MAXIMUM ? 9 : level == Level.FAST ? 1 : 5);
            case XZ: return new XZCompressorOutputStream(out, level == Level.MAXIMUM ? 6 : level == Level.FAST ? 1 : 4);
            default: throw new IOException("Unsupported compressor.");
        }
    }

    private static long create7z(List<File> sources, File output, Level level, OperationProgressManager progress,
                                 AtomicBoolean cancel, long total) throws Exception {
        try (SevenZOutputFile seven = new SevenZOutputFile(output)) {
            SevenZMethod method = level == Level.STORE ? SevenZMethod.COPY : SevenZMethod.LZMA2;
            seven.setContentCompression(method);
            long[] processed = {0};
            Set<String> names = new HashSet<>();
            for (File source : sources) add7zTree(seven, source, source.getName(), names, progress,
                    cancel, processed, total, output.getParent());
            return processed[0];
        }
    }

    private static void add7zTree(SevenZOutputFile out, File source, String name, Set<String> names,
                                  OperationProgressManager progress, AtomicBoolean cancel, long[] processed,
                                  long total, String destinationPath) throws Exception {
        checkCancelled(cancel);
        if (Files.isSymbolicLink(source.toPath())) throw new IOException("Symbolic links are not archived for safety.");
        if (!names.add(name)) throw new IOException("Duplicate archive entry: " + name);
        SevenZArchiveEntry entry = out.createArchiveEntry(source, name);
        out.putArchiveEntry(entry);
        if (source.isDirectory()) {
            out.closeArchiveEntry();
            File[] children = source.listFiles();
            if (children == null) throw new IOException("Cannot read folder: " + source.getName());
            Arrays.sort(children, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
            for (File child : children) add7zTree(out, child, name + "/" + child.getName(), names,
                    progress, cancel, processed, total, destinationPath);
            return;
        }
        if (source.isFile()) {
            try (InputStream input = new BufferedInputStream(new FileInputStream(source))) {
                byte[] buffer = new byte[BUFFER_SIZE];
                int read;
                while ((read = input.read(buffer)) != -1) {
                    checkCancelled(cancel);
                    out.write(buffer, 0, read);
                    processed[0] += read;
                    publish(progress, source.getName(), source.getAbsolutePath(), destinationPath, processed[0], total);
                }
            }
        }
        out.closeArchiveEntry();
    }

    private static void extractZip(File archive, File destination, char[] password, Activity activity,
                                   FileConflictManager conflicts, OperationProgressManager progress,
                                   AtomicBoolean cancel, long[] processed) throws Exception {
        ZipFile zip = password == null || password.length == 0 ? new ZipFile(archive) : new ZipFile(archive, password);
        List<FileHeader> headers = zip.getFileHeaders();
        long total = 0;
        for (FileHeader header : headers) total = saturatedAdd(total, Math.max(0, header.getUncompressedSize()));
        int index = 0;
        for (FileHeader header : headers) {
            checkCancelled(cancel);
            String name = header.getFileName();
            File target = safeDestination(destination, name);
            if (header.isDirectory()) {
                if (!target.exists() && !target.mkdirs()) throw new IOException("Cannot create folder: " + name);
                index++;
                continue;
            }
            File output = resolveConflict(activity, conflicts, target, target.getName());
            if (output == null) continue;
            ensureParent(output);
            checkSpace(output.getParentFile(), header.getUncompressedSize());
            try (InputStream input = new BufferedInputStream(zip.getInputStream(header))) {
                extractEntry(input, output, name, archive.getAbsolutePath(), progress, cancel, processed, total);
            }
            index++;
        }
    }

    private static void extractTar(File archive, File destination, boolean gzip, Activity activity,
                                   FileConflictManager conflicts, OperationProgressManager progress,
                                   AtomicBoolean cancel, long[] processed) throws Exception {
        InputStream raw = new BufferedInputStream(new FileInputStream(archive));
        InputStream decoded = gzip ? new GzipCompressorInputStream(raw, true) : raw;
        try (TarArchiveInputStream tar = new TarArchiveInputStream(decoded)) {
            TarArchiveEntry entry;
            long total = 0;
            while ((entry = tar.getNextEntry()) != null) {
                checkCancelled(cancel);
                if (entry.isSymbolicLink()) throw new IOException("Symbolic links are not extracted for safety.");
                File target = safeDestination(destination, entry.getName());
                if (entry.isDirectory()) {
                    if (!target.exists() && !target.mkdirs()) throw new IOException("Cannot create folder: " + entry.getName());
                    continue;
                }
                if (!tar.canReadEntryData(entry)) throw new IOException("Unsupported TAR entry method: " + entry.getName());
                File output = resolveConflict(activity, conflicts, target, target.getName());
                if (output == null) continue;
                ensureParent(output);
                checkSpace(output.getParentFile(), entry.getSize());
                extractEntry(tar, output, entry.getName(), archive.getAbsolutePath(), progress, cancel, processed, total);
            }
        }
    }

    private static void extract7z(File archive, File destination, Activity activity, FileConflictManager conflicts,
                                  OperationProgressManager progress, AtomicBoolean cancel, long[] processed) throws Exception {
        try (SevenZFile seven = SevenZFile.builder()
                .setFile(archive)
                .setMaxMemoryLimitKiB(64 * 1024)
                .get()) {
            SevenZArchiveEntry entry;
            long total = 0;
            byte[] buffer = new byte[BUFFER_SIZE];
            while ((entry = seven.getNextEntry()) != null) {
                checkCancelled(cancel);
                File target = safeDestination(destination, entry.getName());
                if (entry.isDirectory()) {
                    if (!target.exists() && !target.mkdirs()) throw new IOException("Cannot create folder: " + entry.getName());
                    continue;
                }
                File output = resolveConflict(activity, conflicts, target, target.getName());
                if (output == null) continue;
                ensureParent(output);
                checkSpace(output.getParentFile(), entry.getSize());
                File temporary = createTempSibling(output);
                try {
                    try (OutputStream out = new BufferedOutputStream(new FileOutputStream(temporary))) {
                        int read;
                        while ((read = seven.read(buffer)) != -1) {
                            checkCancelled(cancel);
                            out.write(buffer, 0, read);
                            processed[0] += read;
                            publish(progress, entry.getName(), archive.getAbsolutePath(),
                                    output.getParent(), processed[0], total);
                        }
                    }
                    commitTemp(temporary, output);
                } catch (Exception error) {
                    temporary.delete();
                    throw error;
                }
            }
        }
    }

    private static void extractSingleCompressed(File archive, File destination, ArchiveFormatDetector.Format format,
                                                Activity activity, FileConflictManager conflicts,
                                                OperationProgressManager progress, AtomicBoolean cancel,
                                                long[] processed) throws Exception {
        String name = singleStreamName(archive.getName(), format);
        File target = safeDestination(destination, name);
        File output = resolveConflict(activity, conflicts, target, name);
        if (output == null) return;
        ensureParent(output);
        try (InputStream raw = new BufferedInputStream(new FileInputStream(archive));
             InputStream input = wrapInput(raw, format)) {
            extractEntry(input, output, name, archive.getAbsolutePath(), progress, cancel,
                    processed, 0);
        }
    }

    /** Name of the single file stored in a GZIP, BZIP2 or XZ stream (the archive name without its suffix). */
    static String singleStreamName(String archiveName, ArchiveFormatDetector.Format format) {
        String name = archiveName;
        if (format == ArchiveFormatDetector.Format.BZIP2) name = strip(name, ".bz2");
        if (format == ArchiveFormatDetector.Format.GZIP) name = strip(name, ".gz");
        if (format == ArchiveFormatDetector.Format.XZ) name = strip(name, ".xz");
        return name;
    }

    static InputStream wrapInput(InputStream in, ArchiveFormatDetector.Format format) throws IOException {
        switch (format) {
            case GZIP: return new GzipCompressorInputStream(in, true);
            case BZIP2: return new BZip2CompressorInputStream(in, true);
            case XZ: return new XZCompressorInputStream(in, true, 64 * 1024);
            default: throw new IOException("Unsupported compressed format.");
        }
    }

    static File resolveConflict(Activity activity, FileConflictManager manager, File target,
                                        String archiveEntryName) throws IOException {
        if (!target.exists()) return target;
        if (manager == null || activity == null) throw new IOException("Conflict: " + target.getName());
        FileConflictManager.Resolution resolution = manager.resolveConflict(
                activity, new File(archiveEntryName), target);
        switch (resolution) {
            case SKIP: return null;
            case RENAME_AUTO: return FileConflictManager.generateUniqueFile(target.getParentFile(), target.getName());
            case REPLACE:
                if (target.isDirectory()) throw new IOException("Cannot replace a folder with an archive file.");
                return target;
            default: throw new OperationCancelled();
        }
    }

    static File safeDestination(File root, String entryName) throws IOException {
        if (entryName == null || entryName.trim().isEmpty()) throw new IOException("Archive contains an empty filename.");
        String normalizedName = entryName.replace('\\', '/');
        while (normalizedName.startsWith("/")) normalizedName = normalizedName.substring(1);
        if (normalizedName.matches("^[A-Za-z]:.*")) throw new IOException("Rejected absolute archive path: " + entryName);
        File rootCanonical = root.getCanonicalFile();
        File output = new File(rootCanonical, normalizedName).getCanonicalFile();
        String rootPath = rootCanonical.getPath();
        String outputPath = output.getPath();
        if (!outputPath.equals(rootPath) && !outputPath.startsWith(rootPath + File.separator)) {
            throw new IOException("Rejected unsafe archive path: " + entryName);
        }
        return output;
    }

    static void checkSpace(File directory, long expected) throws IOException {
        if (expected < 0) expected = 0;
        long usable = directory.getUsableSpace();
        if (usable > 0 && (expected > usable || usable - expected < MIN_FREE_SPACE)) {
            throw new IOException("Not enough free storage to extract this entry.");
        }
    }

    static void extractEntry(InputStream input, File output, String filename, String source,
                                     OperationProgressManager progress, AtomicBoolean cancel,
                                     long[] processed, long total) throws Exception {
        File temporary = createTempSibling(output);
        try {
            try (OutputStream out = new BufferedOutputStream(new FileOutputStream(temporary))) {
                copy(input, out, filename, source, progress, cancel, processed, total,
                        output.getParent());
            }
            commitTemp(temporary, output);
        } catch (Exception error) {
            temporary.delete();
            throw error;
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

    private static void copy(InputStream input, OutputStream output, String filename, String source,
                             OperationProgressManager progress, AtomicBoolean cancel, long[] processed,
                             long total) throws IOException {
        copy(input, output, filename, source, progress, cancel, processed, total, null);
    }

    private static void copy(InputStream input, OutputStream output, String filename, String source,
                             OperationProgressManager progress, AtomicBoolean cancel, long[] processed,
                             long total, String destination) throws IOException {
        byte[] buffer = new byte[BUFFER_SIZE];
        int read;
        while ((read = input.read(buffer)) != -1) {
            checkCancelled(cancel);
            output.write(buffer, 0, read);
            processed[0] += read;
            publish(progress, filename, source, destination, processed[0], total);
        }
    }

    private static void publish(OperationProgressManager progress, String file, String source, String dest,
                                long processed, long total) {
        if (progress != null) progress.updateProgress(file, source, dest, processed, total, 0, 0);
    }

    static void checkCancelled(AtomicBoolean cancel) throws OperationCancelled {
        if (Thread.currentThread().isInterrupted() || cancel.get()) throw new OperationCancelled();
    }

    private static long treeSize(File file) {
        if (file == null || !file.exists() || Files.isSymbolicLink(file.toPath())) return 0;
        if (file.isFile()) return file.length();
        File[] children = file.listFiles();
        if (children == null) return 0;
        long size = 0;
        for (File child : children) size = saturatedAdd(size, treeSize(child));
        return size;
    }

    static long saturatedAdd(long a, long b) {
        if (Long.MAX_VALUE - a < b) return Long.MAX_VALUE;
        return a + b;
    }

    private static String commonParentPath(List<File> files) {
        return files.get(0).getParentFile() == null ? "" : files.get(0).getParentFile().getAbsolutePath();
    }

    private static boolean isInside(File parent, File child) throws IOException {
        return child.getCanonicalPath().startsWith(parent.getCanonicalPath() + File.separator);
    }

    static void ensureParent(File file) throws IOException {
        File parent = file.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) throw new IOException("Cannot create output folder.");
    }

    private static String strip(String value, String suffix) {
        return value.toLowerCase(java.util.Locale.ROOT).endsWith(suffix)
                ? value.substring(0, value.length() - suffix.length()) : value;
    }

    private static Result failedAndClear(String message, char[] password) {
        if (password != null) Arrays.fill(password, '\0');
        return Result.failed(message, 0);
    }

    static String messageFor(Exception error) {
        String message = error.getMessage();
        if (message == null || message.trim().isEmpty()) return "Archive operation failed: " + error.getClass().getSimpleName();
        String lower = message.toLowerCase(java.util.Locale.ROOT);
        if (lower.contains("password") || lower.contains("decrypt") || lower.contains("crc")) {
            return PASSWORD_ERROR_MESSAGE;
        }
        if (lower.contains("no space") || lower.contains("space left") || lower.contains("storage")) {
            return "Not enough free storage to finish the archive operation.";
        }
        return message;
    }

    private static void deleteTree(File file) {
        File[] children = file.listFiles();
        if (children != null) for (File child : children) deleteTree(child);
        file.delete();
    }

    private static final class CheckpointInputStream extends java.io.FilterInputStream {
        private final AtomicBoolean cancel;
        private final OperationProgressManager progress;
        private final File source;
        private final long[] processed;
        private final long total;
        private final String destination;

        CheckpointInputStream(InputStream input, AtomicBoolean cancel, OperationProgressManager progress,
                              File source, long[] processed, long total, String destination) {
            super(input);
            this.cancel = cancel;
            this.progress = progress;
            this.source = source;
            this.processed = processed;
            this.total = total;
            this.destination = destination;
        }

        @Override
        public int read() throws IOException {
            checkCancelled(cancel);
            int value = super.read();
            if (value != -1) {
                processed[0]++;
                publish(progress, source.getName(), source.getAbsolutePath(), destination, processed[0], total);
            }
            return value;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            checkCancelled(cancel);
            int count = super.read(buffer, offset, length);
            if (count > 0) {
                processed[0] += count;
                publish(progress, source.getName(), source.getAbsolutePath(), destination, processed[0], total);
            }
            return count;
        }
    }

    static final class OperationCancelled extends IOException {}
}
