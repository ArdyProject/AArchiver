package com.aarchiver.ar;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.webkit.MimeTypeMap;
import android.widget.TextView;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class FileProperties {

    public static String getMimeType(FileItem item) {
        if (item.isDirectory()) {
            return "Directory / Folder";
        }
        String ext = item.getExtension();
        if (!ext.isEmpty()) {
            String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
            if (mime != null && !mime.isEmpty()) {
                return mime;
            }
        }
        return "application/octet-stream";
    }

    public static String formatDate(long timestamp) {
        if (timestamp <= 0L) {
            return "Unknown";
        }
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
        return sdf.format(new Date(timestamp));
    }

    public static String formatCompactDate(long timestamp) {
        if (timestamp <= 0L) {
            return "--";
        }
        SimpleDateFormat sdf = new SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault());
        return sdf.format(new Date(timestamp));
    }

    public static void showPropertiesDialog(Context context, FileItem item) {
        View view = LayoutInflater.from(context).inflate(R.layout.dialog_properties, null);

        TextView tvName = view.findViewById(R.id.tvPropName);
        TextView tvPath = view.findViewById(R.id.tvPropPath);
        TextView tvExtension = view.findViewById(R.id.tvPropExtension);
        TextView tvSize = view.findViewById(R.id.tvPropSize);
        TextView tvModified = view.findViewById(R.id.tvPropModified);
        TextView tvType = view.findViewById(R.id.tvPropType);

        tvName.setText(item.getName());
        tvPath.setText(item.getPath());

        if (item.isDirectory()) {
            tvExtension.setText("N/A (Folder)");
            tvSize.setText(item.getChildCount() + " items");
        } else {
            String ext = item.getExtension();
            tvExtension.setText(ext.isEmpty() ? "None" : "." + ext.toUpperCase(Locale.ROOT));
            String formatted = StorageInfo.formatBytes(item.getSize());
            String exactBytes = NumberFormat.getInstance(Locale.US).format(item.getSize()) + " bytes";
            tvSize.setText(formatted + " (" + exactBytes + ")");
        }

        tvModified.setText(formatDate(item.getLastModified()));
        tvType.setText(getMimeType(item));

        new MaterialAlertDialogBuilder(context, R.style.CorporateDialogTheme)
                .setTitle("Properties")
                .setView(view)
                .setPositiveButton("Close", null)
                .show();
    }
}
