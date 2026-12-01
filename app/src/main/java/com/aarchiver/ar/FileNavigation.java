package com.aarchiver.ar;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

public class FileNavigation {

    public static final String ROOT_PATH = "/storage/emulated/0";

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
        File dir = new File(path);
        String normalized = dir.getAbsolutePath();
        if (normalized.length() > 1 && normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        this.currentPath = normalized;
    }

    public boolean canNavigateUp() {
        if (ROOT_PATH.equals(currentPath)) {
            return false;
        }
        File current = new File(currentPath);
        File parent = current.getParentFile();
        return parent != null && currentPath.startsWith(ROOT_PATH);
    }

    public boolean navigateUp() {
        if (!canNavigateUp()) {
            return false;
        }
        File parent = new File(currentPath).getParentFile();
        if (parent != null) {
            String parentPath = parent.getAbsolutePath();
            if (parentPath.length() < ROOT_PATH.length()) {
                currentPath = ROOT_PATH;
            } else {
                currentPath = parentPath;
            }
            return true;
        }
        return false;
    }

    public static class BreadcrumbSegment {
        public final String label;
        public final String fullPath;

        public BreadcrumbSegment(String label, String fullPath) {
            this.label = label;
            this.fullPath = fullPath;
        }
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
