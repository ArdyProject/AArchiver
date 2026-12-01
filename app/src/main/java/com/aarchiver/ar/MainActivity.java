package com.aarchiver.ar;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.format.Formatter;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.aarchiver.ar.fs.FileClipboardManager;
import com.aarchiver.ar.fs.FileCopyManager.OperationSummary;
import com.aarchiver.ar.fs.FileCreation;
import com.aarchiver.ar.fs.FileManager;
import com.aarchiver.ar.fs.FileNavigation;
import com.aarchiver.ar.fs.FileOperationManager;
import com.aarchiver.ar.fs.FileProperties;
import com.aarchiver.ar.fs.FileRenameManager;
import com.aarchiver.ar.fs.FileShareManager;
import com.aarchiver.ar.fs.SelectionManager;
import com.aarchiver.ar.model.FileItem;
import com.aarchiver.ar.system.RamInfo;
import com.aarchiver.ar.system.StorageInfo;
import com.aarchiver.ar.ui.BreadcrumbAdapter;
import com.aarchiver.ar.ui.FileAdapter;
import com.aarchiver.ar.ui.MoveToDialog;
import com.aarchiver.ar.util.PermissionManager;
import com.aarchiver.ar.util.PreferencesManager;
import com.aarchiver.ar.util.PreferencesManager.SortMode;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.floatingactionbutton.FloatingActionButton;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Main screen of AArchiver (Phase 2).
 * Integrates Phase 1 core browsing/telemetry with multi-selection, contextual action toolbar,
 * Copy/Cut/Paste clipboard, Move To folder picker, recursive Delete, Rename with extension
 * preservation, native FileProvider Share, and enhanced Properties with recursive folder stats.
 */
public class MainActivity extends AppCompatActivity implements
        FileAdapter.OnItemInteractionListener,
        BreadcrumbAdapter.OnBreadcrumbClickListener,
        SelectionManager.OnSelectionStateListener,
        FileClipboardManager.OnClipboardChangeListener {

    private FileManager fileManager;
    private FileNavigation fileNavigation;
    private PreferencesManager preferencesManager;
    private SelectionManager selectionManager;
    private FileOperationManager fileOperationManager;

    private MaterialToolbar toolbarMain;
    private LinearLayout layoutSelectionBar;
    private TextView tvSelectionCount;

    private LinearLayout layoutClipboardBar;
    private TextView tvClipboardStatus;

    private RecyclerView rvBreadcrumbs;
    private BreadcrumbAdapter breadcrumbAdapter;

    private ProgressBar pbStorage;
    private TextView tvStoragePercent;
    private TextView tvStorageUsedTotal;
    private TextView tvStorageAvailable;

    private ProgressBar pbRam;
    private TextView tvRamPercent;
    private TextView tvRamUsedTotal;
    private TextView tvRamAvailable;

    private TextView tvCurrentPath;
    private RecyclerView rvFiles;
    private FileAdapter fileAdapter;

    private ProgressBar pbLoading;
    private LinearLayout layoutEmptyState;
    private LinearLayout layoutPermissionState;
    private LinearLayout layoutInaccessibleState;
    private FloatingActionButton fabCreate;

    private ActivityResultLauncher<Intent> allFilesPermissionLauncher;
    private ActivityResultLauncher<String[]> legacyPermissionLauncher;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        fileManager = new FileManager();
        fileNavigation = new FileNavigation();
        preferencesManager = new PreferencesManager(this);
        selectionManager = new SelectionManager(this);
        fileOperationManager = new FileOperationManager();

        FileClipboardManager.getInstance().setListener(this);

        initPermissionLaunchers();
        initViews();
        setupBackNavigation();
        updateClipboardBanner();
        refreshSystemMetrics();
        loadCurrentDirectory();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshSystemMetrics();
        updateClipboardBanner();
        if (PermissionManager.hasStoragePermission(this)
                && layoutPermissionState.getVisibility() == View.VISIBLE) {
            loadCurrentDirectory();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        FileClipboardManager.getInstance().setListener(null);
        if (fileManager != null) {
            fileManager.shutdown();
        }
        if (fileOperationManager != null) {
            fileOperationManager.shutdown();
        }
    }

    private void initPermissionLaunchers() {
        allFilesPermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> loadCurrentDirectory()
        );

        legacyPermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestMultiplePermissions(),
                permissions -> loadCurrentDirectory()
        );
    }

    private void initViews() {
        toolbarMain = findViewById(R.id.toolbar_main);
        toolbarMain.setOnMenuItemClickListener(this::onToolbarMenuItemClick);

        layoutSelectionBar = findViewById(R.id.layout_selection_bar);
        tvSelectionCount = findViewById(R.id.tv_selection_count);

        ImageButton btnCloseSelection = findViewById(R.id.btn_close_selection);
        ImageButton btnCopy = findViewById(R.id.btn_action_copy);
        ImageButton btnCut = findViewById(R.id.btn_action_cut);
        ImageButton btnMove = findViewById(R.id.btn_action_move);
        ImageButton btnDelete = findViewById(R.id.btn_action_delete);
        ImageButton btnShare = findViewById(R.id.btn_action_share);
        ImageButton btnMore = findViewById(R.id.btn_action_more);

        btnCloseSelection.setOnClickListener(v -> selectionManager.clearSelection());
        btnCopy.setOnClickListener(v -> handleCopySelected());
        btnCut.setOnClickListener(v -> handleCutSelected());
        btnMove.setOnClickListener(v -> handleMoveSelected());
        btnDelete.setOnClickListener(v -> handleDeleteSelected());
        btnShare.setOnClickListener(v -> handleShareSelected());
        btnMore.setOnClickListener(this::showSelectionMoreMenu);

        layoutClipboardBar = findViewById(R.id.layout_clipboard_bar);
        tvClipboardStatus = findViewById(R.id.tv_clipboard_status);
        MaterialButton btnClipboardPaste = findViewById(R.id.btn_clipboard_paste);
        ImageButton btnClipboardClear = findViewById(R.id.btn_clipboard_clear);

        btnClipboardPaste.setOnClickListener(v -> handlePasteClipboard());
        btnClipboardClear.setOnClickListener(v -> FileClipboardManager.getInstance().clear());

        rvBreadcrumbs = findViewById(R.id.rv_breadcrumbs);
        rvBreadcrumbs.setLayoutManager(
                new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
        breadcrumbAdapter = new BreadcrumbAdapter(this, this);
        rvBreadcrumbs.setAdapter(breadcrumbAdapter);

        pbStorage = findViewById(R.id.pb_storage);
        tvStoragePercent = findViewById(R.id.tv_storage_percent);
        tvStorageUsedTotal = findViewById(R.id.tv_storage_used_total);
        tvStorageAvailable = findViewById(R.id.tv_storage_available);

        pbRam = findViewById(R.id.pb_ram);
        tvRamPercent = findViewById(R.id.tv_ram_percent);
        tvRamUsedTotal = findViewById(R.id.tv_ram_used_total);
        tvRamAvailable = findViewById(R.id.tv_ram_available);

        tvCurrentPath = findViewById(R.id.tv_current_path);
        rvFiles = findViewById(R.id.rv_files);
        rvFiles.setLayoutManager(new LinearLayoutManager(this));
        fileAdapter = new FileAdapter(this, selectionManager, this);
        rvFiles.setAdapter(fileAdapter);

        pbLoading = findViewById(R.id.pb_loading);
        layoutEmptyState = findViewById(R.id.layout_empty_state);
        layoutPermissionState = findViewById(R.id.layout_permission_state);
        layoutInaccessibleState = findViewById(R.id.layout_inaccessible_state);

        MaterialButton btnGrantPermission = findViewById(R.id.btn_grant_permission);
        btnGrantPermission.setOnClickListener(v ->
                PermissionManager.requestStoragePermission(
                        this, allFilesPermissionLauncher, legacyPermissionLauncher));

        MaterialButton btnGoBackInaccessible = findViewById(R.id.btn_go_back_inaccessible);
        btnGoBackInaccessible.setOnClickListener(v -> {
            if (fileNavigation.navigateUp()) {
                loadCurrentDirectory();
            }
        });

        fabCreate = findViewById(R.id.fab_create);
        fabCreate.setOnClickListener(v -> showCreateBottomSheet());
    }

    private void setupBackNavigation() {
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (selectionManager.isSelectionMode()) {
                    selectionManager.clearSelection();
                    return;
                }
                if (fileNavigation.navigateUp()) {
                    loadCurrentDirectory();
                } else {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                }
            }
        });
    }

    private boolean onToolbarMenuItemClick(MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.action_search) {
            Toast.makeText(this, R.string.search_phase5_notice, Toast.LENGTH_SHORT).show();
            return true;
        } else if (id == R.id.action_sort) {
            showSortDialog();
            return true;
        } else if (id == R.id.action_refresh) {
            refreshSystemMetrics();
            loadCurrentDirectory();
            return true;
        }
        return false;
    }

    private void refreshSystemMetrics() {
        StorageInfo.Metrics storage =
                StorageInfo.getInternalStorageMetrics(this, FileNavigation.ROOT_PATH);
        pbStorage.setProgress(storage.usagePercent);
        tvStoragePercent.setText(storage.usagePercent + "%");
        tvStorageUsedTotal.setText(storage.formattedUsed + " / " + storage.formattedTotal);
        tvStorageAvailable.setText("Available: " + storage.formattedAvailable);

        RamInfo.Metrics ram = RamInfo.getRamMetrics(this);
        pbRam.setProgress(ram.usagePercent);
        tvRamPercent.setText(ram.usagePercent + "%");
        tvRamUsedTotal.setText(ram.formattedUsed + " / " + ram.formattedTotal);
        tvRamAvailable.setText("Available: " + ram.formattedAvailable);
    }

    private void loadCurrentDirectory() {
        String currentPath = fileNavigation.getCurrentPath();
        tvCurrentPath.setText(currentPath);

        List<FileNavigation.BreadcrumbSegment> segments =
                fileNavigation.getBreadcrumbs(getString(R.string.internal_storage_root));
        breadcrumbAdapter.submitSegments(segments);
        if (!segments.isEmpty()) {
            rvBreadcrumbs.scrollToPosition(segments.size() - 1);
        }

        if (!PermissionManager.hasStoragePermission(this)) {
            showState(State.PERMISSION_ERROR);
            return;
        }

        showState(State.LOADING);
        SortMode sortMode = preferencesManager.getSortMode();
        boolean foldersFirst = preferencesManager.isFoldersFirst();

        fileManager.loadDirectoryAsync(currentPath, sortMode, foldersFirst, result -> {
            if (!currentPath.equals(fileNavigation.getCurrentPath())) {
                return;
            }
            if (result.status == FileManager.LoadStatus.SUCCESS) {
                fileAdapter.submitList(result.items);
                if (result.items.isEmpty()) {
                    showState(State.EMPTY);
                } else {
                    showState(State.CONTENT);
                }
            } else {
                fileAdapter.submitList(new ArrayList<>());
                showState(State.INACCESSIBLE);
            }
        });
    }

    private enum State {
        LOADING,
        CONTENT,
        EMPTY,
        PERMISSION_ERROR,
        INACCESSIBLE
    }

    private void showState(State state) {
        pbLoading.setVisibility(state == State.LOADING ? View.VISIBLE : View.GONE);
        rvFiles.setVisibility(state == State.CONTENT ? View.VISIBLE : View.GONE);
        layoutEmptyState.setVisibility(state == State.EMPTY ? View.VISIBLE : View.GONE);
        layoutPermissionState.setVisibility(state == State.PERMISSION_ERROR ? View.VISIBLE : View.GONE);
        layoutInaccessibleState.setVisibility(state == State.INACCESSIBLE ? View.VISIBLE : View.GONE);
        fabCreate.setVisibility(
                (state == State.CONTENT || state == State.EMPTY) ? View.VISIBLE : View.GONE);
    }

    // =========================================================================
    // FileAdapter, SelectionManager & Clipboard Callbacks
    // =========================================================================

    @Override
    public void onItemClick(FileItem item) {
        if (selectionManager.isSelectionMode()) {
            selectionManager.toggleSelection(item);
            fileAdapter.notifyDataSetChanged();
            return;
        }

        if (item.isDirectory()) {
            fileNavigation.navigateTo(item.getPath());
            loadCurrentDirectory();
        } else {
            showFileActionBottomSheet(item);
        }
    }

    @Override
    public void onItemLongClick(FileItem item) {
        if (!selectionManager.isSelectionMode()) {
            selectionManager.enterSelection(item);
        } else {
            selectionManager.toggleSelection(item);
        }
        fileAdapter.notifyDataSetChanged();
    }

    @Override
    public void onSelectionChanged(int selectedCount, boolean inSelectionMode) {
        if (inSelectionMode) {
            toolbarMain.setVisibility(View.GONE);
            layoutSelectionBar.setVisibility(View.VISIBLE);
            tvSelectionCount.setText(getString(R.string.selected_count, selectedCount));
        } else {
            layoutSelectionBar.setVisibility(View.GONE);
            toolbarMain.setVisibility(View.VISIBLE);
        }
        if (fileAdapter != null) {
            fileAdapter.notifyDataSetChanged();
        }
    }

    @Override
    public void onClipboardChanged() {
        updateClipboardBanner();
        if (fileAdapter != null) {
            fileAdapter.notifyDataSetChanged();
        }
    }

    private void updateClipboardBanner() {
        if (layoutClipboardBar == null) return;
        FileClipboardManager clipboard = FileClipboardManager.getInstance();
        if (!clipboard.hasItems()) {
            layoutClipboardBar.setVisibility(View.GONE);
            return;
        }
        int count = clipboard.getItemCount();
        FileClipboardManager.Mode mode = clipboard.getMode();
        if (mode == FileClipboardManager.Mode.COPY) {
            tvClipboardStatus.setText(count == 1
                    ? getString(R.string.clipboard_copied_single)
                    : getString(R.string.clipboard_copied_multi, count));
        } else {
            tvClipboardStatus.setText(count == 1
                    ? getString(R.string.clipboard_cut_single)
                    : getString(R.string.clipboard_cut_multi, count));
        }
        layoutClipboardBar.setVisibility(View.VISIBLE);
    }

    // =========================================================================
    // Breadcrumb Navigation Callback
    // =========================================================================

    @Override
    public void onBreadcrumbClick(FileNavigation.BreadcrumbSegment segment) {
        if (selectionManager.isSelectionMode()) {
            selectionManager.clearSelection();
        }
        if (!segment.fullPath.equals(fileNavigation.getCurrentPath())) {
            fileNavigation.navigateTo(segment.fullPath);
            loadCurrentDirectory();
        }
    }

    // =========================================================================
    // Contextual Selection Toolbar Operations (Copy, Cut, Move, Delete, Share, More)
    // =========================================================================

    private void handleCopySelected() {
        List<String> paths = selectionManager.getSelectedPaths();
        if (paths.isEmpty()) return;
        FileClipboardManager.getInstance().copy(paths);
        selectionManager.clearSelection();
        Toast.makeText(
                this,
                paths.size() == 1
                        ? "1 item copied to clipboard"
                        : paths.size() + " items copied to clipboard",
                Toast.LENGTH_SHORT
        ).show();
    }

    private void handleCutSelected() {
        List<String> paths = selectionManager.getSelectedPaths();
        if (paths.isEmpty()) return;
        FileClipboardManager.getInstance().cut(paths);
        selectionManager.clearSelection();
        Toast.makeText(
                this,
                paths.size() == 1
                        ? "1 item cut to clipboard"
                        : paths.size() + " items cut to clipboard",
                Toast.LENGTH_SHORT
        ).show();
    }

    private void handlePasteClipboard() {
        FileClipboardManager clipboard = FileClipboardManager.getInstance();
        if (!clipboard.hasItems()) return;

        List<String> sourcePaths = clipboard.getSourcePaths();
        FileClipboardManager.Mode mode = clipboard.getMode();
        File destDir = new File(fileNavigation.getCurrentPath());

        if (mode == FileClipboardManager.Mode.COPY) {
            fileOperationManager.executeCopy(this, sourcePaths, destDir, summary -> {
                showOperationSummaryFeedback("Copied", summary);
                refreshSystemMetrics();
                loadCurrentDirectory();
            });
        } else if (mode == FileClipboardManager.Mode.CUT) {
            fileOperationManager.executeMove(this, sourcePaths, destDir, summary -> {
                if (!summary.cancelled && summary.failedCount == 0 && summary.errorMessage == null) {
                    FileClipboardManager.getInstance().clear();
                }
                showOperationSummaryFeedback("Moved", summary);
                refreshSystemMetrics();
                loadCurrentDirectory();
            });
        }
    }

    private void handleMoveSelected() {
        List<String> paths = selectionManager.getSelectedPaths();
        if (paths.isEmpty()) return;

        MoveToDialog.show(this, fileNavigation.getCurrentPath(), paths, destinationDir -> {
            selectionManager.clearSelection();
            fileOperationManager.executeMove(this, paths, destinationDir, summary -> {
                showOperationSummaryFeedback("Moved", summary);
                refreshSystemMetrics();
                loadCurrentDirectory();
            });
        });
    }

    private void handleDeleteSelected() {
        List<FileItem> selectedItems = selectionManager.getSelectedItems(fileAdapter.getCurrentItems());
        if (selectedItems.isEmpty()) return;

        View view = LayoutInflater.from(this).inflate(R.layout.dialog_confirm_delete, null);
        TextView tvTitle = view.findViewById(R.id.tv_delete_title);
        TextView tvItemsList = view.findViewById(R.id.tv_delete_items_list);
        MaterialButton btnCancel = view.findViewById(R.id.btn_delete_cancel);
        MaterialButton btnConfirm = view.findViewById(R.id.btn_delete_confirm);

        int count = selectedItems.size();
        tvTitle.setText(count == 1
                ? getString(R.string.delete_confirm_single, selectedItems.get(0).getName())
                : getString(R.string.delete_confirm_multi, count));

        StringBuilder sb = new StringBuilder();
        int maxPreview = Math.min(count, 10);
        for (int i = 0; i < maxPreview; i++) {
            FileItem item = selectedItems.get(i);
            sb.append("• ").append(item.getName());
            if (item.isDirectory()) {
                sb.append(" (Folder)");
            }
            if (i < maxPreview - 1) {
                sb.append("
");
            }
        }
        if (count > maxPreview) {
            sb.append("
…and ").append(count - maxPreview).append(" more");
        }
        tvItemsList.setText(sb.toString());

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(view)
                .create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        btnCancel.setOnClickListener(v -> dialog.dismiss());
        btnConfirm.setOnClickListener(v -> {
            dialog.dismiss();
            List<String> targetPaths = selectionManager.getSelectedPaths();
            selectionManager.clearSelection();

            // Clear clipboard if deleted paths overlap with clipboard
            FileClipboardManager clipboard = FileClipboardManager.getInstance();
            if (clipboard.hasItems()) {
                for (String p : targetPaths) {
                    if (clipboard.getSourcePaths().contains(p)) {
                        clipboard.clear();
                        break;
                    }
                }
            }

            fileOperationManager.executeDelete(this, targetPaths, summary -> {
                showOperationSummaryFeedback("Deleted", summary);
                refreshSystemMetrics();
                loadCurrentDirectory();
            });
        });

        dialog.show();
    }

    private void handleShareSelected() {
        List<FileItem> selectedItems = selectionManager.getSelectedItems(fileAdapter.getCurrentItems());
        if (selectedItems.isEmpty()) return;
        FileShareManager.shareSelection(this, selectedItems);
    }

    private void showSelectionMoreMenu(View anchor) {
        PopupMenu popup = new PopupMenu(this, anchor);
        popup.getMenuInflater().inflate(R.menu.menu_selection_more, popup.getMenu());

        int count = selectionManager.getSelectedCount();
        MenuItem renameItem = popup.getMenu().findItem(R.id.action_sel_rename);
        if (renameItem != null) {
            renameItem.setVisible(count == 1);
            renameItem.setEnabled(count == 1);
        }

        popup.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if (id == R.id.action_sel_rename) {
                List<FileItem> selected = selectionManager.getSelectedItems(fileAdapter.getCurrentItems());
                if (selected.size() == 1) {
                    showRenameDialog(selected.get(0));
                }
                return true;
            } else if (id == R.id.action_sel_properties) {
                List<FileItem> selected = selectionManager.getSelectedItems(fileAdapter.getCurrentItems());
                if (selected.size() == 1) {
                    showPropertiesDialog(selected.get(0));
                } else if (selected.size() > 1) {
                    showMultiPropertiesDialog(selected);
                }
                return true;
            } else if (id == R.id.action_sel_select_all) {
                selectionManager.selectAll(fileAdapter.getCurrentItems());
                return true;
            } else if (id == R.id.action_sel_deselect_all) {
                selectionManager.deselectAll();
                return true;
            }
            return false;
        });

        popup.show();
    }

    private void showOperationSummaryFeedback(String actionVerb, OperationSummary summary) {
        if (summary == null) return;
        if (summary.errorMessage != null) {
            new AlertDialog.Builder(this)
                    .setTitle(R.string.app_name)
                    .setMessage(summary.errorMessage)
                    .setPositiveButton(R.string.btn_ok, null)
                    .show();
            return;
        }
        if (summary.cancelled) {
            Toast.makeText(
                    this,
                    actionVerb + " cancelled (" + summary.successCount + " completed)",
                    Toast.LENGTH_SHORT
            ).show();
            return;
        }

        StringBuilder msg = new StringBuilder();
        msg.append(actionVerb).append(" ").append(summary.successCount).append(" item");
        if (summary.successCount != 1) msg.append("s");
        if (summary.skippedCount > 0) {
            msg.append(", ").append(summary.skippedCount).append(" skipped");
        }
        if (summary.failedCount > 0) {
            msg.append(", ").append(summary.failedCount).append(" failed");
        }
        Toast.makeText(this, msg.toString(), Toast.LENGTH_SHORT).show();
    }

    // =========================================================================
    // Rename Dialog (with Default Extension Preservation)
    // =========================================================================

    private void showRenameDialog(FileItem item) {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_rename, null);
        TextView tvSubtitle = view.findViewById(R.id.tv_rename_subtitle);
        EditText etInput = view.findViewById(R.id.et_rename_input);
        TextView tvExtSuffix = view.findViewById(R.id.tv_rename_ext_suffix);
        CheckBox cbEditExtension = view.findViewById(R.id.cb_edit_extension);
        TextView tvError = view.findViewById(R.id.tv_rename_error);
        MaterialButton btnCancel = view.findViewById(R.id.btn_rename_cancel);
        MaterialButton btnConfirm = view.findViewById(R.id.btn_rename_confirm);

        final String originalName = item.getName();
        final boolean isFileWithExt = !item.isDirectory() && !item.getExtension().isEmpty();
        final String dotExtension = isFileWithExt ? "." + item.getExtension() : "";
        final String baseNameWithoutExt = isFileWithExt
                ? originalName.substring(0, originalName.length() - dotExtension.length())
                : originalName;

        tvSubtitle.setText(item.isDirectory() ? "Folder" : "File (" + originalName + ")");

        if (isFileWithExt) {
            etInput.setText(baseNameWithoutExt);
            etInput.selectAll();
            tvExtSuffix.setText(dotExtension);
            tvExtSuffix.setVisibility(View.VISIBLE);
            cbEditExtension.setVisibility(View.VISIBLE);
            cbEditExtension.setChecked(false);

            cbEditExtension.setOnCheckedChangeListener((buttonView, isChecked) -> {
                tvError.setVisibility(View.GONE);
                String currentText = etInput.getText().toString();
                if (isChecked) {
                    tvExtSuffix.setVisibility(View.GONE);
                    if (!currentText.endsWith(dotExtension)) {
                        etInput.setText(currentText + dotExtension);
                    }
                    etInput.setSelection(etInput.getText().length());
                } else {
                    tvExtSuffix.setVisibility(View.VISIBLE);
                    if (currentText.endsWith(dotExtension)
                            && currentText.length() > dotExtension.length()) {
                        etInput.setText(currentText.substring(
                                0, currentText.length() - dotExtension.length()));
                    }
                    etInput.setSelection(etInput.getText().length());
                }
            });
        } else {
            etInput.setText(originalName);
            etInput.selectAll();
            tvExtSuffix.setVisibility(View.GONE);
            cbEditExtension.setVisibility(View.GONE);
        }

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(view)
                .create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        btnCancel.setOnClickListener(v -> dialog.dismiss());
        btnConfirm.setOnClickListener(v -> {
            String rawEntered = etInput.getText().toString().trim();
            final String candidateName;
            if (isFileWithExt && !cbEditExtension.isChecked()) {
                if (rawEntered.isEmpty()) {
                    tvError.setText("Name cannot be empty");
                    tvError.setVisibility(View.VISIBLE);
                    return;
                }
                candidateName = rawEntered + dotExtension;
            } else {
                candidateName = rawEntered;
            }

            File sourceFile = item.toFile();
            FileRenameManager.RenameResult result =
                    FileRenameManager.rename(sourceFile, candidateName, false);

            if (result.success) {
                dialog.dismiss();
                selectionManager.clearSelection();
                Toast.makeText(this, result.message, Toast.LENGTH_SHORT).show();
                loadCurrentDirectory();
            } else if (result.requiresOverwriteConfirmation) {
                new AlertDialog.Builder(this)
                        .setTitle(R.string.rename_overwrite_title)
                        .setMessage(getString(R.string.rename_overwrite_message, candidateName))
                        .setNegativeButton(R.string.btn_cancel, null)
                        .setPositiveButton(R.string.btn_replace, (d, w) -> {
                            FileRenameManager.RenameResult overwriteRes =
                                    FileRenameManager.rename(sourceFile, candidateName, true);
                            if (overwriteRes.success) {
                                dialog.dismiss();
                                selectionManager.clearSelection();
                                Toast.makeText(this, overwriteRes.message, Toast.LENGTH_SHORT).show();
                                refreshSystemMetrics();
                                loadCurrentDirectory();
                            } else {
                                tvError.setText(overwriteRes.message);
                                tvError.setVisibility(View.VISIBLE);
                            }
                        })
                        .show();
            } else {
                tvError.setText(result.message);
                tvError.setVisibility(View.VISIBLE);
            }
        });

        dialog.show();
        etInput.requestFocus();
    }

    // =========================================================================
    // Single-Tap Regular File Contextual Bottom Sheet (Open & Properties)
    // =========================================================================

    private void showFileActionBottomSheet(FileItem item) {
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        View sheetView = LayoutInflater.from(this)
                .inflate(R.layout.bottom_sheet_file_actions, null);

        ImageView ivIcon = sheetView.findViewById(R.id.iv_sheet_file_icon);
        TextView tvName = sheetView.findViewById(R.id.tv_sheet_file_name);
        TextView tvMeta = sheetView.findViewById(R.id.tv_sheet_file_meta);
        View rowOpen = sheetView.findViewById(R.id.row_action_open);
        View rowProperties = sheetView.findViewById(R.id.row_action_properties);

        tvName.setText(item.getName());
        String formattedSize = Formatter.formatShortFileSize(this, item.getSizeBytes());
        String formattedDate = new SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault())
                .format(new Date(item.getLastModified()));
        tvMeta.setText(formattedSize + " • " + formattedDate);

        ivIcon.setImageResource(R.drawable.ic_file_generic);

        rowOpen.setOnClickListener(v -> {
            dialog.dismiss();
            openFileWithExternalApp(item);
        });

        rowProperties.setOnClickListener(v -> {
            dialog.dismiss();
            showPropertiesDialog(item);
        });

        dialog.setContentView(sheetView);
        dialog.show();
    }

    private void openFileWithExternalApp(FileItem item) {
        try {
            Uri uri = FileProvider.getUriForFile(
                    this,
                    getPackageName() + ".fileprovider",
                    item.toFile()
            );
            String mimeType = FileProperties.resolveMimeType(item.getExtension());

            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, mimeType);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

            Intent chooser = Intent.createChooser(intent, getString(R.string.action_open));
            startActivity(chooser);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.no_app_to_open, Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, R.string.cannot_open_file, Toast.LENGTH_SHORT).show();
        }
    }

    private void showPropertiesDialog(FileItem item) {
        FileProperties props = FileProperties.from(this, item);
        View dialogView = LayoutInflater.from(this)
                .inflate(R.layout.dialog_properties, null);

        ((TextView) dialogView.findViewById(R.id.tv_prop_filename)).setText(props.filename);
        ((TextView) dialogView.findViewById(R.id.tv_prop_path)).setText(props.fullPath);
        ((TextView) dialogView.findViewById(R.id.tv_prop_extension)).setText(props.extension);
        ((TextView) dialogView.findViewById(R.id.tv_prop_type)).setText(props.fileType);
        ((TextView) dialogView.findViewById(R.id.tv_prop_is_dir)).setText(
                props.isDirectory ? getString(R.string.yes) : getString(R.string.no));

        TextView tvSize = dialogView.findViewById(R.id.tv_prop_size);
        tvSize.setText(props.formattedSize);

        LinearLayout layoutContentsRow = dialogView.findViewById(R.id.layout_prop_contents_row);
        TextView tvContents = dialogView.findViewById(R.id.tv_prop_contents);

        ((TextView) dialogView.findViewById(R.id.tv_prop_modified)).setText(props.lastModifiedDate);
        ((TextView) dialogView.findViewById(R.id.tv_prop_permissions)).setText(props.accessibility);

        final AtomicBoolean cancelStatsRef;
        if (item.isDirectory()) {
            layoutContentsRow.setVisibility(View.VISIBLE);
            tvContents.setText(R.string.prop_calculating);
            cancelStatsRef = FileProperties.calculateFolderStatsAsync(
                    this,
                    Collections.singletonList(item.toFile()),
                    (formattedSize, formattedContents) -> {
                        tvSize.setText(formattedSize);
                        tvContents.setText(formattedContents);
                    }
            );
        } else {
            layoutContentsRow.setVisibility(View.GONE);
            cancelStatsRef = null;
        }

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(dialogView)
                .create();

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        dialog.setOnDismissListener(d -> {
            if (cancelStatsRef != null) {
                cancelStatsRef.set(true);
            }
        });

        dialogView.findViewById(R.id.btn_prop_close).setOnClickListener(v -> dialog.dismiss());
        dialog.show();
    }

    private void showMultiPropertiesDialog(List<FileItem> items) {
        View dialogView = LayoutInflater.from(this)
                .inflate(R.layout.dialog_properties, null);

        int files = 0;
        int folders = 0;
        List<File> rawFiles = new ArrayList<>(items.size());
        for (FileItem item : items) {
            rawFiles.add(item.toFile());
            if (item.isDirectory()) folders++;
            else files++;
        }

        ((TextView) dialogView.findViewById(R.id.tv_prop_filename))
                .setText(items.size() + " selected items");
        ((TextView) dialogView.findViewById(R.id.tv_prop_path))
                .setText(fileNavigation.getCurrentPath());
        ((TextView) dialogView.findViewById(R.id.tv_prop_extension))
                .setText(R.string.prop_no_extension);
        ((TextView) dialogView.findViewById(R.id.tv_prop_type))
                .setText("Multiple Selection (" + files + " files, " + folders + " folders)");
        ((TextView) dialogView.findViewById(R.id.tv_prop_is_dir))
                .setText(folders > 0 ? getString(R.string.yes) : getString(R.string.no));

        TextView tvSize = dialogView.findViewById(R.id.tv_prop_size);
        tvSize.setText(R.string.prop_calculating);

        LinearLayout layoutContentsRow = dialogView.findViewById(R.id.layout_prop_contents_row);
        TextView tvContents = dialogView.findViewById(R.id.tv_prop_contents);
        layoutContentsRow.setVisibility(View.VISIBLE);
        tvContents.setText(R.string.prop_calculating);

        ((TextView) dialogView.findViewById(R.id.tv_prop_modified)).setText("Multiple timestamps");
        ((TextView) dialogView.findViewById(R.id.tv_prop_permissions))
                .setText(FileProperties.resolveAccessibility(new File(fileNavigation.getCurrentPath())));

        AtomicBoolean cancelStatsRef = FileProperties.calculateFolderStatsAsync(
                this,
                rawFiles,
                (formattedSize, formattedContents) -> {
                    tvSize.setText(formattedSize);
                    tvContents.setText(formattedContents);
                }
        );

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(dialogView)
                .create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
        dialog.setOnDismissListener(d -> cancelStatsRef.set(true));
        dialogView.findViewById(R.id.btn_prop_close).setOnClickListener(v -> dialog.dismiss());
        dialog.show();
    }

    // =========================================================================
    // Floating Action Button: Create Folder & Create File
    // =========================================================================

    private void showCreateBottomSheet() {
        BottomSheetDialog sheetDialog = new BottomSheetDialog(this);
        View view = LayoutInflater.from(this)
                .inflate(R.layout.bottom_sheet_fab_actions, null);

        view.findViewById(R.id.row_create_folder).setOnClickListener(v -> {
            sheetDialog.dismiss();
            showCreateInputDialog(true);
        });

        view.findViewById(R.id.row_create_file).setOnClickListener(v -> {
            sheetDialog.dismiss();
            showCreateInputDialog(false);
        });

        sheetDialog.setContentView(view);
        sheetDialog.show();
    }

    private void showCreateInputDialog(final boolean isFolder) {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_input, null);
        TextView tvTitle = view.findViewById(R.id.tv_dialog_input_title);
        EditText etInput = view.findViewById(R.id.et_dialog_input);
        TextView tvError = view.findViewById(R.id.tv_dialog_input_error);
        MaterialButton btnCancel = view.findViewById(R.id.btn_dialog_cancel);
        MaterialButton btnConfirm = view.findViewById(R.id.btn_dialog_confirm);

        tvTitle.setText(isFolder ? R.string.create_folder : R.string.create_file);
        etInput.setHint(isFolder ? R.string.hint_folder_name : R.string.hint_file_name);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(view)
                .create();

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        btnCancel.setOnClickListener(v -> dialog.dismiss());
        btnConfirm.setOnClickListener(v -> {
            String rawInput = etInput.getText().toString();
            String currentPath = fileNavigation.getCurrentPath();

            FileCreation.OperationResult opResult = isFolder
                    ? FileCreation.createFolder(currentPath, rawInput)
                    : FileCreation.createFile(currentPath, rawInput);

            if (opResult.success) {
                dialog.dismiss();
                Toast.makeText(this, opResult.message, Toast.LENGTH_SHORT).show();
                refreshSystemMetrics();
                loadCurrentDirectory();
            } else {
                tvError.setText(opResult.message);
                tvError.setVisibility(View.VISIBLE);
            }
        });

        dialog.show();
        etInput.requestFocus();
    }

    // =========================================================================
    // File Sorting Dialog (Persisted via SharedPreferences)
    // =========================================================================

    private void showSortDialog() {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_sort, null);
        RadioGroup rgSort = view.findViewById(R.id.rg_sort_options);
        CheckBox cbFoldersFirst = view.findViewById(R.id.cb_folders_first);

        SortMode currentMode = preferencesManager.getSortMode();
        boolean currentFoldersFirst = preferencesManager.isFoldersFirst();

        cbFoldersFirst.setChecked(currentFoldersFirst);
        switch (currentMode) {
            case NAME_ZA:
                rgSort.check(R.id.rb_sort_name_za);
                break;
            case LARGEST_FIRST:
                rgSort.check(R.id.rb_sort_largest);
                break;
            case SMALLEST_FIRST:
                rgSort.check(R.id.rb_sort_smallest);
                break;
            case NEWEST_FIRST:
                rgSort.check(R.id.rb_sort_newest);
                break;
            case OLDEST_FIRST:
                rgSort.check(R.id.rb_sort_oldest);
                break;
            case NAME_AZ:
            default:
                rgSort.check(R.id.rb_sort_name_az);
                break;
        }

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(view)
                .create();

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        rgSort.setOnCheckedChangeListener((group, checkedId) -> {
            SortMode selectedMode = SortMode.NAME_AZ;
            if (checkedId == R.id.rb_sort_name_za) {
                selectedMode = SortMode.NAME_ZA;
            } else if (checkedId == R.id.rb_sort_largest) {
                selectedMode = SortMode.LARGEST_FIRST;
            } else if (checkedId == R.id.rb_sort_smallest) {
                selectedMode = SortMode.SMALLEST_FIRST;
            } else if (checkedId == R.id.rb_sort_newest) {
                selectedMode = SortMode.NEWEST_FIRST;
            } else if (checkedId == R.id.rb_sort_oldest) {
                selectedMode = SortMode.OLDEST_FIRST;
            }
            preferencesManager.setSortMode(selectedMode);
            applySortImmediately();
            dialog.dismiss();
        });

        cbFoldersFirst.setOnCheckedChangeListener((buttonView, isChecked) -> {
            preferencesManager.setFoldersFirst(isChecked);
            applySortImmediately();
        });

        dialog.show();
    }

    private void applySortImmediately() {
        List<FileItem> current = new ArrayList<>(fileAdapter.getCurrentItems());
        FileManager.sortItems(
                current,
                preferencesManager.getSortMode(),
                preferencesManager.isFoldersFirst()
        );
        fileAdapter.submitList(current);
    }
}
