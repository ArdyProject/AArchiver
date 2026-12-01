package com.aarchiver.ar.fs;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Handler;
import android.os.Looper;
import android.text.format.Formatter;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.aarchiver.ar.R;
import com.google.android.material.button.MaterialButton;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Reusable progress dialog and cancellation controller for background file operations.
 */
public class OperationProgressManager {

    private final Activity activity;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AtomicBoolean cancelled = new AtomicBoolean(false);

    private AlertDialog dialog;
    private TextView tvTitle;
    private TextView tvFilename;
    private TextView tvSource;
    private TextView tvDestination;
    private ProgressBar progressBar;
    private TextView tvBytes;
    private TextView tvPercent;
    private MaterialButton btnCancel;

    private long lastUiUpdateMs = 0L;

    public OperationProgressManager(Activity activity) {
        this.activity = activity;
    }

    public void show(String operationTitle, boolean showDestination) {
        mainHandler.post(() -> {
            if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;

            View view = LayoutInflater.from(activity)
                    .inflate(R.layout.dialog_operation_progress, null);

            tvTitle = view.findViewById(R.id.tv_progress_title);
            tvFilename = view.findViewById(R.id.tv_progress_filename);
            tvSource = view.findViewById(R.id.tv_progress_source);
            tvDestination = view.findViewById(R.id.tv_progress_destination);
            progressBar = view.findViewById(R.id.pb_operation_progress);
            tvBytes = view.findViewById(R.id.tv_progress_bytes);
            tvPercent = view.findViewById(R.id.tv_progress_percent);
            btnCancel = view.findViewById(R.id.btn_progress_cancel);

            tvTitle.setText(operationTitle);
            tvFilename.setText(R.string.metrics_placeholder);
            tvDestination.setVisibility(showDestination ? View.VISIBLE : View.GONE);
            progressBar.setIndeterminate(true);
            tvPercent.setText("");

            btnCancel.setOnClickListener(v -> {
                cancelled.set(true);
                btnCancel.setEnabled(false);
                tvTitle.setText(R.string.op_cancelling);
            });

            dialog = new AlertDialog.Builder(activity)
                    .setView(view)
                    .setCancelable(false)
                    .create();

            if (dialog.getWindow() != null) {
                dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            }
            dialog.show();
        });
    }

    public void updateProgress(
            String currentFilename,
            String sourcePath,
            String destinationPath,
            long processedBytes,
            long totalBytes,
            int processedItems,
            int totalItems) {

        long now = System.currentTimeMillis();
        boolean isComplete = (totalBytes > 0 && processedBytes >= totalBytes)
                || (totalItems > 0 && processedItems >= totalItems);
        if (!isComplete && (now - lastUiUpdateMs) < 60L) {
            return;
        }
        lastUiUpdateMs = now;

        mainHandler.post(() -> {
            if (dialog == null || !dialog.isShowing()) return;

            if (currentFilename != null) {
                tvFilename.setText(currentFilename);
            }
            if (sourcePath != null) {
                tvSource.setText(activity.getString(R.string.op_source_prefix, sourcePath));
                tvSource.setVisibility(View.VISIBLE);
            } else {
                tvSource.setVisibility(View.GONE);
            }

            if (destinationPath != null && tvDestination.getVisibility() == View.VISIBLE) {
                tvDestination.setText(activity.getString(R.string.op_dest_prefix, destinationPath));
            }

            if (totalBytes > 0L) {
                progressBar.setIndeterminate(false);
                int pct = (int) Math.min(100L, Math.round((processedBytes * 100.0) / totalBytes));
                progressBar.setProgress(pct);
                tvPercent.setText(pct + "%");

                String procStr = Formatter.formatShortFileSize(activity, processedBytes);
                String totStr = Formatter.formatShortFileSize(activity, totalBytes);
                if (totalItems > 0) {
                    tvBytes.setText(procStr + " / " + totStr + " (" + processedItems + "/" + totalItems + ")");
                } else {
                    tvBytes.setText(procStr + " / " + totStr);
                }
            } else if (totalItems > 0) {
                progressBar.setIndeterminate(false);
                int pct = (int) Math.min(100, Math.round((processedItems * 100.0) / totalItems));
                progressBar.setProgress(pct);
                tvPercent.setText(pct + "%");
                tvBytes.setText(processedItems + " / " + totalItems + " items");
            } else {
                progressBar.setIndeterminate(true);
                tvPercent.setText("");
                tvBytes.setText("");
            }
        });
    }

    public boolean isCancelled() {
        return cancelled.get();
    }

    public void dismiss() {
        mainHandler.post(() -> {
            if (dialog != null && dialog.isShowing()) {
                try {
                    dialog.dismiss();
                } catch (Exception ignored) {
                }
            }
        });
    }
}
