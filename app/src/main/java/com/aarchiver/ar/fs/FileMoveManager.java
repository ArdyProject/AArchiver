package com.aarchiver.ar.fs;

import android.app.Activity;
import android.text.format.Formatter;

import com.aarchiver.ar.fs.FileCopyManager.OperationSummary;
import com.aarchiver.ar.fs.FileCopyManager.TransferStats;
import com.aarchiver.ar.system.StorageInfo;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Safely moves files and directories (via Move To or Cut + Paste) using fast atomic rename
 * when on the same filesystem mount, falling back to verified copy + delete across volumes.
 * Never deletes source files if transfer fails or is cancelled.
 */
public class FileMoveManager {

    public static String validateDestination(List<String> sourcePaths, File destDir) {
        if (destDir == null || !destDir.exists() || !destDir.isDirectory()) {
            return "Selected destination folder does not exist";
        }
        if (!destDir.canWrite()) {
            return "Destination folder is not writable";
        }
        if (sourcePaths == null || sourcePaths.isEmpty()) {
            return "No items selected";
        }

        boolean allAlreadyInDest = true;
        for (String srcPath : sourcePaths) {
            File src = new File(srcPath);
            if (src.isDirectory() && FileCopyManager.isSameOrSubDirectory(src, destDir)) {
                return "Cannot move "" + src.getName() + "" into itself or its subfolder";
            }
            File parent = src.getParentFile();
            if (parent == null || !FileCopyManager.isSameFile(parent, destDir)) {
                allAlreadyInDest = false;
            }
        }

        if (allAlreadyInDest) {
            return "Items are already in this folder";
        }
        return null;
    }

    public static OperationSummary moveItems(
            Activity activity,
            List<String> sourcePaths,
            File destDir,
            OperationProgressManager progress) {

        List<String> failedItems = new ArrayList<>();
        String validationError = validateDestination(sourcePaths, destDir);
        if (validationError != null) {
            return new OperationSummary(
                    0, 0, sourcePaths != null ? sourcePaths.size() : 0,
                    false, false, validationError, failedItems);
        }

        TransferStats stats = FileCopyManager.calculateStats(sourcePaths, progress);
        if (progress.isCancelled()) {
            return new OperationSummary(0, 0, 0, true, false, null, failedItems);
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
            if (!src.exists()) {
                counters[2]++;
                failedItems.add(src.getName());
                continue;
            }

            File parent = src.getParentFile();
            if (parent != null && FileCopyManager.isSameFile(parent, destDir)) {
                counters[1]++;
                continue;
            }

            moveEntryRecursive(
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

    private static boolean moveEntryRecursive(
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
            return false;
        }

        File target = new File(targetParentDir, src.getName());
        boolean replaceDirectoryMerge = false;

        if (target.exists()) {
            FileConflictManager.Resolution res =
                    conflictManager.resolveConflict(activity, src, target);
            if (res == FileConflictManager.Resolution.CANCEL) {
                cancelledFlag[0] = true;
                return false;
            } else if (res == FileConflictManager.Resolution.SKIP) {
                counters[1]++;
                TransferStats skippedStats = FileCopyManager.calculateStats(
                        java.util.Collections.singletonList(src.getAbsolutePath()), null);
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
                return false; // Not moved, do NOT delete source
            } else if (res == FileConflictManager.Resolution.RENAME_AUTO) {
                target = FileConflictManager.generateUniqueDestination(targetParentDir, src.getName());
            } else if (res == FileConflictManager.Resolution.REPLACE) {
                if (src.isDirectory() && target.isDirectory()) {
                    replaceDirectoryMerge = true;
                } else {
                    if (!FileDeleteManager.deleteRecursivelyQuiet(target)) {
                        counters[2]++;
                        failedItems.add(src.getName());
                        return false;
                    }
                }
            }
        }

        // Fast path: atomic renameTo when target doesn't exist
        if (!replaceDirectoryMerge && !target.exists()) {
            TransferStats itemStats = FileCopyManager.calculateStats(
                    java.util.Collections.singletonList(src.getAbsolutePath()), null);
            if (src.renameTo(target)) {
                processedBytes[0] += itemStats.totalBytes;
                processedEntries[0] += itemStats.totalEntries;
                progress.updateProgress(
                        src.getName(),
                        src.getParent(),
                        targetParentDir.getAbsolutePath(),
                        processedBytes[0],
                        totalBytes,
                        processedEntries[0],
                        totalEntries
                );
                counters[0]++;
                return true;
            }
        }

        // Directory merge move or cross-volume fallback
        if (src.isDirectory()) {
            if (!target.exists() && !target.mkdirs()) {
                counters[2]++;
                failedItems.add(src.getName());
                return false;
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
                return false;
            }

            boolean allChildrenMoved = true;
            for (File child : children) {
                if (progress.isCancelled() || cancelledFlag[0]) {
                    cancelledFlag[0] = true;
                    allChildrenMoved = false;
                    break;
                }
                boolean childMoved = moveEntryRecursive(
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
                if (!childMoved) {
                    allChildrenMoved = false;
                }
            }

            // Delete empty source folder ONLY if all children were successfully moved
            if (allChildrenMoved && !progress.isCancelled() && !cancelledFlag[0]) {
                //noinspection ResultOfMethodCallIgnored
                src.delete();
                counters[0]++;
                return true;
            }
            return false;
        } else {
            // Single file cross-volume copy + verified delete
            StorageInfo.Metrics storage = StorageInfo.getInternalStorageMetrics(
                    activity, targetParentDir.getAbsolutePath());
            if (storage.availableBytes > 0L && src.length() > storage.availableBytes) {
                String req = Formatter.formatShortFileSize(activity, src.length());
                String avail = Formatter.formatShortFileSize(activity, storage.availableBytes);
                counters[2]++;
                failedItems.add(src.getName() + " (insufficient space: " + req + " / " + avail + ")");
                return false;
            }

            boolean copied = FileCopyManager.copySingleFileBuffered(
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
                return false;
            }
            if (copied && target.exists() && target.length() == src.length()) {
                if (src.delete()) {
                    counters[0]++;
                    return true;
                } else {
                    // Copied safely, could not remove source
                    counters[2]++;
                    failedItems.add(src.getName() + " (source locked)");
                    return false;
                }
            } else {
                counters[2]++;
                failedItems.add(src.getName());
                return false;
            }
        }
    }
}
