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

import com.aarchiver.ar.fs.FileCreation;
import com.aarchiver.ar.fs.FileManager;
import com.aarchiver.ar.fs.FileNavigation;
import com.aarchiver.ar.fs.FileProperties;
import com.aarchiver.ar.model.FileItem;
import com.aarchiver.ar.system.RamInfo;
import com.aarchiver.ar.system.StorageInfo;
import com.aarchiver.ar.ui.BreadcrumbAdapter;
import com.aarchiver.ar.ui.FileAdapter;
import com.aarchiver.ar.util.PermissionManager;
import com.aarchiver.ar.util.PreferencesManager;
import com.aarchiver.ar.util.PreferencesManager.SortMode;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.floatingactionbutton.FloatingActionButton;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Main screen of AArchiver (Phase 1).
 * Launches directly into /storage/emulated/0 with real Storage/RAM telemetry,
 * directory navigation, breadcrumb jumping, single-tap actions, long-press selection,
 * file/folder creation, and persistent sorting.
 */
public class MainActivity extends AppCompatActivity implements
        FileAdapter.OnItemInteractionListener,
        BreadcrumbAdapter.OnBreadcrumbClickListener {

    private FileManager fileManager;
    private FileNavigation fileNavigation;
    private PreferencesManager preferencesManager;

    private MaterialToolbar toolbarMain;
    private LinearLayout layoutSelectionBar;
    private TextView tvSelectionCount;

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

        initPermissionLaunchers();
        initViews();
        setupBackNavigation();
        refreshSystemMetrics();
        loadCurrentDirectory();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshSystemMetrics();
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
        ImageButton btnSelectAll = findViewById(R.id.btn_select_all);

        btnCloseSelection.setOnClickListener(v -> fileAdapter.clearSelection());
        btnSelectAll.setOnClickListener(v -> fileAdapter.selectAll());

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
        fileAdapter = new FileAdapter(this, this);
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
        } else {
            showFileActionBottomSheet(item);
        }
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
        ((TextView) dialogView.findViewById(R.id.tv_prop_size)).setText(props.formattedSize);
        ((TextView) dialogView.findViewById(R.id.tv_prop_modified)).setText(props.lastModifiedDate);
        ((TextView) dialogView.findViewById(R.id.tv_prop_type)).setText(props.fileType);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(dialogView)
                .create();

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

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
