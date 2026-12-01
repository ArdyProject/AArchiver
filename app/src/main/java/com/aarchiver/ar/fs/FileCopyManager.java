package com.aarchiver.ar.fs;

import android.app.Activity;
import android.text.format.Formatter;

import com.aarchiver.ar.system.StorageInfo;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Executes buffered recursive file and directory copy operations off the main thread
 * with storage space validation, recursion loop prevention, conflict handling, and progress updates.
 */
public class FileCopyManager {

    private static final int BUFFER_SIZE = 65536; // 64 KB buffer

    public static class OperationSummary {
        public final int successCount;
        public final int skippedCount;
        public final int failedCount;
        public final boolean cancelled;
        public final boolean insufficientSpace;
        public final String errorMessage;
        public final List<String> failedItems;

        public OperationSummary(
                int successCount,
                int skippedCount,
                int failedCount,
                boolean cancelled,
                boolean insufficientSpace,
                String errorMessage,
                List<String> failedItems) {
            this.successCount = successCount;
            this.skippedCount = skippedCount;
            this.failedCount = failedCount;
            this.cancelled = cancelled;
            this.insufficientSpace = insufficientSpace;
            this.errorMessage = errorMessage;
            this.failedItems = failedItems != null ? failedItems : new ArrayList<>();
        }
    }

    public static class TransferStats {
        public long totalBytes = 0L;
        public int totalEntries = 0;
    }

    public static boolean isSameFile(File a, File b) {
        if (a == null || b == null) return false;
        try {
            return a.getCanonicalFile().equals(b.getCanonicalFile());
        } catch (IOException e) {
            return a.getAbsoluteFile().equals(b.getAbsoluteFile());
        }
    }

    public static boolean isSameOrSubDirectory(File sourceDir, File targetDir) {
        if (sourceDir == null || targetDir == null || !sourceDir.isDirectory()) {
            return false;
        }
        try {
            File srcCanon = sourceDir.getCanonicalFile();
            File dstCanon = targetDir.getCanonicalFile();
            if (srcCanon.equals(dstCanon)) {
                return true;
            }
            String srcPath = srcCanon.getPath();
            String dstPath = dstCanon.getPath();
            if (!srcPath.endsWith(File.separator)) {
                srcPath = srcPath + File.separator;
            }
            return dstPath.startsWith(srcPath);
        } catch (IOException e) {
            String srcPath = sourceDir.getAbsolutePath();
            String dstPath = targetDir.getAbsolutePath();
            if (srcPath.equals(dstPath)) return true;
            if (!srcPath.endsWith(File.separator)) {
                srcPath = srcPath + File.separator;
            }
            return dstPath.startsWith(srcPath);
        }
    }

    public static TransferStats calculateStats(List<String> sourcePaths, OperationProgressManager progress) {
        TransferStats stats = new TransferStats();
        if (sourcePaths == null) return stats;
        for (String path : sourcePaths) {
            if (progress != null && progress.isCancelled()) break;
            if (path == null) continue;
            accumulateStats(new File(path), stats, progress);
        }
        return stats;
    }

    private static void accumulateStats(File file, TransferStats stats, OperationProgressManager progress) {
        if (progress != null && progress.isCancelled()) return;
        if (file == null || !file.exists()) return;
        stats.totalEntries++;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    accumulateStats(child, stats, progress);
                }
            }
        } else {
            stats.totalBytes += Math.max(0L, file.length());
        }
    }

    public static OperationSummary copyItems(
            Activity activity,
            List<String> sourcePaths,
            File destDir,
            OperationProgressManager progress) {

        List<String> failedItems = new ArrayList<>();
        if (destDir == null || !destDir.exists() || !destDir.isDirectory() || !destDir.canWrite()) {
            return new OperationSummary(
                    0, 0, sourcePaths != null ? sourcePaths.size() : 0,
                    false, false, "Destination directory is not writable", failedItems);
        }

        if (sourcePaths == null || sourcePaths.isEmpty()) {
            return new OperationSummary(0, 0, 0, false, false, null, failedItems);
        }

        // 1. Validate against self / descendant copy loop
        for (String srcPath : sourcePaths) {
            File src = new File(srcPath);
            if (src.isDirectory() && isSameOrSubDirectory(src, destDir)) {
                return new OperationSummary(
                        0, 0, sourcePaths.size(),
                        false, false,
                        "Cannot copy "" + src.getName() + "" into itself or its subfolder",
                        failedItems);
            }
        }

        // 2. Scan total bytes & entries
        TransferStats stats = calculateStats(sourcePaths, progress);
        if (progress.isCancelled()) {
            return new OperationSummary(0, 0, 0, true, false, null, failedItems);
        }

        // 3. Validate available storage space
        StorageInfo.Metrics storage = StorageInfo.getInternalStorageMetrics(activity, destDir.getAbsolutePath());
        if (storage.availableBytes > 0L && stats.totalBytes > storage.availableBytes) {
            String req = Formatter.formatShortFileSize(activity, stats.totalBytes);
            String avail = Formatter.formatShortFileSize(activity, storage.availableBytes);
            return new OperationSummary(
                    0, 0, sourcePaths.size(),
                    false, true,
                    "Insufficient storage space (" + req + " required, " + avail + " available)",
                    failedItems);
        }

        FileConflictManager conflictManager = new FileConflictManager();
        long[] processedBytes = new long[]{0L};
        int[] processedEntries = new int[]{0};
        int[] counters = new int[]{0, 0, 0}; // [success, skipped, failed]
        boolean[] cancelledFlag = new boolean[]{false};

        for (String srcPath : sourcePaths) {
            if (progress.isCancelled() || cancelledFlag[0]) {
                cancelledFlag[0] = true;
                break;
            }
            File src = new File(srcPath);
            if (!src.exists() || !src.canRead()) {
                counters[2]++;
                failedItems.add(src.getName());
                continue;
            }

            copyEntryRecursive(
                    activity,
                    src,
                    destDir,
                    conflictManager,
                    progress,
                    processedBytes,
                    stats.totalBytes,
                    processedEntries,
                    stats.totalEntries,
                    counters,
                    cancelledFlag,
                    failedItems
            );
        }

        return new OperationSummary(
                counters[0],
                counters[1],
                counters[2],
                cancelledFlag[0] || progress.isCancelled(),
                false,
                null,
                failedItems
        );
    }

    private static void copyEntryRecursive(
            Activity activity,
            File src,
            File targetParentDir,
            FileConflictManager conflictManager,
            OperationProgressManager progress,
            long[] processedBytes,
            long totalBytes,
            int[] processedEntries,
            int totalEntries,
            int[] counters,
            boolean[] cancelledFlag,
            List<String> failedItems) {

        if (progress.isCancelled() || cancelledFlag[0]) {
            cancelledFlag[0] = true;
            return;
        }

        File target = new File(targetParentDir, src.getName());

        if (target.exists()) {
            FileConflictManager.Resolution res =
                    conflictManager.resolveConflict(activity, src, target);
            if (res == FileConflictManager.Resolution.CANCEL) {
                cancelledFlag[0] = true;
                return;
            } else if (res == FileConflictManager.Resolution.SKIP) {
                counters[1]++;
                TransferStats skippedStats = new TransferStats();
                accumulateStats(src, skippedStats, null);
                processedBytes[0] += skippedStats.totalBytes;
                processedEntries[0] += skippedStats.totalEntries;
                progress.updateProgress(
                        src.getName(),
                        src.getParent(),
                        targetParentDir.getAbsolutePath(),
                        processedBytes[0],
                        totalBytes,
                        processedEntries[0],
                        totalEntries
                );
                return;
            } else if (res == FileConflictManager.Resolution.RENAME_AUTO) {
                target = FileConflictManager.generateUniqueDestination(targetParentDir, src.getName());
            } else if (res == FileConflictManager.Resolution.REPLACE) {
                // If replacing directory with file or file with directory, delete existing target first
                if (src.isDirectory() != target.isDirectory()) {
                    if (!FileDeleteManager.deleteRecursivelyQuiet(target)) {
                        counters[2]++;
                        failedItems.add(src.getName());
                        return;
                    }
                }
            }
        }

        if (src.isDirectory()) {
            if (!target.exists() && !target.mkdirs()) {
                counters[2]++;
                failedItems.add(src.getName());
                return;
            }
            processedEntries[0]++;
            progress.updateProgress(
                    src.getName(),
                    src.getParent(),
                    targetParentDir.getAbsolutePath(),
                    processedBytes[0],
                    totalBytes,
                    processedEntries[0],
                    totalEntries
            );

            File[] children = src.listFiles();
            if (children == null) {
                counters[2]++;
                failedItems.add(src.getName());
                return;
            }
            for (File child : children) {
                if (progress.isCancelled() || cancelledFlag[0]) {
                    cancelledFlag[0] = true;
                    return;
                }
                copyEntryRecursive(
                        activity,
                        child,
                        target,
                        conflictManager,
                        progress,
                        processedBytes,
                        totalBytes,
                        processedEntries,
                        totalEntries,
                        counters,
                        cancelledFlag,
                        failedItems
                );
            }
            target.setLastModified(src.lastModified());
            counters[0]++;
        } else {
            boolean ok = copySingleFileBuffered(
                    src,
                    target,
                    progress,
                    processedBytes,
                    totalBytes,
                    processedEntries,
                    totalEntries
            );
            if (progress.isCancelled()) {
                cancelledFlag[0] = true;
            } else if (ok) {
                counters[0]++;
            } else {
                counters[2]++;
                failedItems.add(src.getName());
            }
        }
    }

    public static boolean copySingleFileBuffered(
            File src,
            File dst,
            OperationProgressManager progress,
            long[] processedBytes,
            long totalBytes,
            int[] processedEntries,
            int totalEntries) {

        // Safeguard: never truncate a file when copying onto itself with Replace
        if (isSameFile(src, dst)) {
            processedBytes[0] += Math.max(0L, src.length());
            processedEntries[0]++;
            progress.updateProgress(
                    src.getName(),
                    src.getParent(),
                    dst.getParent(),
                    processedBytes[0],
                    totalBytes,
                    processedEntries[0],
                    totalEntries
            );
            return true;
        }

        File parent = dst.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            return false;
        }

        byte[] buffer = new byte[BUFFER_SIZE];
        try (FileInputStream in = new FileInputStream(src);
             FileOutputStream out = new FileOutputStream(dst, false)) {

            progress.updateProgress(
                    src.getName(),
                    src.getParent(),
                    dst.getParent(),
                    processedBytes[0],
                    totalBytes,
                    processedEntries[0],
                    totalEntries
            );

            int bytesRead;
            while ((bytesRead = in.read(buffer)) != -1) {
                if (progress != null && progress.isCancelled()) {
                    out.flush();
                    out.close();
                    in.close();
                    // Clean up partial incomplete destination file
                    //noinspection ResultOfMethodCallIgnored
                    dst.delete();
                    return false;
                }
                out.write(buffer, 0, bytesRead);
                processedBytes[0] += bytesRead;
                if (progress != null) {
                    progress.updateProgress(
                            src.getName(),
                            src.getParent(),
                            dst.getParent(),
                            processedBytes[0],
                            totalBytes,
                            processedEntries[0],
                            totalEntries
                    );
                }
            }
            out.flush();
        } catch (IOException | SecurityException e) {
            return false;
        }

        processedEntries[0]++;
        if (progress != null) {
            progress.updateProgress(
                    src.getName(),
                    src.getParent(),
                    dst.getParent(),
                    processedBytes[0],
                    totalBytes,
                    processedEntries[0],
                    totalEntries
            );
        }
        //noinspection ResultOfMethodCallIgnored
        dst.setLastModified(src.lastModified());
        return true;
    }
}
