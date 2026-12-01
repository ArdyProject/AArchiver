package com.aarchiver.ar.fs;

import com.aarchiver.ar.model.FileItem;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Application-level clipboard storing Copy or Cut source paths across directory navigation.
 */
public class FileClipboardManager {

    public enum Mode {
        NONE,
        COPY,
        CUT
    }

    private static final FileClipboardManager INSTANCE = new FileClipboardManager();

    private Mode mode = Mode.NONE;
    private final List<String> sourcePaths = new ArrayList<>();
    private final Set<String> cutPathSet = new HashSet<>();

    private FileClipboardManager() {
    }

    public static FileClipboardManager getInstance() {
        return INSTANCE;
    }

    public synchronized void copy(List<FileItem> items) {
        setItems(Mode.COPY, items);
    }

    public synchronized void cut(List<FileItem> items) {
        setItems(Mode.CUT, items);
    }

    private void setItems(Mode newMode, List<FileItem> items) {
        sourcePaths.clear();
        cutPathSet.clear();
        if (items == null || items.isEmpty()) {
            mode = Mode.NONE;
            return;
        }
        mode = newMode;
        for (FileItem item : items) {
            String path = item.getPath();
            sourcePaths.add(path);
            if (newMode == Mode.CUT) {
                cutPathSet.add(path);
            }
        }
    }

    public synchronized void clear() {
        mode = Mode.NONE;
        sourcePaths.clear();
        cutPathSet.clear();
    }

    public synchronized boolean isEmpty() {
        return mode == Mode.NONE || sourcePaths.isEmpty();
    }

    public synchronized Mode getMode() {
        return mode;
    }

    public synchronized int getItemCount() {
        return sourcePaths.size();
    }

    public synchronized List<String> getSourcePaths() {
        return Collections.unmodifiableList(new ArrayList<>(sourcePaths));
    }

    public synchronized List<File> getSourceFiles() {
        List<File> files = new ArrayList<>(sourcePaths.size());
        for (String path : sourcePaths) {
            files.add(new File(path));
        }
        return files;
    }

    public synchronized boolean isCutItem(String path) {
        return mode == Mode.CUT && cutPathSet.contains(path);
    }
}
