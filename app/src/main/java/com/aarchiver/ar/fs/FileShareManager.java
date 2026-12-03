package com.aarchiver.ar.fs;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import com.aarchiver.ar.R;
import com.aarchiver.ar.model.FileItem;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Shares single or multiple files via Android FileProvider content URIs
 * (ACTION_SEND and ACTION_SEND_MULTIPLE).
 */
public class FileShareManager {

    public static void shareItems(Context context, List<FileItem> selectedItems) {
        if (selectedItems == null || selectedItems.isEmpty()) return;

        List<FileItem> shareableFiles = new ArrayList<>();
        int folderCount = 0;

        for (FileItem item : selectedItems) {
            if (item.isDirectory()) {
                folderCount++;
            } else {
                shareableFiles.add(item);
            }
        }

        if (shareableFiles.isEmpty()) {
            Toast.makeText(context, R.string.share_folder_phase3_notice, Toast.LENGTH_LONG).show();
            return;
        }

        if (folderCount > 0) {
            Toast.makeText(context, R.string.share_folders_excluded_notice, Toast.LENGTH_SHORT).show();
        }

        try {
            String authority = context.getPackageName() + ".fileprovider";
            if (shareableFiles.size() == 1) {
                FileItem single = shareableFiles.get(0);
                Uri uri = FileProvider.getUriForFile(context, authority, single.toFile());
                String mime = FileProperties.resolveMimeType(single.getExtension());

                Intent sendIntent = new Intent(Intent.ACTION_SEND);
                sendIntent.setType(mime);
                sendIntent.putExtra(Intent.EXTRA_STREAM, uri);
                sendIntent.setClipData(ClipData.newRawUri(single.getName(), uri));
                sendIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

                Intent chooser = Intent.createChooser(
                        sendIntent, context.getString(R.string.share_chooser_title));
                context.startActivity(chooser);
            } else {
                ArrayList<Uri> uris = new ArrayList<>(shareableFiles.size());
                Set<String> mimeTypes = new HashSet<>();
                ClipData clipData = null;

                for (FileItem fileItem : shareableFiles) {
                    Uri uri = FileProvider.getUriForFile(context, authority, fileItem.toFile());
                    uris.add(uri);
                    mimeTypes.add(FileProperties.resolveMimeType(fileItem.getExtension()));
                    if (clipData == null) {
                        clipData = ClipData.newRawUri(fileItem.getName(), uri);
                    } else {
                        clipData.addItem(new ClipData.Item(uri));
                    }
                }

                String resolvedMime = (mimeTypes.size() == 1)
                        ? mimeTypes.iterator().next()
                        : "*/*";

                Intent sendMultiple = new Intent(Intent.ACTION_SEND_MULTIPLE);
                sendMultiple.setType(resolvedMime);
                sendMultiple.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
                if (clipData != null) {
                    sendMultiple.setClipData(clipData);
                }
                sendMultiple.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

                Intent chooser = Intent.createChooser(
                        sendMultiple, context.getString(R.string.share_chooser_title));
                context.startActivity(chooser);
            }
        } catch (ActivityNotFoundException | IllegalArgumentException e) {
            Toast.makeText(context, R.string.share_failed, Toast.LENGTH_SHORT).show();
        }
    }
}
