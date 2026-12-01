package com.aarchiver.ar.fs;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import com.aarchiver.ar.R;
import com.aarchiver.ar.model.FileItem;

import java.util.ArrayList;
import java.util.List;

/**
 * Shares single or multiple files through Android's native Share sheet using FileProvider URIs.
 * Blocks direct folder sharing and informs the user that archive support belongs to Phase 3.
 */
public class FileShareManager {

    public static void shareSelection(Context context, List<FileItem> selectedItems) {
        if (context == null || selectedItems == null || selectedItems.isEmpty()) {
            return;
        }

        List<FileItem> filesOnly = new ArrayList<>();
        int folderCount = 0;

        for (FileItem item : selectedItems) {
            if (item.isDirectory()) {
                folderCount++;
            } else {
                filesOnly.add(item);
            }
        }

        if (filesOnly.isEmpty()) {
            new AlertDialog.Builder(context)
                    .setTitle(R.string.share_folder_unsupported_title)
                    .setMessage(R.string.share_folder_unsupported_msg)
                    .setPositiveButton(R.string.btn_ok, null)
                    .show();
            return;
        }

        if (folderCount > 0) {
            new AlertDialog.Builder(context)
                    .setTitle(R.string.share_folder_unsupported_title)
                    .setMessage(context.getString(R.string.share_mixed_msg, filesOnly.size()))
                    .setNegativeButton(R.string.btn_cancel, null)
                    .setPositiveButton(R.string.btn_share_files_only, (dialog, which) ->
                            launchShareIntent(context, filesOnly))
                    .show();
            return;
        }

        launchShareIntent(context, filesOnly);
    }

    private static void launchShareIntent(Context context, List<FileItem> files) {
        if (files == null || files.isEmpty()) return;

        try {
            String authority = context.getPackageName() + ".fileprovider";
            ArrayList<Uri> uris = new ArrayList<>(files.size());
            String unifiedMime = null;

            for (FileItem item : files) {
                Uri uri = FileProvider.getUriForFile(context, authority, item.toFile());
                uris.add(uri);
                String mime = FileProperties.resolveMimeType(item.getExtension());
                if (unifiedMime == null) {
                    unifiedMime = mime;
                } else if (!unifiedMime.equals(mime)) {
                    String prevPrimary = getPrimaryMime(unifiedMime);
                    String currPrimary = getPrimaryMime(mime);
                    if (prevPrimary != null && prevPrimary.equals(currPrimary)) {
                        unifiedMime = prevPrimary + "/*";
                    } else {
                        unifiedMime = "*/*";
                    }
                }
            }

            if (unifiedMime == null || unifiedMime.isEmpty()) {
                unifiedMime = "*/*";
            }

            Intent shareIntent;
            if (uris.size() == 1) {
                shareIntent = new Intent(Intent.ACTION_SEND);
                shareIntent.setType(unifiedMime);
                shareIntent.putExtra(Intent.EXTRA_STREAM, uris.get(0));
                shareIntent.setClipData(ClipData.newRawUri("Shared File", uris.get(0)));
            } else {
                shareIntent = new Intent(Intent.ACTION_SEND_MULTIPLE);
                shareIntent.setType(unifiedMime);
                shareIntent.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
                ClipData clipData = ClipData.newRawUri("Shared Files", uris.get(0));
                for (int i = 1; i < uris.size(); i++) {
                    clipData.addItem(new ClipData.Item(uris.get(i)));
                }
                shareIntent.setClipData(clipData);
            }

            shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            Intent chooser = Intent.createChooser(shareIntent, context.getString(R.string.action_share));
            chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            context.startActivity(chooser);
        } catch (Exception e) {
            Toast.makeText(context, R.string.cannot_open_file, Toast.LENGTH_SHORT).show();
        }
    }

    private static String getPrimaryMime(String mime) {
        if (mime == null) return null;
        int slash = mime.indexOf('/');
        return slash > 0 ? mime.substring(0, slash) : null;
    }
}
