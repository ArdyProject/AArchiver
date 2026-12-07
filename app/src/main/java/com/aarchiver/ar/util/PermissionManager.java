package com.aarchiver.ar.util;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;

import androidx.activity.result.ActivityResultLauncher;
import androidx.core.content.ContextCompat;

/**
 * Handles Android storage permissions across API 26-29 (runtime permissions)
 * and API 30+ (MANAGE_EXTERNAL_STORAGE).
 */
public class PermissionManager {

    public static final String[] LEGACY_STORAGE_PERMISSIONS = new String[]{
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
    };

    public static boolean hasStoragePermission(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return Environment.isExternalStorageManager();
        } else {
            int read = ContextCompat.checkSelfPermission(
                    context, Manifest.permission.READ_EXTERNAL_STORAGE);
            int write = ContextCompat.checkSelfPermission(
                    context, Manifest.permission.WRITE_EXTERNAL_STORAGE);
            return read == PackageManager.PERMISSION_GRANTED
                    && write == PackageManager.PERMISSION_GRANTED;
        }
    }

    public static void requestStoragePermission(
            Activity activity,
            ActivityResultLauncher<Intent> allFilesLauncher,
            ActivityResultLauncher<String[]> legacyPermissionsLauncher) {
        requestStoragePermission(activity, allFilesLauncher, legacyPermissionsLauncher, null);
    }

    public static void requestStoragePermission(
            Activity activity,
            ActivityResultLauncher<Intent> allFilesLauncher,
            ActivityResultLauncher<String[]> legacyPermissionsLauncher,
            ActivityResultLauncher<Intent> safLauncher) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
                intent.setData(Uri.parse("package:" + activity.getPackageName()));
                allFilesLauncher.launch(intent);
            } catch (Exception e) {
                if (safLauncher != null) {
                    Intent fallback = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
                    fallback.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                            | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
                    safLauncher.launch(fallback);
                } else {
                    Intent fallback = new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION);
                    allFilesLauncher.launch(fallback);
                }
            }
        } else {
            legacyPermissionsLauncher.launch(LEGACY_STORAGE_PERMISSIONS);
        }
    }
}
