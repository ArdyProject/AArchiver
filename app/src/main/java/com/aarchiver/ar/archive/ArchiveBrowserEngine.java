package com.aarchiver.ar.archive;

import net.lingala.zip4j.ZipFile;
import net.lingala.zip4j.exception.ZipException;
import net.lingala.zip4j.model.FileHeader;

import org.apache.commons.compress.PasswordRequiredException;
import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry;
import org.apache.commons.compress.archivers.sevenz.SevenZFile;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Scans and indexes supported archives without extracting file payloads.
 * Supports ZIP, 7Z, TAR, TAR.GZ/TGZ, and single-stream GZIP/BZIP2/XZ views.
 */
public final class ArchiveBrowserEngine {

    public enum Status {
        SUCCESS,
        NEEDS_PASSWORD,
        WRONG_PASSWORD,
        UNSUPPORTED,
        CORRUPTED,
        CANCELLED
    }

    public static final class ScanResult {
        public final Status status;
        public final ArchiveIndex index;
        public final String message;

        private ScanResult(Status status, ArchiveIndex index, String message) {
            this.status = status;
            this.index = index;
            this.message = message;
        }

        static ScanResult success(ArchiveIndex index) {
            return new ScanResult(Status.SUCCESS, index, null);
        }

        static ScanResult of(Status status, String message) {
            return new ScanResult(status, null, message);
        }
    }

    private ArchiveBrowserEngine() {}

    public static ScanResult scan(File archive, char[] password, AtomicBoolean cancel) {
        if (archive == null || !archive.isFile() || !archive.canRead()) {
            return ScanResult.of(Status.CORRUPTED, "Archive file cannot be read.");
        }
        ArchiveFormatDetector.Format format = ArchiveFormatDetector.detect(archive);
        if (!format.canBrowse) {
            if (format == ArchiveFormatDetector.Format.RAR) {
                return ScanResult.of(Status.UNSUPPORTED,
                        "RAR browsing is unavailable: no compatible, legally suitable RAR library is included.");
            }
            return ScanResult.of(Status.UNSUPPORTED, "This archive format cannot be browsed.");
        }

        try {
            switch (format) {
                case ZIP:
                    return scanZip(archive, format, password, cancel);
                case SEVEN_Z:
                    return scan7z(archive, format, password, cancel);
                case TAR:
                case TAR_GZ:
                    return scanTar(archive, format, format == ArchiveFormatDetector.Format.TAR_GZ, cancel);
                case GZIP:
                case BZIP2:
                case XZ:
                    return scanSingleStream(archive, format);
                default:
                    return ScanResult.of(Status.UNSUPPORTED, "Unsupported archive format.");
            }
        } catch (CancelledException e) {
            return ScanResult.of(Status.CANCELLED, "Scanning cancelled.");
        } catch (PasswordRequiredException e) {
            return ScanResult.of(Status.NEEDS_PASSWORD, "Archive headers are encrypted. Enter password to browse.");
        } catch (ZipException e) {
            if (isWrongZipPassword(e)) {
                return ScanResult.of(Status.WRONG_PASSWORD, "Incorrect password for encrypted ZIP archive.");
            }
            return ScanResult.of(Status.CORRUPTED, friendlyMessage(e));
        } catch (Exception e) {
            if (isPasswordError(e)) {
                return ScanResult.of(
                        password != null && password.length > 0 ? Status.WRONG_PASSWORD : Status.NEEDS_PASSWORD,
                        password != null && password.length > 0
                                ? "Incorrect password or corrupted encrypted archive."
                                : "Password is required to open this archive.");
            }
            return ScanResult.of(Status.CORRUPTED, friendlyMessage(e));
        } finally {
            if (password != null) {
                Arrays.fill(password, '\0');
            }
        }
    }

    public static Status verifyZipPassword(File archive, char[] password) {
        if (archive == null || password == null || password.length == 0) {
            return Status.NEEDS_PASSWORD;
        }
        try {
            ZipFile zip = new ZipFile(archive, password);
            List<FileHeader> headers = zip.getFileHeaders();
            for (FileHeader header : headers) {
                if (!header.isDirectory() && header.isEncrypted()) {
                    try (InputStream is = zip.getInputStream(header)) {
                        byte[] probe = new byte[512];
                        while (is.read(probe) != -1) {
                            // Read encrypted file stream header/CRC/MAC only for small files,
                            // or break after probing AES header verifier for large files.
                            if (header.getUncompressedSize() > 64 * 1024) {
                                break;
                            }
                        }
                    }
                    return Status.SUCCESS;
                }
            }
            return Status.SUCCESS;
        } catch (ZipException e) {
            if (isWrongZipPassword(e) || isPasswordError(e)) {
                return Status.WRONG_PASSWORD;
            }
            return Status.CORRUPTED;
        } catch (Exception e) {
            if (isPasswordError(e)) {
                return Status.WRONG_PASSWORD;
            }
            return Status.CORRUPTED;
        }
    }

    private static ScanResult scanZip(File archive, ArchiveFormatDetector.Format format,
                                      char[] password, AtomicBoolean cancel) throws Exception {
        ZipFile zip = (password != null && password.length > 0)
                ? new ZipFile(archive, password)
                : new ZipFile(archive);
        if (!zip.isValidZipFile()) {
            return ScanResult.of(Status.CORRUPTED, "The ZIP archive header is invalid or corrupted.");
        }
        List<FileHeader> headers = zip.getFileHeaders();
        ArchiveIndex.Builder builder = new ArchiveIndex.Builder(archive, format, false);
        builder.setEncrypted(zip.isEncrypted());

        for (FileHeader header : headers) {
            checkCancelled(cancel);
            String rawName = header.getFileName();
            if (rawName == null || rawName.trim().isEmpty()) continue;

            boolean symlink = isZipSymlink(header);
            NormalizedEntryPath norm = normalizeForIndex(rawName);
            if (norm.normalizedPath.isEmpty()) continue;

            boolean dir = header.isDirectory() || rawName.endsWith("/") || rawName.endsWith("\\");
            long uncompressed = dir ? 0L : Math.max(-1L, header.getUncompressedSize());
            long compressed = dir ? -1L : Math.max(-1L, header.getCompressedSize());
            long modified = header.getLastModifiedTimeEpoch();
            long crc = header.getCrc();
            boolean hasCrc = !dir && crc != 0L;

            builder.addEntry(new ArchiveEntryItem(
                    norm.name,
                    norm.normalizedPath,
                    norm.parentPath,
                    rawName,
                    dir,
                    false,
                    symlink,
                    norm.unsafe,
                    header.isEncrypted(),
                    uncompressed,
                    compressed,
                    modified,
                    hasCrc,
                    crc
            ));
        }
        return ScanResult.success(builder.build());
    }

    private static ScanResult scan7z(File archive, ArchiveFormatDetector.Format format,
                                     char[] password, AtomicBoolean cancel) throws Exception {
        SevenZFile.Builder sevenBuilder = SevenZFile.builder()
                .setFile(archive)
                .setMaxMemoryLimitKiB(64 * 1024);
        if (password != null && password.length > 0) {
            sevenBuilder.setPassword(password);
        }
        try (SevenZFile seven = sevenBuilder.get()) {
            ArchiveIndex.Builder builder = new ArchiveIndex.Builder(archive, format, false);
            for (SevenZArchiveEntry entry : seven.getEntries()) {
                checkCancelled(cancel);
                if (entry.isAntiItem()) continue;
                String rawName = entry.getName();
                if (rawName == null || rawName.trim().isEmpty()) continue;

                NormalizedEntryPath norm = normalizeForIndex(rawName);
                if (norm.normalizedPath.isEmpty()) continue;

                boolean dir = entry.isDirectory();
                long uncompressed = dir ? 0L : Math.max(-1L, entry.getSize());
                long modified = entry.getHasLastModifiedDate() && entry.getLastModifiedDate() != null
                        ? entry.getLastModifiedDate().getTime() : 0L;
                boolean hasCrc = !dir && entry.getHasCrc();
                long crc = hasCrc ? entry.getCrcValue() : -1L;

                builder.addEntry(new ArchiveEntryItem(
                        norm.name,
                        norm.normalizedPath,
                        norm.parentPath,
                        rawName,
                        dir,
                        false,
                        false,
                        norm.unsafe,
                        false,
                        uncompressed,
                        -1L,
                        modified,
                        hasCrc,
                        crc
                ));
            }
            return ScanResult.success(builder.build());
        }
    }

    private static ScanResult scanTar(File archive, ArchiveFormatDetector.Format format,
                                      boolean gzip, AtomicBoolean cancel) throws Exception {
        try (InputStream raw = new BufferedInputStream(new FileInputStream(archive));
             InputStream decoded = gzip ? new GzipCompressorInputStream(raw, true) : raw;
             TarArchiveInputStream tar = new TarArchiveInputStream(decoded)) {
            ArchiveIndex.Builder builder = new ArchiveIndex.Builder(archive, format, false);
            TarArchiveEntry entry;
            while ((entry = tar.getNextEntry()) != null) {
                checkCancelled(cancel);
                String rawName = entry.getName();
                if (rawName == null || rawName.trim().isEmpty()) continue;

                NormalizedEntryPath norm = normalizeForIndex(rawName);
                if (norm.normalizedPath.isEmpty()) continue;

                boolean dir = entry.isDirectory();
                boolean symlink = entry.isSymbolicLink() || entry.isLink();
                long uncompressed = dir ? 0L : Math.max(-1L, entry.getSize());
                long modified = entry.getLastModifiedDate() != null
                        ? entry.getLastModifiedDate().getTime() : 0L;

                builder.addEntry(new ArchiveEntryItem(
                        norm.name,
                        norm.normalizedPath,
                        norm.parentPath,
                        rawName,
                        dir,
                        false,
                        symlink,
                        norm.unsafe,
                        false,
                        uncompressed,
                        -1L,
                        modified,
                        false,
                        -1L
                ));
            }
            return ScanResult.success(builder.build());
        }
    }

    private static ScanResult scanSingleStream(File archive, ArchiveFormatDetector.Format format) throws Exception {
        String entryName = stripSuffix(archive.getName(), format);
        long modified = archive.lastModified();

        // Validate stream header quickly without decompressing entire payload.
        try (InputStream raw = new BufferedInputStream(new FileInputStream(archive));
             InputStream decoded = ArchiveExtractor.wrapSingleStreamInput(raw, format)) {
            if (format == ArchiveFormatDetector.Format.GZIP && decoded instanceof GzipCompressorInputStream) {
                GzipCompressorInputStream gz = (GzipCompressorInputStream) decoded;
                if (gz.getMetaData() != null) {
                    String metaName = gz.getMetaData().getFileName();
                    if (metaName != null && !metaName.trim().isEmpty()) {
                        String sanitized = metaName.replace('\\', '/');
                        int idx = sanitized.lastIndexOf('/');
                        String leaf = idx >= 0 ? sanitized.substring(idx + 1) : sanitized;
                        if (!leaf.isEmpty() && !leaf.equals(".") && !leaf.equals("..")) {
                            entryName = leaf;
                        }
                    }
                    long metaMod = gz.getMetaData().getModificationTime();
                    if (metaMod > 0) {
                        modified = metaMod * 1000L;
                    }
                }
            }
        }

        ArchiveIndex.Builder builder = new ArchiveIndex.Builder(archive, format, true);
        builder.addEntry(new ArchiveEntryItem(
                entryName,
                entryName,
                "",
                entryName,
                false,
                false,
                false,
                false,
                false,
                -1L,
                archive.length(),
                modified,
                false,
                -1L
        ));
        return ScanResult.success(builder.build());
    }

    private static String stripSuffix(String filename, ArchiveFormatDetector.Format format) {
        String lower = filename.toLowerCase(Locale.ROOT);
        if (!format.suffix.isEmpty() && lower.endsWith(format.suffix) && filename.length() > format.suffix.length()) {
            return filename.substring(0, filename.length() - format.suffix.length());
        }
        return filename + ".out";
    }

    private static boolean isZipSymlink(FileHeader header) {
        byte[] extAttr = header.getExternalFileAttributes();
        if (extAttr == null || extAttr.length < 4) return false;
        int unixMode = ((extAttr[3] & 0xFF) << 8) | (extAttr[2] & 0xFF);
        return (unixMode & 0170000) == 0120000;
    }

    private static boolean isWrongZipPassword(ZipException e) {
        return e.getType() == ZipException.Type.WRONG_PASSWORD || isPasswordError(e);
    }

    static boolean isPasswordError(Throwable error) {
        Throwable curr = error;
        while (curr != null) {
            if (curr instanceof PasswordRequiredException) return true;
            String msg = curr.getMessage();
            if (msg != null) {
                String lower = msg.toLowerCase(Locale.ROOT);
                if (lower.contains("wrong password")
                        || lower.contains("invalid password")
                        || lower.contains("empty or null password")
                        || lower.contains("password")) {
                    return true;
                }
            }
            curr = curr.getCause();
        }
        return false;
    }

    private static String friendlyMessage(Exception error) {
        String msg = error.getMessage();
        if (msg == null || msg.trim().isEmpty()) {
            return "Unable to open archive (" + error.getClass().getSimpleName() + ").";
        }
        return msg;
    }

    private static void checkCancelled(AtomicBoolean cancel) throws CancelledException {
        if (Thread.currentThread().isInterrupted() || (cancel != null && cancel.get())) {
            throw new CancelledException();
        }
    }

    static NormalizedEntryPath normalizeForIndex(String rawName) {
        if (rawName == null) return new NormalizedEntryPath("", "", "", true);
        String cleaned = rawName.replace('\\', '/');
        boolean unsafe = cleaned.indexOf('\0') >= 0
                || cleaned.startsWith("/")
                || cleaned.matches("^[A-Za-z]:.*");

        while (cleaned.startsWith("/")) {
            cleaned = cleaned.substring(1);
        }
        if (cleaned.matches("^[A-Za-z]:.*")) {
            cleaned = cleaned.substring(2);
            while (cleaned.startsWith("/")) {
                cleaned = cleaned.substring(1);
            }
        }
        while (cleaned.endsWith("/")) {
            cleaned = cleaned.substring(0, cleaned.length() - 1);
        }

        String[] parts = cleaned.split("/");
        StringBuilder safeBuilder = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty() || ".".equals(part)) continue;
            if ("..".equals(part)) {
                unsafe = true;
                continue;
            }
            if (safeBuilder.length() > 0) safeBuilder.append('/');
            safeBuilder.append(part);
        }

        String normalized = safeBuilder.toString();
        if (normalized.isEmpty()) {
            return new NormalizedEntryPath("", "", "", unsafe);
        }
        int lastSlash = normalized.lastIndexOf('/');
        String parent = lastSlash > 0 ? normalized.substring(0, lastSlash) : "";
        String leaf = lastSlash >= 0 ? normalized.substring(lastSlash + 1) : normalized;
        return new NormalizedEntryPath(leaf, normalized, parent, unsafe);
    }

    static final class NormalizedEntryPath {
        final String name;
        final String normalizedPath;
        final String parentPath;
        final boolean unsafe;

        NormalizedEntryPath(String name, String normalizedPath, String parentPath, boolean unsafe) {
            this.name = name;
            this.normalizedPath = normalizedPath;
            this.parentPath = parentPath;
            this.unsafe = unsafe;
        }
    }

    private static final class CancelledException extends IOException {}
}
