package com.aarchiver.ar.fs;

import com.aarchiver.ar.ui.OperationProgressManager;

import java.io.File;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Performs safe recursive file and directory deletion with progress reporting,
 * cancellation handling, and partial-failure tracking.
 */
public class FileDeleteManager {

    public static class DeleteResult {
        public final boolean cancelled;
        public final int deletedCount;
        public final int failedCount;

        public DeleteResult(boolean cancelled, int deletedCount, int failedCount) {
            this.cancelled = cancelled;
            this.deletedCount = deletedCount;
            this.failedCount = failedCount;
        }
    }

    public static int countTotalEntries(List<File> items, AtomicBoolean cancelled) {
        int count = 0;
        for (File f : items) {
            if (cancelled != null && cancelled.get()) return count;
            count += countEntryNodes(f, cancelled);
        }
        return count;
    }

    private static int countEntryNodes(File file, AtomicBoolean cancelled) {
        if (cancelled != null && cancelled.get()) return 0;
        if (file == null || !file.exists()) return 0;
        int count = 1;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    if (cancelled != null && cancelled.get()) break;
                    count += countEntryNodes(child, cancelled);
                }
            }
        }
        return count;
    }

    public static DeleteResult deleteItems(
            List<File> items,
            OperationProgressManager progressManager) {

        AtomicBoolean cancelled = progressManager.getCancellationFlag();
        int totalNodes = countTotalEntries(items, cancelled);
        int[] processedNodes = new int[]{0};
        int deletedTopLevel = 0;
        int failedTopLevel = 0;

        for (File item : items) {
            if (cancelled.get()) {
                return new DeleteResult(true, deletedTopLevel, failedTopLevel);
            }
            boolean ok = deleteNodeWithProgress(item, progressManager, processedNodes, totalNodes);
            if (cancelled.get()) {
                return new DeleteResult(true, deletedTopLevel, failedTopLevel);
            }
            if (ok) {
                deletedTopLevel++;
            } else {
                failedTopLevel++;
            }
        }

        return new DeleteResult(false, deletedTopLevel, failedTopLevel);
    }

    private static boolean deleteNodeWithProgress(
            File target,
            OperationProgressManager progressManager,
            int[] processedNodes,
            int totalNodes) {

        AtomicBoolean cancelled = progressManager.getCancellationFlag();
        if (cancelled.get()) return false;
        if (target == null || !target.exists()) return false;

        if (target.isDirectory()) {
            File[] children = target.listFiles();
            if (children == null) {
                return false;
            }
            boolean childrenOk = true;
            for (File child : children) {
                if (cancelled.get()) return false;
                if (!deleteNodeWithProgress(child, progressManager, processedNodes, totalNodes)) {
                    childrenOk = false;
                }
            }
            if (!childrenOk) {
                return false;
            }
        }

        processedNodes[0]++;
        progressManager.updateProgress(
                target.getName(),
                target.getParent(),
                null,
                0L,
                0L,
                processedNodes[0],
                totalNodes
        );

        try {
            return target.delete();
        } catch (SecurityException e) {
            return false;
        }
    }

    public static boolean deleteRecursively(File target, AtomicBoolean cancelled) {
        if (cancelled != null && cancelled.get()) return false;
        if (target == null || !target.exists()) return true;
        if (target.isDirectory()) {
            File[] children = target.listFiles();
            if (children == null) return false;
            for (File child : children) {
                if (!deleteRecursively(child, cancelled)) {
                    return false;
                }
            }
        }
        try {
            return target.delete();
        } catch (SecurityException e) {
            return false;
        }
    }
}
