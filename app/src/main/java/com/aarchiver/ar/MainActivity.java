package com.aarchiver.ar;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.app.KeyguardManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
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
import androidx.appcompat.widget.TooltipCompat;
import androidx.core.content.FileProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.aarchiver.ar.archive.ArchiveFormatDetector;
import com.aarchiver.ar.fs.FileClipboardManager;
import com.aarchiver.ar.fs.FileCopyManager;
import com.aarchiver.ar.fs.FileCreation;
import com.aarchiver.ar.fs.FileManager;
import com.aarchiver.ar.fs.FileNavigation;
import com.aarchiver.ar.fs.FileOperationManager;
import com.aarchiver.ar.fs.FileProperties;
import com.aarchiver.ar.fs.FileRenameManager;
import com.aarchiver.ar.fs.FileShareManager;
import com.aarchiver.ar.fs.TrashManager;
import com.aarchiver.ar.model.FileItem;
import com.aarchiver.ar.system.RamInfo;
import com.aarchiver.ar.system.StorageInfo;
import com.aarchiver.ar.ui.RamChartView;
import com.aarchiver.ar.ui.ArchiveDialogManager;
import com.aarchiver.ar.ui.BreadcrumbAdapter;
import com.aarchiver.ar.ui.FileAdapter;
import com.aarchiver.ar.ui.FolderPickerAdapter;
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
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Main screen of AArchiver (Phase 1, Phase 2, and Phase 3 archive actions).
 * Launches directly into /storage/emulated/0 with real Storage/RAM telemetry,
 * directory navigation, breadcrumb jumping, single-tap actions, multi-selection,
 * contextual toolbar (Copy, Cut, Move, Delete, Share, More), clipboard bar,
 * conflict management, and operation progress.
 */
public class MainActivity extends AppCompatActivity implements
        FileAdapter.OnItemInteractionListener,
        BreadcrumbAdapter.OnBreadcrumbClickListener {

    private FileManager fileManager;
    private FileNavigation fileNavigation;
    private PreferencesManager preferencesManager;
    private FileOperationManager fileOperationManager;
    private List<FileItem> fullDirectoryItems = new ArrayList<>();
    private MaterialToolbar toolbarMain;
    private LinearLayout layoutSelectionBar;
    private TextView tvSelectionCount;

    private LinearLayout layoutClipboardBar;
    private ImageView ivClipboardIcon;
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
    private RamChartView ramChartView;

    private ActivityResultLauncher<Intent> allFilesPermissionLauncher;
    private ActivityResultLauncher<String[]> legacyPermissionLauncher;
    private ActivityResultLauncher<Intent> archiveBrowserLauncher;
    private ActivityResultLauncher<Intent> safTreeLauncher;
    private final ExecutorService globalSearchExecutor = Executors.newSingleThreadExecutor();
    private boolean pasteInProgress = false;
    private final Handler ramHandler = new Handler(Looper.getMainLooper());
    private final Runnable ramSampler = new Runnable() {
        @Override
        public void run() {
            if (ramChartView != null) {
                ramChartView.addSample(RamInfo.getRamMetrics(MainActivity.this).usagePercent);
            }
            ramHandler.postDelayed(this, 500L);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        fileManager = new FileManager();
        fileNavigation = new FileNavigation();
        preferencesManager = new PreferencesManager(this);
        fileOperationManager = new FileOperationManager();

        initPermissionLaunchers();
        initViews();
        setupBackNavigation();
        enforceAppLock();
        refreshSystemMetrics();
        updateClipboardBar();
        loadCurrentDirectory();
        ramHandler.post(ramSampler);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshSystemMetrics();
        updateClipboardBar();
        if (PermissionManager.hasStoragePermission(this)
                && layoutPermissionState.getVisibility() == View.VISIBLE) {
            loadCurrentDirectory();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (fileManager != null) {
            fileManager.shutdown();
        }
        if (fileOperationManager != null) {
            fileOperationManager.shutdown();
        }
        globalSearchExecutor.shutdownNow();
        ramHandler.removeCallbacksAndMessages(null);
    }

    private void initPermissionLaunchers() {
        allFilesPermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (PermissionManager.hasStoragePermission(this)) loadCurrentDirectory();
                    else launchSafTree();
                });

        safTreeLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(), result -> {
                    if (result.getResultCode() == RESULT_OK && result.getData() != null
                            && result.getData().getData() != null) {
                        Uri uri = result.getData().getData();
                        try {
                            getContentResolver().takePersistableUriPermission(uri,
                                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                        } catch (SecurityException ignored) { }
                        Toast.makeText(this, "Folder access saved", Toast.LENGTH_SHORT).show();
                    }
                });

        legacyPermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestMultiplePermissions(),
                permissions -> loadCurrentDirectory()
        );

        archiveBrowserLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    // Extracting from the archive browser may have changed the folder that is shown here.
                    refreshSystemMetrics();
                    loadCurrentDirectory();
                }
        );
    }

    private void initViews() {
        toolbarMain = findViewById(R.id.toolbar_main);
        toolbarMain.setOnMenuItemClickListener(this::onToolbarMenuItemClick);

        // Contextual Selection Action Toolbar
        layoutSelectionBar = findViewById(R.id.layout_selection_bar);
        tvSelectionCount = findViewById(R.id.tv_selection_count);
        ImageButton btnCloseSelection = findViewById(R.id.btn_close_selection);
        ImageButton btnCopy = findViewById(R.id.btn_action_copy);
        ImageButton btnCut = findViewById(R.id.btn_action_cut);
        ImageButton btnMove = findViewById(R.id.btn_action_move);
        ImageButton btnDelete = findViewById(R.id.btn_action_delete);
        ImageButton btnShare = findViewById(R.id.btn_action_share);
        ImageButton btnMore = findViewById(R.id.btn_action_more);

        TooltipCompat.setTooltipText(btnCloseSelection, getString(R.string.clear_selection));
        TooltipCompat.setTooltipText(btnCopy, getString(R.string.action_copy));
        TooltipCompat.setTooltipText(btnCut, getString(R.string.action_cut));
        TooltipCompat.setTooltipText(btnMove, getString(R.string.action_move));
        TooltipCompat.setTooltipText(btnDelete, getString(R.string.action_delete));
        TooltipCompat.setTooltipText(btnShare, getString(R.string.action_share));
        TooltipCompat.setTooltipText(btnMore, getString(R.string.action_more));

        btnCloseSelection.setOnClickListener(v -> fileAdapter.clearSelection());
        btnCopy.setOnClickListener(v -> handleCopyAction());
        btnCut.setOnClickListener(v -> handleCutAction());
        btnMove.setOnClickListener(v -> handleMoveToAction());
        btnDelete.setOnClickListener(v -> handleDeleteAction());
        btnShare.setOnClickListener(v -> handleShareAction());
        btnMore.setOnClickListener(this::showSelectionMoreMenu);

        // Clipboard Bar
        layoutClipboardBar = findViewById(R.id.layout_clipboard_bar);
        ivClipboardIcon = findViewById(R.id.iv_clipboard_icon);
        tvClipboardStatus = findViewById(R.id.tv_clipboard_status);
        MaterialButton btnClipboardPaste = findViewById(R.id.btn_clipboard_paste);
        ImageButton btnClipboardClear = findViewById(R.id.btn_clipboard_clear);

        btnClipboardPaste.setOnClickListener(v -> handlePasteAction());
        btnClipboardClear.setOnClickListener(v -> {
            FileClipboardManager.getInstance().clear();
            updateClipboardBar();
            fileAdapter.notifyDataSetChanged();
            Toast.makeText(this, R.string.clipboard_cleared, Toast.LENGTH_SHORT).show();
        });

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
        ramChartView = findViewById(R.id.ram_chart);

        tvCurrentPath = findViewById(R.id.tv_current_path);
        rvFiles = findViewById(R.id.rv_files);
        rvFiles.setLayoutManager(new LinearLayoutManager(this));
        fileAdapter = new FileAdapter(this, this);
        rvFiles.setAdapter(fileAdapter);

        pbLoading = findViewById(R.id.pb_loading);
        layoutEmptyState = findViewById(R.id.layout_empty_state);
        layoutPermissionState = findViewById(R.id.layout_permission_state);
        layoutInaccessibleState = findViewById(R.id.layout_inaccessible_state);

        MaterialButton btnGrantPermission = findViewById(R.id.btn_grant_permission);
        btnGrantPermission.setOnClickListener(v ->
                PermissionManager.requestStoragePermission(
                        this, allFilesPermissionLauncher, legacyPermissionLauncher, safTreeLauncher));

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
                if (fileAdapter.isSelectionMode()) {
                    fileAdapter.clearSelection();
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

    private void launchSafTree() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        safTreeLauncher.launch(intent);
    }

    private boolean onToolbarMenuItemClick(MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.action_search) {
            showSearchDialog();
            return true;
        } else if (id == R.id.action_about) {
            showAboutDialog();
            return true;
        } else if (id == R.id.action_paste_menu) {
            handlePasteAction();
            return true;
        } else if (id == R.id.action_sort) {
            showSortDialog();
            return true;
        } else if (id == R.id.action_refresh) {
            refreshSystemMetrics();
            loadCurrentDirectory();
            return true;
        } else if (id == R.id.action_show_hidden) {
            boolean enabled = !preferencesManager.isShowHiddenFiles();
            preferencesManager.setShowHiddenFiles(enabled);
            item.setChecked(enabled);
            loadCurrentDirectory();
            return true;
        } else if (id == R.id.action_shortcuts) {
            showShortcutsDialog();
            return true;
        } else if (id == R.id.action_recycle_bin) {
            showRecycleBinDialog();
            return true;
        } else if (id == R.id.action_app_lock) {
            boolean enabled = !preferencesManager.isAppLockEnabled();
            preferencesManager.setAppLockEnabled(enabled);
            item.setChecked(enabled);
            if (enabled) enforceAppLock();
            return true;
        }
        return false;
    }

    private void updateClipboardBar() {
        FileClipboardManager clipboard = FileClipboardManager.getInstance();
        MenuItem pasteMenuItem = toolbarMain.getMenu().findItem(R.id.action_paste_menu);

        if (clipboard.isEmpty()) {
            layoutClipboardBar.setVisibility(View.GONE);
            View pasteButton = findViewById(R.id.btn_clipboard_paste);
            if (pasteButton != null) pasteButton.setEnabled(false);
            if (pasteMenuItem != null) {
                pasteMenuItem.setVisible(false);
            }
        } else {
            layoutClipboardBar.setVisibility(View.VISIBLE);
            View pasteButton = findViewById(R.id.btn_clipboard_paste);
            if (pasteButton != null) pasteButton.setEnabled(!pasteInProgress);
            if (pasteMenuItem != null) {
                pasteMenuItem.setVisible(true);
                pasteMenuItem.setEnabled(!pasteInProgress);
            }
            int count = clipboard.getItemCount();
            if (clipboard.getMode() == FileClipboardManager.Mode.CUT) {
                ivClipboardIcon.setImageResource(R.drawable.ic_cut);
                tvClipboardStatus.setText(getString(R.string.clipboard_cut_status, count));
            } else {
                ivClipboardIcon.setImageResource(R.drawable.ic_copy);
                tvClipboardStatus.setText(getString(R.string.clipboard_copy_status, count));
            }
        }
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

        fileManager.loadDirectoryAsync(currentPath, sortMode, foldersFirst,
                preferencesManager.isShowHiddenFiles(), result -> {
            if (!currentPath.equals(fileNavigation.getCurrentPath())) {
                return;
            }
            if (result.status == FileManager.LoadStatus.SUCCESS) {
                fullDirectoryItems = new ArrayList<>(result.items);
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
    // FileAdapter Callbacks (Single Tap, Long Press, Selection Mode)
    // =========================================================================

    @Override
    public void onItemClick(FileItem item) {
        if (fileAdapter.isSelectionMode()) {
            fileAdapter.toggleSelection(item);
            return;
        }

        if (item.isDirectory()) {
            fileNavigation.navigateTo(item.getPath());
            loadCurrentDirectory();
        } else if (ArchiveFormatDetector.isSupportedArchive(item.toFile())) {
            openArchiveBrowser(item);
        } else if (item.getCategory() == FileItem.Category.IMAGE) {
            openWithAArchiverImage(item);
        } else if (item.getCategory() == FileItem.Category.AUDIO) {
            Intent intent = new Intent(this, AudioPlayerActivity.class);
            intent.putExtra("path", item.getPath());
            intent.putExtra("name", item.getName());
            startActivity(intent);
        } else if ("pdf".equalsIgnoreCase(item.getExtension())) {
            Intent intent = new Intent(this, PdfViewerActivity.class);
            intent.putExtra("path", item.getPath());
            startActivity(intent);
        } else if (isTextLikeFile(item)) {
            openWithAArchiverText(item);
        } else {
            showFileActionBottomSheet(item);
        }
    }

    /** Phase 4: tapping a supported archive opens it in the archive browser instead of the file sheet. */
    private void openArchiveBrowser(FileItem item) {
        archiveBrowserLauncher.launch(ArchiveBrowserActivity.createIntent(this, item.toFile()));
    }

    @Override
    public void onItemLongClick(FileItem item) {
        if (!fileAdapter.isSelectionMode()) {
            fileAdapter.enterSelectionWith(item);
        } else {
            fileAdapter.toggleSelection(item);
        }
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
    }

    // =========================================================================
    // Breadcrumb Navigation Callback
    // =========================================================================

    @Override
    public void onBreadcrumbClick(FileNavigation.BreadcrumbSegment segment) {
        if (fileAdapter.isSelectionMode()) {
            fileAdapter.clearSelection();
        }
        if (!segment.fullPath.equals(fileNavigation.getCurrentPath())) {
            fileNavigation.navigateTo(segment.fullPath);
            loadCurrentDirectory();
        }
    }

    // =========================================================================
    // Phase 2 Contextual Toolbar Actions (Copy, Cut, Move, Delete, Share, More)
    // =========================================================================

    private void handleCopyAction() {
        List<FileItem> selected = fileAdapter.getSelectedItems();
        if (selected.isEmpty()) return;
        FileClipboardManager.getInstance().copy(selected);
        fileAdapter.clearSelection();
        updateClipboardBar();
        fileAdapter.notifyDataSetChanged();
        Toast.makeText(
                this,
                getString(R.string.clipboard_copy_status, selected.size()),
                Toast.LENGTH_SHORT
        ).show();
    }

    private void handleCutAction() {
        List<FileItem> selected = fileAdapter.getSelectedItems();
        if (selected.isEmpty()) return;
        FileClipboardManager.getInstance().cut(selected);
        fileAdapter.clearSelection();
        updateClipboardBar();
        fileAdapter.notifyDataSetChanged();
        Toast.makeText(
                this,
                getString(R.string.clipboard_cut_status, selected.size()),
                Toast.LENGTH_SHORT
        ).show();
    }

    private void handlePasteAction() {
        if (pasteInProgress || FileClipboardManager.getInstance().isEmpty()) return;
        pasteInProgress = true;
        updateClipboardBar();
        File destDir = new File(fileNavigation.getCurrentPath());
        fileOperationManager.executePaste(this, destDir, (anyChanged, statusMessage) -> {
            pasteInProgress = false;
            updateClipboardBar();
            if (statusMessage != null && !statusMessage.isEmpty()) {
                Toast.makeText(MainActivity.this, statusMessage, Toast.LENGTH_SHORT).show();
            }
            refreshSystemMetrics();
            loadCurrentDirectory();
        });
    }

    private void handleMoveToAction() {
        final List<FileItem> selectedItems = fileAdapter.getSelectedItems();
        if (selectedItems.isEmpty()) return;

        final List<File> sourceFiles = new ArrayList<>(selectedItems.size());
        for (FileItem item : selectedItems) {
            sourceFiles.add(item.toFile());
        }

        View dialogView = LayoutInflater.from(this)
                .inflate(R.layout.dialog_move_destination, null);
        TextView tvCurrentDest = dialogView.findViewById(R.id.tv_move_current_path);
        View rowParent = dialogView.findViewById(R.id.row_move_parent);
        RecyclerView rvFolders = dialogView.findViewById(R.id.rv_move_folders);
        TextView tvNoSubfolders = dialogView.findViewById(R.id.tv_move_no_subfolders);
        ImageButton btnNewFolder = dialogView.findViewById(R.id.btn_move_new_folder);
        MaterialButton btnCancel = dialogView.findViewById(R.id.btn_move_cancel);
        MaterialButton btnConfirm = dialogView.findViewById(R.id.btn_move_confirm);

        final File[] browsedDir = new File[]{new File(FileNavigation.ROOT_PATH)};

        AlertDialog pickerDialog = new AlertDialog.Builder(this)
                .setView(dialogView)
                .create();

        if (pickerDialog.getWindow() != null) {
            pickerDialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        final FolderPickerAdapter[] pickerAdapterHolder = new FolderPickerAdapter[1];

        Runnable refreshPickerDir = () -> {
            File current = browsedDir[0];
            tvCurrentDest.setText(current.getAbsolutePath());
            boolean atRoot = FileNavigation.ROOT_PATH.equals(current.getAbsolutePath());
            rowParent.setVisibility(atRoot ? View.GONE : View.VISIBLE);

            List<File> subDirs = new ArrayList<>();
            File[] children = current.listFiles();
            if (children != null) {
                Arrays.sort(children, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
                for (File child : children) {
                    if (child.isDirectory() && child.canRead()) {
                        subDirs.add(child);
                    }
                }
            }
            pickerAdapterHolder[0].submitFolders(subDirs);
            tvNoSubfolders.setVisibility(subDirs.isEmpty() ? View.VISIBLE : View.GONE);
        };

        pickerAdapterHolder[0] = new FolderPickerAdapter(
                this,
                sourceFiles,
                new FolderPickerAdapter.OnFolderSelectedListener() {
                    @Override
                    public void onFolderTapped(File folder) {
                        browsedDir[0] = folder;
                        refreshPickerDir.run();
                    }

                    @Override
                    public void onBlockedFolderTapped(File folder) {
                        Toast.makeText(
                                MainActivity.this,
                                R.string.move_self_descendant_error,
                                Toast.LENGTH_SHORT
                        ).show();
                    }
                }
        );

        rvFolders.setLayoutManager(new LinearLayoutManager(this));
        rvFolders.setAdapter(pickerAdapterHolder[0]);

        rowParent.setOnClickListener(v -> {
            File parent = browsedDir[0].getParentFile();
            if (parent != null && parent.getAbsolutePath().length() >= FileNavigation.ROOT_PATH.length()) {
                browsedDir[0] = parent;
            } else {
                browsedDir[0] = new File(FileNavigation.ROOT_PATH);
            }
            refreshPickerDir.run();
        });

        btnNewFolder.setOnClickListener(v ->
                showCreateFolderInsidePicker(browsedDir[0], refreshPickerDir));

        btnCancel.setOnClickListener(v -> pickerDialog.dismiss());

        btnConfirm.setOnClickListener(v -> {
            File destination = browsedDir[0];
            boolean allInSameDir = true;
            for (File src : sourceFiles) {
                File p = src.getParentFile();
                if (p == null || !FileCopyManager.isSameCanonicalFile(p, destination)) {
                    allInSameDir = false;
                    break;
                }
            }
            if (allInSameDir) {
                Toast.makeText(this, R.string.move_same_folder_notice, Toast.LENGTH_SHORT).show();
                return;
            }

            pickerDialog.dismiss();
            fileAdapter.clearSelection();

            fileOperationManager.executeMove(this, sourceFiles, destination, (anyChanged, statusMessage) -> {
                if (statusMessage != null && !statusMessage.isEmpty()) {
                    Toast.makeText(MainActivity.this, statusMessage, Toast.LENGTH_SHORT).show();
                }
                refreshSystemMetrics();
                loadCurrentDirectory();
            });
        });

        refreshPickerDir.run();
        pickerDialog.show();
    }

    private void showCreateFolderInsidePicker(final File parentDir, final Runnable onCreated) {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_input, null);
        TextView tvTitle = view.findViewById(R.id.tv_dialog_input_title);
        EditText etInput = view.findViewById(R.id.et_dialog_input);
        TextView tvError = view.findViewById(R.id.tv_dialog_input_error);
        MaterialButton btnCancel = view.findViewById(R.id.btn_dialog_cancel);
        MaterialButton btnConfirm = view.findViewById(R.id.btn_dialog_confirm);

        tvTitle.setText(R.string.create_folder);
        etInput.setHint(R.string.hint_folder_name);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(view)
                .create();

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        btnCancel.setOnClickListener(v -> dialog.dismiss());
        btnConfirm.setOnClickListener(v -> {
            FileCreation.OperationResult opResult = FileCreation.createFolder(
                    parentDir.getAbsolutePath(), etInput.getText().toString());
            if (opResult.success) {
                dialog.dismiss();
                Toast.makeText(this, opResult.message, Toast.LENGTH_SHORT).show();
                onCreated.run();
            } else {
                tvError.setText(opResult.message);
                tvError.setVisibility(View.VISIBLE);
            }
        });

        dialog.show();
        etInput.requestFocus();
    }

    private void handleDeleteAction() {
        final List<FileItem> selectedItems = fileAdapter.getSelectedItems();
        if (selectedItems.isEmpty()) return;

        View view = LayoutInflater.from(this).inflate(R.layout.dialog_confirm_delete, null);
        TextView tvTitle = view.findViewById(R.id.tv_delete_title);
        TextView tvPreview = view.findViewById(R.id.tv_delete_items_preview);
        MaterialButton btnCancel = view.findViewById(R.id.btn_delete_cancel);
        MaterialButton btnConfirm = view.findViewById(R.id.btn_delete_confirm);

        if (selectedItems.size() == 1) {
            tvTitle.setText(getString(
                    R.string.delete_confirm_single_title, selectedItems.get(0).getName()));
        } else {
            tvTitle.setText(getString(R.string.delete_confirm_title, selectedItems.size()));
        }

        StringBuilder previewBuilder = new StringBuilder();
        int maxShown = Math.min(selectedItems.size(), 5);
        for (int i = 0; i < maxShown; i++) {
            if (i > 0) previewBuilder.append("\n");
            FileItem item = selectedItems.get(i);
            previewBuilder.append("• ").append(item.getName());
            if (item.isDirectory()) {
                previewBuilder.append("/");
            }
        }
        if (selectedItems.size() > maxShown) {
            previewBuilder.append("\n…and ")
                    .append(selectedItems.size() - maxShown)
                    .append(" more item(s)");
        }
        tvPreview.setText(previewBuilder.toString());

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(view)
                .create();

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        btnCancel.setOnClickListener(v -> dialog.dismiss());
        btnConfirm.setOnClickListener(v -> {
            dialog.dismiss();
            List<File> targets = new ArrayList<>(selectedItems.size());
            for (FileItem item : selectedItems) {
                targets.add(item.toFile());
            }
            fileAdapter.clearSelection();

            fileOperationManager.executeDelete(this, targets, (anyChanged, statusMessage) -> {
                if (statusMessage != null && !statusMessage.isEmpty()) {
                    Toast.makeText(MainActivity.this, statusMessage, Toast.LENGTH_SHORT).show();
                }
                refreshSystemMetrics();
                loadCurrentDirectory();
            });
        });

        dialog.show();
    }

    private void handleShareAction() {
        List<FileItem> selectedItems = fileAdapter.getSelectedItems();
        if (selectedItems.isEmpty()) return;
        FileShareManager.shareItems(this, selectedItems);
    }

    private void showSelectionMoreMenu(View anchor) {
        PopupMenu popup = new PopupMenu(this, anchor);
        popup.getMenuInflater().inflate(R.menu.menu_selection_more, popup.getMenu());

        int count = fileAdapter.getSelectedCount();
        MenuItem renameItem = popup.getMenu().findItem(R.id.menu_sel_rename);
        if (renameItem != null) {
            renameItem.setVisible(count == 1);
            renameItem.setEnabled(count == 1);
        }

        MenuItem fileActionsItem = popup.getMenu().findItem(R.id.menu_sel_file_actions);
        if (fileActionsItem != null) {
            boolean singleFile = count == 1 && !fileAdapter.getSelectedItems().get(0).isDirectory();
            fileActionsItem.setVisible(singleFile);
            fileActionsItem.setEnabled(singleFile);
        }

        popup.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if (id == R.id.menu_sel_file_actions) {
                List<FileItem> selected = fileAdapter.getSelectedItems();
                if (selected.size() == 1 && !selected.get(0).isDirectory()) {
                    FileItem target = selected.get(0);
                    fileAdapter.clearSelection();
                    showFileActionBottomSheet(target);
                }
                return true;
            } else if (id == R.id.menu_sel_rename) {
                List<FileItem> selected = fileAdapter.getSelectedItems();
                if (selected.size() == 1) {
                    showRenameDialog(selected.get(0));
                }
                return true;
            } else if (id == R.id.menu_sel_compress) {
                List<File> sources = new ArrayList<>();
                for (FileItem selected : fileAdapter.getSelectedItems()) sources.add(selected.toFile());
                ArchiveDialogManager.showCreate(this, sources, fileOperationManager, this::onArchiveOperationFinished);
                return true;
            } else if (id == R.id.menu_sel_properties) {
                List<FileItem> selected = fileAdapter.getSelectedItems();
                if (selected.size() == 1) {
                    showPropertiesDialog(selected.get(0));
                } else if (selected.size() > 1) {
                    showMultiSelectionPropertiesDialog(selected);
                }
                return true;
            } else if (id == R.id.menu_sel_select_all) {
                fileAdapter.selectAll();
                return true;
            } else if (id == R.id.menu_sel_deselect_all) {
                fileAdapter.clearSelection();
                return true;
            }
            return false;
        });

        popup.show();
    }

    private void showRenameDialog(final FileItem item) {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_rename, null);
        final EditText etInput = view.findViewById(R.id.et_rename_input);
        final CheckBox cbPreserveExt = view.findViewById(R.id.cb_preserve_extension);
        final TextView tvError = view.findViewById(R.id.tv_rename_error);
        MaterialButton btnCancel = view.findViewById(R.id.btn_rename_cancel);
        MaterialButton btnConfirm = view.findViewById(R.id.btn_rename_confirm);

        final String originalName = item.getName();
        final String ext = item.getExtension();
        final boolean hasExtension = !item.isDirectory() && ext != null && !ext.isEmpty();

        if (hasExtension) {
            cbPreserveExt.setVisibility(View.VISIBLE);
            cbPreserveExt.setText(getString(R.string.rename_preserve_ext, ext));
            cbPreserveExt.setChecked(true);

            int dotIdx = originalName.lastIndexOf('.');
            String baseName = (dotIdx > 0) ? originalName.substring(0, dotIdx) : originalName;
            etInput.setText(baseName);
            etInput.setSelection(0, baseName.length());

            cbPreserveExt.setOnCheckedChangeListener((buttonView, isChecked) -> {
                String currentText = etInput.getText().toString().trim();
                String suffix = "." + ext;
                if (isChecked) {
                    if (currentText.toLowerCase(Locale.ROOT).endsWith(suffix.toLowerCase(Locale.ROOT))
                            && currentText.length() > suffix.length()) {
                        String stripped = currentText.substring(0, currentText.length() - suffix.length());
                        etInput.setText(stripped);
                        etInput.setSelection(stripped.length());
                    }
                } else {
                    if (!currentText.toLowerCase(Locale.ROOT).endsWith(suffix.toLowerCase(Locale.ROOT))) {
                        String restored = currentText + suffix;
                        etInput.setText(restored);
                        etInput.setSelection(restored.length());
                    }
                }
            });
        } else {
            cbPreserveExt.setVisibility(View.GONE);
            etInput.setText(originalName);
            etInput.setSelection(0, originalName.length());
        }

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(view)
                .create();

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        btnCancel.setOnClickListener(v -> dialog.dismiss());
        btnConfirm.setOnClickListener(v -> {
            boolean preserve = hasExtension && cbPreserveExt.isChecked();
            String finalName = FileRenameManager.buildFinalFilename(
                    item, etInput.getText().toString(), preserve);

            FileRenameManager.RenameResult res = FileRenameManager.rename(item, finalName, false);
            if (res.status == FileRenameManager.Status.SUCCESS
                    || res.status == FileRenameManager.Status.SAME_NAME) {
                dialog.dismiss();
                fileAdapter.clearSelection();
                if (res.status == FileRenameManager.Status.SUCCESS) {
                    Toast.makeText(this, R.string.rename_success, Toast.LENGTH_SHORT).show();
                    loadCurrentDirectory();
                }
            } else if (res.status == FileRenameManager.Status.CONFLICT_EXISTS) {
                new AlertDialog.Builder(this)
                        .setTitle(R.string.rename_overwrite_title)
                        .setMessage(getString(R.string.rename_overwrite_message, finalName))
                        .setPositiveButton(R.string.btn_replace, (d, which) -> {
                            FileRenameManager.RenameResult overwriteRes =
                                    FileRenameManager.rename(item, finalName, true);
                            if (overwriteRes.status == FileRenameManager.Status.SUCCESS) {
                                dialog.dismiss();
                                fileAdapter.clearSelection();
                                Toast.makeText(this, R.string.rename_success, Toast.LENGTH_SHORT).show();
                                loadCurrentDirectory();
                            } else {
                                tvError.setText(overwriteRes.message);
                                tvError.setVisibility(View.VISIBLE);
                            }
                        })
                        .setNegativeButton(R.string.btn_cancel, null)
                        .show();
            } else {
                tvError.setText(res.message);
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
        View rowImageViewer = sheetView.findViewById(R.id.row_action_image_viewer);
        View rowTextEditor = sheetView.findViewById(R.id.row_action_text_editor);
        View rowArchive = sheetView.findViewById(R.id.row_action_archive);
        View rowProperties = sheetView.findViewById(R.id.row_action_properties);
        rowArchive.setVisibility(item.getCategory() == FileItem.Category.ARCHIVE ? View.VISIBLE : View.GONE);

        // Show AArchiver Image / Text options
        boolean isImage = item.getCategory() == FileItem.Category.IMAGE;
        boolean isTextLike = isTextLikeFile(item);
        if (rowImageViewer != null) rowImageViewer.setVisibility(isImage ? View.VISIBLE : View.GONE);
        rowTextEditor.setVisibility(isTextLike ? View.VISIBLE : View.GONE);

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

        if (rowImageViewer != null) {
            rowImageViewer.setOnClickListener(v -> {
                dialog.dismiss();
                openWithAArchiverImage(item);
            });
        }

        rowTextEditor.setOnClickListener(v -> {
            dialog.dismiss();
            openWithAArchiverText(item);
        });

        rowProperties.setOnClickListener(v -> {
            dialog.dismiss();
            showPropertiesDialog(item);
        });

        rowArchive.setOnClickListener(v -> {
            dialog.dismiss();
            showArchiveActions(item);
        });

        dialog.setContentView(sheetView);
        dialog.show();
    }

    private void showArchiveActions(FileItem item) {
        ArchiveFormatDetector.Format format = ArchiveFormatDetector.detect(item.toFile());
        if (!format.canExtract) {
            int message = format == ArchiveFormatDetector.Format.RAR
                    ? R.string.archive_rar_unavailable : R.string.archive_unsupported;
            Toast.makeText(this, message, Toast.LENGTH_LONG).show();
            return;
        }
        PopupMenu popup = new PopupMenu(this, toolbarMain);
        popup.getMenu().add(0, 1, 0, R.string.archive_extract_here);
        popup.getMenu().add(0, 2, 1, R.string.archive_extract_to);
        popup.getMenu().add(0, 3, 2, R.string.archive_extract_new_folder);
        popup.getMenu().add(0, 4, 3, R.string.archive_test);
        popup.setOnMenuItemClickListener(menuItem -> {
            File parent = item.toFile().getParentFile();
            if (parent == null) parent = new File(FileNavigation.ROOT_PATH);
            if (menuItem.getItemId() == 1 || menuItem.getItemId() == 2) {
                ArchiveDialogManager.showExtract(this, item.toFile(), parent,
                        fileOperationManager, this::onArchiveOperationFinished);
                return true;
            }
            if (menuItem.getItemId() == 3) {
                File newFolder = new File(parent, archiveFolderName(item.toFile(), format));
                ArchiveDialogManager.showExtract(this, item.toFile(), newFolder,
                        fileOperationManager, this::onArchiveOperationFinished);
                return true;
            }
            if (menuItem.getItemId() == 4) {
                ArchiveDialogManager.showTest(this, item.toFile(), fileOperationManager,
                        this::onArchiveOperationFinished);
                return true;
            }
            return false;
        });
        popup.show();
    }

    private String archiveFolderName(File archive, ArchiveFormatDetector.Format format) {
        String name = archive.getName();
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".tgz")) return name.substring(0, name.length() - 4);
        if (!format.suffix.isEmpty() && lower.endsWith(format.suffix)) {
            return name.substring(0, name.length() - format.suffix.length());
        }
        return name;
    }

    private void onArchiveOperationFinished(boolean changed, String message) {
        if (message != null && !message.isEmpty()) {
            Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        }
        if (changed) {
            refreshSystemMetrics();
            loadCurrentDirectory();
        }
    }


    private boolean isTextLikeFile(FileItem item) {
        if (item == null || item.isDirectory()) return false;
        String name = item.getName().toLowerCase(java.util.Locale.ROOT);
        return name.endsWith(".txt") || name.endsWith(".html") || name.endsWith(".htm")
                || name.endsWith(".xml") || name.endsWith(".json") || name.endsWith(".md")
                || name.endsWith(".css") || name.endsWith(".js") || name.endsWith(".ts")
                || name.endsWith(".java") || name.endsWith(".kt") || name.endsWith(".kts")
                || name.endsWith(".py") || name.endsWith(".c") || name.endsWith(".cpp")
                || name.endsWith(".h") || name.endsWith(".hpp") || name.endsWith(".log")
                || name.endsWith(".csv") || name.endsWith(".ini") || name.endsWith(".cfg")
                || name.endsWith(".conf") || name.endsWith(".properties") || name.endsWith(".yml")
                || name.endsWith(".yaml") || name.endsWith(".sh") || name.endsWith(".bash")
                || name.endsWith(".bat") || name.endsWith(".cmd") || name.endsWith(".sql")
                || name.endsWith(".php") || name.endsWith(".rb") || name.endsWith(".go")
                || name.endsWith(".rs") || name.endsWith(".swift") || name.endsWith(".dart")
                || name.endsWith(".r") || name.endsWith(".pl") || name.endsWith(".lua")
                || name.endsWith(".toml") || name.endsWith(".gradle") || name.endsWith(".gitignore")
                || name.endsWith(".env") || name.endsWith(".svg") || name.endsWith(".tex")
                || name.endsWith(".scss") || name.endsWith(".sass") || name.endsWith(".less")
                || name.endsWith(".vue") || name.endsWith(".jsx") || name.endsWith(".tsx");
    }

    private void openWithAArchiverText(FileItem item) {
        Intent intent = new Intent(this, TextEditorActivity.class);
        intent.putExtra(TextEditorActivity.EXTRA_FILE_PATH, item.getPath());
        startActivity(intent);
    }

    private void openWithAArchiverImage(FileItem item) {
        Intent intent = new Intent(this, ImageViewerActivity.class);
        intent.putExtra(ImageViewerActivity.EXTRA_FILE_PATH, item.getPath());
        startActivity(intent);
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

    // =========================================================================
    // Enhanced Properties Inspector (Files, Folders with Background Size, Multi-Selection)
    // =========================================================================

    private void showPropertiesDialog(FileItem item) {
        FileProperties props = FileProperties.from(this, item);
        View dialogView = LayoutInflater.from(this)
                .inflate(R.layout.dialog_properties, null);

        ((TextView) dialogView.findViewById(R.id.tv_prop_filename)).setText(props.filename);
        ((TextView) dialogView.findViewById(R.id.tv_prop_path)).setText(props.fullPath);
        ((TextView) dialogView.findViewById(R.id.tv_prop_extension)).setText(props.extension);
        ((TextView) dialogView.findViewById(R.id.tv_prop_type)).setText(props.fileType);
        ((TextView) dialogView.findViewById(R.id.tv_prop_is_directory))
                .setText(props.isDirectory ? "Yes" : "No");

        final TextView tvSize = dialogView.findViewById(R.id.tv_prop_size);
        tvSize.setText(props.formattedSize);

        ((TextView) dialogView.findViewById(R.id.tv_prop_modified)).setText(props.lastModifiedDate);
        ((TextView) dialogView.findViewById(R.id.tv_prop_permissions)).setText(props.accessibility);

        final TextView lblContents = dialogView.findViewById(R.id.lbl_prop_contents);
        final TextView tvContents = dialogView.findViewById(R.id.tv_prop_contents);
        final AtomicBoolean cancelled = new AtomicBoolean(false);

        if (item.isDirectory()) {
            lblContents.setVisibility(View.VISIBLE);
            tvContents.setVisibility(View.VISIBLE);
            tvContents.setText(R.string.op_calculating);

            List<File> singleDir = new ArrayList<>(1);
            singleDir.add(item.toFile());
            FileProperties.calculateFolderStatsAsync(
                    this,
                    singleDir,
                    cancelled,
                    (formattedSize, formattedContents) -> {
                        tvSize.setText(formattedSize);
                        tvContents.setText(formattedContents);
                    }
            );
        }

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(dialogView)
                .create();

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        dialog.setOnDismissListener(d -> cancelled.set(true));
        dialogView.findViewById(R.id.btn_prop_close).setOnClickListener(v -> dialog.dismiss());
        dialog.show();
    }

    private void showMultiSelectionPropertiesDialog(List<FileItem> selectedItems) {
        View dialogView = LayoutInflater.from(this)
                .inflate(R.layout.dialog_properties, null);

        ((TextView) dialogView.findViewById(R.id.tv_prop_dialog_title))
                .setText(R.string.properties_multi_title);
        ((TextView) dialogView.findViewById(R.id.tv_prop_filename))
                .setText(selectedItems.size() + " selected items");
        ((TextView) dialogView.findViewById(R.id.tv_prop_path))
                .setText(fileNavigation.getCurrentPath());

        dialogView.findViewById(R.id.lbl_prop_extension).setVisibility(View.GONE);
        dialogView.findViewById(R.id.tv_prop_extension).setVisibility(View.GONE);
        dialogView.findViewById(R.id.lbl_prop_modified).setVisibility(View.GONE);
        dialogView.findViewById(R.id.tv_prop_modified).setVisibility(View.GONE);

        int dirs = 0;
        int files = 0;
        List<File> rawFiles = new ArrayList<>(selectedItems.size());
        for (FileItem item : selectedItems) {
            if (item.isDirectory()) dirs++;
            else files++;
            rawFiles.add(item.toFile());
        }

        ((TextView) dialogView.findViewById(R.id.tv_prop_type))
                .setText("Mixed Selection (" + files + " file(s), " + dirs + " folder(s))");
        ((TextView) dialogView.findViewById(R.id.tv_prop_is_directory))
                .setText(dirs > 0 ? "Contains directories" : "No");

        final TextView lblContents = dialogView.findViewById(R.id.lbl_prop_contents);
        final TextView tvContents = dialogView.findViewById(R.id.tv_prop_contents);
        final TextView tvSize = dialogView.findViewById(R.id.tv_prop_size);

        lblContents.setVisibility(View.VISIBLE);
        tvContents.setVisibility(View.VISIBLE);
        tvContents.setText(R.string.op_calculating);
        tvSize.setText(R.string.op_calculating);

        File currentDir = new File(fileNavigation.getCurrentPath());
        ((TextView) dialogView.findViewById(R.id.tv_prop_permissions))
                .setText("Readable: " + (currentDir.canRead() ? "Yes" : "No")
                        + " • Writable: " + (currentDir.canWrite() ? "Yes" : "No"));

        final AtomicBoolean cancelled = new AtomicBoolean(false);
        FileProperties.calculateFolderStatsAsync(
                this,
                rawFiles,
                cancelled,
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

        dialog.setOnDismissListener(d -> cancelled.set(true));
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
    // =========================================================================
    // Search & About
    // =========================================================================

    private void showSearchDialog() {
        EditText input = new EditText(this);
        input.setHint(R.string.search_global_hint);
        input.setSingleLine(true);
        input.setTextColor(getResources().getColor(R.color.primary_text, null));
        input.setHintTextColor(getResources().getColor(R.color.secondary_text, null));
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        input.setPadding(pad, pad, pad, pad);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.action_search)
                .setView(input)
                .setPositiveButton("This folder", (d, which) -> {
                    String query = input.getText().toString().trim().toLowerCase(java.util.Locale.getDefault());
                    performSearch(query);
                })
                .setNeutralButton("Global", (d, which) -> {
                    String query = input.getText().toString().trim().toLowerCase(java.util.Locale.getDefault());
                    performGlobalSearch(query);
                })
                .setNegativeButton("Clear / Cancel", (d, which) -> {
                    performSearch("");
                })
                .create();
        dialog.show();
        input.requestFocus();
    }

    private void performSearch(String query) {
        if (fullDirectoryItems.isEmpty()) {
            fullDirectoryItems = new ArrayList<>(fileAdapter.getCurrentItems());
        }
        if (query == null || query.isEmpty()) {
            fileAdapter.submitList(new ArrayList<>(fullDirectoryItems));
            Toast.makeText(this, "Showing all files", Toast.LENGTH_SHORT).show();
            return;
        }
        List<FileItem> results = new ArrayList<>();
        for (FileItem item : fullDirectoryItems) {
            if (item.getName().toLowerCase(java.util.Locale.getDefault()).contains(query)) {
                results.add(item);
            }
        }
        fileAdapter.submitList(results);
        if (results.isEmpty()) {
            Toast.makeText(this, R.string.search_no_results, Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(this, getString(R.string.search_results_count, results.size()), Toast.LENGTH_SHORT).show();
        }
    }

    private void performGlobalSearch(final String query) {
        if (query == null || query.isEmpty()) {
            loadCurrentDirectory();
            return;
        }

        showState(State.LOADING);
        Toast.makeText(this, R.string.search_searching, Toast.LENGTH_SHORT).show();
        final String normalizedQuery = query.toLowerCase(Locale.ROOT);
        globalSearchExecutor.execute(() -> {
            List<FileItem> results = new ArrayList<>();
            collectGlobalSearchResults(
                    new File(FileNavigation.ROOT_PATH), normalizedQuery, results);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                fileAdapter.submitList(results);
                showState(results.isEmpty() ? State.EMPTY : State.CONTENT);
                String message = results.isEmpty()
                        ? getString(R.string.search_no_results)
                        : getString(R.string.search_results_count, results.size());
                Toast.makeText(this, message,
                        Toast.LENGTH_SHORT).show();
            });
        });
    }

    private void collectGlobalSearchResults(
            File directory, String query, List<FileItem> results) {
        if (directory == null || results.size() >= 2000) return;

        File[] children;
        try {
            children = directory.listFiles();
        } catch (SecurityException ignored) {
            return;
        }
        if (children == null) return;

        for (File child : children) {
            if (child == null) continue;
            if (child.getName().toLowerCase(Locale.ROOT).contains(query)) {
                results.add(new FileItem(child));
                if (results.size() >= 2000) return;
            }
            if (child.isDirectory()) {
                collectGlobalSearchResults(child, query, results);
                if (results.size() >= 2000) return;
            }
        }
    }

    private void showAboutDialog() {
        String version = "3.0.0";
        try {
            version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception ignored) {}

        String message = getString(R.string.about_developer) + "\n"
                + getString(R.string.about_developer_name) + "\n\n"
                + getString(R.string.about_github) + "\n"
                + getString(R.string.about_github_url) + "\n\n"
                + getString(R.string.about_version, version);

        new AlertDialog.Builder(this)
                .setTitle(R.string.about_title)
                .setMessage(message)
                .setPositiveButton(android.R.string.ok, null)
                .setNeutralButton("GitHub", (d, which) -> {
                    try {
                        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/ArdyProject"));
                        startActivity(intent);
                    } catch (Exception e) {
                        Toast.makeText(this, "Cannot open link", Toast.LENGTH_SHORT).show();
                    }
                })
                .show();
    }

    private void enforceAppLock() {
        if (!preferencesManager.isAppLockEnabled()) return;
        KeyguardManager keyguard = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        if (keyguard == null || !keyguard.isKeyguardSecure()) {
            preferencesManager.setAppLockEnabled(false);
            Toast.makeText(this, "Set a device PIN, pattern, or biometrics first", Toast.LENGTH_LONG).show();
            return;
        }
        Intent intent = keyguard.createConfirmDeviceCredentialIntent(
                "Unlock AArchiver", "Verify your device security to continue");
        if (intent != null) startActivityForResult(intent, 1001);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 1001 && resultCode != RESULT_OK) finish();
    }

    private void showShortcutsDialog() {
        List<String> shortcuts = preferencesManager.getShortcuts();
        String[] names = shortcuts.toArray(new String[0]);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.action_shortcuts)
                .setItems(names, (d, which) -> {
                    fileNavigation.navigateTo(shortcuts.get(which));
                    loadCurrentDirectory();
                })
                .setPositiveButton("Add current folder", (d, which) -> {
                    String path = fileNavigation.getCurrentPath();
                    if (preferencesManager.getShortcuts().contains(path)) {
                        Toast.makeText(this, R.string.shortcut_exists, Toast.LENGTH_SHORT).show();
                    } else {
                        preferencesManager.addShortcut(path);
                        Toast.makeText(this, R.string.shortcut_added, Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .create();
        if (shortcuts.isEmpty()) {
            dialog.setMessage(getString(R.string.no_shortcuts));
        }
        dialog.show();
    }

    private void showRecycleBinDialog() {
        List<TrashManager.Entry> entries = TrashManager.list(this);
        if (entries.isEmpty()) {
            new AlertDialog.Builder(this)
                    .setTitle(R.string.action_recycle_bin)
                    .setMessage(R.string.recycle_bin_empty)
                    .setPositiveButton(android.R.string.ok, null)
                    .show();
            return;
        }
        String[] names = new String[entries.size()];
        for (int i = 0; i < entries.size(); i++) {
            names[i] = entries.get(i).getDisplayName();
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.action_recycle_bin)
                .setItems(names, (d, which) -> {
                    boolean restored = TrashManager.restore(entries.get(which));
                    Toast.makeText(this,
                            restored ? R.string.recycle_restore : R.string.cannot_open_file,
                            Toast.LENGTH_SHORT).show();
                    if (restored) loadCurrentDirectory();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }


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
