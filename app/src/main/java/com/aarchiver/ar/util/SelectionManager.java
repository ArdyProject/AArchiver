package com.aarchiver.ar.util;

import com.aarchiver.ar.model.FileItem;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Manages multi-item selection state across files, folders, and mixed selections.
 */
public class SelectionManager {

    private final Set<String> selectedPaths = new LinkedHashSet<>();
    private boolean selectionMode = false;

    public boolean isSelectionMode() {
        return selectionMode;
    }

    public int getSelectedCount() {
        return selectedPaths.size();
    }

    public boolean isSelected(String path) {
        return selectedPaths.contains(path);
    }

    public void enterSelectionWith(FileItem item) {
        if (item == null) return;
        selectionMode = true;
        selectedPaths.add(item.getPath());
    }

    public void toggle(FileItem item) {
        if (item == null) return;
        String path = item.getPath();
        if (selectedPaths.contains(path)) {
            selectedPaths.remove(path);
        } else {
            selectedPaths.add(path);
        }
        if (selectedPaths.isEmpty()) {
            selectionMode = false;
        }
    }

    public void selectAll(List<FileItem> items) {
        if (items == null || items.isEmpty()) return;
        selectionMode = true;
        selectedPaths.clear();
        for (FileItem item : items) {
            selectedPaths.add(item.getPath());
        }
    }

    public void deselectAll() {
        selectedPaths.clear();
        selectionMode = false;
    }

    public void retainValid(List<FileItem> currentItems) {
        if (!selectionMode) return;
        Set<String> valid = new LinkedHashSet<>();
        if (currentItems != null) {
            for (FileItem item : currentItems) {
                if (selectedPaths.contains(item.getPath())) {
                    valid.add(item.getPath());
                }
            }
        }
        selectedPaths.clear();
        selectedPaths.addAll(valid);
        if (selectedPaths.isEmpty()) {
            selectionMode = false;
        }
    }

    public List<FileItem> getSelectedItems(List<FileItem> currentItems) {
        List<FileItem> result = new ArrayList<>();
        if (currentItems == null || selectedPaths.isEmpty()) {
            return result;
        }
        for (FileItem item : currentItems) {
            if (selectedPaths.contains(item.getPath())) {
                result.add(item);
            }
        }
        return result;
    }

    public List<String> getSelectedPaths() {
        return new ArrayList<>(selectedPaths);
    }
}
