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
import com.aarchiver.ar.fs.FileMoveManager;
import com.aarchiver.ar.fs.FileNavigation;
import com.google.android.material.button.MaterialButton;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Interactive destination folder browser dialog for the Move To operation.
 */
public class MoveToDialog {

    public interface OnDestinationConfirmedListener {
        void onDestinationSelected(File destinationDir);
    }

    public static void show(
            Activity activity,
            String initialPath,
            List<String> sourcePaths,
            OnDestinationConfirmedListener listener) {

        View view = LayoutInflater.from(activity).inflate(R.layout.dialog_move_to, null);
        TextView tvTitle = view.findViewById(R.id.tv_move_title);
        ImageButton btnUp = view.findViewById(R.id.btn_move_up);
        TextView tvCurrentPath = view.findViewById(R.id.tv_move_current_path);
        ImageButton btnNewFolder = view.findViewById(R.id.btn_move_new_folder);
        RecyclerView rvFolders = view.findViewById(R.id.rv_move_folders);
        TextView tvEmpty = view.findViewById(R.id.tv_move_empty_folders);
        TextView tvValidation = view.findViewById(R.id.tv_move_validation);
        MaterialButton btnCancel = view.findViewById(R.id.btn_move_cancel);
        MaterialButton btnConfirm = view.findViewById(R.id.btn_move_confirm);

        int count = sourcePaths.size();
        tvTitle.setText(count == 1
                ? activity.getString(R.string.move_to_title_single)
                : activity.getString(R.string.move_to_title_multi, count));

        final File[] currentDirHolder = new File[]{
                new File(initialPath != null ? initialPath : FileNavigation.ROOT_PATH)
        };

        rvFolders.setLayoutManager(new LinearLayoutManager(activity));
        final MoveFolderAdapter[] adapterHolder = new MoveFolderAdapter[1];

        Runnable refreshFolderBrowser = () -> {
            File dir = currentDirHolder[0];
            tvCurrentPath.setText(dir.getAbsolutePath());

            boolean atRoot = FileNavigation.ROOT_PATH.equals(dir.getAbsolutePath())
                    || dir.getAbsolutePath().length() <= FileNavigation.ROOT_PATH.length();
            btnUp.setEnabled(!atRoot);
            btnUp.setAlpha(atRoot ? 0.35f : 1.0f);

            List<File> subDirs = new ArrayList<>();
            File[] children = dir.listFiles();
            if (children != null) {
                for (File child : children) {
                    if (child != null && child.isDirectory() && child.canRead()) {
                        subDirs.add(child);
                    }
                }
            }
            Collections.sort(subDirs, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
            adapterHolder[0].submitFolders(subDirs);
            tvEmpty.setVisibility(subDirs.isEmpty() ? View.VISIBLE : View.GONE);

            String validationError = FileMoveManager.validateDestination(sourcePaths, dir);
            if (validationError != null) {
                tvValidation.setText(validationError);
                tvValidation.setVisibility(View.VISIBLE);
                btnConfirm.setEnabled(false);
                btnConfirm.setAlpha(0.45f);
            } else {
                tvValidation.setVisibility(View.GONE);
                btnConfirm.setEnabled(true);
                btnConfirm.setAlpha(1.0f);
            }
        };

        adapterHolder[0] = new MoveFolderAdapter(folder -> {
            currentDirHolder[0] = folder;
            refreshFolderBrowser.run();
        });
        rvFolders.setAdapter(adapterHolder[0]);

        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setView(view)
                .create();

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        btnUp.setOnClickListener(v -> {
            File current = currentDirHolder[0];
            File parent = current.getParentFile();
            if (parent != null && parent.getAbsolutePath().length() >= FileNavigation.ROOT_PATH.length()) {
                currentDirHolder[0] = parent;
                refreshFolderBrowser.run();
            }
        });

        btnNewFolder.setOnClickListener(v -> {
            View inputView = LayoutInflater.from(activity).inflate(R.layout.dialog_input, null);
            TextView inputTitle = inputView.findViewById(R.id.tv_dialog_input_title);
            EditText etInput = inputView.findViewById(R.id.et_dialog_input);
            TextView tvError = inputView.findViewById(R.id.tv_dialog_input_error);
            MaterialButton inputCancel = inputView.findViewById(R.id.btn_dialog_cancel);
            MaterialButton inputConfirm = inputView.findViewById(R.id.btn_dialog_confirm);

            inputTitle.setText(R.string.create_folder);
            etInput.setHint(R.string.hint_folder_name);

            AlertDialog createDialog = new AlertDialog.Builder(activity)
                    .setView(inputView)
                    .create();
            if (createDialog.getWindow() != null) {
                createDialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            }

            inputCancel.setOnClickListener(cv -> createDialog.dismiss());
            inputConfirm.setOnClickListener(cv -> {
                FileCreation.OperationResult res = FileCreation.createFolder(
                        currentDirHolder[0].getAbsolutePath(),
                        etInput.getText().toString()
                );
                if (res.success) {
                    createDialog.dismiss();
                    Toast.makeText(activity, res.message, Toast.LENGTH_SHORT).show();
                    refreshFolderBrowser.run();
                } else {
                    tvError.setText(res.message);
                    tvError.setVisibility(View.VISIBLE);
                }
            });
            createDialog.show();
        });

        btnCancel.setOnClickListener(v -> dialog.dismiss());
        btnConfirm.setOnClickListener(v -> {
            dialog.dismiss();
            if (listener != null) {
                listener.onDestinationSelected(currentDirHolder[0]);
            }
        });

        refreshFolderBrowser.run();
        dialog.show();
    }
}
