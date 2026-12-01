package com.aarchiver.ar.fs;

import com.aarchiver.ar.model.FileItem;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Manages single and multi-item selection state across files, folders, and mixed selections.
 */
public class SelectionManager {

    public interface OnSelectionStateListener {
        void onSelectionChanged(int selectedCount, boolean inSelectionMode);
    }

    private final Set<String> selectedPaths = new LinkedHashSet<>();
    private final OnSelectionStateListener listener;
    private boolean selectionMode = false;

    public SelectionManager(OnSelectionStateListener listener) {
        this.listener = listener;
    }

    public boolean isSelectionMode() {
        return selectionMode;
    }

    public int getSelectedCount() {
        return selectedPaths.size();
    }

    public boolean isSelected(String path) {
        return path != null && selectedPaths.contains(path);
    }

    public List<String> getSelectedPaths() {
        return new ArrayList<>(selectedPaths);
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

    public void enterSelection(FileItem item) {
        if (item == null) return;
        selectionMode = true;
        selectedPaths.add(item.getPath());
        notifyChanged();
    }

    public void toggleSelection(FileItem item) {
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
        notifyChanged();
    }

    public void selectAll(List<FileItem> items) {
        if (items == null || items.isEmpty()) return;
        selectionMode = true;
        selectedPaths.clear();
        for (FileItem item : items) {
            selectedPaths.add(item.getPath());
        }
        notifyChanged();
    }

    public void deselectAll() {
        selectedPaths.clear();
        selectionMode = false;
        notifyChanged();
    }

    public void clearSelection() {
        deselectAll();
    }

    public void reconcileWithItems(List<FileItem> currentItems) {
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
        notifyChanged();
    }

    private void notifyChanged() {
        if (listener != null) {
            listener.onSelectionChanged(selectedPaths.size(), selectionMode);
        }
    }
}
