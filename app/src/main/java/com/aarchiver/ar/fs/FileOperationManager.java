package com.aarchiver.ar.fs;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;

import com.aarchiver.ar.R;
import com.aarchiver.ar.fs.FileCopyManager.OperationSummary;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Coordinates background execution of Copy, Move, and Delete operations off the UI thread.
 */
public class FileOperationManager {

    public interface OperationCallback {
        void onOperationCompleted(OperationSummary summary);
    }

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public void executeCopy(
            Activity activity,
            List<String> sourcePaths,
            File destDir,
            OperationCallback callback) {

        List<String> snapshot = new ArrayList<>(sourcePaths);
        OperationProgressManager progress = new OperationProgressManager(activity);
        progress.show(activity.getString(R.string.op_copying), true);

        executor.execute(() -> {
            OperationSummary summary = FileCopyManager.copyItems(activity, snapshot, destDir, progress);
            progress.dismiss();
            mainHandler.post(() -> {
                if (callback != null) {
                    callback.onOperationCompleted(summary);
                }
            });
        });
    }

    public void executeMove(
            Activity activity,
            List<String> sourcePaths,
            File destDir,
            OperationCallback callback) {

        List<String> snapshot = new ArrayList<>(sourcePaths);
        OperationProgressManager progress = new OperationProgressManager(activity);
        progress.show(activity.getString(R.string.op_moving), true);

        executor.execute(() -> {
            OperationSummary summary = FileMoveManager.moveItems(activity, snapshot, destDir, progress);
            progress.dismiss();
            mainHandler.post(() -> {
                if (callback != null) {
                    callback.onOperationCompleted(summary);
                }
            });
        });
    }

    public void executeDelete(
            Activity activity,
            List<String> targetPaths,
            OperationCallback callback) {

        List<String> snapshot = new ArrayList<>(targetPaths);
        OperationProgressManager progress = new OperationProgressManager(activity);
        progress.show(activity.getString(R.string.op_deleting), false);

        executor.execute(() -> {
            OperationSummary summary = FileDeleteManager.deleteItems(snapshot, progress);
            progress.dismiss();
            mainHandler.post(() -> {
                if (callback != null) {
                    callback.onOperationCompleted(summary);
                }
            });
        });
    }

    public void shutdown() {
        executor.shutdownNow();
    }
}
