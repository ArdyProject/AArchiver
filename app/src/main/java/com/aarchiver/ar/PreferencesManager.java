package com.aarchiver.ar;

import android.content.Context;
import android.content.SharedPreferences;

public class PreferencesManager {

    private static final String PREFS_NAME = "aarchiver_prefs";
    private static final String KEY_SORT_MODE = "sort_mode";
    private static final String KEY_FOLDERS_FIRST = "folders_first";

    public static final int SORT_NAME_ASC = 0;
    public static final int SORT_NAME_DESC = 1;
    public static final int SORT_SIZE_DESC = 2;
    public static final int SORT_SIZE_ASC = 3;
    public static final int SORT_DATE_DESC = 4;
    public static final int SORT_DATE_ASC = 5;

    private final SharedPreferences prefs;

    public PreferencesManager(Context context) {
        this.prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public int getSortMode() {
        return prefs.getInt(KEY_SORT_MODE, SORT_NAME_ASC);
    }

    public void setSortMode(int sortMode) {
        prefs.edit().putInt(KEY_SORT_MODE, sortMode).apply();
    }

    public boolean isFoldersFirst() {
        return prefs.getBoolean(KEY_FOLDERS_FIRST, true);
    }

    public void setFoldersFirst(boolean foldersFirst) {
        prefs.edit().putBoolean(KEY_FOLDERS_FIRST, foldersFirst).apply();
    }
}
