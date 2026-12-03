package com.aarchiver.ar.archive;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * In-memory directory tree of an archive. It stores only lightweight metadata (names, sizes, dates),
 * never file contents, so browsing, searching and statistics never require extraction.
 *
 * Built once by {@link ArchiveReader} on a background thread and read-only afterwards.
 * Folder listings are sorted lazily and cached, so opening a folder never re-scans the archive.
 */
public final class ArchiveIndex {
    /** Hard cap that keeps the index within a safe amount of heap on low-RAM devices. */
    public static final int MAX_ENTRIES = 200_000;
    public static final int SEARCH_RESULT_LIMIT = 5_000;

    private static final int SEARCH_COLLECT_LIMIT = 50_000;
    private static final int SORTED_CACHE_SIZE = 24;

    /** Folders first, then names case-insensitively. */
    private static final Comparator<ArchiveEntryInfo> FOLDERS_FIRST = (a, b) -> {
        if (a.isDirectory() != b.isDirectory()) return a.isDirectory() ? -1 : 1;
        return ArchiveEntryInfo.compareNames(a, b);
    };

    private static final Comparator<ArchiveEntryInfo> BY_PATH = (a, b) -> {
        int result = a.path.compareToIgnoreCase(b.path);
        return result != 0 ? result : a.path.compareTo(b.path);
    };

    public static final class SearchResult {
        public final List<ArchiveEntryInfo> items;
        /** Number of matches found (may exceed items.size() when the result list was limited). */
        public final int totalMatches;
        public final boolean truncated;
        public final boolean cancelled;

        SearchResult(List<ArchiveEntryInfo> items, int totalMatches, boolean truncated, boolean cancelled) {
            this.items = items;
            this.totalMatches = totalMatches;
            this.truncated = truncated;
            this.cancelled = cancelled;
        }
    }

    public static final class FolderStats {
        public final int files;
        public final int folders;
        /** Sum of the known uncompressed sizes. */
        public final long bytes;
        /** False when at least one file inside does not record its size. */
        public final boolean bytesComplete;
        public final boolean cancelled;

        FolderStats(int files, int folders, long bytes, boolean bytesComplete, boolean cancelled) {
            this.files = files;
            this.folders = folders;
            this.bytes = bytes;
            this.bytesComplete = bytesComplete;
            this.cancelled = cancelled;
        }
    }

    private final ArrayList<ArchiveEntryInfo> entries = new ArrayList<>();
    private final HashMap<String, ArchiveEntryInfo> byPath = new HashMap<>();
    private final HashMap<String, ArrayList<ArchiveEntryInfo>> children = new HashMap<>();
    private final LinkedHashMap<String, List<ArchiveEntryInfo>> sortedFolders =
            new LinkedHashMap<String, List<ArchiveEntryInfo>>(32, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, List<ArchiveEntryInfo>> eldest) {
                    return size() > SORTED_CACHE_SIZE;
                }
            };

    private int fileCount;
    private int folderCount;
    private int encryptedCount;
    private int linkCount;
    private int unsafeCount;
    private int duplicateCount;
    private long uncompressedTotal;
    private long compressedTotal;
    private boolean uncompressedComplete = true;
    private boolean compressedComplete = true;
    private boolean truncated;

    // ---------------------------------------------------------------- building (single thread)

    /**
     * Adds one entry as recorded in the archive. Unsafe or unusable names are counted and skipped.
     * Missing parent folders are created implicitly.
     *
     * @return false when the index is full and scanning should stop
     */
    boolean add(String rawName, boolean directory, long size, long compressedSize, long modifiedMillis,
                boolean encrypted, long crc, boolean link) {
        if (entries.size() >= MAX_ENTRIES) {
            truncated = true;
            return false;
        }
        String path = ArchivePaths.normalize(rawName);
        if (path == null) {
            if (ArchivePaths.isUnsafe(rawName)) unsafeCount++;
            return true;
        }
        if (!createMissingParents(path)) {
            duplicateCount++;
            return true;
        }
        ArchiveEntryInfo existing = byPath.get(path);
        if (existing != null) {
            if (existing.isDirectory() && directory && existing.isImplicit()) {
                existing.promoteToExplicit(compressedSize, modifiedMillis, encrypted, crc);
            } else {
                duplicateCount++;
            }
            return true;
        }
        register(new ArchiveEntryInfo(path, directory, false, size, compressedSize, modifiedMillis,
                encrypted, crc, link));
        return true;
    }

    private boolean createMissingParents(String path) {
        ArrayList<String> missing = null;
        String parent = ArchivePaths.parent(path);
        while (!parent.isEmpty()) {
            ArchiveEntryInfo existing = byPath.get(parent);
            if (existing != null) {
                if (!existing.isDirectory()) return false;
                break;
            }
            if (missing == null) missing = new ArrayList<>();
            missing.add(parent);
            parent = ArchivePaths.parent(parent);
        }
        if (missing != null) {
            for (int i = missing.size() - 1; i >= 0; i--) {
                register(new ArchiveEntryInfo(missing.get(i), true, true, ArchiveEntryInfo.UNKNOWN,
                        ArchiveEntryInfo.UNKNOWN, ArchiveEntryInfo.UNKNOWN, false, ArchiveEntryInfo.UNKNOWN, false));
            }
        }
        return true;
    }

    private void register(ArchiveEntryInfo info) {
        entries.add(info);
        byPath.put(info.path, info);
        String parent = info.parentPath();
        ArrayList<ArchiveEntryInfo> siblings = children.get(parent);
        if (siblings == null) {
            siblings = new ArrayList<>();
            children.put(parent, siblings);
        }
        siblings.add(info);
        if (info.isDirectory()) {
            folderCount++;
            return;
        }
        fileCount++;
        if (info.size() >= 0) uncompressedTotal = ArchiveManager.saturatedAdd(uncompressedTotal, info.size());
        else uncompressedComplete = false;
        if (info.compressedSize() >= 0) compressedTotal = ArchiveManager.saturatedAdd(compressedTotal, info.compressedSize());
        else compressedComplete = false;
        if (info.isEncrypted()) encryptedCount++;
        if (info.isLink()) linkCount++;
    }

    // ---------------------------------------------------------------- queries

    /** Number of entries shown by the browser (folders including implicit ones, plus files). */
    public int size() {
        return entries.size();
    }

    public int fileCount() {
        return fileCount;
    }

    public int folderCount() {
        return folderCount;
    }

    public int encryptedCount() {
        return encryptedCount;
    }

    public int linkCount() {
        return linkCount;
    }

    /** Entries whose names were rejected (path traversal, drive prefixes) and are hidden. */
    public int unsafeCount() {
        return unsafeCount;
    }

    public int duplicateCount() {
        return duplicateCount;
    }

    /** True when the archive has more entries than {@link #MAX_ENTRIES}; the rest are not listed. */
    public boolean isTruncated() {
        return truncated;
    }

    /** Sum of known uncompressed file sizes. */
    public long uncompressedTotal() {
        return uncompressedTotal;
    }

    /** False when some files do not record their uncompressed size. */
    public boolean isUncompressedComplete() {
        return uncompressedComplete;
    }

    /** Sum of known per-entry compressed sizes. Only ZIP and single-stream archives record them. */
    public long compressedTotal() {
        return compressedTotal;
    }

    public boolean isCompressedComplete() {
        return compressedComplete && fileCount > 0;
    }

    public ArchiveEntryInfo get(String path) {
        return byPath.get(path);
    }

    /** True for the archive root and for every folder, explicit or implicit. */
    public boolean isDirectory(String path) {
        if (path.isEmpty()) return true;
        ArchiveEntryInfo info = byPath.get(path);
        return info != null && info.isDirectory();
    }

    public int childCount(String directory) {
        ArrayList<ArchiveEntryInfo> list = children.get(directory);
        return list == null ? 0 : list.size();
    }

    /** Direct children of a folder: folders first, then files, each group sorted by name. */
    public synchronized List<ArchiveEntryInfo> list(String directory) {
        List<ArchiveEntryInfo> cached = sortedFolders.get(directory);
        if (cached != null) return cached;
        ArrayList<ArchiveEntryInfo> raw = children.get(directory);
        List<ArchiveEntryInfo> result;
        if (raw == null) {
            result = Collections.emptyList();
        } else {
            ArrayList<ArchiveEntryInfo> copy = new ArrayList<>(raw);
            Collections.sort(copy, FOLDERS_FIRST);
            result = Collections.unmodifiableList(copy);
        }
        sortedFolders.put(directory, result);
        return result;
    }

    /**
     * Case-insensitive search over file names, extensions and folder paths of the whole archive.
     * The query "*.txt" (or ".txt" after a star) matches by extension only. Never touches archive contents.
     */
    public SearchResult search(String query, int limit, AtomicBoolean cancel) {
        String needle = query == null ? "" : query.trim().replace('\\', '/');
        if (needle.isEmpty()) {
            return new SearchResult(Collections.<ArchiveEntryInfo>emptyList(), 0, false, false);
        }
        boolean extensionOnly = needle.startsWith("*.") && needle.length() > 2;
        if (extensionOnly) needle = needle.substring(1);

        ArrayList<ArrayList<ArchiveEntryInfo>> buckets = new ArrayList<>(4);
        for (int i = 0; i < 4; i++) buckets.add(new ArrayList<ArchiveEntryInfo>());
        int total = 0;
        boolean capped = false;
        for (int i = 0; i < entries.size(); i++) {
            if ((i & 1023) == 0 && cancel != null && cancel.get()) {
                return new SearchResult(Collections.<ArchiveEntryInfo>emptyList(), 0, false, true);
            }
            ArchiveEntryInfo entry = entries.get(i);
            int rank = rank(entry, needle, extensionOnly);
            if (rank < 0) continue;
            buckets.get(rank).add(entry);
            total++;
            if (total >= SEARCH_COLLECT_LIMIT) {
                capped = true;
                break;
            }
        }
        ArrayList<ArchiveEntryInfo> ordered = new ArrayList<>(total);
        for (ArrayList<ArchiveEntryInfo> bucket : buckets) {
            Collections.sort(bucket, BY_PATH);
            ordered.addAll(bucket);
        }
        int max = Math.max(1, limit);
        boolean limited = ordered.size() > max;
        List<ArchiveEntryInfo> items = limited ? new ArrayList<>(ordered.subList(0, max)) : ordered;
        return new SearchResult(Collections.unmodifiableList(items), total, limited || capped, false);
    }

    /** 0 = exact name, 1 = name starts with, 2 = name contains, 3 = folder path contains, -1 = no match. */
    private static int rank(ArchiveEntryInfo entry, String needle, boolean extensionOnly) {
        String path = entry.path;
        int nameStart = entry.nameStart();
        int needleLength = needle.length();
        if (extensionOnly) {
            if (entry.isDirectory()) return -1;
            return path.regionMatches(true, path.length() - needleLength, needle, 0, needleLength)
                    && path.length() - needleLength >= nameStart ? 1 : -1;
        }
        if (path.length() - nameStart == needleLength && path.regionMatches(true, nameStart, needle, 0, needleLength)) {
            return 0;
        }
        if (path.regionMatches(true, nameStart, needle, 0, needleLength)) return 1;
        if (indexOfIgnoreCase(path, nameStart, needle) >= 0) return 2;
        if (nameStart > 0 && indexOfIgnoreCase(path, 0, needle) >= 0) return 3;
        return -1;
    }

    private static int indexOfIgnoreCase(String text, int from, String needle) {
        int last = text.length() - needle.length();
        for (int i = from; i <= last; i++) {
            if (text.regionMatches(true, i, needle, 0, needle.length())) return i;
        }
        return -1;
    }

    /** Recursive statistics of a folder (use "" for the whole archive). Runs in O(entries); call off the UI thread. */
    public FolderStats folderStats(String directory, AtomicBoolean cancel) {
        int files = 0;
        int folders = 0;
        long bytes = 0;
        boolean complete = true;
        for (int i = 0; i < entries.size(); i++) {
            if ((i & 1023) == 0 && cancel != null && cancel.get()) {
                return new FolderStats(files, folders, bytes, complete, true);
            }
            ArchiveEntryInfo entry = entries.get(i);
            if (!ArchivePaths.isUnder(directory, entry.path)) continue;
            if (entry.isDirectory()) {
                folders++;
            } else {
                files++;
                if (entry.size() >= 0) bytes = ArchiveManager.saturatedAdd(bytes, entry.size());
                else complete = false;
            }
        }
        return new FolderStats(files, folders, bytes, complete, false);
    }

    /** Total known uncompressed bytes of all files covered by a selection (used for progress reporting). */
    public long selectedBytes(Collection<String> selection, AtomicBoolean cancel) {
        Set<String> chosen = selection instanceof Set ? (Set<String>) selection : new java.util.HashSet<>(selection);
        long bytes = 0;
        for (int i = 0; i < entries.size(); i++) {
            if ((i & 1023) == 0 && cancel != null && cancel.get()) return 0;
            ArchiveEntryInfo entry = entries.get(i);
            if (entry.isDirectory() || entry.size() < 0) continue;
            if (ArchivePaths.isSelected(chosen, entry.path)) bytes = ArchiveManager.saturatedAdd(bytes, entry.size());
        }
        return bytes;
    }

    /** True when any file covered by the selection is password protected. */
    public boolean selectionHasEncrypted(Collection<String> selection) {
        if (encryptedCount == 0) return false;
        Set<String> chosen = selection instanceof Set ? (Set<String>) selection : new java.util.HashSet<>(selection);
        for (int i = 0; i < entries.size(); i++) {
            ArchiveEntryInfo entry = entries.get(i);
            if (entry.isEncrypted() && !entry.isDirectory() && ArchivePaths.isSelected(chosen, entry.path)) return true;
        }
        return false;
    }
}
