package com.aarchiver.ar.util;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Persists user sorting preferences via SharedPreferences.
 */
public class PreferencesManager {

    private static final String PREF_NAME = "aarchiver_prefs";
    private static final String KEY_SORT_MODE = "sort_mode";
    private static final String KEY_FOLDERS_FIRST = "folders_first";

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
}
