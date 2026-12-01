package com.aarchiver.ar;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.View;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.floatingactionbutton.FloatingActionButton;

import java.io.File;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity implements FileAdapter.OnItemInteractionListener {

    private MaterialToolbar toolbarMain;
    private LinearLayout selectionToolbar;
    private TextView tvSelectionCount;
    private HorizontalScrollView breadcrumbScroll;
    private LinearLayout breadcrumbContainer;

    private TextView tvStoragePercent;
    private ProgressBar progressStorage;
    private TextView tvStorageUsedTotal;
    private TextView tvStorageFree;

    private TextView tvRamPercent;
    private ProgressBar progressRam;
    private TextView tvRamUsedTotal;
    private TextView tvRamFree;

    private SwipeRefreshLayout swipeRefresh;
    private RecyclerView recyclerFiles;
    private LinearLayout stateEmpty;
    private LinearLayout statePermission;
    private LinearLayout stateInaccessible;
    private FloatingActionButton fabCreate;

    private FileAdapter fileAdapter;
    private FileNavigation navigation;
    private PreferencesManager preferencesManager;

    private final ExecutorService executorService = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        preferencesManager = new PreferencesManager(this);
        navigation = new FileNavigation();

        bindViews();
        setupToolbar();
        setupRecyclerView();
        setupBackNavigation();
        setupListeners();

        // Launch directly into /storage/emulated/0
        navigation.navigateTo(FileNavigation.ROOT_PATH);
        updateSystemMetrics();

        if (!PermissionManager.hasStoragePermission(this)) {
            PermissionManager.requestStoragePermission(this);
        }
        loadCurrentDirectory();
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateSystemMetrics();
        loadCurrentDirectory();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        executorService.shutdownNow();
    }

    private void bindViews() {
        toolbarMain = findViewById(R.id.toolbarMain);
        selectionToolbar = findViewById(R.id.selectionToolbar);
        tvSelectionCount = findViewById(R.id.tvSelectionCount);
        ImageButton btnCloseSelection = findViewById(R.id.btnCloseSelection);
        ImageButton btnSelectAll = findViewById(R.id.btnSelectAll);

        breadcrumbScroll = findViewById(R.id.breadcrumbScroll);
        breadcrumbContainer = findViewById(R.id.breadcrumbContainer);

        tvStoragePercent = findViewById(R.id.tvStoragePercent);
        progressStorage = findViewById(R.id.progressStorage);
        tvStorageUsedTotal = findViewById(R.id.tvStorageUsedTotal);
        tvStorageFree = findViewById(R.id.tvStorageFree);

        tvRamPercent = findViewById(R.id.tvRamPercent);
        progressRam = findViewById(R.id.progressRam);
        tvRamUsedTotal = findViewById(R.id.tvRamUsedTotal);
        tvRamFree = findViewById(R.id.tvRamFree);

        swipeRefresh = findViewById(R.id.swipeRefresh);
        recyclerFiles = findViewById(R.id.recyclerFiles);
        stateEmpty = findViewById(R.id.stateEmpty);
        statePermission = findViewById(R.id.statePermission);
        stateInaccessible = findViewById(R.id.stateInaccessible);
        fabCreate = findViewById(R.id.fabCreate);

        btnCloseSelection.setOnClickListener(v -> fileAdapter.exitSelectionMode());
        btnSelectAll.setOnClickListener(v -> fileAdapter.selectAll());
    }

    private void setupToolbar() {
        MenuItem foldersFirstItem = toolbarMain.getMenu().findItem(R.id.action_folders_first);
        if (foldersFirstItem != null) {
            foldersFirstItem.setChecked(preferencesManager.isFoldersFirst());
        }

        toolbarMain.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if (id == R.id.action_search) {
                Toast.makeText(this, R.string.search_placeholder_msg, Toast.LENGTH_SHORT).show();
                return true;
            } else if (id == R.id.action_sort) {
                showSortDialog();
                return true;
            } else if (id == R.id.action_refresh) {
                refreshAll();
                return true;
            } else if (id == R.id.action_folders_first) {
                boolean newState = !item.isChecked();
                item.setChecked(newState);
                preferencesManager.setFoldersFirst(newState);
                applyCurrentSortAndRefreshList();
                return true;
            } else if (id == R.id.action_storage_permission) {
                PermissionManager.requestStoragePermission(this);
                return true;
            }
            return false;
        });
    }

    private void setupRecyclerView() {
        fileAdapter = new FileAdapter(this);
        recyclerFiles.setLayoutManager(new LinearLayoutManager(this));
        recyclerFiles.setAdapter(fileAdapter);
        recyclerFiles.setItemAnimator(null);
    }

    private void setupBackNavigation() {
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (fileAdapter.isSelectionMode()) {
                    fileAdapter.exitSelectionMode();
                    return;
                }
                if (navigation.navigateUp()) {
                    loadCurrentDirectory();
                } else {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                }
            }
        });
    }

    private void setupListeners() {
        swipeRefresh.setColorSchemeResources(R.color.accent_teal);
        swipeRefresh.setProgressBackgroundColorSchemeResource(R.color.bg_card);
        swipeRefresh.setOnRefreshListener(this::refreshAll);

        MaterialButton btnGrantPermission = findViewById(R.id.btnGrantPermission);
        btnGrantPermission.setOnClickListener(v -> PermissionManager.requestStoragePermission(this));

        MaterialButton btnNavigateUp = findViewById(R.id.btnNavigateUp);
        btnNavigateUp.setOnClickListener(v -> {
            if (navigation.navigateUp()) {
                loadCurrentDirectory();
            } else {
                navigation.navigateTo(FileNavigation.ROOT_PATH);
                loadCurrentDirectory();
            }
        });

        fabCreate.setOnClickListener(v -> showCreateBottomSheet());
    }

    private void refreshAll() {
        updateSystemMetrics();
        loadCurrentDirectory();
    }

    private void updateSystemMetrics() {
        final String path = navigation.getCurrentPath();
        executorService.execute(() -> {
            StorageInfo.Snapshot storage = StorageInfo.getInternalStorageSnapshot(path);
            RamInfo.Snapshot ram = RamInfo.getRamSnapshot(MainActivity.this);

            mainHandler.post(() -> {
                tvStoragePercent.setText(storage.usedPercent + "%");
                progressStorage.setProgress(storage.usedPercent);
                tvStorageUsedTotal.setText(
                        StorageInfo.formatBytes(storage.usedBytes) + " / " + StorageInfo.formatBytes(storage.totalBytes)
                );
                tvStorageFree.setText("Free: " + StorageInfo.formatBytes(storage.availableBytes));

                tvRamPercent.setText(ram.usedPercent + "%");
                progressRam.setProgress(ram.usedPercent);
                tvRamUsedTotal.setText(
                        StorageInfo.formatBytes(ram.usedBytes) + " / " + StorageInfo.formatBytes(ram.totalBytes)
                );
                tvRamFree.setText("Avail: " + StorageInfo.formatBytes(ram.availableBytes));
            });
        });
    }

    private void renderBreadcrumbs() {
        breadcrumbContainer.removeAllViews();
        List<FileNavigation.BreadcrumbSegment> segments =
                navigation.getBreadcrumbs(getString(R.string.internal_storage));

        for (int i = 0; i < segments.size(); i++) {
            final FileNavigation.BreadcrumbSegment segment = segments.get(i);
            final boolean isLast = (i == segments.size() - 1);

            TextView chip = new TextView(this);
            chip.setText(segment.label);
            chip.setTextSize(12f);
            chip.setPadding(20, 8, 20, 8);
            chip.setBackgroundResource(R.drawable.bg_breadcrumb_chip);
            chip.setTextColor(getColor(isLast ? R.color.accent_teal : R.color.text_primary));
            chip.setOnClickListener(v -> {
                if (!segment.fullPath.equals(navigation.getCurrentPath())) {
                    navigation.navigateTo(segment.fullPath);
                    loadCurrentDirectory();
                }
            });
            breadcrumbContainer.addView(chip);

            if (!isLast) {
                ImageView chevron = new ImageView(this);
                chevron.setImageResource(R.drawable.ic_chevron_right);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                );
                lp.setMargins(6, 0, 6, 0);
                chevron.setLayoutParams(lp);
                breadcrumbContainer.addView(chevron);
            }
        }

        breadcrumbScroll.post(() -> breadcrumbScroll.fullScroll(HorizontalScrollView.FOCUS_RIGHT));
    }

    private void loadCurrentDirectory() {
        renderBreadcrumbs();
        final String targetPath = navigation.getCurrentPath();

        if (!PermissionManager.hasStoragePermission(this)) {
            swipeRefresh.setRefreshing(false);
            showState(statePermission);
            fileAdapter.submitList(null);
            return;
        }

        final int sortMode = preferencesManager.getSortMode();
        final boolean foldersFirst = preferencesManager.isFoldersFirst();

        executorService.execute(() -> {
            FileManager.DirectoryResult result =
                    FileManager.listDirectory(targetPath, sortMode, foldersFirst);

            mainHandler.post(() -> {
                swipeRefresh.setRefreshing(false);
                if (!targetPath.equals(navigation.getCurrentPath())) {
                    return;
                }
                if (result.status == FileManager.Status.INACCESSIBLE) {
                    fileAdapter.submitList(null);
                    showState(stateInaccessible);
                } else if (result.status == FileManager.Status.EMPTY) {
                    fileAdapter.submitList(null);
                    showState(stateEmpty);
                } else {
                    showState(null);
                    fileAdapter.submitList(result.items);
                }
            });
        });
    }

    private void showState(View activeStateView) {
        stateEmpty.setVisibility(activeStateView == stateEmpty ? View.VISIBLE : View.GONE);
        statePermission.setVisibility(activeStateView == statePermission ? View.VISIBLE : View.GONE);
        stateInaccessible.setVisibility(activeStateView == stateInaccessible ? View.VISIBLE : View.GONE);
        recyclerFiles.setVisibility(activeStateView == null ? View.VISIBLE : View.GONE);
    }

    @Override
    public void onItemClick(FileItem item) {
        if (item.isDirectory()) {
            // Single tap on folder: open and navigate into contents
            navigation.navigateTo(item.getPath());
            loadCurrentDirectory();
        } else {
            // Single tap on regular file: show contextual bottom sheet (Open, Properties)
            showFileActionBottomSheet(item);
        }
    }

    @Override
    public void onItemLongClick(FileItem item) {
        // Handled by adapter entering selection mode and notifying onSelectionChanged
    }

    @Override
    public void onSelectionChanged(int selectedCount, boolean inSelectionMode) {
        if (inSelectionMode) {
            toolbarMain.setVisibility(View.GONE);
            selectionToolbar.setVisibility(View.VISIBLE);
            tvSelectionCount.setText(selectedCount + " selected");
        } else {
            selectionToolbar.setVisibility(View.GONE);
            toolbarMain.setVisibility(View.VISIBLE);
        }
    }

    private void showFileActionBottomSheet(FileItem item) {
        BottomSheetDialog dialog = new BottomSheetDialog(this, R.style.CorporateBottomSheetDialog);
        View sheetView = LayoutInflater.from(this).inflate(R.layout.bottom_sheet_file_actions, null);

        ImageView ivIcon = sheetView.findViewById(R.id.ivSheetFileIcon);
        TextView tvName = sheetView.findViewById(R.id.tvSheetFileName);
        TextView tvSub = sheetView.findViewById(R.id.tvSheetFileSub);
        LinearLayout btnOpen = sheetView.findViewById(R.id.btnActionOpen);
        LinearLayout btnProperties = sheetView.findViewById(R.id.btnActionProperties);

        ivIcon.setImageResource(FileAdapter.resolveIconRes(item));
        tvName.setText(item.getName());
        tvSub.setText(StorageInfo.formatBytes(item.getSize()) + "  •  "
                + FileProperties.formatCompactDate(item.getLastModified()));

        btnOpen.setOnClickListener(v -> {
            dialog.dismiss();
            openFileWithExternalApp(item);
        });

        btnProperties.setOnClickListener(v -> {
            dialog.dismiss();
            FileProperties.showPropertiesDialog(this, item);
        });

        dialog.setContentView(sheetView);
        dialog.show();
    }

    private void openFileWithExternalApp(FileItem item) {
        try {
            File file = item.getFile();
            Uri contentUri = FileProvider.getUriForFile(
                    this,
                    getPackageName() + ".fileprovider",
                    file
            );
            String mimeType = FileProperties.getMimeType(item);

            Intent viewIntent = new Intent(Intent.ACTION_VIEW);
            viewIntent.setDataAndType(contentUri, mimeType);
            viewIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            viewIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

            startActivity(Intent.createChooser(viewIntent, "Open with"));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "No compatible application found to open this file.", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Unable to open file: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void showCreateBottomSheet() {
        if (!PermissionManager.hasStoragePermission(this)) {
            Toast.makeText(this, "Grant storage permission first.", Toast.LENGTH_SHORT).show();
            PermissionManager.requestStoragePermission(this);
            return;
        }

        BottomSheetDialog dialog = new BottomSheetDialog(this, R.style.CorporateBottomSheetDialog);
        View sheetView = LayoutInflater.from(this).inflate(R.layout.bottom_sheet_create, null);

        sheetView.findViewById(R.id.btnCreateFolderOption).setOnClickListener(v -> {
            dialog.dismiss();
            showCreateInputDialog(true);
        });

        sheetView.findViewById(R.id.btnCreateFileOption).setOnClickListener(v -> {
            dialog.dismiss();
            showCreateInputDialog(false);
        });

        dialog.setContentView(sheetView);
        dialog.show();
    }

    private void showCreateInputDialog(boolean isFolder) {
        View inputView = LayoutInflater.from(this).inflate(R.layout.dialog_input, null);
        EditText etName = inputView.findViewById(R.id.etInputName);
        etName.setHint(isFolder ? "Folder name" : "File name (e.g. notes.txt)");

        new MaterialAlertDialogBuilder(this, R.style.CorporateDialogTheme)
                .setTitle(isFolder ? R.string.create_folder : R.string.create_file)
                .setView(inputView)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Create", (dialogInterface, which) -> {
                    String enteredName = etName.getText().toString();
                    String currentDir = navigation.getCurrentPath();
                    FileCreation.Result result = isFolder
                            ? FileCreation.createFolder(currentDir, enteredName)
                            : FileCreation.createFile(currentDir, enteredName);

                    Toast.makeText(this, result.message, Toast.LENGTH_SHORT).show();
                    if (result.success) {
                        refreshAll();
                    }
                })
                .show();
    }

    private void showSortDialog() {
        final String[] options = {
                "Name (A - Z)",
                "Name (Z - A)",
                "Largest first",
                "Smallest first",
                "Newest first",
                "Oldest first"
        };
        int currentSort = preferencesManager.getSortMode();

        new MaterialAlertDialogBuilder(this, R.style.CorporateDialogTheme)
                .setTitle(R.string.sort_by)
                .setSingleChoiceItems(options, currentSort, (dialog, which) -> {
                    preferencesManager.setSortMode(which);
                    dialog.dismiss();
                    applyCurrentSortAndRefreshList();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void applyCurrentSortAndRefreshList() {
        List<FileItem> current = fileAdapter.getCurrentItems();
        if (!current.isEmpty()) {
            FileManager.sortItems(
                    current,
                    preferencesManager.getSortMode(),
                    preferencesManager.isFoldersFirst()
            );
            fileAdapter.submitList(current);
        } else {
            loadCurrentDirectory();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == PermissionManager.REQUEST_CODE_LEGACY_STORAGE) {
            boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            if (!granted) {
                Toast.makeText(this, "Storage permission denied.", Toast.LENGTH_SHORT).show();
            }
            refreshAll();
        }
    }
}
