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
 * Reusable filename conflict resolver supporting Replace, Skip, Rename Automatically,
 * Cancel, and "Apply to all remaining conflicts".
 */
public class FileConflictManager {

    public enum Resolution {
        REPLACE,
        SKIP,
        RENAME_AUTO,
        CANCEL
    }

    private Resolution rememberedResolution = null;

    public void reset() {
        rememberedResolution = null;
    }

    /**
     * Resolves a naming conflict between sourceFile and existingTarget.
     * Safe to invoke from a background worker thread; blocks until user responds on UI thread.
     */
    public Resolution resolveConflict(
            final Activity activity,
            final File sourceFile,
            final File existingTarget) {

        if (rememberedResolution != null) {
            return rememberedResolution;
        }

        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return Resolution.CANCEL;
        }

        final CountDownLatch latch = new CountDownLatch(1);
        final AtomicReference<Resolution> decisionRef = new AtomicReference<>(Resolution.CANCEL);

        activity.runOnUiThread(() -> {
            if (activity.isFinishing() || activity.isDestroyed()) {
                latch.countDown();
                return;
            }

            View view = LayoutInflater.from(activity).inflate(R.layout.dialog_conflict, null);
            TextView tvMessage = view.findViewById(R.id.tv_conflict_message);
            TextView tvSourceInfo = view.findViewById(R.id.tv_conflict_source_info);
            TextView tvDestInfo = view.findViewById(R.id.tv_conflict_dest_info);
            CheckBox cbApplyAll = view.findViewById(R.id.cb_conflict_apply_all);

            tvMessage.setText(activity.getString(R.string.conflict_message, existingTarget.getName()));

            SimpleDateFormat sdf = new SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault());
            String srcSize = sourceFile.isDirectory()
                    ? "Folder"
                    : Formatter.formatShortFileSize(activity, sourceFile.length());
            String dstSize = existingTarget.isDirectory()
                    ? "Folder"
                    : Formatter.formatShortFileSize(activity, existingTarget.length());

            tvSourceInfo.setText(activity.getString(R.string.conflict_source_label) + " "
                    + srcSize + " • " + sdf.format(new Date(sourceFile.lastModified())));
            tvDestInfo.setText(activity.getString(R.string.conflict_dest_label) + " "
                    + dstSize + " • " + sdf.format(new Date(existingTarget.lastModified())));

            AlertDialog dialog = new AlertDialog.Builder(activity)
                    .setView(view)
                    .setCancelable(false)
                    .create();

            if (dialog.getWindow() != null) {
                dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            }

            View.OnClickListener choiceListener = v -> {
                Resolution chosen = Resolution.CANCEL;
                int id = v.getId();
                if (id == R.id.btn_conflict_replace) {
                    chosen = Resolution.REPLACE;
                } else if (id == R.id.btn_conflict_skip) {
                    chosen = Resolution.SKIP;
                } else if (id == R.id.btn_conflict_rename_auto) {
                    chosen = Resolution.RENAME_AUTO;
                } else if (id == R.id.btn_conflict_cancel) {
                    chosen = Resolution.CANCEL;
                }

                if (cbApplyAll.isChecked() && chosen != Resolution.CANCEL) {
                    rememberedResolution = chosen;
                }
                decisionRef.set(chosen);
                dialog.dismiss();
                latch.countDown();
            };

            view.findViewById(R.id.btn_conflict_replace).setOnClickListener(choiceListener);
            view.findViewById(R.id.btn_conflict_skip).setOnClickListener(choiceListener);
            view.findViewById(R.id.btn_conflict_rename_auto).setOnClickListener(choiceListener);
            view.findViewById(R.id.btn_conflict_cancel).setOnClickListener(choiceListener);

            dialog.show();
        });

        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Resolution.CANCEL;
        }

        return decisionRef.get();
    }

    /**
     * Generates a non-conflicting File inside destDir such as "report (1).pdf" or "Folder (1)".
     */
    public static File generateUniqueFile(File destDir, String originalName) {
        File candidate = new File(destDir, originalName);
        if (!candidate.exists()) {
            return candidate;
        }

        String baseName = originalName;
        String extension = "";
        int dotIndex = originalName.lastIndexOf('.');
        if (dotIndex > 0 && dotIndex < originalName.length() - 1) {
            baseName = originalName.substring(0, dotIndex);
            extension = originalName.substring(dotIndex);
        }

        int counter = 1;
        while (counter < 10000) {
            String nextName = baseName + " (" + counter + ")" + extension;
            candidate = new File(destDir, nextName);
            if (!candidate.exists()) {
                return candidate;
            }
            counter++;
        }
        return new File(destDir, baseName + "_" + System.currentTimeMillis() + extension);
    }
}
