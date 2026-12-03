package com.aarchiver.ar.archive;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * The set of selected archive entries, identified by internal path. It stays valid while the user navigates
 * between folders and search results, so a selection is never discarded silently.
 */
public final class ArchiveSelection {
    private final LinkedHashSet<String> paths = new LinkedHashSet<>();

    public boolean isActive() {
        return !paths.isEmpty();
    }

    public int count() {
        return paths.size();
    }

    public boolean contains(String path) {
        return paths.contains(path);
    }

    /** @return true when the path is selected after the call */
    public boolean toggle(String path) {
        if (paths.remove(path)) return false;
        paths.add(path);
        return true;
    }

    public void add(String path) {
        paths.add(path);
    }

    public void addAll(Collection<ArchiveEntryInfo> entries) {
        for (ArchiveEntryInfo entry : entries) paths.add(entry.path);
    }

    public void clear() {
        paths.clear();
    }

    /** Independent copy for handing to a background operation. */
    public Set<String> snapshot() {
        return new LinkedHashSet<>(paths);
    }

    /** The only selected entry, or null unless exactly one entry is selected. */
    public String single() {
        return paths.size() == 1 ? paths.iterator().next() : null;
    }

    /** Deepest folder that contains every selected entry: the base for "preserve relative structure". */
    public String commonParent() {
        return ArchivePaths.commonParent(paths);
    }

    /** Drops entries that no longer exist after the archive was reopened. */
    public void retainExisting(ArchiveIndex index) {
        ArrayList<String> stale = new ArrayList<>();
        for (String path : paths) {
            if (!path.isEmpty() && index.get(path) == null) stale.add(path);
        }
        paths.removeAll(stale);
    }
}
