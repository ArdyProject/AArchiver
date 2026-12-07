package com.aarchiver.ar.archive;

import com.aarchiver.ar.fs.FileNavigation;

import java.util.ArrayList;
import java.util.List;

/** Which folder inside the archive is open. Navigation never touches the archive file itself. */
public final class ArchiveBrowserState {
    private String currentPath = "";

    /** Internal path of the open folder; "" is the archive root. */
    public String currentPath() {
        return currentPath;
    }

    public boolean isRoot() {
        return currentPath.isEmpty();
    }

    public void open(String path) {
        currentPath = path == null ? "" : path;
    }

    public void goRoot() {
        currentPath = "";
    }

    /** Moves to the parent folder. Returns false (and stays put) when already at the root. */
    public boolean goUp() {
        if (currentPath.isEmpty()) return false;
        currentPath = ArchivePaths.parent(currentPath);
        return true;
    }

    /** Breadcrumb segments from the archive root to the open folder. The root segment has an empty path. */
    public List<FileNavigation.BreadcrumbSegment> breadcrumbs(String rootLabel) {
        ArrayList<FileNavigation.BreadcrumbSegment> segments = new ArrayList<>();
        segments.add(new FileNavigation.BreadcrumbSegment(rootLabel, ""));
        if (currentPath.isEmpty()) return segments;
        String accumulated = "";
        for (String part : currentPath.split("/")) {
            accumulated = ArchivePaths.join(accumulated, part);
            segments.add(new FileNavigation.BreadcrumbSegment(part, accumulated));
        }
        return segments;
    }
}
