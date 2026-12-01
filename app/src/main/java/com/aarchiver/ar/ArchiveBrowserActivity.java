package com.aarchiver.ar;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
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
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.TooltipCompat;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.aarchiver.ar.archive.ArchiveBrowserEngine;
import com.aarchiver.ar.archive.ArchiveEntryItem;
import com.aarchiver.ar.archive.ArchiveExtractor;
import com.aarchiver.ar.archive.ArchiveFormatDetector;
import com.aarchiver.ar.archive.ArchiveIndex;
import com.aarchiver.ar.archive.ArchivePasswordManager;
import com.aarchiver.ar.fs.FileCreation;
import com.aarchiver.ar.fs.FileNavigation;
import com.aarchiver.ar.fs.FileOperationManager;
import com.aarchiver.ar.fs.FileProperties;
import com.aarchiver.ar.model.FileItem;
import com.aarchiver.ar.ui.ArchiveEntryAdapter;
import com.aarchiver.ar.ui.BreadcrumbAdapter;
import com.aarchiver.ar.ui.FolderPickerAdapter;
import com.aarchiver.ar.ui.OperationProgressManager;
import com.aarchiver.ar.util.PreferencesManager;
import com.aarchiver.ar.util.PreferencesManager.SortMode;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;

import java.io.File;
import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Phase 4 Archive Browser: inspects supported archives without full extraction,
 * navigates internal directories with breadcrumbs, supports persistent multi-selection,
 * archive-local search, entry/folder properties, safe temp open/preview, and selective extraction.
 */
public class ArchiveBrowserActivity extends AppCompatActivity implements
        ArchiveEntryAdapter.OnEntryInteractionListener,
        BreadcrumbAdapter.OnBreadcrumbClickListener {

    public static final String EXTRA_ARCHIVE_PATH = "extra_archive_path";
    public static final String RESULT_FILES_CHANGED = "result_files_changed";

    private File archiveFile;
    private ArchiveFormatDetector.Format archiveFormat = ArchiveFormatDetector.Format.UNSUPPORTED;
    private ArchiveIndex archiveIndex;
    private String currentInternalPath = "";
    private boolean filesChanged = false;
    private boolean zipUnlockPromptShown = false;

    private SortMode sortMode = SortMode.NAME_AZ;
    private boolean foldersFirst = true;

    private final ArchivePasswordManager passwordManager = new ArchivePasswordManager();
    private FileOperationManager fileOperationManager;
    private final ExecutorService backgroundExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private AtomicBoolean activeScanCancel;
    private AtomicBoolean activeSearchCancel;

    private LinearLayout layoutHeader;
    private TextView tvArchiveTitle;
    private TextView tvFormatBadge;
    private ImageButton btnSearch;
    private ImageButton btnMore;

    private LinearLayout layoutSelectionBar;
    private TextView tvSelectionCount;

    private LinearLayout layoutSearchBar;
    private EditText etSearch;
    private TextView tvSearchStatus;

    private RecyclerView rvBreadcrumbs;
    private BreadcrumbAdapter breadcrumbAdapter;

    private LinearLayout layoutInfoCard;
    private TextView tvInfoArchiveSize;
    private TextView tvInfoCounts;
    private TextView tvInfoCompressed;
    private TextView tvInfoUncompressed;
    private LinearLayout layoutSingleStreamBanner;
    private TextView tvCurrentPath;

    private RecyclerView rvEntries;
    private ArchiveEntryAdapter entryAdapter;
    private ProgressBar pbLoading;
    private LinearLayout layoutEmpty;
    private TextView tvEmptyTitle;
    private TextView tvEmptySubtitle;
    private LinearLayout layoutError;
    private TextView tvErrorTitle;
    private TextView tvErrorMessage;
    private MaterialButton btnErrorRetry;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_archive_browser);

        String path = getIntent().getStringExtra(EXTRA_ARCHIVE_PATH);
        if (path == null || path.trim().isEmpty()) {
            Toast.makeText(this, R.string.cannot_open_file, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        archiveFile = new File(path);
        archiveFormat = ArchiveFormatDetector.detect(archiveFile);
        fileOperationManager = new FileOperationManager();

        PreferencesManager prefs = new PreferencesManager(this);
        sortMode = prefs.getSortMode();
        foldersFirst = true;

        initViews();
        setupBackNavigation();
        openArchive(false);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (activeScanCancel != null) activeScanCancel.set(true);
        if (activeSearchCancel != null) activeSearchCancel.set(true);
        passwordManager.clear();
        backgroundExecutor.shutdownNow();
        if (fileOperationManager != null) {
            fileOperationManager.shutdown();
        }
        if (isFinishing()) {
            ArchiveExtractor.cleanupTempPreviews(getCacheDir());
        }
    }

    private void initViews() {
        layoutHeader = findViewById(R.id.layout_archive_header);
        ImageButton btnBack = findViewById(R.id.btn_archive_back);
        tvArchiveTitle = findViewById(R.id.tv_archive_title);
        tvFormatBadge = findViewById(R.id.tv_archive_format_badge);
        btnSearch = findViewById(R.id.btn_archive_search);
        btnMore = findViewById(R.id.btn_archive_more);

        tvArchiveTitle.setText(archiveFile.getName());
        tvFormatBadge.setText(archiveFormat.label);

        TooltipCompat.setTooltipText(btnBack, getString(R.string.btn_go_back));
        TooltipCompat.setTooltipText(btnSearch, getString(R.string.action_search));
        TooltipCompat.setTooltipText(btnMore, getString(R.string.action_more));

        btnBack.setOnClickListener(v -> handleUpOrClose());
        btnSearch.setOnClickListener(v -> toggleSearchBar());
        btnMore.setOnClickListener(this::showArchiveMoreMenu);

        layoutSelectionBar = findViewById(R.id.layout_archive_selection_bar);
        tvSelectionCount = findViewById(R.id.tv_sel_count);
        ImageButton btnSelClose = findViewById(R.id.btn_sel_close);
        ImageButton btnSelExtract = findViewById(R.id.btn_sel_extract);
        ImageButton btnSelCopyStorage = findViewById(R.id.btn_sel_copy_storage);
        ImageButton btnSelShare = findViewById(R.id.btn_sel_share);
        ImageButton btnSelMore = findViewById(R.id.btn_sel_more);

        TooltipCompat.setTooltipText(btnSelClose, getString(R.string.clear_selection));
        TooltipCompat.setTooltipText(btnSelExtract, getString(R.string.archive_extract_selected));
        TooltipCompat.setTooltipText(btnSelCopyStorage, getString(R.string.archive_copy_to_storage));
        TooltipCompat.setTooltipText(btnSelShare, getString(R.string.action_share));
        TooltipCompat.setTooltipText(btnSelMore, getString(R.string.action_more));

        btnSelClose.setOnClickListener(v -> entryAdapter.clearSelection());
        btnSelExtract.setOnClickListener(v -> {
            boolean inSearch = layoutSearchBar.getVisibility() == View.VISIBLE && etSearch.getText().length() > 0;
            showExtractDestinationOptions(v, entryAdapter.getSelectedEntries(),
                    inSearch ? "" : currentInternalPath, false);
        });
        btnSelCopyStorage.setOnClickListener(v -> {
            boolean inSearch = layoutSearchBar.getVisibility() == View.VISIBLE && etSearch.getText().length() > 0;
            showExternalFolderPicker(entryAdapter.getSelectedEntries(),
                    inSearch ? "" : currentInternalPath, false);
        });
        btnSelShare.setOnClickListener(v -> shareSelectedEntries(entryAdapter.getSelectedEntries()));
        btnSelMore.setOnClickListener(this::showSelectionMoreMenu);

        layoutSearchBar = findViewById(R.id.layout_archive_search);
        etSearch = findViewById(R.id.et_archive_search);
        tvSearchStatus = findViewById(R.id.tv_archive_search_status);
        ImageButton btnSearchClear = findViewById(R.id.btn_archive_search_clear);
        btnSearchClear.setOnClickListener(v -> {
            if (etSearch.getText().length() > 0) {
                etSearch.setText("");
            } else {
                closeSearchBar();
            }
        });
        etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                executeArchiveSearch(s.toString());
            }
        });

        rvBreadcrumbs = findViewById(R.id.rv_archive_breadcrumbs);
        rvBreadcrumbs.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
        breadcrumbAdapter = new BreadcrumbAdapter(this, this);
        rvBreadcrumbs.setAdapter(breadcrumbAdapter);

        layoutInfoCard = findViewById(R.id.layout_archive_info_card);
        tvInfoArchiveSize = findViewById(R.id.tv_info_archive_size);
        tvInfoCounts = findViewById(R.id.tv_info_counts);
        tvInfoCompressed = findViewById(R.id.tv_info_compressed);
        tvInfoUncompressed = findViewById(R.id.tv_info_uncompressed);
        layoutSingleStreamBanner = findViewById(R.id.layout_single_stream_banner);
        tvCurrentPath = findViewById(R.id.tv_archive_current_path);

        rvEntries = findViewById(R.id.rv_archive_entries);
        LinearLayoutManager layoutManager = new LinearLayoutManager(this);
        rvEntries.setLayoutManager(layoutManager);
        entryAdapter = new ArchiveEntryAdapter(this, this);
        rvEntries.setAdapter(entryAdapter);
        rvEntries.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                if (dy > 0 && entryAdapter.hasMoreToLoad()) {
                    int visibleCount = layoutManager.getChildCount();
                    int totalCount = layoutManager.getItemCount();
                    int firstVisible = layoutManager.findFirstVisibleItemPosition();
                    if ((visibleCount + firstVisible) >= totalCount - 20) {
                        entryAdapter.loadNextPage();
                    }
                }
            }
        });

        pbLoading = findViewById(R.id.pb_archive_loading);
        layoutEmpty = findViewById(R.id.layout_archive_empty);
        tvEmptyTitle = findViewById(R.id.tv_archive_empty_title);
        tvEmptySubtitle = findViewById(R.id.tv_archive_empty_subtitle);
        layoutError = findViewById(R.id.layout_archive_error);
        tvErrorTitle = findViewById(R.id.tv_archive_error_title);
        tvErrorMessage = findViewById(R.id.tv_archive_error_message);
        btnErrorRetry = findViewById(R.id.btn_archive_error_retry);
        MaterialButton btnErrorClose = findViewById(R.id.btn_archive_error_close);

        btnErrorRetry.setOnClickListener(v -> openArchive(false));
        btnErrorClose.setOnClickListener(v -> finish());
    }

    private void setupBackNavigation() {
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (layoutSearchBar.getVisibility() == View.VISIBLE) {
                    closeSearchBar();
                    return;
                }
                if (entryAdapter.isSelectionMode()) {
                    entryAdapter.clearSelection();
                    return;
                }
                if (archiveIndex != null && !currentInternalPath.isEmpty()) {
                    currentInternalPath = ArchiveIndex.parentOf(currentInternalPath);
                    renderCurrentDirectory();
                    return;
                }
                finish();
            }
        });
    }

    private void handleUpOrClose() {
        if (layoutSearchBar.getVisibility() == View.VISIBLE) {
            closeSearchBar();
            return;
        }
        if (archiveIndex != null && !currentInternalPath.isEmpty()) {
            currentInternalPath = ArchiveIndex.parentOf(currentInternalPath);
            renderCurrentDirectory();
        } else {
            finish();
        }
    }

    private void openArchive(boolean isRetryPassword) {
        if (!archiveFormat.canBrowse) {
            String msg = archiveFormat == ArchiveFormatDetector.Format.RAR
                    ? getString(R.string.archive_rar_unavailable)
                    : getString(R.string.archive_unsupported);
            showErrorState("Browsing Unavailable", msg, false);
            return;
        }

        if (activeScanCancel != null) activeScanCancel.set(true);
        AtomicBoolean scanCancel = new AtomicBoolean(false);
        activeScanCancel = scanCancel;

        showLoadingState();
        char[] pwd = passwordManager.getPasswordCopy();
        backgroundExecutor.execute(() -> {
            ArchiveBrowserEngine.ScanResult result = ArchiveBrowserEngine.scan(archiveFile, pwd, scanCancel);
            mainHandler.post(() -> {
                if (scanCancel.get() || isFinishing() || isDestroyed()) return;
                handleScanResult(result, isRetryPassword);
            });
        });
    }

    private void handleScanResult(ArchiveBrowserEngine.ScanResult result, boolean isRetryPassword) {
        if (result.status == ArchiveBrowserEngine.Status.CANCELLED) {
            return;
        }
        if (result.status == ArchiveBrowserEngine.Status.NEEDS_PASSWORD
                || result.status == ArchiveBrowserEngine.Status.WRONG_PASSWORD) {
            boolean retry = isRetryPassword || result.status == ArchiveBrowserEngine.Status.WRONG_PASSWORD;
            passwordManager.clear();
            ArchivePasswordManager.promptPassword(this, archiveFile.getName(), retry, null,
                    new ArchivePasswordManager.PasswordPromptCallback() {
                        @Override
                        public void onPasswordSubmitted(char[] password) {
                            passwordManager.setPassword(password);
                            Arrays.fill(password, '\0');
                            openArchive(true);
                        }

                        @Override
                        public void onCancelled() {
                            showErrorState("Encrypted Archive",
                                    "A password is required to open this archive.", true);
                        }
                    });
            return;
        }
        if (result.status != ArchiveBrowserEngine.Status.SUCCESS || result.index == null) {
            showErrorState("Cannot Open Archive",
                    result.message != null ? result.message : "Archive may be corrupted or unreadable.",
                    true);
            return;
        }

        this.archiveIndex = result.index;
        if (!archiveIndex.hasFolder(currentInternalPath)) {
            currentInternalPath = "";
        }
        populateArchiveInfoCard();
        renderCurrentDirectory();

        if (archiveIndex.isEncrypted() && !passwordManager.hasPassword() && !zipUnlockPromptShown
                && archiveFormat == ArchiveFormatDetector.Format.ZIP) {
            zipUnlockPromptShown = true;
            promptAndVerifyZipPassword(false, null);
        }
    }

    private void promptAndVerifyZipPassword(boolean isRetry, Runnable onUnlocked) {
        ArchivePasswordManager.promptPassword(this, archiveFile.getName(), isRetry,
                isRetry ? null : "This archive contains encrypted entries. Enter password to unlock or Cancel to inspect metadata only.",
                new ArchivePasswordManager.PasswordPromptCallback() {
                    @Override
                    public void onPasswordSubmitted(char[] password) {
                        backgroundExecutor.execute(() -> {
                            ArchiveBrowserEngine.Status verifyStatus =
                                    ArchiveBrowserEngine.verifyZipPassword(archiveFile, Arrays.copyOf(password, password.length));
                            mainHandler.post(() -> {
                                if (isFinishing() || isDestroyed()) {
                                    Arrays.fill(password, '\0');
                                    return;
                                }
                                if (verifyStatus == ArchiveBrowserEngine.Status.SUCCESS) {
                                    passwordManager.setPassword(password);
                                    Arrays.fill(password, '\0');
                                    Toast.makeText(ArchiveBrowserActivity.this,
                                            "Archive unlocked", Toast.LENGTH_SHORT).show();
                                    if (onUnlocked != null) onUnlocked.run();
                                } else {
                                    Arrays.fill(password, '\0');
                                    passwordManager.clear();
                                    promptAndVerifyZipPassword(true, onUnlocked);
                                }
                            });
                        });
                    }

                    @Override
                    public void onCancelled() {
                        // Keep archive browser state so user can still inspect entries & properties.
                    }
                });
    }

    private void populateArchiveInfoCard() {
        if (archiveIndex == null) return;
        layoutInfoCard.setVisibility(View.VISIBLE);
        tvInfoArchiveSize.setText("Archive: " + Formatter.formatShortFileSize(this, archiveIndex.getArchiveSizeBytes()));
        tvInfoCounts.setText(archiveIndex.getTotalEntries() + " entries ("
                + archiveIndex.getTotalFolders() + " folders, "
                + archiveIndex.getTotalFiles() + " files)");
        tvInfoCompressed.setText("Compressed: " + (archiveIndex.hasKnownCompressedSize()
                ? Formatter.formatShortFileSize(this, archiveIndex.getTotalCompressedSize())
                : "N/A"));
        tvInfoUncompressed.setText("Uncompressed: " + (archiveIndex.hasKnownUncompressedSize()
                ? Formatter.formatShortFileSize(this, archiveIndex.getTotalUncompressedSize())
                : "N/A"));
        layoutSingleStreamBanner.setVisibility(archiveIndex.isSingleStream() ? View.VISIBLE : View.GONE);
    }

    private void renderCurrentDirectory() {
        if (archiveIndex == null) return;
        List<FileNavigation.BreadcrumbSegment> segments =
                ArchiveIndex.buildBreadcrumbs(archiveFile.getName(), currentInternalPath);
        breadcrumbAdapter.submitSegments(segments);
        if (!segments.isEmpty()) {
            rvBreadcrumbs.scrollToPosition(segments.size() - 1);
        }

        tvCurrentPath.setText(currentInternalPath.isEmpty() ? "/" : "/" + currentInternalPath);

        if (layoutSearchBar.getVisibility() == View.VISIBLE && etSearch.getText().length() > 0) {
            executeArchiveSearch(etSearch.getText().toString());
            return;
        }

        List<ArchiveEntryItem> children = archiveIndex.getChildren(currentInternalPath, sortMode, foldersFirst);
        entryAdapter.submitEntries(children, false);
        if (children.isEmpty()) {
            tvEmptyTitle.setText(R.string.empty_folder_title);
            tvEmptySubtitle.setText(R.string.archive_empty_subtitle);
            showContentState(false);
        } else {
            showContentState(true);
        }
    }

    private void showLoadingState() {
        pbLoading.setVisibility(View.VISIBLE);
        rvEntries.setVisibility(View.GONE);
        layoutEmpty.setVisibility(View.GONE);
        layoutError.setVisibility(View.GONE);
    }

    private void showContentState(boolean hasItems) {
        pbLoading.setVisibility(View.GONE);
        layoutError.setVisibility(View.GONE);
        rvEntries.setVisibility(hasItems ? View.VISIBLE : View.GONE);
        layoutEmpty.setVisibility(hasItems ? View.GONE : View.VISIBLE);
    }

    private void showErrorState(String title, String message, boolean showRetry) {
        pbLoading.setVisibility(View.GONE);
        rvEntries.setVisibility(View.GONE);
        layoutEmpty.setVisibility(View.GONE);
        layoutError.setVisibility(View.VISIBLE);
        tvErrorTitle.setText(title);
        tvErrorMessage.setText(message);
        btnErrorRetry.setVisibility(showRetry ? View.VISIBLE : View.GONE);
    }

    // =========================================================================
    // ArchiveEntryAdapter & BreadcrumbAdapter Callbacks
    // =========================================================================

    @Override
    public void onEntryClick(ArchiveEntryItem entry) {
        if (entryAdapter.isSelectionMode()) {
            entryAdapter.toggleSelection(entry);
            return;
        }
        if (entry.isDirectory()) {
            if (layoutSearchBar.getVisibility() == View.VISIBLE) {
                closeSearchBar();
            }
            currentInternalPath = entry.getInternalPath();
            renderCurrentDirectory();
        } else {
            showEntryActionBottomSheet(entry);
        }
    }

    @Override
    public void onEntryLongClick(ArchiveEntryItem entry) {
        if (!entryAdapter.isSelectionMode()) {
            entryAdapter.enterSelectionWith(entry);
        } else {
            entryAdapter.toggleSelection(entry);
        }
    }

    @Override
    public void onSelectionChanged(int selectedCount, boolean inSelectionMode) {
        if (inSelectionMode) {
            layoutHeader.setVisibility(View.GONE);
            layoutSelectionBar.setVisibility(View.VISIBLE);
            tvSelectionCount.setText(getString(R.string.selected_count, selectedCount));
        } else {
            layoutSelectionBar.setVisibility(View.GONE);
            layoutHeader.setVisibility(View.VISIBLE);
        }
    }

    @Override
    public void onBreadcrumbClick(FileNavigation.BreadcrumbSegment segment) {
        // Preserve active selections intentionally across archive breadcrumb navigation.
        if (layoutSearchBar.getVisibility() == View.VISIBLE) {
            closeSearchBar();
        }
        String target = segment.fullPath != null ? segment.fullPath : "";
        if (!target.equals(currentInternalPath)) {
            currentInternalPath = target;
            renderCurrentDirectory();
        }
    }

    // =========================================================================
    // Archive-Local Search
    // =========================================================================

    private void toggleSearchBar() {
        if (archiveIndex == null) return;
        if (layoutSearchBar.getVisibility() == View.VISIBLE) {
            closeSearchBar();
        } else {
            layoutSearchBar.setVisibility(View.VISIBLE);
            etSearch.requestFocus();
        }
    }

    private void closeSearchBar() {
        if (activeSearchCancel != null) activeSearchCancel.set(true);
        etSearch.setText("");
        tvSearchStatus.setVisibility(View.GONE);
        layoutSearchBar.setVisibility(View.GONE);
        renderCurrentDirectory();
    }

    private void executeArchiveSearch(String query) {
        if (archiveIndex == null) return;
        if (activeSearchCancel != null) activeSearchCancel.set(true);

        String trimmed = query == null ? "" : query.trim();
        if (trimmed.isEmpty()) {
            tvSearchStatus.setVisibility(View.GONE);
            renderCurrentDirectory();
            return;
        }

        AtomicBoolean searchCancel = new AtomicBoolean(false);
        activeSearchCancel = searchCancel;

        backgroundExecutor.execute(() -> {
            List<ArchiveEntryItem> matches = archiveIndex.search(trimmed, searchCancel);
            mainHandler.post(() -> {
                if (searchCancel.get() || isFinishing() || isDestroyed()) return;
                tvSearchStatus.setVisibility(View.VISIBLE);
                String status = matches.size() + " match(es) in " + archiveFile.getName();
                if (archiveFormat == ArchiveFormatDetector.Format.TAR
                        || archiveFormat == ArchiveFormatDetector.Format.TAR_GZ) {
                    status += " • Indexed from sequential stream";
                }
                tvSearchStatus.setText(status);
                entryAdapter.submitEntries(matches, true);
                if (matches.isEmpty()) {
                    tvEmptyTitle.setText(R.string.archive_search_empty_title);
                    tvEmptySubtitle.setText(R.string.archive_search_empty_subtitle);
                    showContentState(false);
                } else {
                    showContentState(true);
                }
            });
        });
    }

    // =========================================================================
    // Entry Contextual Bottom Sheet (Open/Preview, Extract, Folder, Share, Props)
    // =========================================================================

    private void showEntryActionBottomSheet(ArchiveEntryItem entry) {
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        View sheetView = LayoutInflater.from(this).inflate(R.layout.bottom_sheet_archive_entry, null);

        ImageView ivIcon = sheetView.findViewById(R.id.iv_archive_sheet_icon);
        TextView tvName = sheetView.findViewById(R.id.tv_archive_sheet_name);
        TextView tvMeta = sheetView.findViewById(R.id.tv_archive_sheet_meta);
        View rowOpen = sheetView.findViewById(R.id.row_archive_entry_open);
        TextView tvOpenLabel = sheetView.findViewById(R.id.tv_archive_entry_open_label);
        View rowExtract = sheetView.findViewById(R.id.row_archive_entry_extract);
        View rowOpenFolder = sheetView.findViewById(R.id.row_archive_entry_open_folder);
        View rowShare = sheetView.findViewById(R.id.row_archive_entry_share);
        View rowProps = sheetView.findViewById(R.id.row_archive_entry_properties);

        tvName.setText(entry.getName());
        String sizeStr = entry.getUncompressedSize() >= 0
                ? Formatter.formatShortFileSize(this, entry.getUncompressedSize())
                : "Unknown size";
        tvMeta.setText(entry.getInternalPath() + " • " + sizeStr);
        ivIcon.setImageResource(entry.isDirectory() ? R.drawable.ic_folder : R.drawable.ic_file_generic);

        boolean inSearch = layoutSearchBar.getVisibility() == View.VISIBLE && etSearch.getText().length() > 0;
        rowOpenFolder.setVisibility(inSearch ? View.VISIBLE : View.GONE);

        if (entry.isTextPreviewCandidate()) {
            tvOpenLabel.setText("Preview Text / Open");
        } else {
            tvOpenLabel.setText(R.string.archive_entry_open_preview);
        }

        rowOpen.setOnClickListener(v -> {
            dialog.dismiss();
            openOrPreviewEntry(entry);
        });

        rowExtract.setOnClickListener(v -> {
            dialog.dismiss();
            showExtractDestinationOptions(btnMore, Collections.singletonList(entry),
                    inSearch ? "" : currentInternalPath, false);
        });

        rowOpenFolder.setOnClickListener(v -> {
            dialog.dismiss();
            String parent = entry.getParentPath();
            closeSearchBar();
            currentInternalPath = parent;
            renderCurrentDirectory();
        });

        rowShare.setOnClickListener(v -> {
            dialog.dismiss();
            shareSelectedEntries(Collections.singletonList(entry));
        });

        rowProps.setOnClickListener(v -> {
            dialog.dismiss();
            showEntryPropertiesDialog(entry);
        });

        dialog.setContentView(sheetView);
        dialog.show();
    }

    private void openOrPreviewEntry(ArchiveEntryItem entry) {
        if (entry.isSymlink() || entry.isUnsafePath()) {
            Toast.makeText(this, R.string.archive_unsafe_entry_blocked, Toast.LENGTH_LONG).show();
            return;
        }
        if (entry.isEncrypted() && !passwordManager.hasPassword()) {
            promptForOperationPassword(false, () -> openOrPreviewEntry(entry));
            return;
        }
        if (entry.isTextPreviewCandidate()) {
            AtomicBoolean cancel = new AtomicBoolean(false);
            char[] pwd = passwordManager.getPasswordCopy();
            backgroundExecutor.execute(() -> {
                ArchiveExtractor.TextPreviewResult res =
                        ArchiveExtractor.readTextPreview(archiveFile, entry, pwd, cancel);
                mainHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (res.wrongPassword) {
                        passwordManager.clear();
                        promptForOperationPassword(true, () -> openOrPreviewEntry(entry));
                        return;
                    }
                    if (!res.success) {
                        Toast.makeText(this, res.message != null ? res.message : "Cannot preview entry",
                                Toast.LENGTH_LONG).show();
                        return;
                    }
                    showTextPreviewDialog(entry, res);
                });
            });
            return;
        }
        extractEntryToTempAndOpenExternally(entry);
    }

    private void showTextPreviewDialog(ArchiveEntryItem entry, ArchiveExtractor.TextPreviewResult res) {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_archive_text_preview, null);
        TextView tvTitle = view.findViewById(R.id.tv_preview_title);
        TextView tvSubtitle = view.findViewById(R.id.tv_preview_subtitle);
        TextView tvBody = view.findViewById(R.id.tv_preview_body);
        MaterialButton btnOpenExternal = view.findViewById(R.id.btn_preview_open_external);
        MaterialButton btnClose = view.findViewById(R.id.btn_preview_close);

        tvTitle.setText(entry.getName());
        String sub = entry.getInternalPath();
        if (res.truncated) {
            sub += " • Showing first 256 KB (read-only)";
        } else {
            sub += " • Read-only preview";
        }
        tvSubtitle.setText(sub);
        tvBody.setText(res.text != null ? res.text : "");

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(view)
                .create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        btnOpenExternal.setOnClickListener(v -> {
            dialog.dismiss();
            extractEntryToTempAndOpenExternally(entry);
        });
        btnClose.setOnClickListener(v -> dialog.dismiss());
        dialog.show();
    }

    private void extractEntryToTempAndOpenExternally(ArchiveEntryItem entry) {
        if (entry.isEncrypted() && !passwordManager.hasPassword()) {
            promptForOperationPassword(false, () -> extractEntryToTempAndOpenExternally(entry));
            return;
        }
        fileOperationManager.executeTempEntryExtract(this, archiveFile, entry,
                passwordManager.getPasswordCopy(), result -> {
                    if (result.cancelled) return;
                    if (result.wrongPassword) {
                        passwordManager.clear();
                        promptForOperationPassword(true, () -> extractEntryToTempAndOpenExternally(entry));
                        return;
                    }
                    if (!result.success || result.tempFile == null) {
                        Toast.makeText(this,
                                result.message != null ? result.message : getString(R.string.cannot_open_file),
                                Toast.LENGTH_LONG).show();
                        return;
                    }
                    openTempFileWithExternalApp(result.tempFile, entry.getExtension());
                });
    }

    private void openTempFileWithExternalApp(File tempFile, String extension) {
        try {
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", tempFile);
            String mimeType = FileProperties.resolveMimeType(extension);
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, mimeType);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(intent, getString(R.string.action_open)));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.no_app_to_open, Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, R.string.cannot_open_file, Toast.LENGTH_SHORT).show();
        }
    }

    private void shareSelectedEntries(List<ArchiveEntryItem> entries) {
        if (entries == null || entries.isEmpty()) return;

        List<ArchiveEntryItem> filesOnly = new ArrayList<>();
        int folderCount = 0;
        for (ArchiveEntryItem entry : entries) {
            if (entry.isDirectory()) {
                folderCount++;
            } else if (!entry.isSymlink() && !entry.isUnsafePath()) {
                filesOnly.add(entry);
            }
        }

        if (filesOnly.isEmpty()) {
            Toast.makeText(this, R.string.archive_share_folders_excluded, Toast.LENGTH_LONG).show();
            return;
        }
        if (folderCount > 0) {
            Toast.makeText(this, R.string.share_folders_excluded_notice, Toast.LENGTH_SHORT).show();
        }

        for (ArchiveEntryItem item : filesOnly) {
            if (item.isEncrypted() && !passwordManager.hasPassword()) {
                promptForOperationPassword(false, () -> shareSelectedEntries(entries));
                return;
            }
        }

        OperationProgressManager progress = new OperationProgressManager(this);
        progress.show("Preparing file(s) to share", false);

        char[] pwd = passwordManager.getPasswordCopy();
        backgroundExecutor.execute(() -> {
            List<File> tempFiles = new ArrayList<>();
            List<String> extensions = new ArrayList<>();
            boolean wrongPwd = false;
            boolean cancelled = false;
            String errMsg = null;

            for (ArchiveEntryItem item : filesOnly) {
                char[] itemPwd = pwd != null ? Arrays.copyOf(pwd, pwd.length) : null;
                ArchiveExtractor.TempExtractResult res = ArchiveExtractor.extractSingleToTemp(
                        archiveFile, item, itemPwd, getCacheDir(), progress, progress.getCancellationFlag());
                if (res.cancelled) {
                    cancelled = true;
                    break;
                }
                if (res.wrongPassword) {
                    wrongPwd = true;
                    errMsg = res.message;
                    break;
                }
                if (!res.success || res.tempFile == null) {
                    errMsg = res.message;
                    break;
                }
                tempFiles.add(res.tempFile);
                extensions.add(item.getExtension());
            }
            if (pwd != null) Arrays.fill(pwd, '\0');
            progress.dismiss();

            boolean finalWrongPwd = wrongPwd;
            boolean finalCancelled = cancelled;
            String finalErrMsg = errMsg;

            mainHandler.post(() -> {
                if (isFinishing() || isDestroyed() || finalCancelled) return;
                if (finalWrongPwd) {
                    passwordManager.clear();
                    promptForOperationPassword(true, () -> shareSelectedEntries(entries));
                    return;
                }
                if (tempFiles.isEmpty()) {
                    Toast.makeText(this, finalErrMsg != null ? finalErrMsg : getString(R.string.share_failed),
                            Toast.LENGTH_LONG).show();
                    return;
                }
                launchShareIntent(tempFiles, extensions);
            });
        });
    }

    private void launchShareIntent(List<File> files, List<String> extensions) {
        try {
            String authority = getPackageName() + ".fileprovider";
            if (files.size() == 1) {
                File single = files.get(0);
                Uri uri = FileProvider.getUriForFile(this, authority, single);
                Intent intent = new Intent(Intent.ACTION_SEND);
                intent.setType(FileProperties.resolveMimeType(extensions.get(0)));
                intent.putExtra(Intent.EXTRA_STREAM, uri);
                intent.setClipData(ClipData.newRawUri(single.getName(), uri));
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(Intent.createChooser(intent, getString(R.string.share_chooser_title)));
            } else {
                ArrayList<Uri> uris = new ArrayList<>(files.size());
                ClipData clipData = null;
                for (File f : files) {
                    Uri uri = FileProvider.getUriForFile(this, authority, f);
                    uris.add(uri);
                    if (clipData == null) {
                        clipData = ClipData.newRawUri(f.getName(), uri);
                    } else {
                        clipData.addItem(new ClipData.Item(uri));
                    }
                }
                Intent intent = new Intent(Intent.ACTION_SEND_MULTIPLE);
                intent.setType("*/*");
                intent.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
                if (clipData != null) intent.setClipData(clipData);
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(Intent.createChooser(intent, getString(R.string.share_chooser_title)));
            }
        } catch (Exception e) {
            Toast.makeText(this, R.string.share_failed, Toast.LENGTH_SHORT).show();
        }
    }

    // =========================================================================
    // Selective Extraction & Destination Chooser
    // =========================================================================

    private void showExtractDestinationOptions(
            View anchor,
            List<ArchiveEntryItem> entries,
            String basePrefix,
            boolean extractAll) {
        PopupMenu popup = new PopupMenu(this, anchor);
        popup.getMenu().add(0, 1, 0, R.string.archive_extract_here);
        popup.getMenu().add(0, 2, 1, R.string.archive_extract_to);
        popup.getMenu().add(0, 3, 2, R.string.archive_extract_new_folder);

        popup.setOnMenuItemClickListener(item -> {
            File parent = archiveFile.getParentFile();
            if (parent == null) parent = new File(FileNavigation.ROOT_PATH);

            if (item.getItemId() == 1) {
                runSelectiveExtraction(parent, entries, basePrefix, extractAll);
                return true;
            }
            if (item.getItemId() == 2) {
                showExternalFolderPicker(entries, basePrefix, extractAll);
                return true;
            }
            if (item.getItemId() == 3) {
                File newFolder = new File(parent, defaultArchiveFolderName());
                runSelectiveExtraction(newFolder, entries, basePrefix, extractAll);
                return true;
            }
            return false;
        });
        popup.show();
    }

    private void showExternalFolderPicker(
            List<ArchiveEntryItem> entries,
            String basePrefix,
            boolean extractAll) {
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_move_destination, null);
        TextView tvCurrentDest = dialogView.findViewById(R.id.tv_move_current_path);
        View rowParent = dialogView.findViewById(R.id.row_move_parent);
        RecyclerView rvFolders = dialogView.findViewById(R.id.rv_move_folders);
        TextView tvNoSubfolders = dialogView.findViewById(R.id.tv_move_no_subfolders);
        ImageButton btnNewFolder = dialogView.findViewById(R.id.btn_move_new_folder);
        MaterialButton btnCancel = dialogView.findViewById(R.id.btn_move_cancel);
        MaterialButton btnConfirm = dialogView.findViewById(R.id.btn_move_confirm);

        btnConfirm.setText(R.string.btn_extract_here);

        File startDir = archiveFile.getParentFile();
        if (startDir == null || !startDir.isDirectory()) {
            startDir = new File(FileNavigation.ROOT_PATH);
        }
        final File[] browsedDir = new File[]{startDir};

        AlertDialog pickerDialog = new AlertDialog.Builder(this).setView(dialogView).create();
        if (pickerDialog.getWindow() != null) {
            pickerDialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        final FolderPickerAdapter[] adapterHolder = new FolderPickerAdapter[1];
        Runnable refreshPicker = () -> {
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
            adapterHolder[0].submitFolders(subDirs);
            tvNoSubfolders.setVisibility(subDirs.isEmpty() ? View.VISIBLE : View.GONE);
        };

        adapterHolder[0] = new FolderPickerAdapter(this, Collections.emptyList(),
                new FolderPickerAdapter.OnFolderSelectedListener() {
                    @Override
                    public void onFolderTapped(File folder) {
                        browsedDir[0] = folder;
                        refreshPicker.run();
                    }

                    @Override
                    public void onBlockedFolderTapped(File folder) {}
                });

        rvFolders.setLayoutManager(new LinearLayoutManager(this));
        rvFolders.setAdapter(adapterHolder[0]);

        rowParent.setOnClickListener(v -> {
            File parent = browsedDir[0].getParentFile();
            if (parent != null && parent.getAbsolutePath().length() >= FileNavigation.ROOT_PATH.length()) {
                browsedDir[0] = parent;
            } else {
                browsedDir[0] = new File(FileNavigation.ROOT_PATH);
            }
            refreshPicker.run();
        });

        btnNewFolder.setOnClickListener(v -> showCreateFolderInsidePicker(browsedDir[0], refreshPicker));
        btnCancel.setOnClickListener(v -> pickerDialog.dismiss());
        btnConfirm.setOnClickListener(v -> {
            pickerDialog.dismiss();
            runSelectiveExtraction(browsedDir[0], entries, basePrefix, extractAll);
        });

        refreshPicker.run();
        pickerDialog.show();
    }

    private void showCreateFolderInsidePicker(File parentDir, Runnable onCreated) {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_input, null);
        TextView tvTitle = view.findViewById(R.id.tv_dialog_input_title);
        EditText etInput = view.findViewById(R.id.et_dialog_input);
        TextView tvError = view.findViewById(R.id.tv_dialog_input_error);
        MaterialButton btnCancel = view.findViewById(R.id.btn_dialog_cancel);
        MaterialButton btnConfirm = view.findViewById(R.id.btn_dialog_confirm);

        tvTitle.setText(R.string.create_folder);
        etInput.setHint(R.string.hint_folder_name);

        AlertDialog dialog = new AlertDialog.Builder(this).setView(view).create();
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

    private void runSelectiveExtraction(
            File destination,
            List<ArchiveEntryItem> entries,
            String basePrefix,
            boolean extractAll) {
        if (requiresPasswordForSelection(entries, extractAll) && !passwordManager.hasPassword()) {
            promptForOperationPassword(false,
                    () -> runSelectiveExtraction(destination, entries, basePrefix, extractAll));
            return;
        }

        List<ArchiveEntryItem> targets = extractAll ? null : entries;
        fileOperationManager.executeSelectiveArchiveExtract(
                this,
                archiveFile,
                destination,
                targets,
                basePrefix,
                passwordManager.getPasswordCopy(),
                result -> {
                    if (result.wrongPassword) {
                        passwordManager.clear();
                        promptForOperationPassword(true,
                                () -> runSelectiveExtraction(destination, entries, basePrefix, extractAll));
                        return;
                    }
                    if (result.outcome == ArchiveManager.Outcome.SUCCESS || result.extractedCount > 0) {
                        filesChanged = true;
                        Intent data = new Intent();
                        data.putExtra(RESULT_FILES_CHANGED, true);
                        setResult(RESULT_OK, data);
                    }
                    if (result.outcome == ArchiveManager.Outcome.SUCCESS) {
                        entryAdapter.clearSelection();
                    }
                    if (result.message != null && !result.message.isEmpty()) {
                        Toast.makeText(this, result.message, Toast.LENGTH_LONG).show();
                    }
                });
    }

    private boolean requiresPasswordForSelection(List<ArchiveEntryItem> entries, boolean extractAll) {
        if (archiveIndex == null || !archiveIndex.isEncrypted()) return false;
        if (extractAll || entries == null) return true;
        for (ArchiveEntryItem entry : entries) {
            if (entry.isEncrypted() || entry.isDirectory()) return true;
        }
        return false;
    }

    private void promptForOperationPassword(boolean isRetry, Runnable onPasswordProvided) {
        ArchivePasswordManager.promptPassword(this, archiveFile.getName(), isRetry, null,
                new ArchivePasswordManager.PasswordPromptCallback() {
                    @Override
                    public void onPasswordSubmitted(char[] password) {
                        passwordManager.setPassword(password);
                        Arrays.fill(password, '\0');
                        if (onPasswordProvided != null) onPasswordProvided.run();
                    }

                    @Override
                    public void onCancelled() {
                        // Keep ArchiveBrowserActivity state intact.
                    }
                });
    }

    private String defaultArchiveFolderName() {
        String name = archiveFile.getName();
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".tgz")) return name.substring(0, name.length() - 4);
        if (!archiveFormat.suffix.isEmpty() && lower.endsWith(archiveFormat.suffix)
                && name.length() > archiveFormat.suffix.length()) {
            return name.substring(0, name.length() - archiveFormat.suffix.length());
        }
        return name + "_extracted";
    }

    // =========================================================================
    // Header More Menu & Selection More Menu
    // =========================================================================

    private void showArchiveMoreMenu(View anchor) {
        PopupMenu popup = new PopupMenu(this, anchor);
        popup.getMenuInflater().inflate(R.menu.menu_archive_browser, popup.getMenu());

        MenuItem extractFolderItem = popup.getMenu().findItem(R.id.menu_archive_extract_folder);
        if (extractFolderItem != null) {
            boolean showExtractFolder = archiveIndex != null
                    && !archiveIndex.isSingleStream()
                    && !currentInternalPath.isEmpty();
            extractFolderItem.setVisible(showExtractFolder);
        }

        popup.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if (id == R.id.menu_archive_extract_all) {
                showExtractDestinationOptions(anchor, null, "", true);
                return true;
            }
            if (id == R.id.menu_archive_extract_folder) {
                if (archiveIndex != null && !currentInternalPath.isEmpty()) {
                    ArchiveEntryItem currentDirEntry = archiveIndex.getEntry(currentInternalPath);
                    if (currentDirEntry != null) {
                        showExtractDestinationOptions(anchor,
                                Collections.singletonList(currentDirEntry), currentInternalPath, false);
                    }
                }
                return true;
            }
            if (id == R.id.menu_archive_sort) {
                showSortDialog();
                return true;
            }
            if (id == R.id.menu_archive_test) {
                runTestArchive();
                return true;
            }
            if (id == R.id.menu_archive_properties) {
                showArchivePropertiesDialog();
                return true;
            }
            if (id == R.id.menu_archive_refresh) {
                openArchive(false);
                return true;
            }
            if (id == R.id.menu_archive_close) {
                finish();
                return true;
            }
            return false;
        });
        popup.show();
    }

    private void showSelectionMoreMenu(View anchor) {
        PopupMenu popup = new PopupMenu(this, anchor);
        popup.getMenuInflater().inflate(R.menu.menu_archive_selection_more, popup.getMenu());

        MenuItem propsItem = popup.getMenu().findItem(R.id.menu_archive_sel_properties);
        if (propsItem != null) {
            propsItem.setVisible(entryAdapter.getSelectedCount() == 1);
        }

        popup.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if (id == R.id.menu_archive_sel_select_all) {
                entryAdapter.selectAllCurrent();
                return true;
            }
            if (id == R.id.menu_archive_sel_deselect_all) {
                entryAdapter.clearSelection();
                return true;
            }
            if (id == R.id.menu_archive_sel_properties) {
                List<ArchiveEntryItem> selected = entryAdapter.getSelectedEntries();
                if (selected.size() == 1) {
                    showEntryPropertiesDialog(selected.get(0));
                }
                return true;
            }
            return false;
        });
        popup.show();
    }

    private void runTestArchive() {
        if (archiveIndex != null && archiveIndex.isEncrypted() && !passwordManager.hasPassword()) {
            promptForOperationPassword(false, this::runTestArchive);
            return;
        }
        fileOperationManager.executeArchiveTest(this, archiveFile, passwordManager.getPasswordCopy(),
                (ok, message) -> {
                    if (!ok && message != null && message.toLowerCase(Locale.ROOT).contains("password")) {
                        passwordManager.clear();
                        promptForOperationPassword(true, this::runTestArchive);
                        return;
                    }
                    if (message != null && !message.isEmpty()) {
                        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
                    }
                });
    }

    private void showSortDialog() {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_sort, null);
        RadioGroup rgSort = view.findViewById(R.id.rg_sort_options);
        CheckBox cbFoldersFirst = view.findViewById(R.id.cb_folders_first);

        cbFoldersFirst.setChecked(foldersFirst);
        switch (sortMode) {
            case NAME_ZA: rgSort.check(R.id.rb_sort_name_za); break;
            case LARGEST_FIRST: rgSort.check(R.id.rb_sort_largest); break;
            case SMALLEST_FIRST: rgSort.check(R.id.rb_sort_smallest); break;
            case NEWEST_FIRST: rgSort.check(R.id.rb_sort_newest); break;
            case OLDEST_FIRST: rgSort.check(R.id.rb_sort_oldest); break;
            case NAME_AZ:
            default: rgSort.check(R.id.rb_sort_name_az); break;
        }

        AlertDialog dialog = new AlertDialog.Builder(this).setView(view).create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        rgSort.setOnCheckedChangeListener((group, checkedId) -> {
            if (checkedId == R.id.rb_sort_name_za) sortMode = SortMode.NAME_ZA;
            else if (checkedId == R.id.rb_sort_largest) sortMode = SortMode.LARGEST_FIRST;
            else if (checkedId == R.id.rb_sort_smallest) sortMode = SortMode.SMALLEST_FIRST;
            else if (checkedId == R.id.rb_sort_newest) sortMode = SortMode.NEWEST_FIRST;
            else if (checkedId == R.id.rb_sort_oldest) sortMode = SortMode.OLDEST_FIRST;
            else sortMode = SortMode.NAME_AZ;
            renderCurrentDirectory();
            dialog.dismiss();
        });

        cbFoldersFirst.setOnCheckedChangeListener((buttonView, isChecked) -> {
            foldersFirst = isChecked;
            renderCurrentDirectory();
        });

        dialog.show();
    }

    // =========================================================================
    // Entry & Archive Properties Dialogs
    // =========================================================================

    private void showEntryPropertiesDialog(ArchiveEntryItem entry) {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_archive_properties, null);
        TextView tvTitle = view.findViewById(R.id.tv_aprop_title);
        LinearLayout rows = view.findViewById(R.id.container_aprop_rows);
        MaterialButton btnClose = view.findViewById(R.id.btn_aprop_close);

        tvTitle.setText(entry.isDirectory() ? "Folder Properties" : "Entry Properties");

        if (entry.isDirectory()) {
            addPropRow(rows, "Folder Name", entry.getName());
            addPropRow(rows, "Folder Path", "/" + entry.getInternalPath());
            addPropRow(rows, "Entry Type", entry.isSyntheticDirectory() ? "Directory (inferred)" : "Directory");
            TextView tvContainedFiles = addPropRow(rows, "Contained Files", getString(R.string.op_calculating));
            TextView tvContainedFolders = addPropRow(rows, "Contained Folders", getString(R.string.op_calculating));
            TextView tvTotalUncompressed = addPropRow(rows, "Total Uncompressed Size", getString(R.string.op_calculating));
            addPropRow(rows, "Modified Date", formatDateOrUnavailable(entry.getLastModifiedMillis()));
            addPropRow(rows, "Archive Filename", archiveFile.getName());

            AtomicBoolean cancelled = new AtomicBoolean(false);
            AlertDialog dialog = buildPropertiesDialog(view, btnClose, () -> cancelled.set(true));

            if (archiveIndex != null) {
                backgroundExecutor.execute(() -> {
                    ArchiveIndex.FolderStats stats = archiveIndex.computeFolderStats(entry.getInternalPath(), cancelled);
                    mainHandler.post(() -> {
                        if (cancelled.get() || isFinishing() || isDestroyed()) return;
                        tvContainedFiles.setText(String.valueOf(stats.fileCount));
                        tvContainedFolders.setText(String.valueOf(stats.folderCount));
                        if (stats.allSizesKnown) {
                            tvTotalUncompressed.setText(formatExactSize(stats.totalUncompressedBytes));
                        } else if (stats.totalUncompressedBytes > 0) {
                            tvTotalUncompressed.setText(formatExactSize(stats.totalUncompressedBytes) + " (partial)");
                        } else {
                            tvTotalUncompressed.setText("Unavailable");
                        }
                    });
                });
            }
            dialog.show();
            return;
        }

        addPropRow(rows, "Filename", entry.getName());
        addPropRow(rows, "Full Internal Path", "/" + entry.getInternalPath());
        addPropRow(rows, "Extension", entry.getExtension().isEmpty() ? "None" : "." + entry.getExtension());
        String typeLabel = entry.isSymlink()
                ? "Symbolic Link (blocked)"
                : (entry.getExtension().isEmpty()
                        ? "File"
                        : entry.getExtension().toUpperCase(Locale.ROOT) + " File ("
                                + FileProperties.resolveMimeType(entry.getExtension()) + ")");
        addPropRow(rows, "Entry Type", typeLabel);
        addPropRow(rows, "Uncompressed Size", entry.getUncompressedSize() >= 0
                ? formatExactSize(entry.getUncompressedSize()) : "Unavailable");
        addPropRow(rows, "Compressed Size", entry.getCompressedSize() >= 0
                ? formatExactSize(entry.getCompressedSize()) : "Unavailable");
        addPropRow(rows, "Compression Ratio", formatRatio(entry.getUncompressedSize(), entry.getCompressedSize()));
        addPropRow(rows, "Modified Date", formatDateOrUnavailable(entry.getLastModifiedMillis()));
        addPropRow(rows, "Encryption Status", entry.isEncrypted() ? "Encrypted" : "Not encrypted");
        addPropRow(rows, "CRC / Checksum", entry.hasCrc()
                ? String.format(Locale.ROOT, "0x%08X", entry.getCrc()) : "Unavailable");
        addPropRow(rows, "Archive Filename", archiveFile.getName());

        AlertDialog dialog = buildPropertiesDialog(view, btnClose, null);
        dialog.show();
    }

    private void showArchivePropertiesDialog() {
        if (archiveIndex == null) return;
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_archive_properties, null);
        TextView tvTitle = view.findViewById(R.id.tv_aprop_title);
        LinearLayout rows = view.findViewById(R.id.container_aprop_rows);
        MaterialButton btnClose = view.findViewById(R.id.btn_aprop_close);

        tvTitle.setText(R.string.archive_properties);
        addPropRow(rows, "Archive Filename", archiveFile.getName());
        addPropRow(rows, "Storage Path", archiveFile.getAbsolutePath());
        addPropRow(rows, "Format", archiveFormat.label + (archiveIndex.isSingleStream() ? " (single stream)" : ""));
        addPropRow(rows, "Archive Size", formatExactSize(archiveIndex.getArchiveSizeBytes()));
        addPropRow(rows, "Total Entries", String.valueOf(archiveIndex.getTotalEntries()));
        addPropRow(rows, "Total Folders", String.valueOf(archiveIndex.getTotalFolders()));
        addPropRow(rows, "Total Files", String.valueOf(archiveIndex.getTotalFiles()));
        addPropRow(rows, "Compressed Size", archiveIndex.hasKnownCompressedSize()
                ? formatExactSize(archiveIndex.getTotalCompressedSize()) : "Unavailable");
        addPropRow(rows, "Uncompressed Size", archiveIndex.hasKnownUncompressedSize()
                ? formatExactSize(archiveIndex.getTotalUncompressedSize()) : "Unavailable");
        addPropRow(rows, "Encryption Status", archiveIndex.isEncrypted() ? "Contains encrypted entries" : "Not encrypted");

        buildPropertiesDialog(view, btnClose, null).show();
    }

    private AlertDialog buildPropertiesDialog(View view, MaterialButton btnClose, Runnable onDismiss) {
        AlertDialog dialog = new AlertDialog.Builder(this).setView(view).create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
        if (onDismiss != null) {
            dialog.setOnDismissListener(d -> onDismiss.run());
        }
        btnClose.setOnClickListener(v -> dialog.dismiss());
        return dialog;
    }

    private TextView addPropRow(LinearLayout container, String label, String value) {
        TextView lbl = new TextView(this);
        lbl.setText(label);
        lbl.setTextColor(ContextCompat.getColor(this, R.color.secondary_text));
        lbl.setTextSize(11);
        container.addView(lbl);

        TextView val = new TextView(this);
        val.setText(value);
        val.setTextColor(ContextCompat.getColor(this, R.color.primary_text));
        val.setTextSize(13);
        val.setTextIsSelectable(true);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.setMargins(0, 2, 0, 14);
        val.setLayoutParams(params);
        container.addView(val);
        return val;
    }

    private String formatExactSize(long bytes) {
        String human = Formatter.formatFileSize(this, bytes);
        String exact = NumberFormat.getIntegerInstance().format(bytes);
        return human + " (" + exact + " bytes)";
    }

    private String formatRatio(long uncompressed, long compressed) {
        if (uncompressed <= 0 || compressed < 0) return "Unavailable";
        double savedPercent = (1.0 - ((double) compressed / (double) uncompressed)) * 100.0;
        return String.format(Locale.ROOT, "%.1f%% saved", savedPercent);
    }

    private String formatDateOrUnavailable(long millis) {
        if (millis <= 0) return "Unavailable";
        return new SimpleDateFormat("dd MMM yyyy, HH:mm:ss", Locale.getDefault()).format(new Date(millis));
    }
}
