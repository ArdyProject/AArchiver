package com.aarchiver.ar.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.text.InputType;
import android.text.method.HideReturnsTransformationMethod;
import android.text.method.PasswordTransformationMethod;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

import com.aarchiver.ar.archive.ArchiveFormatDetector;
import com.aarchiver.ar.archive.ArchiveManager;
import com.aarchiver.ar.fs.FileOperationManager;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

public final class ArchiveDialogManager {
    public interface CompletionListener { void onCompleted(boolean changed, String message); }

    private static final int ACCENT = Color.rgb(13, 148, 136);
    private static final int PRIMARY = Color.rgb(241, 245, 249);
    private static final int SECONDARY = Color.rgb(148, 163, 184);

    private ArchiveDialogManager() {}

    public static void showCreate(Activity activity, List<File> sources, FileOperationManager operations,
                                  CompletionListener listener) {
        List<ArchiveFormatDetector.Format> formats = ArchiveManager.creationFormats();
        List<String> formatLabels = new ArrayList<>();
        for (ArchiveFormatDetector.Format format : formats) formatLabels.add(format.label);

        LinearLayout content = container(activity);
        EditText filename = field(activity, "Archive filename", defaultArchiveName(sources));
        EditText destination = field(activity, "Destination folder", commonParent(sources));
        Spinner formatSpinner = spinner(activity, formatLabels);
        Spinner levelSpinner = spinner(activity, Arrays.asList("Store / no compression", "Fast", "Normal", "Maximum"));
        levelSpinner.setTag(ArchiveFormatDetector.Format.ZIP);
        EditText password = field(activity, "ZIP password (optional)", "");
        password.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        EditText confirm = field(activity, "Confirm password", "");
        confirm.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        TextView note = note(activity);
        add(content, "Filename", filename);
        add(content, "Format", formatSpinner);
        add(content, "Destination", destination);
        add(content, "Compression level", levelSpinner);
        LinearLayout passwordGroup = passwordGroup(activity, "Password", password);
        LinearLayout confirmationGroup = fieldGroup(activity, "Password confirmation", confirm);
        content.addView(passwordGroup);
        content.addView(confirmationGroup);
        content.addView(note);
        levelSpinner.setSelection(2);

        Runnable refreshOptions = () -> {
            ArchiveFormatDetector.Format format = formats.get(formatSpinner.getSelectedItemPosition());
            boolean hasPassword = format == ArchiveFormatDetector.Format.ZIP;
            passwordGroup.setVisibility(hasPassword ? View.VISIBLE : View.GONE);
            confirmationGroup.setVisibility(hasPassword ? View.VISIBLE : View.GONE);
            boolean zipLevels = format == ArchiveFormatDetector.Format.ZIP;
            boolean bzipOrXzLevels = format == ArchiveFormatDetector.Format.BZIP2
                    || format == ArchiveFormatDetector.Format.XZ;
            levelSpinner.setVisibility(zipLevels || bzipOrXzLevels ? View.VISIBLE : View.GONE);
            if (levelSpinner.getTag() != format) {
                if (zipLevels) {
                    levelSpinner.setAdapter(adapter(activity,
                            Arrays.asList("Store / no compression", "Fast", "Normal", "Maximum")));
                    levelSpinner.setSelection(2);
                } else if (bzipOrXzLevels) {
                    levelSpinner.setAdapter(adapter(activity, Arrays.asList("Fast", "Normal", "Maximum")));
                    levelSpinner.setSelection(1);
                }
                levelSpinner.setTag(format);
            }
            note.setText(format == ArchiveFormatDetector.Format.GZIP
                    || format == ArchiveFormatDetector.Format.BZIP2
                    || format == ArchiveFormatDetector.Format.XZ
                    ? "GZIP, BZIP2 and XZ output contain one selected file."
                    : format == ArchiveFormatDetector.Format.TAR || format == ArchiveFormatDetector.Format.TAR_GZ
                    ? "TAR has no native encryption. Passwords are available for ZIP only."
                    : "Password encryption is AES for ZIP archives only.");
        };
        formatSpinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                refreshOptions.run();
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) {}
        });
        refreshOptions.run();

        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("Create archive")
                .setView(content)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Create", null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String archiveName = filename.getText().toString().trim();
            String folderPath = destination.getText().toString().trim();
            if (archiveName.isEmpty() || archiveName.contains("/") || archiveName.contains("\\")
                    || archiveName.equals(".") || archiveName.equals("..")) {
                filename.setError("Enter a valid archive filename");
                return;
            }
            File destDir = new File(folderPath);
            if (!destDir.isDirectory() || !destDir.canWrite()) {
                destination.setError("Choose an existing writable folder");
                return;
            }
            ArchiveFormatDetector.Format format = formats.get(formatSpinner.getSelectedItemPosition());
            String outputName = archiveName.toLowerCase(java.util.Locale.ROOT).endsWith(format.suffix)
                    ? archiveName : archiveName + format.suffix;
            ArchiveManager.Level level = selectedLevel(format, levelSpinner.getSelectedItemPosition());
            String rawPassword = passwordGroup.getVisibility() == View.VISIBLE
                    ? password.getText().toString() : "";
            if (passwordGroup.getVisibility() == View.VISIBLE
                    && !rawPassword.equals(confirm.getText().toString())) {
                confirm.setError("Passwords do not match");
                return;
            }
            dialog.dismiss();
            char[] secret = rawPassword.isEmpty() ? null : rawPassword.toCharArray();
            operations.executeArchiveCreate(activity, sources, new File(destDir, outputName), format, level,
                    secret, (changed, message) -> {
                        if (listener != null) listener.onCompleted(changed, message);
                    });
        }));
        dialog.show();
    }

    public static void showExtract(Activity activity, File archive, File suggestedDestination,
                                   FileOperationManager operations, CompletionListener listener) {
        LinearLayout content = container(activity);
        EditText destination = field(activity, "Destination folder", suggestedDestination.getAbsolutePath());
        EditText password = field(activity, "ZIP password (if required)", "");
        password.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        add(content, "Extract to", destination);
        // The password input stays hidden unless the ZIP really contains encrypted entries.
        final LinearLayout passwordControls = passwordGroup(activity, "ZIP password", password);
        passwordControls.setVisibility(View.GONE);
        content.addView(passwordControls);
        TextView hint = note(activity);
        hint.setText("Existing files are never overwritten without a conflict choice.");
        content.addView(hint);
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("Extract " + archive.getName())
                .setView(content)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Extract", null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            File dir = new File(destination.getText().toString().trim());
            if (!dir.isDirectory() && !dir.mkdirs()) {
                destination.setError("Cannot create destination folder");
                return;
            }
            dialog.dismiss();
            String rawPassword = password.getText().toString();
            char[] secret = rawPassword.isEmpty() ? null : rawPassword.toCharArray();
            operations.executeArchiveExtract(activity, archive, dir, secret,
                    (changed, message) -> { if (listener != null) listener.onCompleted(changed, message); });
        }));
        dialog.show();
        revealPasswordInputIfNeeded(activity, archive, dialog, passwordControls);
    }

    public static void showTest(Activity activity, File archive, FileOperationManager operations,
                                CompletionListener listener) {
        LinearLayout content = container(activity);
        EditText password = field(activity, "ZIP password (if required)", "");
        password.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        final LinearLayout passwordControls = passwordGroup(activity, "ZIP password", password);
        passwordControls.setVisibility(View.GONE);
        content.addView(passwordControls);
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("Test archive")
                .setMessage("All archive entries will be read and checked. No files will be kept.")
                .setView(content)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Test", null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            dialog.dismiss();
            String value = password.getText().toString();
            operations.executeArchiveTest(activity, archive, value.isEmpty() ? null : value.toCharArray(),
                    (changed, message) -> { if (listener != null) listener.onCompleted(changed, message); });
        }));
        dialog.show();
        revealPasswordInputIfNeeded(activity, archive, dialog, passwordControls);
    }

    /**
     * Looks inside the archive off the UI thread and shows the password input only when it is a ZIP with
     * encrypted entries. The confirm button waits for the answer (normally a few milliseconds), so a
     * password-protected ZIP can never be started before its password field exists.
     */
    private static void revealPasswordInputIfNeeded(final Activity activity, final File archive,
                                                    final AlertDialog dialog, final View passwordControls) {
        if (ArchiveFormatDetector.detect(archive) != ArchiveFormatDetector.Format.ZIP) return;
        final Button confirm = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        if (confirm != null) confirm.setEnabled(false);
        checkPasswordNeeded(activity, archive, needed -> {
            if (!dialog.isShowing()) return;
            passwordControls.setVisibility(needed ? View.VISIBLE : View.GONE);
            if (confirm != null) confirm.setEnabled(true);
        });
    }

    private static void checkPasswordNeeded(final Activity activity, final File archive,
                                            final Consumer<Boolean> onResult) {
        Thread checker = new Thread(() -> {
            boolean needed = false;
            try {
                needed = ArchiveManager.isPasswordProtected(archive);
            } catch (Throwable ignored) {
                // Treat an unexpected failure as "no password": the operation itself reports real problems.
            }
            final boolean result = needed;
            activity.runOnUiThread(() -> onResult.accept(result));
        }, "archive-password-check");
        checker.setDaemon(true);
        checker.start();
    }

    private static LinearLayout container(Activity activity) {
        LinearLayout layout = new LinearLayout(activity);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(24, 12, 24, 8);
        return layout;
    }

    private static EditText field(Activity activity, String hint, String value) {
        EditText edit = new EditText(activity);
        edit.setSingleLine(true);
        edit.setHint(hint);
        edit.setText(value);
        edit.setTextColor(PRIMARY);
        edit.setHintTextColor(SECONDARY);
        return edit;
    }

    private static Spinner spinner(Activity activity, List<String> choices) {
        Spinner spinner = new Spinner(activity);
        spinner.setAdapter(adapter(activity, choices));
        return spinner;
    }

    private static ArrayAdapter<String> adapter(Activity activity, List<String> choices) {
        ArrayAdapter<String> adapter = new ArrayAdapter<>(activity,
                android.R.layout.simple_spinner_item, choices);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        return adapter;
    }

    private static ArchiveManager.Level selectedLevel(ArchiveFormatDetector.Format format, int index) {
        if (format == ArchiveFormatDetector.Format.BZIP2 || format == ArchiveFormatDetector.Format.XZ) {
            ArchiveManager.Level[] compressedLevels = {
                    ArchiveManager.Level.FAST, ArchiveManager.Level.NORMAL, ArchiveManager.Level.MAXIMUM
            };
            return compressedLevels[Math.max(0, Math.min(index, compressedLevels.length - 1))];
        }
        if (format == ArchiveFormatDetector.Format.ZIP) {
            return ArchiveManager.Level.values()[Math.max(0,
                    Math.min(index, ArchiveManager.Level.values().length - 1))];
        }
        return ArchiveManager.Level.NORMAL;
    }

    private static TextView note(Activity activity) {
        TextView view = new TextView(activity);
        view.setTextColor(SECONDARY);
        view.setTextSize(12);
        view.setPadding(0, 8, 0, 4);
        return view;
    }

    private static LinearLayout passwordGroup(Activity activity, String label, EditText password) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.addView(password, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView toggle = new TextView(activity);
        toggle.setText("Show");
        toggle.setTextColor(ACCENT);
        toggle.setPadding(12, 8, 4, 8);
        toggle.setContentDescription("Show or hide password");
        toggle.setOnClickListener(v -> {
            boolean currentlyHidden = password.getTransformationMethod() instanceof PasswordTransformationMethod;
            password.setTransformationMethod(currentlyHidden
                    ? HideReturnsTransformationMethod.getInstance()
                    : PasswordTransformationMethod.getInstance());
            password.setSelection(password.getText().length());
            toggle.setText(currentlyHidden ? "Hide" : "Show");
        });
        row.addView(toggle);
        return fieldGroup(activity, label, row);
    }

    private static LinearLayout fieldGroup(Activity activity, String label, View field) {
        LinearLayout group = new LinearLayout(activity);
        group.setOrientation(LinearLayout.VERTICAL);
        add(group, label, field);
        return group;
    }

    private static void add(LinearLayout parent, String label, View field) {
        TextView title = new TextView(parent.getContext());
        title.setText(label);
        title.setTextColor(ACCENT);
        title.setTextSize(12);
        title.setPadding(0, 10, 0, 0);
        parent.addView(title);
        parent.addView(field);
    }

    private static String commonParent(List<File> files) {
        if (files != null && !files.isEmpty() && files.get(0).getParentFile() != null) {
            return files.get(0).getParentFile().getAbsolutePath();
        }
        return "";
    }

    private static String defaultArchiveName(List<File> files) {
        if (files == null || files.isEmpty()) return "Archive";
        if (files.size() == 1) return files.get(0).getName();
        return files.get(0).getName() + " and " + (files.size() - 1) + " more";
    }
}
