package com.aarchiver.ar.archive;

import com.aarchiver.ar.fs.FileNavigation;
import com.aarchiver.ar.util.PreferencesManager.SortMode;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Lightweight indexed representation of an archive's internal directory tree.
 * Enables folder navigation, breadcrumbs, folder stats, and archive-local search
 * without extracting archive contents.
 */
public final class ArchiveIndex {

    public static final class FolderStats {
        public final int fileCount;
        public final int folderCount;
        public final long totalUncompressedBytes;
        public final boolean allSizesKnown;

        public FolderStats(int fileCount, int folderCount, long totalUncompressedBytes, boolean allSizesKnown) {
            this.fileCount = fileCount;
            this.folderCount = folderCount;
            this.totalUncompressedBytes = totalUncompressedBytes;
            this.allSizesKnown = allSizesKnown;
        }
    }

    private final File archiveFile;
    private final ArchiveFormatDetector.Format format;
    private final long archiveSizeBytes;
    private final boolean singleStream;
    private final boolean encrypted;
    private final boolean hasUnsafeEntries;
    private final int totalEntries;
    private final int totalFiles;
    private final int totalFolders;
    private final long totalUncompressedSize;
    private final boolean hasKnownUncompressedSize;
    private final long totalCompressedSize;
    private final boolean hasKnownCompressedSize;
    private final List<ArchiveEntryItem> allEntries;
    private final Map<String, List<ArchiveEntryItem>> childrenByParent;
    private final Map<String, ArchiveEntryItem> entriesByPath;

    public ArchiveIndex(
            File archiveFile,
            ArchiveFormatDetector.Format format,
            long archiveSizeBytes,
            boolean singleStream,
            boolean encrypted,
            boolean hasUnsafeEntries,
            int totalFiles,
            int totalFolders,
            long totalUncompressedSize,
            boolean hasKnownUncompressedSize,
            long totalCompressedSize,
            boolean hasKnownCompressedSize,
            List<ArchiveEntryItem> allEntries,
            Map<String, List<ArchiveEntryItem>> childrenByParent,
            Map<String, ArchiveEntryItem> entriesByPath) {
        this.archiveFile = archiveFile;
        this.format = format;
        this.archiveSizeBytes = archiveSizeBytes;
        this.singleStream = singleStream;
        this.encrypted = encrypted;
        this.hasUnsafeEntries = hasUnsafeEntries;
        this.totalFiles = totalFiles;
        this.totalFolders = totalFolders;
        this.totalEntries = totalFiles + totalFolders;
        this.totalUncompressedSize = totalUncompressedSize;
        this.hasKnownUncompressedSize = hasKnownUncompressedSize;
        this.totalCompressedSize = totalCompressedSize;
        this.hasKnownCompressedSize = hasKnownCompressedSize;
        this.allEntries = Collections.unmodifiableList(allEntries);
        this.childrenByParent = childrenByParent;
        this.entriesByPath = entriesByPath;
    }

    public File getArchiveFile() {
        return archiveFile;
    }

    public ArchiveFormatDetector.Format getFormat() {
        return format;
    }

    public long getArchiveSizeBytes() {
        return archiveSizeBytes;
    }

    public boolean isSingleStream() {
        return singleStream;
    }

    public boolean isEncrypted() {
        return encrypted;
    }

    public boolean hasUnsafeEntries() {
        return hasUnsafeEntries;
    }

    public int getTotalEntries() {
        return totalEntries;
    }

    public int getTotalFiles() {
        return totalFiles;
    }

    public int getTotalFolders() {
        return totalFolders;
    }

    public long getTotalUncompressedSize() {
        return totalUncompressedSize;
    }

    public boolean hasKnownUncompressedSize() {
        return hasKnownUncompressedSize;
    }

    public long getTotalCompressedSize() {
        return totalCompressedSize;
    }

    public boolean hasKnownCompressedSize() {
        return hasKnownCompressedSize;
    }

    public List<ArchiveEntryItem> getAllEntries() {
        return allEntries;
    }

    public ArchiveEntryItem getEntry(String internalPath) {
        if (internalPath == null) return null;
        return entriesByPath.get(internalPath);
    }

    public boolean hasFolder(String folderPath) {
        if (folderPath == null || folderPath.isEmpty()) return true;
        ArchiveEntryItem entry = entriesByPath.get(folderPath);
        return (entry != null && entry.isDirectory()) || childrenByParent.containsKey(folderPath);
    }

    public List<ArchiveEntryItem> getChildren(String folderPath, SortMode sortMode, boolean foldersFirst) {
        String key = folderPath == null ? "" : folderPath;
        List<ArchiveEntryItem> raw = childrenByParent.get(key);
        if (raw == null || raw.isEmpty()) {
            return Collections.emptyList();
        }
        List<ArchiveEntryItem> sorted = new ArrayList<>(raw);
        sortEntries(sorted, sortMode != null ? sortMode : SortMode.NAME_AZ, foldersFirst);
        return sorted;
    }

    public List<ArchiveEntryItem> search(String rawQuery, AtomicBoolean cancelled) {
        if (rawQuery == null) return Collections.emptyList();
        String query = rawQuery.trim().toLowerCase(Locale.ROOT);
        if (query.isEmpty()) return Collections.emptyList();

        List<ArchiveEntryItem> matches = new ArrayList<>();
        for (ArchiveEntryItem item : allEntries) {
            if (cancelled != null && cancelled.get()) {
                return Collections.emptyList();
            }
            String nameLower = item.getName().toLowerCase(Locale.ROOT);
            String pathLower = item.getInternalPath().toLowerCase(Locale.ROOT);
            String extLower = item.getExtension().toLowerCase(Locale.ROOT);
            if (nameLower.contains(query) || pathLower.contains(query) || (!extLower.isEmpty() && extLower.contains(query))) {
                matches.add(item);
            }
        }
        sortEntries(matches, SortMode.NAME_AZ, true);
        return matches;
    }

    public FolderStats computeFolderStats(String folderPath, AtomicBoolean cancelled) {
        String prefix = (folderPath == null || folderPath.isEmpty()) ? "" : folderPath + "/";
        int files = 0;
        int folders = 0;
        long totalBytes = 0L;
        boolean allKnown = true;

        for (ArchiveEntryItem item : allEntries) {
            if (cancelled != null && cancelled.get()) {
                break;
            }
            String path = item.getInternalPath();
            if (!prefix.isEmpty() && !path.startsWith(prefix)) {
                continue;
            }
            if (item.isDirectory()) {
                folders++;
            } else {
                files++;
                if (item.getUncompressedSize() >= 0) {
                    totalBytes = saturatedAdd(totalBytes, item.getUncompressedSize());
                } else {
                    allKnown = false;
                }
            }
        }
        return new FolderStats(files, folders, totalBytes, allKnown && files > 0 || (files == 0 && !singleStream));
    }

    public static List<FileNavigation.BreadcrumbSegment> buildBreadcrumbs(String archiveName, String currentInternalPath) {
        List<FileNavigation.BreadcrumbSegment> segments = new ArrayList<>();
        segments.add(new FileNavigation.BreadcrumbSegment(archiveName, ""));
        if (currentInternalPath != null && !currentInternalPath.isEmpty()) {
            String[] parts = currentInternalPath.split("/");
            StringBuilder builder = new StringBuilder();
            for (String part : parts) {
                if (part.isEmpty()) continue;
                if (builder.length() > 0) builder.append('/');
                builder.append(part);
                segments.add(new FileNavigation.BreadcrumbSegment(part, builder.toString()));
            }
        }
        return segments;
    }

    public static String parentOf(String internalPath) {
        if (internalPath == null || internalPath.isEmpty()) return "";
        int lastSlash = internalPath.lastIndexOf('/');
        return lastSlash > 0 ? internalPath.substring(0, lastSlash) : "";
    }

    public static void sortEntries(List<ArchiveEntryItem> items, SortMode sortMode, boolean foldersFirst) {
        if (items == null || items.size() <= 1) return;
        Collections.sort(items, new Comparator<ArchiveEntryItem>() {
            @Override
            public int compare(ArchiveEntryItem a, ArchiveEntryItem b) {
                if (foldersFirst && a.isDirectory() != b.isDirectory()) {
                    return a.isDirectory() ? -1 : 1;
                }
                switch (sortMode) {
                    case NAME_ZA:
                        return b.getName().compareToIgnoreCase(a.getName());
                    case LARGEST_FIRST: {
                        int cmp = Long.compare(b.getUncompressedSize(), a.getUncompressedSize());
                        return cmp != 0 ? cmp : a.getName().compareToIgnoreCase(b.getName());
                    }
                    case SMALLEST_FIRST: {
                        int cmp = Long.compare(a.getUncompressedSize(), b.getUncompressedSize());
                        return cmp != 0 ? cmp : a.getName().compareToIgnoreCase(b.getName());
                    }
                    case NEWEST_FIRST: {
                        int cmp = Long.compare(b.getLastModifiedMillis(), a.getLastModifiedMillis());
                        return cmp != 0 ? cmp : a.getName().compareToIgnoreCase(b.getName());
                    }
                    case OLDEST_FIRST: {
                        int cmp = Long.compare(a.getLastModifiedMillis(), b.getLastModifiedMillis());
                        return cmp != 0 ? cmp : a.getName().compareToIgnoreCase(b.getName());
                    }
                    case NAME_AZ:
                    default:
                        return a.getName().compareToIgnoreCase(b.getName());
                }
            }
        });
    }

    private static long saturatedAdd(long a, long b) {
        if (Long.MAX_VALUE - a < b) return Long.MAX_VALUE;
        return a + b;
    }

    public static final class Builder {
        private final File archiveFile;
        private final ArchiveFormatDetector.Format format;
        private final long archiveSizeBytes;
        private final boolean singleStream;
        private boolean encrypted;
        private boolean hasUnsafeEntries;
        private int totalFiles;
        private int totalFolders;
        private long totalUncompressedSize;
        private boolean hasKnownUncompressedSize;
        private long totalCompressedSize;
        private boolean hasKnownCompressedSize;

        private final List<ArchiveEntryItem> allEntries = new ArrayList<>();
        private final Map<String, List<ArchiveEntryItem>> childrenByParent = new HashMap<>();
        private final Map<String, ArchiveEntryItem> entriesByPath = new HashMap<>();

        public Builder(File archiveFile, ArchiveFormatDetector.Format format, boolean singleStream) {
            this.archiveFile = archiveFile;
            this.format = format;
            this.archiveSizeBytes = archiveFile != null ? archiveFile.length() : 0L;
            this.singleStream = singleStream;
            this.childrenByParent.put("", new ArrayList<>());
        }

        public void setEncrypted(boolean encrypted) {
            this.encrypted = encrypted;
        }

        public void addEntry(ArchiveEntryItem item) {
            if (item == null || item.getInternalPath().isEmpty()) return;
            if (item.isUnsafePath() || item.isSymlink()) {
                hasUnsafeEntries = true;
            }
            if (item.isEncrypted()) {
                encrypted = true;
            }

            ensureParentDirectoriesExist(item.getParentPath());

            String path = item.getInternalPath();
            ArchiveEntryItem existing = entriesByPath.get(path);
            if (existing != null) {
                if (existing.isSyntheticDirectory() && item.isDirectory()) {
                    replaceExistingEntry(existing, item);
                }
                return;
            }

            entriesByPath.put(path, item);
            allEntries.add(item);
            childrenByParent.computeIfAbsent(item.getParentPath(), k -> new ArrayList<>()).add(item);
            if (item.isDirectory()) {
                childrenByParent.computeIfAbsent(path, k -> new ArrayList<>());
                totalFolders++;
            } else {
                totalFiles++;
                if (item.getUncompressedSize() >= 0) {
                    totalUncompressedSize = saturatedAdd(totalUncompressedSize, item.getUncompressedSize());
                    hasKnownUncompressedSize = true;
                }
                if (item.getCompressedSize() >= 0) {
                    totalCompressedSize = saturatedAdd(totalCompressedSize, item.getCompressedSize());
                    hasKnownCompressedSize = true;
                }
            }
        }

        private void replaceExistingEntry(ArchiveEntryItem synthetic, ArchiveEntryItem real) {
            entriesByPath.put(real.getInternalPath(), real);
            int idx = allEntries.indexOf(synthetic);
            if (idx >= 0) {
                allEntries.set(idx, real);
            }
            List<ArchiveEntryItem> siblings = childrenByParent.get(real.getParentPath());
            if (siblings != null) {
                int sIdx = siblings.indexOf(synthetic);
                if (sIdx >= 0) {
                    siblings.set(sIdx, real);
                }
            }
        }

        private void ensureParentDirectoriesExist(String parentPath) {
            if (parentPath == null || parentPath.isEmpty()) return;
            String[] parts = parentPath.split("/");
            StringBuilder current = new StringBuilder();
            String prev = "";
            for (String part : parts) {
                if (part.isEmpty()) continue;
                if (current.length() > 0) current.append('/');
                current.append(part);
                String path = current.toString();
                if (!entriesByPath.containsKey(path)) {
                    ArchiveEntryItem synthetic = new ArchiveEntryItem(
                            part, path, prev, null,
                            true, true, false, false, false,
                            0L, -1L, 0L, false, -1L
                    );
                    entriesByPath.put(path, synthetic);
                    allEntries.add(synthetic);
                    childrenByParent.computeIfAbsent(prev, k -> new ArrayList<>()).add(synthetic);
                    childrenByParent.computeIfAbsent(path, k -> new ArrayList<>());
                    totalFolders++;
                }
                prev = path;
            }
        }

        public ArchiveIndex build() {
            return new ArchiveIndex(
                    archiveFile,
                    format,
                    archiveSizeBytes,
                    singleStream,
                    encrypted,
                    hasUnsafeEntries,
                    totalFiles,
                    totalFolders,
                    totalUncompressedSize,
                    hasKnownUncompressedSize,
                    totalCompressedSize,
                    hasKnownCompressedSize,
                    allEntries,
                    childrenByParent,
                    entriesByPath
            );
        }
    }
}
