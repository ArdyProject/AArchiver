package com.aarchiver.ar.fs;

import android.os.Handler;
import android.os.Looper;

import com.aarchiver.ar.model.FileItem;
import com.aarchiver.ar.util.PreferencesManager.SortMode;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Handles asynchronous directory scanning and deterministic sorting off the main UI thread.
 */
public class FileManager {

    public enum LoadStatus {
        SUCCESS,
        INACCESSIBLE,
        NOT_FOUND
    }

    public static class DirectoryResult {
        public final LoadStatus status;
        public final String path;
        public final List<FileItem> items;

        public DirectoryResult(LoadStatus status, String path, List<FileItem> items) {
            this.status = status;
            this.path = path;
            this.items = items;
        }
    }

    public interface LoadCallback {
        void onDirectoryLoaded(DirectoryResult result);
    }

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public void loadDirectoryAsync(
            final String path,
            final SortMode sortMode,
            final boolean foldersFirst,
            final LoadCallback callback) {
        loadDirectoryAsync(path, sortMode, foldersFirst, false, callback);
    }

    public void loadDirectoryAsync(
            final String path,
            final SortMode sortMode,
            final boolean foldersFirst,
            final boolean showHidden,
            final LoadCallback callback) {

        executor.execute(() -> {
            DirectoryResult result = scanDirectorySync(path, sortMode, foldersFirst, showHidden);
            mainHandler.post(() -> {
                if (callback != null) {
                    callback.onDirectoryLoaded(result);
                }
            });
        });
    }

    private DirectoryResult scanDirectorySync(
            String path, SortMode sortMode, boolean foldersFirst, boolean showHidden) {
        try {
            File dir = new File(path);
            if (!dir.exists() || !dir.isDirectory()) {
                return new DirectoryResult(LoadStatus.NOT_FOUND, path, Collections.emptyList());
            }
            if (!dir.canRead()) {
                return new DirectoryResult(LoadStatus.INACCESSIBLE, path, Collections.emptyList());
            }

            File[] rawFiles = dir.listFiles();
            if (rawFiles == null) {
                // Restricted directory (e.g., Android/data on Android 11+)
                return new DirectoryResult(LoadStatus.INACCESSIBLE, path, Collections.emptyList());
            }

            List<FileItem> items = new ArrayList<>(rawFiles.length);
            for (File file : rawFiles) {
                if (file != null && (showHidden || !file.isHidden())) {
                    items.add(new FileItem(file));
                }
            }

            sortItems(items, sortMode, foldersFirst);
            return new DirectoryResult(LoadStatus.SUCCESS, path, items);
        } catch (SecurityException se) {
            return new DirectoryResult(LoadStatus.INACCESSIBLE, path, Collections.emptyList());
        } catch (Exception e) {
            return new DirectoryResult(LoadStatus.INACCESSIBLE, path, Collections.emptyList());
        }
    }

    public static void sortItems(List<FileItem> items, SortMode sortMode, boolean foldersFirst) {
        if (items == null || items.size() <= 1) return;

        Collections.sort(items, new Comparator<FileItem>() {
            @Override
            public int compare(FileItem a, FileItem b) {
                if (foldersFirst && a.isDirectory() != b.isDirectory()) {
                    return a.isDirectory() ? -1 : 1;
                }

                switch (sortMode) {
                    case NAME_ZA:
                        return b.getName().compareToIgnoreCase(a.getName());
                    case LARGEST_FIRST: {
                        int cmp = Long.compare(b.getSizeBytes(), a.getSizeBytes());
                        return (cmp != 0) ? cmp : a.getName().compareToIgnoreCase(b.getName());
                    }
                    case SMALLEST_FIRST: {
                        int cmp = Long.compare(a.getSizeBytes(), b.getSizeBytes());
                        return (cmp != 0) ? cmp : a.getName().compareToIgnoreCase(b.getName());
                    }
                    case NEWEST_FIRST: {
                        int cmp = Long.compare(b.getLastModified(), a.getLastModified());
                        return (cmp != 0) ? cmp : a.getName().compareToIgnoreCase(b.getName());
                    }
                    case OLDEST_FIRST: {
                        int cmp = Long.compare(a.getLastModified(), b.getLastModified());
                        return (cmp != 0) ? cmp : a.getName().compareToIgnoreCase(b.getName());
                    }
                    case NAME_AZ:
                    default:
                        return a.getName().compareToIgnoreCase(b.getName());
                }
            }
        });
    }

    public void shutdown() {
        executor.shutdownNow();
    }
}
