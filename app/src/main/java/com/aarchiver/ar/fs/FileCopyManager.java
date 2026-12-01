package com.aarchiver.ar.fs;

import android.app.Activity;
import android.os.StatFs;

import com.aarchiver.ar.fs.FileConflictManager.Resolution;
import com.aarchiver.ar.ui.OperationProgressManager;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Performs real streaming file and recursive directory copy operations with
 * storage space verification, circular containment guards, conflict resolution,
 * and cancellation support.
 */
public class FileCopyManager {

    private static final int BUFFER_SIZE = 65536; // 64 KB buffer for large files

    public static class BatchResult {
        public final boolean cancelled;
        public final int successCount;
        public final int skippedCount;
        public final int failedCount;
        public final String errorMessage;

        public BatchResult(
                boolean cancelled,
                int successCount,
                int skippedCount,
                int failedCount,
                String errorMessage) {
            this.cancelled = cancelled;
            this.successCount = successCount;
            this.skippedCount = skippedCount;
            this.failedCount = failedCount;
            this.errorMessage = errorMessage;
        }
    }

    public static boolean isSelfOrDescendant(File sourceFolder, File targetDir) {
        if (!sourceFolder.isDirectory()) return false;
        try {
            String srcCanonical = sourceFolder.getCanonicalPath();
            String dstCanonical = targetDir.getCanonicalPath();
            return dstCanonical.equals(srcCanonical)
                    || dstCanonical.startsWith(srcCanonical + File.separator);
        } catch (IOException e) {
            String srcAbs = sourceFolder.getAbsolutePath();
            String dstAbs = targetDir.getAbsolutePath();
            return dstAbs.equals(srcAbs)
                    || dstAbs.startsWith(srcAbs + File.separator);
        }
    }

    public static boolean isSameCanonicalFile(File a, File b) {
        try {
            return a.getCanonicalPath().equals(b.getCanonicalPath());
        } catch (IOException e) {
            return a.getAbsolutePath().equals(b.getAbsolutePath());
        }
    }

    public static long calculateTotalBytes(List<File> sources, AtomicBoolean cancelled) {
        long total = 0L;
        for (File src : sources) {
            if (cancelled != null && cancelled.get()) return total;
            total += calculateEntryBytes(src, cancelled);
        }
        return total;
    }

    public static long calculateEntryBytes(File entry, AtomicBoolean cancelled) {
        if (cancelled != null && cancelled.get()) return 0L;
        if (entry == null || !entry.exists()) return 0L;
        if (entry.isFile()) {
            return entry.length();
        }
        long sum = 0L;
        File[] children = entry.listFiles();
        if (children != null) {
            for (File child : children) {
                if (cancelled != null && cancelled.get()) break;
                sum += calculateEntryBytes(child, cancelled);
            }
        }
        return sum;
    }

    public static BatchResult copyItems(
            Activity activity,
            List<File> sources,
            File destDir,
            FileConflictManager conflictManager,
            OperationProgressManager progressManager) {

        if (destDir == null || !destDir.exists() || !destDir.isDirectory() || !destDir.canWrite()) {
            return new BatchResult(false, 0, 0, sources.size(),
                    "Destination directory is not writable");
        }

        AtomicBoolean cancelled = progressManager.getCancellationFlag();

        // Check self/descendant containment before starting
        for (File src : sources) {
            if (src.isDirectory() && isSelfOrDescendant(src, destDir)) {
                return new BatchResult(false, 0, 0, sources.size(),
                        "Cannot copy folder \"" + src.getName() + "\" into itself or its subfolder");
            }
        }

        // Calculate total byte size for real progress & insufficient storage check
        long totalBytes = calculateTotalBytes(sources, cancelled);
        if (cancelled.get()) {
            return new BatchResult(true, 0, 0, 0, "Operation cancelled");
        }

        try {
            StatFs statFs = new StatFs(destDir.getAbsolutePath());
            long availableBytes = statFs.getAvailableBytes();
            if (totalBytes > 0 && totalBytes > availableBytes) {
                return new BatchResult(false, 0, 0, sources.size(),
                        "Insufficient storage space in destination");
            }
        } catch (Exception ignored) {
        }

        long[] processedBytes = new long[]{0L};
        int successCount = 0;
        int skippedCount = 0;
        int failedCount = 0;
        int totalItems = sources.size();

        for (int i = 0; i < totalItems; i++) {
            if (cancelled.get()) {
                return new BatchResult(true, successCount, skippedCount, failedCount, "Operation cancelled");
            }

            File src = sources.get(i);
            if (!src.exists() || !src.canRead()) {
                failedCount++;
                continue;
            }

            File target = new File(destDir, src.getName());
            if (target.exists()) {
                Resolution res = conflictManager.resolveConflict(activity, src, target);
                if (res == Resolution.CANCEL) {
                    return new BatchResult(true, successCount, skippedCount, failedCount, "Operation cancelled");
                } else if (res == Resolution.SKIP) {
                    skippedCount++;
                    processedBytes[0] += calculateEntryBytes(src, cancelled);
                    continue;
                } else if (res == Resolution.RENAME_AUTO) {
                    target = FileConflictManager.generateUniqueFile(destDir, src.getName());
                } else if (res == Resolution.REPLACE) {
                    if (isSameCanonicalFile(src, target)) {
                        // Guard against wiping a file when replacing itself in the same folder
                        skippedCount++;
                        continue;
                    }
                    if (src.isFile() && target.isDirectory()) {
                        if (!FileDeleteManager.deleteRecursively(target, cancelled)) {
                            failedCount++;
                            continue;
                        }
                    } else if (src.isDirectory() && target.isFile()) {
                        if (!target.delete()) {
                            failedCount++;
                            continue;
                        }
                    }
                }
            }

            boolean ok = copySingleEntry(
                    activity,
                    src,
                    target,
                    conflictManager,
                    progressManager,
                    processedBytes,
                    totalBytes,
                    i,
                    totalItems
            );

            if (cancelled.get()) {
                return new BatchResult(true, successCount, skippedCount, failedCount, "Operation cancelled");
            }

            if (ok) {
                successCount++;
            } else {
                failedCount++;
            }
        }

        return new BatchResult(false, successCount, skippedCount, failedCount, null);
    }

    public static boolean copySingleEntry(
            Activity activity,
            File source,
            File destination,
            FileConflictManager conflictManager,
            OperationProgressManager progressManager,
            long[] processedBytes,
            long totalBytes,
            int currentItemIndex,
            int totalItems) {

        AtomicBoolean cancelled = progressManager.getCancellationFlag();
        if (cancelled.get()) return false;

        if (source.isDirectory()) {
            if (!destination.exists() && !destination.mkdirs()) {
                return false;
            }
            File[] children = source.listFiles();
            if (children == null) {
                return false;
            }
            boolean allChildrenOk = true;
            for (File child : children) {
                if (cancelled.get()) return false;
                File childDest = new File(destination, child.getName());
                if (childDest.exists()) {
                    Resolution res = conflictManager.resolveConflict(activity, child, childDest);
                    if (res == Resolution.CANCEL) {
                        cancelled.set(true);
                        return false;
                    } else if (res == Resolution.SKIP) {
                        processedBytes[0] += calculateEntryBytes(child, cancelled);
                        continue;
                    } else if (res == Resolution.RENAME_AUTO) {
                        childDest = FileConflictManager.generateUniqueFile(destination, child.getName());
                    } else if (res == Resolution.REPLACE) {
                        if (child.isFile() && childDest.isDirectory()) {
                            FileDeleteManager.deleteRecursively(childDest, cancelled);
                        } else if (child.isDirectory() && childDest.isFile()) {
                            childDest.delete();
                        }
                    }
                }
                boolean childOk = copySingleEntry(
                        activity,
                        child,
                        childDest,
                        conflictManager,
                        progressManager,
                        processedBytes,
                        totalBytes,
                        currentItemIndex,
                        totalItems
                );
                if (!childOk) {
                    allChildrenOk = false;
                }
            }
            return allChildrenOk;
        } else {
            return streamCopyFile(
                    source,
                    destination,
                    progressManager,
                    processedBytes,
                    totalBytes,
                    currentItemIndex,
                    totalItems
            );
        }
    }

    private static boolean streamCopyFile(
            File source,
            File destination,
            OperationProgressManager progressManager,
            long[] processedBytes,
            long totalBytes,
            int currentItemIndex,
            int totalItems) {

        AtomicBoolean cancelled = progressManager.getCancellationFlag();
        byte[] buffer = new byte[BUFFER_SIZE];
        long lastUiUpdate = 0L;

        progressManager.updateProgress(
                source.getName(),
                source.getParent(),
                destination.getParent(),
                processedBytes[0],
                totalBytes,
                currentItemIndex + 1,
                totalItems
        );

        try (FileInputStream in = new FileInputStream(source);
             FileOutputStream out = new FileOutputStream(destination, false)) {

            int bytesRead;
            while ((bytesRead = in.read(buffer)) != -1) {
                if (cancelled.get()) {
                    out.flush();
                    out.close();
                    // Clean up incomplete destination file on cancel
                    //noinspection ResultOfMethodCallIgnored
                    destination.delete();
                    return false;
                }
                out.write(buffer, 0, bytesRead);
                processedBytes[0] += bytesRead;

                long now = System.currentTimeMillis();
                if (now - lastUiUpdate >= 80L) {
                    lastUiUpdate = now;
                    progressManager.updateProgress(
                            source.getName(),
                            source.getParent(),
                            destination.getParent(),
                            processedBytes[0],
                            totalBytes,
                            currentItemIndex + 1,
                            totalItems
                    );
                }
            }
            out.flush();
        } catch (IOException | SecurityException e) {
            return false;
        }

        // Preserve original modification timestamp where supported
        //noinspection ResultOfMethodCallIgnored
        destination.setLastModified(source.lastModified());

        progressManager.updateProgress(
                source.getName(),
                source.getParent(),
                destination.getParent(),
                processedBytes[0],
                totalBytes,
                currentItemIndex + 1,
                totalItems
        );
        return true;
    }
}
