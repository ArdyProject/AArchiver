package com.aarchiver.ar.fs;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Manages directory navigation state, parent traversal, and clickable breadcrumb segments.
 */
public class FileNavigation {

    public static final String ROOT_PATH = "/storage/emulated/0";

    public static class BreadcrumbSegment {
        public final String title;
        public final String fullPath;

        public BreadcrumbSegment(String title, String fullPath) {
            this.title = title;
            this.fullPath = fullPath;
        }
    }

    private String currentPath;

    public FileNavigation() {
        this.currentPath = ROOT_PATH;
    }

    public String getCurrentPath() {
        return currentPath;
    }

    public void navigateTo(String path) {
        if (path == null || path.trim().isEmpty()) {
            this.currentPath = ROOT_PATH;
            return;
        }
        File target = new File(path);
        String normalized = target.getAbsolutePath();
        if (normalized.equals("/storage/emulated") || normalized.equals("/storage") || normalized.equals("/")) {
            this.currentPath = ROOT_PATH;
        } else {
            this.currentPath = normalized;
        }
    }

    public boolean isAtRoot() {
        return ROOT_PATH.equals(currentPath);
    }

    public boolean navigateUp() {
        if (isAtRoot()) {
            return false;
        }
        File current = new File(currentPath);
        File parent = current.getParentFile();
        if (parent == null) {
            currentPath = ROOT_PATH;
            return true;
        }
        String parentPath = parent.getAbsolutePath();
        if (parentPath.length() < ROOT_PATH.length()) {
            currentPath = ROOT_PATH;
        } else {
            currentPath = parentPath;
        }
        return true;
    }

    public List<BreadcrumbSegment> getBreadcrumbs(String rootLabel) {
        List<BreadcrumbSegment> segments = new ArrayList<>();
        segments.add(new BreadcrumbSegment(rootLabel, ROOT_PATH));

        if (currentPath.startsWith(ROOT_PATH) && currentPath.length() > ROOT_PATH.length()) {
            String relative = currentPath.substring(ROOT_PATH.length());
            if (relative.startsWith("/")) {
                relative = relative.substring(1);
            }
            if (!relative.isEmpty()) {
                String[] parts = relative.split("/");
                StringBuilder builder = new StringBuilder(ROOT_PATH);
                for (String part : parts) {
                    if (!part.isEmpty()) {
                        builder.append("/").append(part);
                        segments.add(new BreadcrumbSegment(part, builder.toString()));
                    }
                }
            }
        }
        return segments;
    }
}
