package com.aarchiver.ar.fs;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.format.Formatter;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.CheckBox;
import android.widget.TextView;

import com.aarchiver.ar.R;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Handles destination filename collisions safely from background file operations
 * with Replace, Skip, Rename Automatically, Cancel, and "Apply to all" options.
 */
public class FileConflictManager {

    public enum Resolution {
        REPLACE,
        SKIP,
        RENAME_AUTO,
        CANCEL
    }

    private Resolution applyToAllResolution = null;

    public Resolution resolveConflict(Activity activity, File sourceFile, File existingDestFile) {
        if (applyToAllResolution != null) {
            return applyToAllResolution;
        }
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return Resolution.CANCEL;
        }

        final CountDownLatch latch = new CountDownLatch(1);
        final AtomicReference<Resolution> choiceRef = new AtomicReference<>(Resolution.CANCEL);

        activity.runOnUiThread(() -> {
            if (activity.isFinishing() || activity.isDestroyed()) {
                choiceRef.set(Resolution.CANCEL);
                latch.countDown();
                return;
            }

            View view = LayoutInflater.from(activity)
                    .inflate(R.layout.dialog_file_conflict, null);

            TextView tvMessage = view.findViewById(R.id.tv_conflict_message);
            TextView tvSourceInfo = view.findViewById(R.id.tv_conflict_source_info);
            TextView tvDestInfo = view.findViewById(R.id.tv_conflict_dest_info);
            CheckBox cbApplyAll = view.findViewById(R.id.cb_conflict_apply_all);

            tvMessage.setText(activity.getString(R.string.conflict_message, existingDestFile.getName()));

            SimpleDateFormat sdf = new SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault());
            String srcMeta = formatEntryMeta(activity, sourceFile, sdf);
            String dstMeta = formatEntryMeta(activity, existingDestFile, sdf);

            tvSourceInfo.setText(activity.getString(R.string.conflict_source_label) + " " + srcMeta);
            tvDestInfo.setText(activity.getString(R.string.conflict_dest_label) + " " + dstMeta);

            AlertDialog dialog = new AlertDialog.Builder(activity)
                    .setView(view)
                    .setCancelable(false)
                    .create();

            if (dialog.getWindow() != null) {
                dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            }

            View.OnClickListener finishWithChoice = v -> {
                Resolution chosen = Resolution.CANCEL;
                int id = v.getId();
                if (id == R.id.btn_conflict_replace) {
                    chosen = Resolution.REPLACE;
                } else if (id == R.id.btn_conflict_rename) {
                    chosen = Resolution.RENAME_AUTO;
                } else if (id == R.id.btn_conflict_skip) {
                    chosen = Resolution.SKIP;
                } else if (id == R.id.btn_conflict_cancel) {
                    chosen = Resolution.CANCEL;
                }

                if (cbApplyAll.isChecked() && chosen != Resolution.CANCEL) {
                    applyToAllResolution = chosen;
                }
                choiceRef.set(chosen);
                dialog.dismiss();
                latch.countDown();
            };

            view.findViewById(R.id.btn_conflict_replace).setOnClickListener(finishWithChoice);
            view.findViewById(R.id.btn_conflict_rename).setOnClickListener(finishWithChoice);
            view.findViewById(R.id.btn_conflict_skip).setOnClickListener(finishWithChoice);
            view.findViewById(R.id.btn_conflict_cancel).setOnClickListener(finishWithChoice);

            dialog.show();
        });

        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Resolution.CANCEL;
        }
        return choiceRef.get();
    }

    private static String formatEntryMeta(Activity activity, File file, SimpleDateFormat sdf) {
        String date = sdf.format(new Date(file.lastModified()));
        if (file.isDirectory()) {
            return "Folder • " + date;
        } else {
            String size = Formatter.formatShortFileSize(activity, file.length());
            return size + " • " + date;
        }
    }

    public static File generateUniqueDestination(File destDir, String originalName) {
        File candidate = new File(destDir, originalName);
        if (!candidate.exists()) {
            return candidate;
        }

        String baseName = originalName;
        String extension = "";
        int lastDot = originalName.lastIndexOf('.');
        if (lastDot > 0 && lastDot < originalName.length() - 1) {
            baseName = originalName.substring(0, lastDot);
            extension = originalName.substring(lastDot);
        }

        int counter = 1;
        while (true) {
            String nextName = baseName + " (" + counter + ")" + extension;
            candidate = new File(destDir, nextName);
            if (!candidate.exists()) {
                return candidate;
            }
            counter++;
        }
    }
}
