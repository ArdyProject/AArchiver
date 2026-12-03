package com.aarchiver.ar.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.aarchiver.ar.R;
import com.aarchiver.ar.fs.FileCreation;
import com.aarchiver.ar.fs.FileNavigation;
import com.google.android.material.button.MaterialButton;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Lets the user pick a destination folder in shared storage (used for "Extract To…"). It follows the
 * Move To picker of Phase 2: browse folders, go to the parent folder, create a new folder, confirm.
 */
public final class FolderPickerDialog {

    public interface Callback {
        void onFolderChosen(File folder);
    }

    private FolderPickerDialog() {}

    public static void show(final Activity activity, File startFolder, final Callback callback) {
        if (activity.isFinishing() || activity.isDestroyed()) return;

        View dialogView = LayoutInflater.from(activity).inflate(R.layout.dialog_folder_picker, null);
        final TextView tvCurrent = dialogView.findViewById(R.id.tv_picker_current_path);
        final View rowParent = dialogView.findViewById(R.id.row_picker_parent);
        RecyclerView rvFolders = dialogView.findViewById(R.id.rv_picker_folders);
        final TextView tvNone = dialogView.findViewById(R.id.tv_picker_no_subfolders);
        ImageButton btnNewFolder = dialogView.findViewById(R.id.btn_picker_new_folder);
        MaterialButton btnCancel = dialogView.findViewById(R.id.btn_picker_cancel);
        MaterialButton btnConfirm = dialogView.findViewById(R.id.btn_picker_confirm);

        File initial = startFolder;
        if (initial == null || !initial.isDirectory()
                || !initial.getAbsolutePath().startsWith(FileNavigation.ROOT_PATH)) {
            initial = new File(FileNavigation.ROOT_PATH);
        }
        final File[] browsed = new File[]{initial};

        final AlertDialog dialog = new AlertDialog.Builder(activity).setView(dialogView).create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        final FolderPickerAdapter[] adapterHolder = new FolderPickerAdapter[1];
        final Runnable refresh = () -> {
            File current = browsed[0];
            tvCurrent.setText(current.getAbsolutePath());
            boolean atRoot = FileNavigation.ROOT_PATH.equals(current.getAbsolutePath());
            rowParent.setVisibility(atRoot ? View.GONE : View.VISIBLE);

            List<File> subFolders = new ArrayList<>();
            File[] children = current.listFiles();
            if (children != null) {
                Arrays.sort(children, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
                for (File child : children) {
                    if (child.isDirectory() && child.canRead()) subFolders.add(child);
                }
            }
            adapterHolder[0].submitFolders(subFolders);
            tvNone.setVisibility(subFolders.isEmpty() ? View.VISIBLE : View.GONE);
        };

        adapterHolder[0] = new FolderPickerAdapter(activity, null, new FolderPickerAdapter.OnFolderSelectedListener() {
            @Override
            public void onFolderTapped(File folder) {
                browsed[0] = folder;
                refresh.run();
            }

            @Override
            public void onBlockedFolderTapped(File folder) {
                // Nothing is blocked when picking an extraction destination.
            }
        });
        rvFolders.setLayoutManager(new LinearLayoutManager(activity));
        rvFolders.setAdapter(adapterHolder[0]);

        rowParent.setOnClickListener(v -> {
            File parent = browsed[0].getParentFile();
            if (parent != null && parent.getAbsolutePath().length() >= FileNavigation.ROOT_PATH.length()) {
                browsed[0] = parent;
            } else {
                browsed[0] = new File(FileNavigation.ROOT_PATH);
            }
            refresh.run();
        });

        btnNewFolder.setOnClickListener(v -> showCreateFolder(activity, browsed[0], refresh));
        btnCancel.setOnClickListener(v -> dialog.dismiss());
        btnConfirm.setOnClickListener(v -> {
            File chosen = browsed[0];
            if (!chosen.isDirectory() || !chosen.canWrite()) {
                Toast.makeText(activity, R.string.archive_destination_not_writable, Toast.LENGTH_SHORT).show();
                return;
            }
            dialog.dismiss();
            callback.onFolderChosen(chosen);
        });

        refresh.run();
        dialog.show();
    }

    private static void showCreateFolder(final Activity activity, final File parentDir, final Runnable onCreated) {
        View view = LayoutInflater.from(activity).inflate(R.layout.dialog_input, null);
        TextView tvTitle = view.findViewById(R.id.tv_dialog_input_title);
        final EditText etInput = view.findViewById(R.id.et_dialog_input);
        final TextView tvError = view.findViewById(R.id.tv_dialog_input_error);
        MaterialButton btnCancel = view.findViewById(R.id.btn_dialog_cancel);
        MaterialButton btnConfirm = view.findViewById(R.id.btn_dialog_confirm);

        tvTitle.setText(R.string.create_folder);
        etInput.setHint(R.string.hint_folder_name);

        final AlertDialog dialog = new AlertDialog.Builder(activity).setView(view).create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        btnCancel.setOnClickListener(v -> dialog.dismiss());
        btnConfirm.setOnClickListener(v -> {
            FileCreation.OperationResult result = FileCreation.createFolder(
                    parentDir.getAbsolutePath(), etInput.getText().toString());
            if (result.success) {
                dialog.dismiss();
                Toast.makeText(activity, result.message, Toast.LENGTH_SHORT).show();
                onCreated.run();
            } else {
                tvError.setText(result.message);
                tvError.setVisibility(View.VISIBLE);
            }
        });

        dialog.show();
        etInput.requestFocus();
    }
}
