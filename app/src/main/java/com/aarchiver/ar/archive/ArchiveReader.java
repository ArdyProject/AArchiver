package com.aarchiver.ar.archive;

import net.lingala.zip4j.ZipFile;
import net.lingala.zip4j.model.FileHeader;
import net.lingala.zip4j.model.enums.EncryptionMethod;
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
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Lists archive entries without extracting anything. Each format is read with the library that
 * Phase 3 already uses for it:
 * <ul>
 *   <li>ZIP: central directory only (Zip4j), so even huge archives open quickly and need no password.</li>
 *   <li>7Z: header only (Commons Compress); no file data is decompressed.</li>
 *   <li>TAR and TAR.GZ: one streaming pass over the headers; entry data is skipped, never buffered.
 *       TAR.GZ must still be decompressed to find the next header, so large ones take longer.</li>
 *   <li>GZIP, BZIP2, XZ: one stream holds one file; a single entry is shown after the header is validated.</li>
 * </ul>
 */
public final class ArchiveReader {
    public interface ScanListener {
        /** Called from the scanning thread every few hundred entries. */
        void onProgress(long entriesSeen);
    }

    private static final int PROGRESS_EVERY = 256;

    private ArchiveReader() {}

    public static ArchiveIndex scan(File archive, ScanListener listener, AtomicBoolean cancel)
            throws ArchiveBrowseException {
        if (archive == null || !archive.isFile() || !archive.canRead()) {
            throw new ArchiveBrowseException(ArchiveBrowseException.Kind.IO,
                    "The archive file cannot be read.", null);
        }
        ArchiveFormatDetector.Format format = ArchiveFormatDetector.detect(archive);
        if (format == ArchiveFormatDetector.Format.RAR) {
            throw new ArchiveBrowseException(ArchiveBrowseException.Kind.UNSUPPORTED,
                    "RAR archives cannot be browsed: no compatible, legally suitable RAR library is included in this build.",
                    null);
        }
        if (!format.canExtract) {
            throw new ArchiveBrowseException(ArchiveBrowseException.Kind.UNSUPPORTED,
                    "This archive format is not supported.", null);
        }
        if (archive.length() == 0) {
            throw new ArchiveBrowseException(ArchiveBrowseException.Kind.CORRUPTED,
                    "The file is empty, so it is not a valid archive.", null);
        }
        AtomicBoolean cancelFlag = cancel == null ? new AtomicBoolean(false) : cancel;
        ArchiveIndex index = new ArchiveIndex();
        try {
            switch (format) {
                case ZIP:
                    scanZip(archive, index, listener, cancelFlag);
                    break;
                case SEVEN_Z:
                    scanSevenZ(archive, index, listener, cancelFlag);
                    break;
                case TAR:
                    scanTar(archive, false, index, listener, cancelFlag);
                    break;
                case TAR_GZ:
                    scanTar(archive, true, index, listener, cancelFlag);
                    break;
                case GZIP:
                case BZIP2:
                case XZ:
                    scanSingleStream(archive, format, index);
                    break;
                default:
                    throw new ArchiveBrowseException(ArchiveBrowseException.Kind.UNSUPPORTED,
                            "This archive format is not supported.", null);
            }
            return index;
        } catch (ArchiveBrowseException error) {
            throw error;
        } catch (ArchiveManager.OperationCancelled error) {
            throw new ArchiveBrowseException(ArchiveBrowseException.Kind.CANCELLED, "Cancelled", error);
        } catch (IOException error) {
            if (cancelFlag.get() || Thread.currentThread().isInterrupted()) {
                throw new ArchiveBrowseException(ArchiveBrowseException.Kind.CANCELLED, "Cancelled", error);
            }
            if (format == ArchiveFormatDetector.Format.SEVEN_Z && mentionsPassword(error)) {
                throw new ArchiveBrowseException(ArchiveBrowseException.Kind.ENCRYPTED_UNSUPPORTED,
                        "This 7Z archive is encrypted. Encrypted 7Z archives are not supported in this build.", error);
            }
            throw new ArchiveBrowseException(ArchiveBrowseException.Kind.CORRUPTED,
                    "The archive could not be read. It may be damaged or incomplete" + detail(error), error);
        } catch (OutOfMemoryError error) {
            throw new ArchiveBrowseException(ArchiveBrowseException.Kind.TOO_LARGE,
                    "This archive has too many entries to browse with the available memory. Use Extract All instead.",
                    null);
        } catch (RuntimeException error) {
            throw new ArchiveBrowseException(ArchiveBrowseException.Kind.CORRUPTED,
                    "The archive could not be read. It may be damaged or incomplete" + detail(error), error);
        }
    }

    private static void scanZip(File archive, ArchiveIndex index, ScanListener listener, AtomicBoolean cancel)
            throws IOException {
        // Listing reads the central directory only, so no password is needed even for encrypted entries.
        ZipFile zip = new ZipFile(archive);
        List<FileHeader> headers = zip.getFileHeaders();
        if (headers == null) throw new IOException("The ZIP central directory is missing.");
        long seen = 0;
        for (FileHeader header : headers) {
            if (seen % PROGRESS_EVERY == 0) {
                ArchiveManager.checkCancelled(cancel);
                if (listener != null) listener.onProgress(seen);
            }
            seen++;
            boolean encrypted = header.isEncrypted();
            // AES (AE-2) archives store no CRC; do not show a misleading zero.
            long crc = encrypted && header.getEncryptionMethod() == EncryptionMethod.AES
                    ? ArchiveEntryInfo.UNKNOWN : (header.getCrc() & 0xFFFFFFFFL);
            long modified = header.getLastModifiedTimeEpoch();
            if (!index.add(header.getFileName(), header.isDirectory(),
                    nonNegative(header.getUncompressedSize()), nonNegative(header.getCompressedSize()),
                    modified > 0 ? modified : ArchiveEntryInfo.UNKNOWN, encrypted, crc, false)) {
                break;
            }
        }
        if (listener != null) listener.onProgress(seen);
    }

    private static void scanSevenZ(File archive, ArchiveIndex index, ScanListener listener, AtomicBoolean cancel)
            throws IOException {
        try (SevenZFile seven = SevenZFile.builder()
                .setFile(archive)
                .setMaxMemoryLimitKiB(64 * 1024)
                .get()) {
            long seen = 0;
            // getEntries() returns metadata only and does not say which entries are encrypted, so the start
            // of the first non-empty entry is decoded once to find out.
            Iterable<SevenZArchiveEntry> entries = seven.getEntries();
            boolean encryptedContent = probeEncryption(seven);
            for (SevenZArchiveEntry entry : entries) {
                if (seen % PROGRESS_EVERY == 0) {
                    ArchiveManager.checkCancelled(cancel);
                    if (listener != null) listener.onProgress(seen);
                }
                seen++;
                if (entry.isAntiItem()) continue;
                long modified = entry.getHasLastModifiedDate()
                        ? dateMillis(entry.getLastModifiedDate()) : ArchiveEntryInfo.UNKNOWN;
                long crc = entry.getHasCrc() ? (entry.getCrcValue() & 0xFFFFFFFFL) : ArchiveEntryInfo.UNKNOWN;
                // 7Z stores compressed data per solid block, not per file, so the per-entry size is unknown.
                boolean encrypted = encryptedContent && !entry.isDirectory() && entry.getSize() > 0;
                if (!index.add(entry.getName(), entry.isDirectory(), nonNegative(entry.getSize()),
                        ArchiveEntryInfo.UNKNOWN, modified, encrypted, crc, false)) {
                    break;
                }
            }
            if (listener != null) listener.onProgress(seen);
        }
    }

    /**
     * Decodes the first byte of the first non-empty entry. Commons Compress throws a password exception for
     * AES-encrypted content. Other read problems are ignored here: extraction reports them per entry.
     */
    private static boolean probeEncryption(SevenZFile seven) {
        try {
            SevenZArchiveEntry entry;
            int examined = 0;
            while (examined++ < 64 && (entry = seven.getNextEntry()) != null) {
                if (entry.isDirectory() || entry.isAntiItem() || entry.getSize() <= 0) continue;
                seven.read();
                return false;
            }
        } catch (IOException error) {
            return mentionsPassword(error);
        } catch (RuntimeException error) {
            return false;
        }
        return false;
    }

    private static void scanTar(File archive, boolean gzip, ArchiveIndex index, ScanListener listener,
                                AtomicBoolean cancel) throws IOException {
        InputStream raw = new BufferedInputStream(new FileInputStream(archive), 64 * 1024);
        InputStream decoded = gzip ? new GzipCompressorInputStream(raw, true) : raw;
        try (TarArchiveInputStream tar = new TarArchiveInputStream(decoded)) {
            long seen = 0;
            TarArchiveEntry entry;
            while ((entry = tar.getNextEntry()) != null) {
                if (seen % PROGRESS_EVERY == 0) {
                    ArchiveManager.checkCancelled(cancel);
                    if (listener != null) listener.onProgress(seen);
                }
                seen++;
                long modified = dateMillis(entry.getLastModifiedDate());
                boolean link = entry.isSymbolicLink() || entry.isLink() || entry.isCharacterDevice()
                        || entry.isBlockDevice() || entry.isFIFO();
                if (!index.add(entry.getName(), entry.isDirectory(), nonNegative(entry.getSize()),
                        ArchiveEntryInfo.UNKNOWN, modified, false, ArchiveEntryInfo.UNKNOWN, link)) {
                    break;
                }
            }
            if (listener != null) listener.onProgress(seen);
        }
    }

    private static void scanSingleStream(File archive, ArchiveFormatDetector.Format format, ArchiveIndex index)
            throws IOException {
        // Opening the decoder reads and validates the stream header, which detects non-archives early.
        try (InputStream raw = new BufferedInputStream(new FileInputStream(archive));
             InputStream decoded = ArchiveManager.wrapInput(raw, format)) {
            if (decoded == null) throw new IOException("Unsupported compressed stream.");
        }
        index.add(ArchiveManager.singleStreamName(archive.getName(), format), false,
                ArchiveEntryInfo.UNKNOWN, archive.length(), ArchiveEntryInfo.UNKNOWN, false,
                ArchiveEntryInfo.UNKNOWN, false);
    }

    private static long nonNegative(long value) {
        return value < 0 ? ArchiveEntryInfo.UNKNOWN : value;
    }

    private static long dateMillis(Date date) {
        if (date == null) return ArchiveEntryInfo.UNKNOWN;
        long time = date.getTime();
        return time > 0 ? time : ArchiveEntryInfo.UNKNOWN;
    }

    private static boolean mentionsPassword(Throwable error) {
        if (error.getClass().getSimpleName().equals("PasswordRequiredException")) return true;
        String message = error.getMessage();
        return message != null && message.toLowerCase(Locale.ROOT).contains("password");
    }

    private static String detail(Throwable error) {
        String message = error.getMessage();
        if (message == null || message.trim().isEmpty()) return ".";
        return " (" + message.trim() + ").";
    }
}
