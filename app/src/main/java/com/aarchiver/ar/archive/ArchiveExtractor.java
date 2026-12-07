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
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Extracts only the chosen entries of an archive (Phase 4 selective extraction).
 *
 * It is built on the same helpers as the Phase 3 full extraction ({@link ArchiveManager}): the same path
 * validation (path traversal, absolute and drive paths, symlink escapes), the same conflict handling, free space
 * check, temporary-file-then-rename writing, cancellation and progress reporting. Differences:
 * <ul>
 *   <li>Only selected files and folders (folders are extracted recursively) are written.</li>
 *   <li>Output paths are relative to {@code baseDir}, so relative folder structure is preserved.</li>
 *   <li>One bad entry does not abort the rest: problems are counted and reported ({@link Status#PARTIAL}).</li>
 *   <li>Symbolic links, hard links and special files are never extracted.</li>
 *   <li>A missing or wrong ZIP password is reported before anything is written.</li>
 * </ul>
 * Pure Java apart from the optional Activity used for conflict dialogs and progress; with a null Activity a
 * conflicting file is reported as a failure and never overwritten, which is what the unit tests rely on.
 */
public final class ArchiveExtractor {
    public enum Status {
        SUCCESS,
        /** Something was extracted, but some entries were rejected or failed (see {@link Report#issues}). */
        PARTIAL,
        CANCELLED,
        FAILED,
        /** Encrypted entries were selected and no password was supplied. Nothing was written. */
        PASSWORD_REQUIRED,
        /** The supplied password was rejected. Nothing was written. */
        WRONG_PASSWORD
    }

    public static final class Report {
        public final Status status;
        public final int filesExtracted;
        public final int foldersCreated;
        /** Files the user chose to skip in the conflict dialog. */
        public final int skippedByUser;
        /** Entries refused for safety (unsafe path, links, special files). */
        public final int rejected;
        /** Entries that failed while reading or writing. */
        public final int failed;
        public final long bytesExtracted;
        /** Human readable problems, limited to the first few. */
        public final List<String> issues;
        public final String message;

        Report(Status status, int filesExtracted, int foldersCreated, int skippedByUser, int rejected,
               int failed, long bytesExtracted, List<String> issues, String message) {
            this.status = status;
            this.filesExtracted = filesExtracted;
            this.foldersCreated = foldersCreated;
            this.skippedByUser = skippedByUser;
            this.rejected = rejected;
            this.failed = failed;
            this.bytesExtracted = bytesExtracted;
            this.issues = Collections.unmodifiableList(issues);
            this.message = message;
        }

        public boolean anyExtracted() {
            return filesExtracted + foldersCreated > 0;
        }

        static Report failure(Status status, String message) {
            return new Report(status, 0, 0, 0, 0, 0, 0, new ArrayList<String>(), message);
        }
    }

    private static final int MAX_ISSUES = 25;

    private ArchiveExtractor() {}

    /** @see #extract(File, Collection, String, File, char[], long, Activity, FileConflictManager, OperationProgressManager, AtomicBoolean) */
    public static Report extract(File archive, Collection<String> selection, String baseDir, File destination,
                                 char[] password, long expectedBytes, Activity activity,
                                 FileConflictManager conflicts, OperationProgressManager progress) {
        AtomicBoolean cancel = progress == null ? new AtomicBoolean(false) : progress.getCancellationFlag();
        return extract(archive, selection, baseDir, destination, password, expectedBytes, activity, conflicts,
                progress, cancel);
    }

    /**
     * @param selection     normalised internal paths (files or folders); "" selects the whole archive
     * @param baseDir       folder the output structure is relative to; every selected path should be inside it
     * @param password      ZIP password or null; wiped before returning
     * @param expectedBytes total uncompressed size for progress, or 0 when unknown
     * @param activity      shows conflict dialogs; may be null (conflicts are then reported as failures)
     */
    public static Report extract(File archive, Collection<String> selection, String baseDir, File destination,
                                 char[] password, long expectedBytes, Activity activity,
                                 FileConflictManager conflicts, OperationProgressManager progress,
                                 AtomicBoolean cancel) {
        Run run = null;
        try {
            if (archive == null || !archive.isFile() || !archive.canRead()) {
                return Report.failure(Status.FAILED, "The archive file cannot be read.");
            }
            if (destination == null || (!destination.isDirectory() && !destination.mkdirs())) {
                return Report.failure(Status.FAILED, "The destination folder cannot be created.");
            }
            Set<String> chosen = normalizeSelection(selection);
            if (chosen.isEmpty()) {
                return Report.failure(Status.FAILED, "Nothing is selected.");
            }
            String base = baseDir == null || baseDir.isEmpty() ? "" : ArchivePaths.normalize(baseDir);
            if (base == null) base = "";
            run = new Run(archive, chosen, base, destination, password, expectedBytes, activity, conflicts,
                    progress, cancel == null ? new AtomicBoolean(false) : cancel);
            ArchiveFormatDetector.Format format = ArchiveFormatDetector.detect(archive);
            switch (format) {
                case ZIP:
                    runZip(run);
                    break;
                case SEVEN_Z:
                    runSevenZ(run);
                    break;
                case TAR:
                    runTar(run, false);
                    break;
                case TAR_GZ:
                    runTar(run, true);
                    break;
                case GZIP:
                case BZIP2:
                case XZ:
                    runSingleStream(run, format);
                    break;
                default:
                    return Report.failure(Status.FAILED, format == ArchiveFormatDetector.Format.RAR
                            ? "RAR archives are not supported in this build."
                            : "This archive format is not supported.");
            }
            return run.build(null, null);
        } catch (PasswordRequired error) {
            return run.build(Status.PASSWORD_REQUIRED, "A password is required for the selected entries.");
        } catch (PasswordWrong error) {
            return run.build(Status.WRONG_PASSWORD, "The password is incorrect.");
        } catch (ArchiveManager.OperationCancelled error) {
            return run.build(Status.CANCELLED, null);
        } catch (Exception error) {
            if (run == null) return Report.failure(Status.FAILED, ArchiveManager.messageFor(error));
            if ((cancel != null && cancel.get()) || Thread.currentThread().isInterrupted()) {
                return run.build(Status.CANCELLED, null);
            }
            if (isWrongPassword(error)) return run.build(Status.WRONG_PASSWORD, "The password is incorrect.");
            if (run.sevenZ && isSevenZPassword(error)) {
                return run.build(Status.FAILED, "This 7Z archive is encrypted. Encrypted 7Z archives are not supported in this build.");
            }
            return run.build(Status.FAILED, ArchiveManager.messageFor(error));
        } catch (OutOfMemoryError error) {
            return run == null ? Report.failure(Status.FAILED, "Not enough memory to extract this archive.")
                    : run.build(Status.FAILED, "Not enough memory to extract this archive.");
        } finally {
            if (password != null) Arrays.fill(password, '\0');
        }
    }

    private static Set<String> normalizeSelection(Collection<String> selection) {
        HashSet<String> chosen = new HashSet<>();
        if (selection == null) return chosen;
        for (String path : selection) {
            if (path == null) continue;
            if (path.isEmpty()) {
                chosen.add("");
                continue;
            }
            String normalized = ArchivePaths.normalize(path);
            if (normalized != null) chosen.add(normalized);
        }
        return chosen;
    }

    // ---------------------------------------------------------------- per-format passes

    private static void runZip(Run run) throws Exception {
        boolean hasPassword = run.password != null && run.password.length > 0;
        final ZipFile zip = hasPassword ? new ZipFile(run.archive, run.password) : new ZipFile(run.archive);
        List<FileHeader> headers = zip.getFileHeaders();
        if (headers == null) throw new IOException("The ZIP central directory is missing.");

        // Pass 1: no writing. Find out what is selected, how big it is and whether a password is needed.
        FileHeader firstEncrypted = null;
        long expected = 0;
        for (FileHeader header : headers) {
            ArchiveManager.checkCancelled(run.cancel);
            String path = ArchivePaths.normalize(header.getFileName());
            if (path == null || header.isDirectory() || !ArchivePaths.isSelected(run.selection, path)) continue;
            expected = ArchiveManager.saturatedAdd(expected, Math.max(0, header.getUncompressedSize()));
            if (header.isEncrypted() && firstEncrypted == null) firstEncrypted = header;
        }
        if (firstEncrypted != null) {
            if (!hasPassword) throw new PasswordRequired();
            verifyZipPassword(zip, firstEncrypted);
        }
        run.total = run.expectedBytes > 0 ? run.expectedBytes : expected;

        // Pass 2: write.
        for (final FileHeader header : headers) {
            ArchiveManager.checkCancelled(run.cancel);
            String raw = header.getFileName();
            String path = ArchivePaths.normalize(raw);
            if (path == null) {
                run.noteUnusable(raw);
                continue;
            }
            if (!ArchivePaths.isSelected(run.selection, path)) continue;
            if (header.isDirectory()) {
                run.createFolder(run.relative(path));
                continue;
            }
            run.writeFile(path, new Opener() {
                @Override
                public InputStream open() throws IOException {
                    return new BufferedInputStream(zip.getInputStream(header));
                }
            }, header.getUncompressedSize());
        }
    }

    /** Opens the first encrypted entry so that a wrong password is found before any file is written. */
    private static void verifyZipPassword(ZipFile zip, FileHeader header) throws PasswordWrong {
        try (InputStream input = zip.getInputStream(header)) {
            byte[] probe = new byte[1];
            input.read(probe);
        } catch (IOException error) {
            if (isWrongPassword(error)) throw new PasswordWrong();
            // Other problems are reported per entry by the real extraction pass.
        }
    }

    private static void runSevenZ(Run run) throws Exception {
        run.sevenZ = true;
        try (final SevenZFile seven = SevenZFile.builder()
                .setFile(run.archive)
                .setMaxMemoryLimitKiB(64 * 1024)
                .get()) {
            long expected = 0;
            if (run.expectedBytes <= 0) {
                // Headers only: cheap, and gives the progress bar a total.
                for (SevenZArchiveEntry entry : seven.getEntries()) {
                    String path = ArchivePaths.normalize(entry.getName());
                    if (path != null && !entry.isDirectory() && !entry.isAntiItem()
                            && ArchivePaths.isSelected(run.selection, path)) {
                        expected = ArchiveManager.saturatedAdd(expected, Math.max(0, entry.getSize()));
                    }
                }
            }
            run.total = run.expectedBytes > 0 ? run.expectedBytes : expected;

            // 7Z data is stored in solid blocks, so entries are read in archive order, skipping unselected ones.
            final InputStream stream = new InputStream() {
                @Override
                public int read() throws IOException {
                    return seven.read();
                }

                @Override
                public int read(byte[] buffer, int offset, int length) throws IOException {
                    return seven.read(buffer, offset, length);
                }
            };
            SevenZArchiveEntry entry;
            while ((entry = seven.getNextEntry()) != null) {
                ArchiveManager.checkCancelled(run.cancel);
                if (entry.isAntiItem()) continue;
                String raw = entry.getName();
                String path = ArchivePaths.normalize(raw);
                if (path == null) {
                    run.noteUnusable(raw);
                    continue;
                }
                if (!ArchivePaths.isSelected(run.selection, path)) continue;
                if (entry.isDirectory()) {
                    run.createFolder(run.relative(path));
                } else {
                    run.writeFile(path, new Opener() {
                        @Override
                        public InputStream open() {
                            return stream;
                        }
                    }, entry.getSize());
                }
                run.noteMatched(path, entry.isDirectory());
                if (run.canStopEarly()) break;
            }
        }
    }

    private static void runTar(Run run, boolean gzip) throws Exception {
        InputStream raw = new BufferedInputStream(new FileInputStream(run.archive), 64 * 1024);
        InputStream decoded = gzip ? new GzipCompressorInputStream(raw, true) : raw;
        run.total = Math.max(0, run.expectedBytes);
        try (final TarArchiveInputStream tar = new TarArchiveInputStream(decoded)) {
            // The entry data is read straight from the TAR stream; closing it per entry would close the archive.
            final InputStream stream = new FilterInputStream(tar) {
                @Override
                public void close() {
                    // Intentionally empty: the TAR stream stays open for the next entry.
                }
            };
            TarArchiveEntry entry;
            while ((entry = tar.getNextEntry()) != null) {
                ArchiveManager.checkCancelled(run.cancel);
                String rawName = entry.getName();
                String path = ArchivePaths.normalize(rawName);
                if (path == null) {
                    run.noteUnusable(rawName);
                    continue;
                }
                if (!ArchivePaths.isSelected(run.selection, path)) continue;
                boolean directory = entry.isDirectory();
                if (!directory && (entry.isSymbolicLink() || entry.isLink() || entry.isCharacterDevice()
                        || entry.isBlockDevice() || entry.isFIFO())) {
                    run.reject("Skipped link or special file: " + path);
                } else if (directory) {
                    run.createFolder(run.relative(path));
                } else if (!tar.canReadEntryData(entry)) {
                    run.fail(path, "This entry type cannot be read.");
                } else {
                    run.writeFile(path, new Opener() {
                        @Override
                        public InputStream open() {
                            return stream;
                        }
                    }, entry.getSize());
                }
                run.noteMatched(path, directory);
                if (run.canStopEarly()) break;
            }
        }
    }

    private static void runSingleStream(Run run, final ArchiveFormatDetector.Format format) throws Exception {
        String name = ArchivePaths.normalize(ArchiveManager.singleStreamName(run.archive.getName(), format));
        if (name == null) throw new IOException("The archive name does not give a usable file name.");
        if (!ArchivePaths.isSelected(run.selection, name)) return;
        run.total = Math.max(0, run.expectedBytes);
        run.writeFile(name, new Opener() {
            @Override
            public InputStream open() throws IOException {
                return ArchiveManager.wrapInput(new BufferedInputStream(new FileInputStream(run.archive)), format);
            }
        }, -1);
    }

    // ---------------------------------------------------------------- shared state

    private interface Opener {
        InputStream open() throws IOException;
    }

    private static final class PasswordRequired extends IOException {}

    private static final class PasswordWrong extends IOException {}

    private static boolean isWrongPassword(Throwable error) {
        for (Throwable current = error; current != null; current = current.getCause()) {
            if (current instanceof ZipException
                    && ((ZipException) current).getType() == ZipException.Type.WRONG_PASSWORD) {
                return true;
            }
            if (current.getCause() == current) break;
        }
        return false;
    }

    /** Commons Compress reports encrypted 7Z content with a PasswordRequiredException; the message is checked too so this survives R8 renaming. */
    private static boolean isSevenZPassword(Throwable error) {
        for (Throwable current = error; current != null; current = current.getCause()) {
            if (current.getClass().getSimpleName().equals("PasswordRequiredException")) return true;
            String message = current.getMessage();
            if (message != null && message.toLowerCase(Locale.ROOT).contains("password")) return true;
            if (current.getCause() == current) break;
        }
        return false;
    }

    private static final class Run {
        final File archive;
        final Set<String> selection;
        final boolean everything;
        final String base;
        final File destination;
        final char[] password;
        final long expectedBytes;
        final Activity activity;
        final FileConflictManager conflicts;
        final OperationProgressManager progress;
        final AtomicBoolean cancel;
        final long[] processed = new long[1];
        long total;
        boolean sevenZ;

        int files;
        int folders;
        int skippedByUser;
        int rejected;
        int failed;
        private int hiddenIssues;
        private final ArrayList<String> issues = new ArrayList<>();

        // Early exit for sequential formats: stop once every selected file has been seen.
        private final HashSet<String> pending;
        private boolean sawFolder;

        Run(File archive, Set<String> selection, String base, File destination, char[] password,
            long expectedBytes, Activity activity, FileConflictManager conflicts,
            OperationProgressManager progress, AtomicBoolean cancel) {
            this.archive = archive;
            this.selection = selection;
            this.everything = selection.contains("");
            this.base = base;
            this.destination = destination;
            this.password = password;
            this.expectedBytes = expectedBytes;
            this.activity = activity;
            this.conflicts = conflicts;
            this.progress = progress;
            this.cancel = cancel;
            this.pending = everything ? null : new HashSet<>(selection);
        }

        String relative(String path) {
            return ArchivePaths.relativize(base, path);
        }

        void noteMatched(String path, boolean directory) {
            if (directory) sawFolder = true;
            if (pending != null) pending.remove(path);
        }

        boolean canStopEarly() {
            return pending != null && pending.isEmpty() && !sawFolder;
        }

        /** Entries with unusable names are only reported when the whole archive was requested. */
        void noteUnusable(String rawName) {
            if (everything && ArchivePaths.isUnsafe(rawName)) {
                reject("Rejected unsafe path: " + rawName);
            }
        }

        void reject(String text) {
            rejected++;
            issue(text);
        }

        void fail(String path, String text) {
            failed++;
            issue(path + ": " + text);
        }

        private void issue(String text) {
            if (issues.size() < MAX_ISSUES) issues.add(text);
            else hiddenIssues++;
        }

        void createFolder(String relative) {
            if (relative.isEmpty()) return;
            try {
                File target = ArchiveManager.safeDestination(destination, relative);
                if (target.isDirectory()) return;
                if (target.exists()) {
                    fail(relative, "A file with the same name already exists.");
                } else if (target.mkdirs()) {
                    folders++;
                } else {
                    fail(relative, "The folder could not be created.");
                }
            } catch (IOException error) {
                reject(error.getMessage() == null ? "Rejected unsafe archive path: " + relative : error.getMessage());
            }
        }

        /** Extracts one file. Only cancellation and password problems propagate; other errors are counted. */
        void writeFile(String path, Opener opener, long sizeHint) throws IOException {
            String relative = relative(path);
            if (relative.isEmpty()) relative = ArchivePaths.name(path);
            File target;
            try {
                target = ArchiveManager.safeDestination(destination, relative);
            } catch (IOException error) {
                reject(error.getMessage() == null ? "Rejected unsafe archive path: " + relative : error.getMessage());
                return;
            }
            try {
                File output = ArchiveManager.resolveConflict(activity, conflicts, target, target.getName());
                if (output == null) {
                    skippedByUser++;
                    return;
                }
                ArchiveManager.ensureParent(output);
                ArchiveManager.checkSpace(output.getParentFile(), sizeHint);
                try (InputStream input = opener.open()) {
                    ArchiveManager.extractEntry(input, output, relative, archive.getAbsolutePath(), progress,
                            cancel, processed, total);
                }
                files++;
            } catch (ArchiveManager.OperationCancelled error) {
                throw error;
            } catch (Exception error) {
                if (isWrongPassword(error)) throw new PasswordWrong();
                if (cancel.get() || Thread.currentThread().isInterrupted()) {
                    throw new ArchiveManager.OperationCancelled();
                }
                if (sevenZ && isSevenZPassword(error)) {
                    // Every further entry would fail the same way: stop and report once.
                    if (error instanceof IOException) throw (IOException) error;
                    throw new IOException(error);
                }
                fail(relative, ArchiveManager.messageFor(error));
            }
        }

        Report build(Status forced, String forcedMessage) {
            Status status = forced;
            if (status == null) {
                if (failed + rejected == 0) status = Status.SUCCESS;
                else if (files + folders > 0) status = Status.PARTIAL;
                else status = Status.FAILED;
            }
            if (hiddenIssues > 0) issues.add("…and " + hiddenIssues + " more.");
            return new Report(status, files, folders, skippedByUser, rejected, failed, processed[0],
                    issues, forcedMessage != null ? forcedMessage : summary(status));
        }

        private String summary(Status status) {
            String done = files + " file" + (files == 1 ? "" : "s")
                    + (folders > 0 ? " and " + folders + " folder" + (folders == 1 ? "" : "s") : "");
            switch (status) {
                case SUCCESS:
                    if (files + folders == 0) return "Nothing was extracted.";
                    return "Extracted " + done + (skippedByUser > 0 ? ", skipped " + skippedByUser : "") + ".";
                case PARTIAL:
                    return "Extracted " + done + ", but " + (failed + rejected) + " item"
                            + (failed + rejected == 1 ? "" : "s") + " could not be extracted.";
                case CANCELLED:
                    return files + folders > 0 ? "Cancelled after extracting " + done + "." : "Cancelled.";
                default:
                    return issues.isEmpty() ? "Nothing could be extracted." : issues.get(0);
            }
        }
    }
}
