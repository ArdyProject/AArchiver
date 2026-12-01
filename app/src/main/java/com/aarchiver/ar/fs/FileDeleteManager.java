package com.aarchiver.ar.fs;

import com.aarchiver.ar.fs.FileCopyManager.OperationSummary;
import com.aarchiver.ar.fs.FileCopyManager.TransferStats;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Performs safe recursive deletion of files, directories, and mixed selections
 * with live progress tracking, cancellation support, and partial failure reporting.
 */
public class FileDeleteManager {

    public static OperationSummary deleteItems(
            List<String> targetPaths,
            OperationProgressManager progress) {

        List<String> failedItems = new ArrayList<>();
        if (targetPaths == null || targetPaths.isEmpty()) {
            return new OperationSummary(0, 0, 0, false, false, null, failedItems);
        }

        TransferStats stats = FileCopyManager.calculateStats(targetPaths, progress);
        if (progress != null && progress.isCancelled()) {
            return new OperationSummary(0, 0, 0, true, false, null, failedItems);
        }

        int[] processedEntries = new int[]{0};
        int[] counters = new int[]{0, 0, 0}; // [success, skipped, failed]
        boolean[] cancelledFlag = new boolean[]{false};

        for (String path : targetPaths) {
            if ((progress != null && progress.isCancelled()) || cancelledFlag[0]) {
                cancelledFlag[0] = true;
                break;
            }
            File file = new File(path);
            if (!file.exists()) {
                counters[0]++;
                continue;
            }
            deleteRecursiveWithProgress(
                    file,
                    progress,
                    processedEntries,
                    stats.totalEntries,
                    counters,
                    cancelledFlag,
                    failedItems
            );
        }

        return new OperationSummary(
                counters[0],
                0,
                counters[2],
                cancelledFlag[0] || (progress != null && progress.isCancelled()),
                false,
                null,
                failedItems
        );
    }

    private static boolean deleteRecursiveWithProgress(
            File target,
            OperationProgressManager progress,
            int[] processedEntries,
            int totalEntries,
            int[] counters,
            boolean[] cancelledFlag,
            List<String> failedItems) {

        if ((progress != null && progress.isCancelled()) || cancelledFlag[0]) {
            cancelledFlag[0] = true;
            return false;
        }

        if (target.isDirectory()) {
            File[] children = target.listFiles();
            if (children == null) {
                counters[2]++;
                failedItems.add(target.getName());
                return false;
            }
            boolean allChildrenDeleted = true;
            for (File child : children) {
                if ((progress != null && progress.isCancelled()) || cancelledFlag[0]) {
                    cancelledFlag[0] = true;
                    return false;
                }
                if (!deleteRecursiveWithProgress(
                        child, progress, processedEntries, totalEntries, counters, cancelledFlag, failedItems)) {
                    allChildrenDeleted = false;
                }
            }
            if (!allChildrenDeleted) {
                return false;
            }
        }

        processedEntries[0]++;
        if (progress != null) {
            progress.updateProgress(
                    target.getName(),
                    target.getParent(),
                    null,
                    0L,
                    0L,
                    processedEntries[0],
                    totalEntries
            );
        }

        try {
            if (target.delete() || !target.exists()) {
                counters[0]++;
                return true;
            } else {
                counters[2]++;
                failedItems.add(target.getName());
                return false;
            }
        } catch (SecurityException e) {
            counters[2]++;
            failedItems.add(target.getName());
            return false;
        }
    }

    public static boolean deleteRecursivelyQuiet(File file) {
        if (file == null || !file.exists()) return true;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    if (!deleteRecursivelyQuiet(child)) {
                        return false;
                    }
                }
            }
        }
        try {
            return file.delete() || !file.exists();
        } catch (SecurityException e) {
            return false;
        }
    }
}
