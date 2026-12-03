package com.aarchiver.ar;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.format.Formatter;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.aarchiver.ar.archive.ArchiveBrowseException;
import com.aarchiver.ar.archive.ArchiveBrowserState;
import com.aarchiver.ar.archive.ArchiveEntryInfo;
import com.aarchiver.ar.archive.ArchiveExtractor;
import com.aarchiver.ar.archive.ArchiveFormatDetector;
import com.aarchiver.ar.archive.ArchiveIndex;
import com.aarchiver.ar.archive.ArchiveManager;
import com.aarchiver.ar.archive.ArchivePasswordManager;
import com.aarchiver.ar.archive.ArchivePaths;
import com.aarchiver.ar.archive.ArchiveReader;
import com.aarchiver.ar.archive.ArchiveSelection;
import com.aarchiver.ar.archive.ArchiveTempStore;
import com.aarchiver.ar.fs.FileNavigation;
import com.aarchiver.ar.fs.FileOperationManager;
import com.aarchiver.ar.fs.FileProperties;
import com.aarchiver.ar.fs.FileShareManager;
import com.aarchiver.ar.model.FileItem;
import com.aarchiver.ar.ui.ArchiveEntryAdapter;
import com.aarchiver.ar.ui.ArchivePasswordDialog;
import com.aarchiver.ar.ui.BreadcrumbAdapter;
import com.aarchiver.ar.ui.FolderPickerDialog;
import com.aarchiver.ar.ui.InfoRowsDialog;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Phase 4 archive browser. Opens a supported archive and lets the user look inside it without extracting it:
 * folder navigation, search, selection, selective extraction, opening and previewing single entries,
 * and archive/entry properties.
 *
 * Nothing here reads archive contents except the explicit extract, open, preview, share and test actions.
 * Listing, searching and statistics work on the in-memory {@link ArchiveIndex} built once on a worker thread.
 */
public class ArchiveBrowserActivity extends AppCompatActivity
        implements ArchiveEntryAdapter.Listener, BreadcrumbAdapter.OnBreadcrumbClickListener {

    private static final String EXTRA_ARCHIVE_PATH = "com.aarchiver.ar.extra.ARCHIVE_PATH";
    private static final String STATE_PATH = "state_current_path";

    /** Folders up to this size are listed immediately; bigger ones are sorted on the worker thread. */
    private static final int SMALL_FOLDER = 2000;
    private static final long SEARCH_DEBOUNCE_MS = 250L;
    private static final int TEXT_PREVIEW_BYTES = 64 * 1024;
    private static final long TEXT_PREVIEW_MAX_ENTRY = 8L * 1024L * 1024L;
    private static final long SHARE_MAX_BYTES = 256L * 1024L * 1024L;

    private static final int MENU_EXTRACT_ALL = 1;
    private static final int MENU_EXTRACT_FOLDER = 2;
    private static final int MENU_TEST = 3;
    private static final int MENU_PROPERTIES = 4;
    private static final int MENU_REFRESH = 5;
    private static final int MENU_CLOSE = 6;
    private static final int MENU_SEL_PROPERTIES = 11;
    private static final int MENU_SEL_DESELECT = 12;
    private static final int MENU_SEL_SHOW_FOLDER = 13;

    private static final Set<String> TEXT_EXTENSIONS = new HashSet<>(Arrays.asList(
            "txt", "md", "json", "xml", "csv", "tsv", "log", "html", "htm", "css", "js", "ts", "java", "kt",
            "py", "sh", "yml", "yaml", "ini", "conf", "cfg", "properties", "gradle", "sql", "c", "h", "cpp",
            "cs", "rs", "go", "php", "rb", "bat", "toml", "gitignore"));

    private enum ViewState { LOADING, CONTENT, EMPTY, ERROR }

    private static final class ExtractRequest {
        final Set<String> selection;
        final String base;
        final File destination;
        final long expectedBytes;
        final String title;
        final boolean showDestination;

        ExtractRequest(Set<String> selection, String base, File destination, long expectedBytes, String title,
                       boolean showDestination) {
            this.selection = selection;
            this.base = base;
            this.destination = destination;
            this.expectedBytes = expectedBytes;
            this.title = title;
            this.showDestination = showDestination;
        }
    }

    public static Intent createIntent(Context context, File archive) {
        Intent intent = new Intent(context, ArchiveBrowserActivity.class);
        intent.putExtra(EXTRA_ARCHIVE_PATH, archive.getAbsolutePath());
        return intent;
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ArchiveBrowserState nav = new ArchiveBrowserState();
    private final ArchiveSelection selection = new ArchiveSelection();
    private final ArchivePasswordManager passwords = new ArchivePasswordManager();
    private final SimpleDateFormat dateFormat = new SimpleDateFormat("dd MMM yyyy, HH:mm:ss", Locale.getDefault());

    private File archiveFile;
    private ArchiveFormatDetector.Format format;
    private ArchiveIndex index;
    private ExecutorService worker;
    private FileOperationManager operations;

    private AtomicBoolean scanCancel;
    private AtomicBoolean searchCancel;
    private int scanGeneration;
    private int listGeneration;
    private int searchGeneration;
    private boolean searchActive;
    private boolean showingResults;
    private String restoredPath;
    private String pendingScrollPath;
    private Runnable pendingSearch;

    private ArchiveEntryAdapter adapter;
    private BreadcrumbAdapter breadcrumbAdapter;

    private View layoutHeader;
    private View layoutSelectionBar;
    private View layoutSearchBar;
    private View layoutInfo;
    private View layoutLoading;
    private View layoutEmpty;
    private View layoutError;
    private TextView tvName;
    private TextView tvFormat;
    private TextView tvSelectionCount;
    private TextView tvInfoPrimary;
    private TextView tvInfoSecondary;
    private TextView tvLocation;
    private TextView tvNotice;
    private TextView tvLoading;
    private TextView tvEmpty;
    private TextView tvErrorMessage;
    private MaterialButton btnErrorRetry;
    private EditText etSearch;
    private ImageButton btnSearch;
    private RecyclerView rvEntries;
    private RecyclerView rvBreadcrumbs;

    // =========================================================================
    // Lifecycle
    // =========================================================================

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_archive_browser);

        String path = getIntent().getStringExtra(EXTRA_ARCHIVE_PATH);
        if (path == null || path.isEmpty()) {
            finish();
            return;
        }
        archiveFile = new File(path);
        format = ArchiveFormatDetector.detect(archiveFile);
        restoredPath = savedInstanceState == null ? null : savedInstanceState.getString(STATE_PATH);

        worker = Executors.newSingleThreadExecutor();
        operations = new FileOperationManager();

        bindViews();
        setupLists();
        setupListeners();
        setupBackNavigation();
        cleanOldTemporaryFiles();
        startScan();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(STATE_PATH, nav.currentPath());
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (scanCancel != null) scanCancel.set(true);
        if (searchCancel != null) searchCancel.set(true);
        main.removeCallbacksAndMessages(null);
        if (worker != null) worker.shutdownNow();
        if (operations != null) operations.shutdown();
        passwords.clear();
    }

    private void bindViews() {
        layoutHeader = findViewById(R.id.layout_archive_header);
        layoutSelectionBar = findViewById(R.id.layout_archive_selection_bar);
        layoutSearchBar = findViewById(R.id.layout_archive_search_bar);
        layoutInfo = findViewById(R.id.layout_archive_info);
        layoutLoading = findViewById(R.id.layout_archive_loading);
        layoutEmpty = findViewById(R.id.layout_archive_empty);
        layoutError = findViewById(R.id.layout_archive_error);
        tvName = findViewById(R.id.tv_archive_name);
        tvFormat = findViewById(R.id.tv_archive_format);
        tvSelectionCount = findViewById(R.id.tv_archive_sel_count);
        tvInfoPrimary = findViewById(R.id.tv_archive_info_primary);
        tvInfoSecondary = findViewById(R.id.tv_archive_info_secondary);
        tvLocation = findViewById(R.id.tv_archive_location);
        tvNotice = findViewById(R.id.tv_archive_notice);
        tvLoading = findViewById(R.id.tv_archive_loading);
        tvEmpty = findViewById(R.id.tv_archive_empty);
        tvErrorMessage = findViewById(R.id.tv_archive_error_message);
        btnErrorRetry = findViewById(R.id.btn_archive_error_retry);
        etSearch = findViewById(R.id.et_archive_search);
        btnSearch = findViewById(R.id.btn_archive_search);
        rvEntries = findViewById(R.id.rv_archive_entries);
        rvBreadcrumbs = findViewById(R.id.rv_archive_breadcrumbs);

        tvName.setText(archiveFile.getName());
        tvFormat.setText(format.label);
    }

    private void setupLists() {
        adapter = new ArchiveEntryAdapter(this, selection, this);
        rvEntries.setLayoutManager(new LinearLayoutManager(this));
        rvEntries.setAdapter(adapter);

        breadcrumbAdapter = new BreadcrumbAdapter(this, this);
        rvBreadcrumbs.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
        rvBreadcrumbs.setAdapter(breadcrumbAdapter);
    }

    private void setupListeners() {
        findViewById(R.id.btn_archive_back).setOnClickListener(v -> handleBack());
        btnSearch.setOnClickListener(v -> toggleSearch());
        findViewById(R.id.btn_archive_more).setOnClickListener(this::showArchiveMenu);

        findViewById(R.id.btn_archive_sel_close).setOnClickListener(v -> clearSelection());
        findViewById(R.id.btn_archive_sel_all).setOnClickListener(v -> selectAllShown());
        findViewById(R.id.btn_archive_sel_extract).setOnClickListener(v -> startExtractSelection(false));
        findViewById(R.id.btn_archive_sel_copy).setOnClickListener(v -> startExtractSelection(true));
        findViewById(R.id.btn_archive_sel_share).setOnClickListener(v -> shareSelection());
        findViewById(R.id.btn_archive_sel_more).setOnClickListener(this::showSelectionMenu);

        findViewById(R.id.btn_archive_search_close).setOnClickListener(v -> closeSearch(true));
        etSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                onSearchTextChanged(s.toString());
            }
        });
        etSearch.setOnEditorActionListener((v, actionId, event) -> {
            hideKeyboard();
            return true;
        });

        findViewById(R.id.btn_archive_loading_cancel).setOnClickListener(v -> {
            if (scanCancel != null) scanCancel.set(true);
            finish();
        });
        findViewById(R.id.btn_archive_error_close).setOnClickListener(v -> finish());
        btnErrorRetry.setOnClickListener(v -> startScan());
    }

    private void setupBackNavigation() {
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                handleBack();
            }
        });
    }

    private void handleBack() {
        if (selection.isActive()) {
            clearSelection();
            return;
        }
        if (searchActive) {
            closeSearch(true);
            return;
        }
        if (index != null && !nav.isRoot()) {
            nav.goUp();
            loadFolder();
            return;
        }
        if (scanCancel != null) scanCancel.set(true);
        finish();
    }

    // =========================================================================
    // Scanning the archive index
    // =========================================================================

    private void startScan() {
        if (searchActive) closeSearch(false);
        if (scanCancel != null) scanCancel.set(true);
        final AtomicBoolean cancel = new AtomicBoolean(false);
        scanCancel = cancel;
        final int generation = ++scanGeneration;

        index = null;
        layoutInfo.setVisibility(View.GONE);
        tvNotice.setVisibility(View.GONE);
        rvBreadcrumbs.setVisibility(View.GONE);
        tvLocation.setVisibility(View.GONE);
        btnSearch.setEnabled(false);
        btnSearch.setAlpha(0.4f);
        tvLoading.setText(R.string.archive_loading);
        showState(ViewState.LOADING);

        try {
            worker.execute(() -> {
                try {
                    final ArchiveIndex result = ArchiveReader.scan(archiveFile, entriesSeen -> runOnMain(() -> {
                        if (generation == scanGeneration) {
                            tvLoading.setText(getString(R.string.archive_loading_count, (int) entriesSeen));
                        }
                    }), cancel);
                    runOnMain(() -> {
                        if (generation == scanGeneration) onScanFinished(result);
                    });
                } catch (ArchiveBrowseException error) {
                    runOnMain(() -> {
                        if (generation == scanGeneration) onScanFailed(error);
                    });
                }
            });
        } catch (RejectedExecutionException closed) {
            // The screen is closing; nothing to show.
        }
    }

    private void onScanFinished(ArchiveIndex result) {
        index = result;
        selection.retainExisting(index);
        String target = restoredPath != null ? restoredPath : nav.currentPath();
        restoredPath = null;
        nav.open(index.isDirectory(target) ? target : "");

        btnSearch.setEnabled(true);
        btnSearch.setAlpha(1f);
        bindArchiveInfo();
        bindNotice();
        layoutInfo.setVisibility(View.VISIBLE);
        loadFolder();
        updateSelectionUi();
    }

    private void onScanFailed(ArchiveBrowseException error) {
        if (error.kind == ArchiveBrowseException.Kind.CANCELLED) {
            finish();
            return;
        }
        String message = format == ArchiveFormatDetector.Format.RAR
                ? getString(R.string.archive_rar_unavailable)
                : error.getMessage();
        tvErrorMessage.setText(message);
        boolean canRetry = error.kind == ArchiveBrowseException.Kind.IO
                || error.kind == ArchiveBrowseException.Kind.CORRUPTED
                || error.kind == ArchiveBrowseException.Kind.TOO_LARGE;
        btnErrorRetry.setVisibility(canRetry ? View.VISIBLE : View.GONE);
        showState(ViewState.ERROR);
    }

    private void bindArchiveInfo() {
        tvInfoPrimary.setText(getString(R.string.archive_info_line1, format.label,
                Formatter.formatFileSize(this, archiveFile.length()), index.size(), index.fileCount(),
                index.folderCount()));
        if (index.fileCount() == 0) {
            tvInfoSecondary.setVisibility(View.GONE);
            return;
        }
        tvInfoSecondary.setVisibility(View.VISIBLE);
        boolean uncompressedKnown = index.isUncompressedComplete();
        if (uncompressedKnown && index.isCompressedComplete()) {
            tvInfoSecondary.setText(getString(R.string.archive_info_sizes,
                    Formatter.formatFileSize(this, index.compressedTotal()),
                    Formatter.formatFileSize(this, index.uncompressedTotal())));
        } else if (uncompressedKnown) {
            tvInfoSecondary.setText(getString(R.string.archive_info_uncompressed_only,
                    Formatter.formatFileSize(this, index.uncompressedTotal())));
        } else {
            tvInfoSecondary.setText(R.string.archive_info_sizes_unknown);
        }
    }

    private void bindNotice() {
        StringBuilder notice = new StringBuilder();
        if (format == ArchiveFormatDetector.Format.ZIP && index.encryptedCount() > 0) {
            addLine(notice, getString(R.string.archive_encrypted_notice, index.encryptedCount()));
        }
        if (format == ArchiveFormatDetector.Format.SEVEN_Z && index.encryptedCount() > 0) {
            addLine(notice, getString(R.string.archive_sevenz_encrypted_notice));
        }
        if (index.unsafeCount() > 0) addLine(notice, getString(R.string.archive_unsafe_notice, index.unsafeCount()));
        if (index.linkCount() > 0) addLine(notice, getString(R.string.archive_links_notice, index.linkCount()));
        if (index.isTruncated()) {
            addLine(notice, getString(R.string.archive_truncated_notice, ArchiveIndex.MAX_ENTRIES));
        }
        tvNotice.setText(notice.toString());
        tvNotice.setVisibility(notice.length() == 0 ? View.GONE : View.VISIBLE);
    }

    private static void addLine(StringBuilder builder, String line) {
        if (builder.length() > 0) builder.append('\n');
        builder.append(line);
    }

    // =========================================================================
    // Folder navigation
    // =========================================================================

    private void showState(ViewState state) {
        rvEntries.setVisibility(state == ViewState.CONTENT ? View.VISIBLE : View.GONE);
        layoutLoading.setVisibility(state == ViewState.LOADING ? View.VISIBLE : View.GONE);
        layoutEmpty.setVisibility(state == ViewState.EMPTY ? View.VISIBLE : View.GONE);
        layoutError.setVisibility(state == ViewState.ERROR ? View.VISIBLE : View.GONE);
    }

    private void openFolder(String path) {
        nav.open(path);
        loadFolder();
    }

    private void loadFolder() {
        if (index == null) return;
        showingResults = false;
        final String path = nav.currentPath();
        final int generation = ++listGeneration;
        rvBreadcrumbs.setVisibility(View.VISIBLE);
        tvLocation.setVisibility(View.VISIBLE);
        tvLocation.setText("/" + path);
        tvEmpty.setText(R.string.empty_folder_title);
        breadcrumbAdapter.submitSegments(nav.breadcrumbs(archiveFile.getName()));
        rvBreadcrumbs.scrollToPosition(Math.max(0, breadcrumbAdapter.getItemCount() - 1));

        if (index.childCount(path) <= SMALL_FOLDER) {
            applyFolder(index.list(path), generation);
            return;
        }
        // Sorting a very large folder is done off the UI thread.
        tvLoading.setText(R.string.archive_loading);
        showState(ViewState.LOADING);
        final ArchiveIndex snapshot = index;
        try {
            worker.execute(() -> {
                final List<ArchiveEntryInfo> sorted = snapshot.list(path);
                runOnMain(() -> applyFolder(sorted, generation));
            });
        } catch (RejectedExecutionException closed) {
            // The screen is closing.
        }
    }

    private void applyFolder(List<ArchiveEntryInfo> entries, int generation) {
        if (generation != listGeneration || showingResults) return;
        adapter.submit(entries, index, false);
        showState(entries.isEmpty() ? ViewState.EMPTY : ViewState.CONTENT);
        int target = pendingScrollPath == null ? -1 : adapter.positionOf(pendingScrollPath);
        pendingScrollPath = null;
        rvEntries.scrollToPosition(Math.max(0, target));
    }

    @Override
    public void onBreadcrumbClick(FileNavigation.BreadcrumbSegment segment) {
        if (index == null) return;
        if (searchActive) closeSearch(false);
        openFolder(segment.fullPath);
    }

    // =========================================================================
    // Search inside the archive
    // =========================================================================

    private void toggleSearch() {
        if (index == null) return;
        if (searchActive) {
            closeSearch(true);
            return;
        }
        searchActive = true;
        layoutSearchBar.setVisibility(View.VISIBLE);
        etSearch.requestFocus();
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.showSoftInput(etSearch, InputMethodManager.SHOW_IMPLICIT);
    }

    private void closeSearch(boolean restoreFolder) {
        searchActive = false;
        ++searchGeneration;
        if (searchCancel != null) searchCancel.set(true);
        if (pendingSearch != null) main.removeCallbacks(pendingSearch);
        etSearch.setText("");
        layoutSearchBar.setVisibility(View.GONE);
        hideKeyboard();
        if (restoreFolder) loadFolder();
    }

    private void onSearchTextChanged(String text) {
        if (!searchActive || index == null) return;
        if (pendingSearch != null) main.removeCallbacks(pendingSearch);
        final String query = text.trim();
        if (query.isEmpty()) {
            ++searchGeneration;
            if (searchCancel != null) searchCancel.set(true);
            if (showingResults) loadFolder();
            return;
        }
        pendingSearch = () -> runSearch(query);
        main.postDelayed(pendingSearch, SEARCH_DEBOUNCE_MS);
    }

    private void runSearch(final String query) {
        if (index == null) return;
        if (searchCancel != null) searchCancel.set(true);
        final AtomicBoolean cancel = new AtomicBoolean(false);
        searchCancel = cancel;
        final int generation = ++searchGeneration;
        final ArchiveIndex snapshot = index;
        tvLocation.setVisibility(View.VISIBLE);
        tvLocation.setText(R.string.archive_search_searching);
        try {
            worker.execute(() -> {
                final ArchiveIndex.SearchResult result =
                        snapshot.search(query, ArchiveIndex.SEARCH_RESULT_LIMIT, cancel);
                if (result.cancelled) return;
                runOnMain(() -> {
                    if (generation == searchGeneration && searchActive) showSearchResults(result);
                });
            });
        } catch (RejectedExecutionException closed) {
            // The screen is closing.
        }
    }

    private void showSearchResults(ArchiveIndex.SearchResult result) {
        showingResults = true;
        ++listGeneration;
        rvBreadcrumbs.setVisibility(View.GONE);
        tvLocation.setVisibility(View.VISIBLE);
        tvLocation.setText(result.truncated
                ? getString(R.string.archive_search_results_limited, result.items.size(), result.totalMatches)
                : getString(R.string.archive_search_results, result.totalMatches));
        tvEmpty.setText(R.string.archive_search_empty);
        adapter.submit(result.items, index, true);
        showState(result.items.isEmpty() ? ViewState.EMPTY : ViewState.CONTENT);
        rvEntries.scrollToPosition(0);
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(etSearch.getWindowToken(), 0);
    }

    // =========================================================================
    // Entry interaction and selection
    // =========================================================================

    @Override
    public void onEntryClick(ArchiveEntryInfo entry, int position) {
        if (selection.isActive()) {
            toggleSelection(entry, position);
            return;
        }
        if (entry.isDirectory()) {
            if (searchActive) closeSearch(false);
            openFolder(entry.path);
        } else {
            showEntrySheet(entry);
        }
    }

    @Override
    public void onEntryLongClick(ArchiveEntryInfo entry, int position) {
        toggleSelection(entry, position);
    }

    private void toggleSelection(ArchiveEntryInfo entry, int position) {
        selection.toggle(entry.path);
        adapter.notifyItemChanged(position);
        updateSelectionUi();
    }

    private void selectAllShown() {
        selection.addAll(adapter.getEntries());
        adapter.notifyDataSetChanged();
        updateSelectionUi();
    }

    private void clearSelection() {
        selection.clear();
        adapter.notifyDataSetChanged();
        updateSelectionUi();
    }

    private void updateSelectionUi() {
        boolean active = selection.isActive();
        layoutHeader.setVisibility(active ? View.GONE : View.VISIBLE);
        layoutSelectionBar.setVisibility(active ? View.VISIBLE : View.GONE);
        tvSelectionCount.setText(getString(R.string.selected_count, selection.count()));
    }

    // =========================================================================
    // Menus
    // =========================================================================

    private void showArchiveMenu(View anchor) {
        PopupMenu popup = new PopupMenu(this, anchor);
        Menu menu = popup.getMenu();
        boolean ready = index != null;
        if (ready && format.canExtract) {
            menu.add(Menu.NONE, MENU_EXTRACT_ALL, Menu.NONE, R.string.archive_menu_extract_all);
            if (!nav.isRoot() && !showingResults) {
                menu.add(Menu.NONE, MENU_EXTRACT_FOLDER, Menu.NONE, R.string.archive_menu_extract_folder);
            }
            menu.add(Menu.NONE, MENU_TEST, Menu.NONE, R.string.archive_test);
        }
        if (ready) menu.add(Menu.NONE, MENU_PROPERTIES, Menu.NONE, R.string.archive_menu_properties);
        menu.add(Menu.NONE, MENU_REFRESH, Menu.NONE, R.string.archive_menu_refresh);
        menu.add(Menu.NONE, MENU_CLOSE, Menu.NONE, R.string.archive_menu_close);

        popup.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if (id == MENU_EXTRACT_ALL) {
                extractAll();
            } else if (id == MENU_EXTRACT_FOLDER) {
                extractCurrentFolder();
            } else if (id == MENU_TEST) {
                testArchive();
            } else if (id == MENU_PROPERTIES) {
                showArchiveProperties();
            } else if (id == MENU_REFRESH) {
                startScan();
            } else if (id == MENU_CLOSE) {
                finish();
            } else {
                return false;
            }
            return true;
        });
        popup.show();
    }

    private void showSelectionMenu(View anchor) {
        PopupMenu popup = new PopupMenu(this, anchor);
        Menu menu = popup.getMenu();
        String single = selection.single();
        if (single != null) menu.add(Menu.NONE, MENU_SEL_PROPERTIES, Menu.NONE, R.string.action_properties);
        if (single != null && showingResults) {
            menu.add(Menu.NONE, MENU_SEL_SHOW_FOLDER, Menu.NONE, R.string.archive_action_show_folder);
        }
        menu.add(Menu.NONE, MENU_SEL_DESELECT, Menu.NONE, R.string.deselect_all);

        popup.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            String only = selection.single();
            if (id == MENU_SEL_PROPERTIES && only != null) {
                ArchiveEntryInfo entry = index == null ? null : index.get(only);
                if (entry != null) showEntryProperties(entry);
            } else if (id == MENU_SEL_SHOW_FOLDER && only != null) {
                ArchiveEntryInfo entry = index == null ? null : index.get(only);
                if (entry != null) {
                    clearSelection();
                    showInFolder(entry);
                }
            } else if (id == MENU_SEL_DESELECT) {
                clearSelection();
            } else {
                return false;
            }
            return true;
        });
        popup.show();
    }

    private void showInFolder(ArchiveEntryInfo entry) {
        if (searchActive) closeSearch(false);
        pendingScrollPath = entry.path;
        openFolder(entry.parentPath());
    }

    // =========================================================================
    // Entry actions sheet
    // =========================================================================

    private void showEntrySheet(final ArchiveEntryInfo entry) {
        final BottomSheetDialog sheet = new BottomSheetDialog(this);
        View view = LayoutInflater.from(this).inflate(R.layout.bottom_sheet_archive_entry, null);

        ((ImageView) view.findViewById(R.id.iv_sheet_entry_icon)).setImageResource(ArchiveEntryAdapter.iconFor(entry));
        ((TextView) view.findViewById(R.id.tv_sheet_entry_name)).setText(entry.name());
        ((TextView) view.findViewById(R.id.tv_sheet_entry_meta)).setText(describe(entry));

        View rowPreview = view.findViewById(R.id.row_entry_preview);
        View rowShowFolder = view.findViewById(R.id.row_entry_show_folder);
        rowPreview.setVisibility(canPreviewAsText(entry) ? View.VISIBLE : View.GONE);
        rowShowFolder.setVisibility(showingResults ? View.VISIBLE : View.GONE);

        view.findViewById(R.id.row_entry_open).setOnClickListener(v -> {
            sheet.dismiss();
            openEntry(entry, false);
        });
        rowPreview.setOnClickListener(v -> {
            sheet.dismiss();
            openEntry(entry, true);
        });
        view.findViewById(R.id.row_entry_extract).setOnClickListener(v -> {
            sheet.dismiss();
            extractSingleEntry(entry);
        });
        rowShowFolder.setOnClickListener(v -> {
            sheet.dismiss();
            showInFolder(entry);
        });
        view.findViewById(R.id.row_entry_properties).setOnClickListener(v -> {
            sheet.dismiss();
            showEntryProperties(entry);
        });

        sheet.setContentView(view);
        sheet.show();
    }

    private String describe(ArchiveEntryInfo entry) {
        StringBuilder text = new StringBuilder();
        if (entry.isDirectory()) {
            text.append(getString(R.string.prop_contents)).append(": ")
                    .append(index == null ? 0 : index.childCount(entry.path));
        } else if (entry.size() >= 0) {
            text.append(Formatter.formatFileSize(this, entry.size()));
        }
        if (entry.modifiedMillis() > 0) {
            if (text.length() > 0) text.append(" • ");
            text.append(dateFormat.format(new Date(entry.modifiedMillis())));
        }
        return text.toString();
    }

    private boolean canPreviewAsText(ArchiveEntryInfo entry) {
        return !entry.isDirectory() && !entry.isLink() && TEXT_EXTENSIONS.contains(entry.extension())
                && entry.size() >= 0 && entry.size() <= TEXT_PREVIEW_MAX_ENTRY;
    }

    // =========================================================================
    // Destinations and extraction
    // =========================================================================

    private File defaultDestinationParent() {
        File parent = archiveFile.getParentFile();
        return parent != null ? parent : new File(FileNavigation.ROOT_PATH);
    }

    private String archiveFolderName() {
        String name = archiveFile.getName();
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".tgz")) {
            name = name.substring(0, name.length() - 4);
        } else if (!format.suffix.isEmpty() && lower.endsWith(format.suffix)) {
            name = name.substring(0, name.length() - format.suffix.length());
        }
        return name.isEmpty() ? "extracted" : name;
    }

    /** Offers Extract Here / Extract To / Extract to New Folder, or goes straight to the folder picker. */
    private void chooseDestination(boolean pickFolderDirectly, final Consumer<File> onChosen) {
        final File parent = defaultDestinationParent();
        if (pickFolderDirectly) {
            FolderPickerDialog.show(this, parent, onChosen::accept);
            return;
        }
        final File newFolder = new File(parent, archiveFolderName());
        final BottomSheetDialog sheet = new BottomSheetDialog(this);
        View view = LayoutInflater.from(this).inflate(R.layout.bottom_sheet_extract_destination, null);
        ((TextView) view.findViewById(R.id.tv_dest_here_path)).setText(parent.getAbsolutePath());
        ((TextView) view.findViewById(R.id.tv_dest_new_path)).setText(newFolder.getAbsolutePath());

        view.findViewById(R.id.row_dest_here).setOnClickListener(v -> {
            sheet.dismiss();
            onChosen.accept(parent);
        });
        view.findViewById(R.id.row_dest_choose).setOnClickListener(v -> {
            sheet.dismiss();
            FolderPickerDialog.show(this, parent, onChosen::accept);
        });
        view.findViewById(R.id.row_dest_new).setOnClickListener(v -> {
            sheet.dismiss();
            onChosen.accept(newFolder);
        });
        sheet.setContentView(view);
        sheet.show();
    }

    private void startExtractSelection(boolean pickFolderDirectly) {
        if (index == null || !selection.isActive()) {
            Toast.makeText(this, R.string.archive_extract_nothing, Toast.LENGTH_SHORT).show();
            return;
        }
        final Set<String> paths = selection.snapshot();
        final String base = ArchivePaths.commonParent(paths);
        chooseDestination(pickFolderDirectly, destination -> extractEntries(paths, base, destination, true));
    }

    private void extractSingleEntry(ArchiveEntryInfo entry) {
        if (entry.isLink()) {
            Toast.makeText(this, R.string.archive_entry_unsafe_link, Toast.LENGTH_SHORT).show();
            return;
        }
        final Set<String> paths = Collections.singleton(entry.path);
        final String base = entry.parentPath();
        chooseDestination(false, destination -> extractEntries(paths, base, destination, false));
    }

    private void extractCurrentFolder() {
        if (index == null || nav.isRoot()) return;
        final Set<String> paths = Collections.singleton(nav.currentPath());
        final String base = nav.currentPath();
        chooseDestination(false, destination -> extractEntries(paths, base, destination, false));
    }

    /** Extracts the chosen entries into destination on the operation thread, with progress and conflicts. */
    private void extractEntries(final Set<String> paths, final String base, final File destination,
                                final boolean clearSelectionWhenDone) {
        if (index == null) return;
        final ArchiveIndex snapshot = index;
        final Set<String> chosen = new LinkedHashSet<>(paths);
        try {
            worker.execute(() -> {
                final long expected = snapshot.selectedBytes(chosen, null);
                runOnMain(() -> {
                    ExtractRequest request = new ExtractRequest(chosen, base, destination, expected,
                            getString(R.string.archive_extracting_selected), true);
                    runExtraction(request,
                            report -> showExtractionResult(report, destination, clearSelectionWhenDone), null);
                });
            });
        } catch (RejectedExecutionException closed) {
            // The screen is closing.
        }
    }

    /**
     * Runs one selective extraction. A missing or wrong ZIP password is handled here: the user is asked and
     * the same request is repeated, so callers only ever see a final report.
     */
    private void runExtraction(final ExtractRequest request, final Consumer<ArchiveExtractor.Report> handler,
                               final Runnable onAborted) {
        if (isFinishing() || isDestroyed()) return;
        operations.executeArchiveExtractSelected(this, archiveFile, request.selection, request.base,
                request.destination, passwords.copy(), request.expectedBytes, request.title,
                request.showDestination, report -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (report.status == ArchiveExtractor.Status.PASSWORD_REQUIRED
                            || report.status == ArchiveExtractor.Status.WRONG_PASSWORD) {
                        boolean wrong = report.status == ArchiveExtractor.Status.WRONG_PASSWORD;
                        if (wrong) passwords.clear();
                        promptPassword(wrong, () -> runExtraction(request, handler, onAborted), onAborted);
                        return;
                    }
                    handler.accept(report);
                });
    }

    private void showExtractionResult(ArchiveExtractor.Report report, File destination, boolean clearSelection) {
        switch (report.status) {
            case SUCCESS:
                Toast.makeText(this, report.message + "\n" + destination.getAbsolutePath(), Toast.LENGTH_LONG).show();
                setResult(RESULT_OK);
                if (clearSelection) clearSelection();
                break;
            case CANCELLED:
                Toast.makeText(this, report.message, Toast.LENGTH_SHORT).show();
                if (report.anyExtracted()) setResult(RESULT_OK);
                break;
            case PARTIAL:
                setResult(RESULT_OK);
                showProblems(report, true);
                break;
            default:
                showProblems(report, false);
                break;
        }
    }

    private void showProblems(ArchiveExtractor.Report report, boolean partial) {
        List<InfoRowsDialog.Row> rows = new ArrayList<>();
        rows.add(InfoRowsDialog.message(report.message));
        for (String issue : report.issues) {
            if (!issue.equals(report.message)) rows.add(InfoRowsDialog.message(issue));
        }
        InfoRowsDialog.show(this, getString(partial
                ? R.string.archive_extraction_problems_title
                : R.string.archive_extraction_failed_title), rows);
    }

    // =========================================================================
    // Extract All and Test Archive (Phase 3 operations)
    // =========================================================================

    private boolean passwordsApply() {
        return format == ArchiveFormatDetector.Format.ZIP && index != null && index.encryptedCount() > 0;
    }

    private void extractAll() {
        if (index == null) return;
        chooseDestination(false, this::runExtractAll);
    }

    private void runExtractAll(final File destination) {
        if (passwordsApply() && !passwords.hasPassword()) {
            promptPassword(false, () -> runExtractAll(destination), null);
            return;
        }
        operations.executeArchiveExtract(this, archiveFile, destination, passwords.copy(), (anyChanged, message) -> {
            if (isFinishing() || isDestroyed()) return;
            if (passwordsApply() && ArchiveManager.PASSWORD_ERROR_MESSAGE.equals(message)) {
                passwords.clear();
                promptPassword(true, () -> runExtractAll(destination), null);
                return;
            }
            if (anyChanged) setResult(RESULT_OK);
            if (message != null && !message.isEmpty()) Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        });
    }

    private void testArchive() {
        if (passwordsApply() && !passwords.hasPassword()) {
            promptPassword(false, this::testArchive, null);
            return;
        }
        operations.executeArchiveTest(this, archiveFile, passwords.copy(), (passed, message) -> {
            if (isFinishing() || isDestroyed()) return;
            if (!passed && passwordsApply() && ArchiveManager.PASSWORD_ERROR_MESSAGE.equals(message)) {
                passwords.clear();
                promptPassword(true, this::testArchive, null);
                return;
            }
            if (message != null && !message.isEmpty()) Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        });
    }

    private void promptPassword(boolean wrong, final Runnable onProvided, final Runnable onCancelled) {
        ArchivePasswordDialog.show(this, archiveFile.getName(), wrong, new ArchivePasswordDialog.Callback() {
            @Override
            public void onPassword(char[] password) {
                passwords.set(password);
                onProvided.run();
            }

            @Override
            public void onCancelled() {
                Toast.makeText(ArchiveBrowserActivity.this, R.string.archive_password_cancelled,
                        Toast.LENGTH_SHORT).show();
                if (onCancelled != null) onCancelled.run();
            }
        });
    }

    // =========================================================================
    // Open, preview and share (temporary copies in the private cache)
    // =========================================================================

    private void cleanOldTemporaryFiles() {
        final File root = ArchiveTempStore.root(getCacheDir());
        try {
            worker.execute(() -> ArchiveTempStore.cleanup(root, ArchiveTempStore.DEFAULT_MAX_AGE_MILLIS,
                    System.currentTimeMillis()));
        } catch (RejectedExecutionException closed) {
            // The screen is closing.
        }
    }

    private void openEntry(final ArchiveEntryInfo entry, final boolean asText) {
        if (entry.isLink()) {
            Toast.makeText(this, R.string.archive_entry_unsafe_link, Toast.LENGTH_SHORT).show();
            return;
        }
        final File sessionDir;
        try {
            sessionDir = ArchiveTempStore.newSessionDir(ArchiveTempStore.root(getCacheDir()));
        } catch (IOException error) {
            Toast.makeText(this, R.string.archive_temp_failed, Toast.LENGTH_SHORT).show();
            return;
        }
        ExtractRequest request = new ExtractRequest(Collections.singleton(entry.path), entry.parentPath(),
                sessionDir, Math.max(0, entry.size()), getString(R.string.archive_preparing_entry, entry.name()),
                false);
        runExtraction(request, report -> {
            File copy = new File(sessionDir, entry.name());
            boolean usable = (report.status == ArchiveExtractor.Status.SUCCESS
                    || report.status == ArchiveExtractor.Status.PARTIAL) && copy.isFile();
            if (!usable) {
                ArchiveTempStore.deleteTree(sessionDir);
                if (report.status != ArchiveExtractor.Status.CANCELLED) showProblems(report, false);
                return;
            }
            if (asText) previewText(entry, copy);
            else launchViewer(entry, copy);
        }, () -> ArchiveTempStore.deleteTree(sessionDir));
    }

    private void launchViewer(ArchiveEntryInfo entry, File copy) {
        try {
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", copy);
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, FileProperties.resolveMimeType(entry.extension()));
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(intent, getString(R.string.action_open)));
        } catch (ActivityNotFoundException error) {
            Toast.makeText(this, R.string.no_app_to_open, Toast.LENGTH_SHORT).show();
        } catch (Exception error) {
            Toast.makeText(this, R.string.cannot_open_file, Toast.LENGTH_SHORT).show();
        }
    }

    private void previewText(final ArchiveEntryInfo entry, final File copy) {
        try {
            worker.execute(() -> {
                String text = null;
                boolean truncated = false;
                boolean binary = false;
                boolean failed = false;
                try (FileInputStream input = new FileInputStream(copy)) {
                    byte[] buffer = new byte[TEXT_PREVIEW_BYTES + 1];
                    int total = 0;
                    int read;
                    while (total < buffer.length && (read = input.read(buffer, total, buffer.length - total)) > 0) {
                        total += read;
                    }
                    truncated = total > TEXT_PREVIEW_BYTES;
                    int length = Math.min(total, TEXT_PREVIEW_BYTES);
                    for (int i = 0; i < length; i++) {
                        if (buffer[i] == 0) {
                            binary = true;
                            break;
                        }
                    }
                    if (!binary) text = new String(buffer, 0, length, StandardCharsets.UTF_8);
                } catch (IOException error) {
                    failed = true;
                }
                final String shownText = text;
                final boolean shownTruncated = truncated;
                final boolean shownBinary = binary;
                final boolean shownFailed = failed;
                runOnMain(() -> {
                    ArchiveTempStore.deleteTree(copy.getParentFile());
                    if (shownFailed) {
                        Toast.makeText(this, R.string.archive_text_preview_failed, Toast.LENGTH_SHORT).show();
                    } else if (shownBinary) {
                        Toast.makeText(this, R.string.archive_text_preview_binary, Toast.LENGTH_LONG).show();
                    } else {
                        showTextPreviewDialog(entry, shownText, shownTruncated);
                    }
                });
            });
        } catch (RejectedExecutionException closed) {
            ArchiveTempStore.deleteTree(copy.getParentFile());
        }
    }

    private void showTextPreviewDialog(ArchiveEntryInfo entry, String text, boolean truncated) {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_text_preview, null);
        ((TextView) view.findViewById(R.id.tv_preview_title)).setText(entry.name());
        TextView note = view.findViewById(R.id.tv_preview_note);
        if (truncated) {
            note.setText(getString(R.string.archive_text_preview_truncated, TEXT_PREVIEW_BYTES / 1024));
            note.setVisibility(View.VISIBLE);
        }
        ((TextView) view.findViewById(R.id.tv_preview_text)).setText(text);
        MaterialButton close = view.findViewById(R.id.btn_preview_close);

        final android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(this).setView(view).create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
        close.setOnClickListener(v -> dialog.dismiss());
        dialog.show();
    }

    private void shareSelection() {
        if (index == null || !selection.isActive()) {
            Toast.makeText(this, R.string.archive_share_nothing, Toast.LENGTH_SHORT).show();
            return;
        }
        final List<ArchiveEntryInfo> files = new ArrayList<>();
        boolean skippedFolders = false;
        long total = 0;
        for (String path : selection.snapshot()) {
            ArchiveEntryInfo entry = index.get(path);
            if (entry == null || entry.isLink()) continue;
            if (entry.isDirectory()) {
                skippedFolders = true;
                continue;
            }
            files.add(entry);
            if (entry.size() > 0) total += entry.size();
        }
        if (files.isEmpty()) {
            Toast.makeText(this, R.string.archive_share_nothing, Toast.LENGTH_SHORT).show();
            return;
        }
        if (total > SHARE_MAX_BYTES) {
            Toast.makeText(this, R.string.archive_share_too_large, Toast.LENGTH_LONG).show();
            return;
        }
        if (skippedFolders) Toast.makeText(this, R.string.archive_share_files_only, Toast.LENGTH_SHORT).show();

        final Set<String> paths = new LinkedHashSet<>();
        for (ArchiveEntryInfo entry : files) paths.add(entry.path);
        final String base = ArchivePaths.commonParent(paths);
        final File sessionDir;
        try {
            sessionDir = ArchiveTempStore.newSessionDir(ArchiveTempStore.root(getCacheDir()));
        } catch (IOException error) {
            Toast.makeText(this, R.string.archive_temp_failed, Toast.LENGTH_SHORT).show();
            return;
        }
        ExtractRequest request = new ExtractRequest(paths, base, sessionDir, total,
                getString(R.string.archive_preparing_share), false);
        runExtraction(request, report -> {
            List<FileItem> items = new ArrayList<>();
            for (ArchiveEntryInfo entry : files) {
                File copy = new File(sessionDir, ArchivePaths.relativize(base, entry.path));
                if (copy.isFile()) items.add(new FileItem(copy));
            }
            if (items.isEmpty()) {
                ArchiveTempStore.deleteTree(sessionDir);
                if (report.status != ArchiveExtractor.Status.CANCELLED) showProblems(report, false);
                return;
            }
            FileShareManager.shareItems(this, items);
        }, () -> ArchiveTempStore.deleteTree(sessionDir));
    }

    // =========================================================================
    // Properties
    // =========================================================================

    private String notAvailable() {
        return getString(R.string.prop_not_available);
    }

    private String sizeWithBytes(long bytes) {
        return Formatter.formatFileSize(this, bytes) + " (" + String.format(Locale.getDefault(), "%,d", bytes) + " bytes)";
    }

    private void showArchiveProperties() {
        if (index == null) return;
        List<InfoRowsDialog.Row> rows = new ArrayList<>();
        rows.add(InfoRowsDialog.row(getString(R.string.prop_archive_name), archiveFile.getName()));
        rows.add(InfoRowsDialog.row(getString(R.string.prop_full_path), archiveFile.getAbsolutePath()));
        rows.add(InfoRowsDialog.row(getString(R.string.prop_archive_format), format.label));
        rows.add(InfoRowsDialog.row(getString(R.string.prop_archive_size), sizeWithBytes(archiveFile.length())));
        rows.add(InfoRowsDialog.row(getString(R.string.prop_modified),
                dateFormat.format(new Date(archiveFile.lastModified()))));
        rows.add(InfoRowsDialog.row(getString(R.string.prop_archive_entries), String.valueOf(index.size())));
        rows.add(InfoRowsDialog.row(getString(R.string.prop_archive_files), String.valueOf(index.fileCount())));
        rows.add(InfoRowsDialog.row(getString(R.string.prop_archive_folders), String.valueOf(index.folderCount())));

        boolean hasFiles = index.fileCount() > 0;
        rows.add(InfoRowsDialog.row(getString(R.string.prop_compressed_size),
                index.isCompressedComplete() ? sizeWithBytes(index.compressedTotal()) : notAvailable()));
        String uncompressed;
        if (!hasFiles) {
            uncompressed = notAvailable();
        } else if (index.isUncompressedComplete()) {
            uncompressed = sizeWithBytes(index.uncompressedTotal());
        } else if (index.uncompressedTotal() > 0) {
            uncompressed = getString(R.string.prop_size_partial, Formatter.formatFileSize(this, index.uncompressedTotal()));
        } else {
            uncompressed = notAvailable();
        }
        rows.add(InfoRowsDialog.row(getString(R.string.prop_uncompressed_size), uncompressed));
        if (hasFiles && index.isUncompressedComplete() && index.uncompressedTotal() > 0) {
            double percent = archiveFile.length() * 100.0 / index.uncompressedTotal();
            rows.add(InfoRowsDialog.row(getString(R.string.prop_compression),
                    getString(R.string.prop_compression_ratio, String.format(Locale.getDefault(), "%.0f%%", percent))));
        }
        rows.add(InfoRowsDialog.row(getString(R.string.prop_encrypted_entries),
                index.encryptedCount() > 0 ? String.valueOf(index.encryptedCount()) : getString(R.string.prop_no)));
        if (index.unsafeCount() > 0) {
            rows.add(InfoRowsDialog.row(getString(R.string.prop_hidden_entries), String.valueOf(index.unsafeCount())));
        }
        InfoRowsDialog.show(this, getString(R.string.archive_properties_title), rows);
    }

    private void showEntryProperties(final ArchiveEntryInfo entry) {
        List<InfoRowsDialog.Row> rows = new ArrayList<>();
        rows.add(InfoRowsDialog.row(getString(R.string.prop_filename), entry.name()));
        rows.add(InfoRowsDialog.row(getString(R.string.prop_internal_path), "/" + entry.path));
        rows.add(InfoRowsDialog.row(getString(R.string.prop_archive_name), archiveFile.getName()));

        if (entry.isDirectory()) {
            rows.add(InfoRowsDialog.row(getString(R.string.prop_type), getString(R.string.prop_is_directory)));
            rows.add(InfoRowsDialog.row("stats", getString(R.string.prop_contents),
                    getString(R.string.prop_calculating)));
        } else {
            String extension = entry.extension();
            rows.add(InfoRowsDialog.row(getString(R.string.prop_extension),
                    extension.isEmpty() ? getString(R.string.prop_extension_none) : "." + extension));
            rows.add(InfoRowsDialog.row(getString(R.string.prop_type), extension.isEmpty()
                    ? "File" : extension.toUpperCase(Locale.ROOT) + " File ("
                    + FileProperties.resolveMimeType(extension) + ")"));
            rows.add(InfoRowsDialog.row(getString(R.string.prop_uncompressed_size),
                    entry.size() >= 0 ? sizeWithBytes(entry.size()) : notAvailable()));
            rows.add(InfoRowsDialog.row(getString(R.string.prop_compressed_size),
                    entry.compressedSize() >= 0 ? sizeWithBytes(entry.compressedSize()) : notAvailable()));
            double percent = entry.compressedPercent();
            if (percent >= 0) {
                rows.add(InfoRowsDialog.row(getString(R.string.prop_compression), getString(
                        R.string.prop_compression_ratio, String.format(Locale.getDefault(), "%.0f%%", percent))));
            }
            rows.add(InfoRowsDialog.row(getString(R.string.prop_encrypted),
                    getString(entry.isEncrypted() ? R.string.prop_yes : R.string.prop_no)));
            rows.add(InfoRowsDialog.row(getString(R.string.prop_crc), entry.crc() >= 0
                    ? String.format(Locale.ROOT, "%08X", entry.crc()) : notAvailable()));
            if (entry.isLink()) rows.add(InfoRowsDialog.message(getString(R.string.prop_link_note)));
        }
        rows.add(InfoRowsDialog.row(getString(R.string.prop_modified), entry.modifiedMillis() > 0
                ? dateFormat.format(new Date(entry.modifiedMillis())) : notAvailable()));

        final InfoRowsDialog dialog = InfoRowsDialog.show(this, getString(R.string.archive_entry_properties_title), rows);
        if (entry.isDirectory() && index != null) {
            final ArchiveIndex snapshot = index;
            try {
                worker.execute(() -> {
                    ArchiveIndex.FolderStats stats = snapshot.folderStats(entry.path, null);
                    String size = stats.bytesComplete ? Formatter.formatFileSize(this, stats.bytes)
                            : Formatter.formatFileSize(this, stats.bytes) + "+";
                    final String text = stats.files + " file(s), " + stats.folders + " folder(s) • " + size;
                    runOnMain(() -> dialog.update("stats", text));
                });
            } catch (RejectedExecutionException closed) {
                // The screen is closing.
            }
        }
    }

    // =========================================================================
    // Helpers
    // =========================================================================

    private void runOnMain(final Runnable action) {
        main.post(() -> {
            if (!isFinishing() && !isDestroyed()) action.run();
        });
    }
}
