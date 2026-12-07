package com.aarchiver.ar.util;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Persists user sorting preferences via SharedPreferences.
 */
public class PreferencesManager {

    private static final String PREF_NAME = "aarchiver_prefs";
    private static final String KEY_SORT_MODE = "sort_mode";
    private static final String KEY_FOLDERS_FIRST = "folders_first";
    private static final String KEY_SHOW_HIDDEN = "show_hidden";
    private static final String KEY_APP_LOCK = "app_lock";
    private static final String KEY_SHORTCUTS = "shortcuts";

    public enum SortMode {
        NAME_AZ,
        NAME_ZA,
        LARGEST_FIRST,
        SMALLEST_FIRST,
        NEWEST_FIRST,
        OLDEST_FIRST
    }

    private final SharedPreferences prefs;

    public PreferencesManager(Context context) {
        this.prefs = context.getApplicationContext()
                .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public SortMode getSortMode() {
        String raw = prefs.getString(KEY_SORT_MODE, SortMode.NAME_AZ.name());
        try {
            return SortMode.valueOf(raw);
        } catch (IllegalArgumentException e) {
            return SortMode.NAME_AZ;
        }
    }

    public void setSortMode(SortMode mode) {
        prefs.edit().putString(KEY_SORT_MODE, mode.name()).apply();
    }

    public boolean isFoldersFirst() {
        return prefs.getBoolean(KEY_FOLDERS_FIRST, true);
    }

    public void setFoldersFirst(boolean foldersFirst) {
        prefs.edit().putBoolean(KEY_FOLDERS_FIRST, foldersFirst).apply();
    }

    public boolean isShowHiddenFiles() {
        return prefs.getBoolean(KEY_SHOW_HIDDEN, false);
    }

    public void setShowHiddenFiles(boolean showHidden) {
        prefs.edit().putBoolean(KEY_SHOW_HIDDEN, showHidden).apply();
    }

    public boolean isAppLockEnabled() {
        return prefs.getBoolean(KEY_APP_LOCK, false);
    }

    public void setAppLockEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_APP_LOCK, enabled).apply();
    }

    public List<String> getShortcuts() {
        return new ArrayList<>(prefs.getStringSet(KEY_SHORTCUTS, new HashSet<>()));
    }

    public void addShortcut(String path) {
        if (path == null || path.trim().isEmpty()) return;
        Set<String> shortcuts = new HashSet<>(getShortcuts());
        shortcuts.add(path);
        prefs.edit().putStringSet(KEY_SHORTCUTS, shortcuts).apply();
    }

    public void removeShortcut(String path) {
        Set<String> shortcuts = new HashSet<>(getShortcuts());
        shortcuts.remove(path);
        prefs.edit().putStringSet(KEY_SHORTCUTS, shortcuts).apply();
    }
}
