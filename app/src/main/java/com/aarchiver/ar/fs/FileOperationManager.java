package com.aarchiver.ar.fs;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;

import com.aarchiver.ar.R;
import com.aarchiver.ar.fs.FileClipboardManager.Mode;
import com.aarchiver.ar.ui.OperationProgressManager;

import java.io.File;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Coordinates background execution of Paste (Copy/Cut), Move To, and Delete operations
 * with progress dialogs and conflict resolution.
 */
public class FileOperationManager {

    public interface OperationCallback {
        void onCompleted(boolean anyChanged, String statusMessage);
    }

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public void executePaste(
            final Activity activity,
            final File destDir,
            final OperationCallback callback) {

        final FileClipboardManager clipboard = FileClipboardManager.getInstance();
        if (clipboard.isEmpty()) {
            if (callback != null) callback.onCompleted(false, "Clipboard is empty");
            return;
        }

        final Mode mode = clipboard.getMode();
        final List<File> sources = clipboard.getSourceFiles();
        final OperationProgressManager progressManager = new OperationProgressManager(activity);
        final FileConflictManager conflictManager = new FileConflictManager();

        String title = activity.getString(
                mode == Mode.CUT ? R.string.op_moving : R.string.op_copying);
        progressManager.show(title, true);

        executor.execute(() -> {
            if (mode == Mode.COPY) {
                FileCopyManager.BatchResult res = FileCopyManager.copyItems(
                        activity, sources, destDir, conflictManager, progressManager);
                progressManager.dismiss();

                String msg = buildCopySummary(res);
                mainHandler.post(() -> {
                    if (callback != null) {
                        callback.onCompleted(res.successCount > 0, msg);
                    }
                });
            } else if (mode == Mode.CUT) {
                FileMoveManager.MoveResult res = FileMoveManager.moveItems(
                        activity, sources, destDir, conflictManager, progressManager);
                progressManager.dismiss();

                if (!res.cancelled && res.failedCount == 0 && res.movedCount > 0) {
                    clipboard.clear();
                }

                String msg = buildMoveSummary(res);
                mainHandler.post(() -> {
                    if (callback != null) {
                        callback.onCompleted(res.movedCount > 0, msg);
                    }
                });
            }
        });
    }

    public void executeMove(
            final Activity activity,
            final List<File> sources,
            final File destDir,
            final OperationCallback callback) {

        final OperationProgressManager progressManager = new OperationProgressManager(activity);
        final FileConflictManager conflictManager = new FileConflictManager();

        progressManager.show(activity.getString(R.string.op_moving), true);

        executor.execute(() -> {
            FileMoveManager.MoveResult res = FileMoveManager.moveItems(
                    activity, sources, destDir, conflictManager, progressManager);
            progressManager.dismiss();

            String msg = buildMoveSummary(res);
            mainHandler.post(() -> {
                if (callback != null) {
                    callback.onCompleted(res.movedCount > 0, msg);
                }
            });
        });
    }

    public void executeDelete(
            final Activity activity,
            final List<File> targets,
            final OperationCallback callback) {

        final OperationProgressManager progressManager = new OperationProgressManager(activity);
        progressManager.show(activity.getString(R.string.op_deleting), false);

        executor.execute(() -> {
            FileDeleteManager.DeleteResult res =
                    FileDeleteManager.deleteItems(targets, progressManager);
            progressManager.dismiss();

            String msg;
            if (res.cancelled) {
                msg = "Delete cancelled (" + res.deletedCount + " deleted)";
            } else if (res.failedCount > 0) {
                msg = "Deleted " + res.deletedCount + " item(s), " + res.failedCount + " failed";
            } else {
                msg = "Deleted " + res.deletedCount + " item(s)";
            }

            mainHandler.post(() -> {
                if (callback != null) {
                    callback.onCompleted(res.deletedCount > 0, msg);
                }
            });
        });
    }

    private String buildCopySummary(FileCopyManager.BatchResult res) {
        if (res.errorMessage != null && res.successCount == 0 && !res.cancelled) {
            return res.errorMessage;
        }
        if (res.cancelled) {
            return "Copy cancelled (" + res.successCount + " copied)";
        }
        if (res.failedCount > 0) {
            return "Copied " + res.successCount + " item(s), " + res.failedCount + " failed";
        }
        if (res.skippedCount > 0 && res.successCount == 0) {
            return "Skipped " + res.skippedCount + " item(s)";
        }
        return "Copied " + res.successCount + " item(s)";
    }

    private String buildMoveSummary(FileMoveManager.MoveResult res) {
        if (res.errorMessage != null && res.movedCount == 0 && !res.cancelled) {
            return res.errorMessage;
        }
        if (res.cancelled) {
            return "Move cancelled (" + res.movedCount + " moved)";
        }
        if (res.failedCount > 0) {
            return "Moved " + res.movedCount + " item(s), " + res.failedCount + " failed";
        }
        if (res.skippedCount > 0 && res.movedCount == 0) {
            return "Skipped " + res.skippedCount + " item(s)";
        }
        return "Moved " + res.movedCount + " item(s)";
    }

    public void shutdown() {
        executor.shutdownNow();
    }
}
