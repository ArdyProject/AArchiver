package com.aarchiver.ar.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.format.Formatter;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.aarchiver.ar.R;
import com.google.android.material.button.MaterialButton;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Reusable modal progress dialog for file and archive operations.
 * Reports actual byte/item progress from background threads and supports safe cancellation.
 */
public class OperationProgressManager {

    private final Activity activity;
    private final AtomicBoolean cancelled = new AtomicBoolean(false);
    private AlertDialog dialog;

    private TextView tvTitle;
    private TextView tvPercent;
    private TextView tvCurrentFile;
    private ProgressBar progressBar;
    private TextView tvBytes;
    private TextView tvItemCounter;
    private TextView tvSourcePath;
    private TextView tvDestPath;
    private MaterialButton btnCancel;

    public OperationProgressManager(Activity activity) {
        this.activity = activity;
    }

    public AtomicBoolean getCancellationFlag() {
        return cancelled;
    }

    public boolean isCancelled() {
        return cancelled.get();
    }

    public void show(String operationTitle, boolean hasDestination) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;

        activity.runOnUiThread(() -> {
            if (activity.isFinishing() || activity.isDestroyed()) return;

            View view = LayoutInflater.from(activity)
                    .inflate(R.layout.dialog_operation_progress, null);

            tvTitle = view.findViewById(R.id.tv_op_title);
            tvPercent = view.findViewById(R.id.tv_op_percent);
            tvCurrentFile = view.findViewById(R.id.tv_op_current_file);
            progressBar = view.findViewById(R.id.pb_op_progress);
            tvBytes = view.findViewById(R.id.tv_op_bytes);
            tvItemCounter = view.findViewById(R.id.tv_op_item_counter);
            tvSourcePath = view.findViewById(R.id.tv_op_source_path);
            tvDestPath = view.findViewById(R.id.tv_op_dest_path);
            btnCancel = view.findViewById(R.id.btn_op_cancel);

            tvTitle.setText(operationTitle);
            tvPercent.setText("");
            tvCurrentFile.setText(R.string.op_calculating);
            progressBar.setIndeterminate(true);
            tvDestPath.setVisibility(hasDestination ? View.VISIBLE : View.GONE);

            btnCancel.setOnClickListener(v -> {
                cancelled.set(true);
                btnCancel.setEnabled(false);
                btnCancel.setText(R.string.op_cancelling);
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
            final String currentFilename,
            final String sourcePath,
            final String destPath,
            final long processedBytes,
            final long totalBytes,
            final int processedItems,
            final int totalItems) {

        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;

        activity.runOnUiThread(() -> {
            if (dialog == null || !dialog.isShowing()) return;

            tvCurrentFile.setText(currentFilename != null ? currentFilename : "");

            if (sourcePath != null && !sourcePath.isEmpty()) {
                tvSourcePath.setVisibility(View.VISIBLE);
                tvSourcePath.setText(activity.getString(R.string.op_from) + " " + sourcePath);
            } else {
                tvSourcePath.setVisibility(View.GONE);
            }

            if (destPath != null && !destPath.isEmpty()) {
                tvDestPath.setVisibility(View.VISIBLE);
                tvDestPath.setText(activity.getString(R.string.op_to) + " " + destPath);
            } else {
                tvDestPath.setVisibility(View.GONE);
            }

            if (totalBytes > 0L) {
                progressBar.setIndeterminate(false);
                int percent = (int) Math.min(100L, Math.round((processedBytes * 100.0) / totalBytes));
                progressBar.setProgress(percent);
                tvPercent.setText(percent + "%");

                String procStr = Formatter.formatShortFileSize(activity, processedBytes);
                String totStr = Formatter.formatShortFileSize(activity, totalBytes);
                tvBytes.setText(procStr + " / " + totStr);
            } else if (totalItems > 0) {
                progressBar.setIndeterminate(false);
                int percent = (int) Math.min(100, Math.round((processedItems * 100.0) / totalItems));
                progressBar.setProgress(percent);
                tvPercent.setText(percent + "%");
                tvBytes.setText(processedBytes > 0
                        ? Formatter.formatShortFileSize(activity, processedBytes)
                        : "");
            } else {
                progressBar.setIndeterminate(true);
                tvPercent.setText("");
                tvBytes.setText(processedBytes > 0
                        ? Formatter.formatShortFileSize(activity, processedBytes)
                        : "");
            }

            if (totalItems > 0) {
                tvItemCounter.setText(processedItems + " / " + totalItems);
            } else {
                tvItemCounter.setText("");
            }
        });
    }

    public void dismiss() {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        activity.runOnUiThread(() -> {
            try {
                if (dialog != null && dialog.isShowing()) {
                    dialog.dismiss();
                }
            } catch (Exception ignored) {
            }
        });
    }
}
