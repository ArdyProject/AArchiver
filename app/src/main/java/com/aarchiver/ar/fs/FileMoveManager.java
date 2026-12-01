package com.aarchiver.ar.fs;

import android.app.Activity;
import android.os.StatFs;

import com.aarchiver.ar.fs.FileConflictManager.Resolution;
import com.aarchiver.ar.ui.OperationProgressManager;

import java.io.File;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Safely moves files and folder trees to a destination directory.
 * Uses fast atomic rename when possible and falls back to verified copy + delete
 * when merging folders or crossing storage boundaries. Never deletes source if transfer fails.
 */
public class FileMoveManager {

    public static class MoveResult {
        public final boolean cancelled;
        public final int movedCount;
        public final int skippedCount;
        public final int failedCount;
        public final String errorMessage;

        public MoveResult(
                boolean cancelled,
                int movedCount,
                int skippedCount,
                int failedCount,
                String errorMessage) {
            this.cancelled = cancelled;
            this.movedCount = movedCount;
            this.skippedCount = skippedCount;
            this.failedCount = failedCount;
            this.errorMessage = errorMessage;
        }
    }

    public static MoveResult moveItems(
            Activity activity,
            List<File> sources,
            File destDir,
            FileConflictManager conflictManager,
            OperationProgressManager progressManager) {

        if (destDir == null || !destDir.exists() || !destDir.isDirectory() || !destDir.canWrite()) {
            return new MoveResult(false, 0, 0, sources.size(),
                    "Destination directory is not writable");
        }

        AtomicBoolean cancelled = progressManager.getCancellationFlag();

        // Guard against moving a folder into itself or its own descendant
        for (File src : sources) {
            if (src.isDirectory() && FileCopyManager.isSelfOrDescendant(src, destDir)) {
                return new MoveResult(false, 0, 0, sources.size(),
                        "Cannot move folder \"" + src.getName() + "\" into itself or its subfolder");
            }
        }

        long totalBytes = FileCopyManager.calculateTotalBytes(sources, cancelled);
        if (cancelled.get()) {
            return new MoveResult(true, 0, 0, 0, "Operation cancelled");
        }

        long[] processedBytes = new long[]{0L};
        int movedCount = 0;
        int skippedCount = 0;
        int failedCount = 0;
        int totalItems = sources.size();

        for (int i = 0; i < totalItems; i++) {
            if (cancelled.get()) {
                return new MoveResult(true, movedCount, skippedCount, failedCount, "Operation cancelled");
            }

            File src = sources.get(i);
            if (!src.exists() || !src.canRead()) {
                failedCount++;
                continue;
            }

            // Moving an item into its own current parent directory is a no-op
            File srcParent = src.getParentFile();
            if (srcParent != null && FileCopyManager.isSameCanonicalFile(srcParent, destDir)) {
                skippedCount++;
                processedBytes[0] += FileCopyManager.calculateEntryBytes(src, cancelled);
                continue;
            }

            File target = new File(destDir, src.getName());
            boolean targetExists = target.exists();

            if (targetExists) {
                Resolution res = conflictManager.resolveConflict(activity, src, target);
                if (res == Resolution.CANCEL) {
                    return new MoveResult(true, movedCount, skippedCount, failedCount, "Operation cancelled");
                } else if (res == Resolution.SKIP) {
                    skippedCount++;
                    processedBytes[0] += FileCopyManager.calculateEntryBytes(src, cancelled);
                    continue;
                } else if (res == Resolution.RENAME_AUTO) {
                    target = FileConflictManager.generateUniqueFile(destDir, src.getName());
                    targetExists = false;
                } else if (res == Resolution.REPLACE) {
                    if (target.isFile()) {
                        if (!target.delete()) {
                            failedCount++;
                            continue;
                        }
                        targetExists = false;
                    } else if (src.isFile() && target.isDirectory()) {
                        if (!FileDeleteManager.deleteRecursively(target, cancelled)) {
                            failedCount++;
                            continue;
                        }
                        targetExists = false;
                    }
                }
            }

            long entryBytes = FileCopyManager.calculateEntryBytes(src, cancelled);
            progressManager.updateProgress(
                    src.getName(),
                    src.getParent(),
                    destDir.getAbsolutePath(),
                    processedBytes[0],
                    totalBytes,
                    i + 1,
                    totalItems
            );

            // Fast atomic rename when destination does not already exist
            if (!targetExists && src.renameTo(target)) {
                processedBytes[0] += entryBytes;
                movedCount++;
                progressManager.updateProgress(
                        src.getName(),
                        src.getParent(),
                        destDir.getAbsolutePath(),
                        processedBytes[0],
                        totalBytes,
                        i + 1,
                        totalItems
                );
                continue;
            }

            // Fallback: verify storage space, copy recursively, and delete source ONLY if copy succeeded
            try {
                StatFs statFs = new StatFs(destDir.getAbsolutePath());
                if (entryBytes > 0 && entryBytes > statFs.getAvailableBytes()) {
                    return new MoveResult(false, movedCount, skippedCount, failedCount + (totalItems - i),
                            "Insufficient storage space to complete move");
                }
            } catch (Exception ignored) {
            }

            boolean copiedOk = FileCopyManager.copySingleEntry(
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
                return new MoveResult(true, movedCount, skippedCount, failedCount, "Operation cancelled");
            }

            if (copiedOk) {
                // Only remove original source after destination copy is 100% verified
                if (FileDeleteManager.deleteRecursively(src, cancelled)) {
                    movedCount++;
                } else {
                    failedCount++;
                }
            } else {
                failedCount++;
            }
        }

        return new MoveResult(false, movedCount, skippedCount, failedCount, null);
    }
}
