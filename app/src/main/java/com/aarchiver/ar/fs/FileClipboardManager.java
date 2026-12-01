package com.aarchiver.ar.fs;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Application-wide clipboard holding pending Copy or Cut file/folder paths until Paste or Clear.
 */
public class FileClipboardManager {

    public enum Mode {
        NONE,
        COPY,
        CUT
    }

    public interface OnClipboardChangeListener {
        void onClipboardChanged();
    }

    private static final FileClipboardManager INSTANCE = new FileClipboardManager();

    public static FileClipboardManager getInstance() {
        return INSTANCE;
    }

    private Mode mode = Mode.NONE;
    private final List<String> sourcePaths = new ArrayList<>();
    private final Set<String> cutPathSet = new HashSet<>();
    private OnClipboardChangeListener listener;

    private FileClipboardManager() {
    }

    public void setListener(OnClipboardChangeListener listener) {
        this.listener = listener;
    }

    public synchronized void copy(List<String> paths) {
        sourcePaths.clear();
        cutPathSet.clear();
        if (paths == null || paths.isEmpty()) {
            mode = Mode.NONE;
        } else {
            mode = Mode.COPY;
            sourcePaths.addAll(paths);
        }
        notifyChanged();
    }

    public synchronized void cut(List<String> paths) {
        sourcePaths.clear();
        cutPathSet.clear();
        if (paths == null || paths.isEmpty()) {
            mode = Mode.NONE;
        } else {
            mode = Mode.CUT;
            sourcePaths.addAll(paths);
            cutPathSet.addAll(paths);
        }
        notifyChanged();
    }

    public synchronized void clear() {
        mode = Mode.NONE;
        sourcePaths.clear();
        cutPathSet.clear();
        notifyChanged();
    }

    public synchronized boolean hasItems() {
        return mode != Mode.NONE && !sourcePaths.isEmpty();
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

    public synchronized boolean isCutPath(String path) {
        return mode == Mode.CUT && path != null && cutPathSet.contains(path);
    }

    private void notifyChanged() {
        if (listener != null) {
            listener.onClipboardChanged();
        }
    }
}
