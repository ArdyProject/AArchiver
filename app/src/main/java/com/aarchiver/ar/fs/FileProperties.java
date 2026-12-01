package com.aarchiver.ar.fs;

import android.content.Context;
import android.text.format.Formatter;
import android.webkit.MimeTypeMap;

import com.aarchiver.ar.model.FileItem;

import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Extracts and formats complete file metadata for the Properties inspector.
 */
public class FileProperties {

    public final String filename;
    public final String fullPath;
    public final String extension;
    public final String formattedSize;
    public final String lastModifiedDate;
    public final String fileType;
    public final String mimeType;

    private FileProperties(
            String filename,
            String fullPath,
            String extension,
            String formattedSize,
            String lastModifiedDate,
            String fileType,
            String mimeType) {
        this.filename = filename;
        this.fullPath = fullPath;
        this.extension = extension;
        this.formattedSize = formattedSize;
        this.lastModifiedDate = lastModifiedDate;
        this.fileType = fileType;
        this.mimeType = mimeType;
    }

    public static FileProperties from(Context context, FileItem item) {
        String ext = item.getExtension();
        String displayExt = ext.isEmpty() ? "None" : "." + ext;

        String humanSize = Formatter.formatFileSize(context, item.getSizeBytes());
        String exactBytes = NumberFormat.getIntegerInstance().format(item.getSizeBytes());
        String combinedSize = humanSize + " (" + exactBytes + " bytes)";

        SimpleDateFormat sdf = new SimpleDateFormat("dd MMM yyyy, HH:mm:ss", Locale.getDefault());
        String formattedDate = sdf.format(new Date(item.getLastModified()));

        String resolvedMime = resolveMimeType(ext);
        String resolvedType = resolveHumanType(item, resolvedMime);

        return new FileProperties(
                item.getName(),
                item.getPath(),
                displayExt,
                combinedSize,
                formattedDate,
                resolvedType,
                resolvedMime
        );
    }

    public static String resolveMimeType(String extension) {
        if (extension == null || extension.isEmpty()) {
            return "application/octet-stream";
        }
        String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(
                extension.toLowerCase(Locale.ROOT));
        return (mime != null && !mime.isEmpty()) ? mime : "application/octet-stream";
    }

    private static String resolveHumanType(FileItem item, String mime) {
        if (item.isDirectory()) {
            return "Directory";
        }
        String extUpper = item.getExtension().toUpperCase(Locale.ROOT);
        if (!extUpper.isEmpty()) {
            return extUpper + " File (" + mime + ")";
        }
        return "Regular File (" + mime + ")";
    }
}
