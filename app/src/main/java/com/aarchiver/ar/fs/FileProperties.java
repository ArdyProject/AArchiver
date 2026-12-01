package com.aarchiver.ar.fs;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.format.Formatter;
import android.webkit.MimeTypeMap;

import com.aarchiver.ar.R;
import com.aarchiver.ar.model.FileItem;

import java.io.File;
import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Extracts and formats complete file and directory metadata for the Properties inspector,
 * including asynchronous recursive size and item count calculation for folders.
 */
public class FileProperties {

    public interface FolderStatsCallback {
        void onStatsCalculated(String formattedSize, String formattedContents);
    }

    public final String filename;
    public final String fullPath;
    public final String extension;
    public final String formattedSize;
    public final String lastModifiedDate;
    public final String fileType;
    public final String mimeType;
    public final boolean isDirectory;
    public final String accessibility;

    private static final ExecutorService STATS_EXECUTOR = Executors.newCachedThreadPool();
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    private FileProperties(
            String filename,
            String fullPath,
            String extension,
            String formattedSize,
            String lastModifiedDate,
            String fileType,
            String mimeType,
            boolean isDirectory,
            String accessibility) {
        this.filename = filename;
        this.fullPath = fullPath;
        this.extension = extension;
        this.formattedSize = formattedSize;
        this.lastModifiedDate = lastModifiedDate;
        this.fileType = fileType;
        this.mimeType = mimeType;
        this.isDirectory = isDirectory;
        this.accessibility = accessibility;
    }

    public static FileProperties from(Context context, FileItem item) {
        File raw = item.toFile();
        String ext = item.getExtension();
        String displayExt = item.isDirectory()
                ? context.getString(R.string.prop_no_extension)
                : (ext.isEmpty() ? context.getString(R.string.prop_no_extension) : "." + ext);

        String combinedSize;
        if (item.isDirectory()) {
            combinedSize = context.getString(R.string.prop_calculating);
        } else {
            combinedSize = formatByteSize(context, item.getSizeBytes());
        }

        SimpleDateFormat sdf = new SimpleDateFormat("dd MMM yyyy, HH:mm:ss", Locale.getDefault());
        String formattedDate = sdf.format(new Date(item.getLastModified()));

        String resolvedMime = resolveMimeType(ext);
        String resolvedType = resolveHumanType(item, resolvedMime);
        String access = resolveAccessibility(raw);

        return new FileProperties(
                item.getName(),
                item.getPath(),
                displayExt,
                combinedSize,
                formattedDate,
                resolvedType,
                resolvedMime,
                item.isDirectory(),
                access
        );
    }

    public static String formatByteSize(Context context, long bytes) {
        String humanSize = Formatter.formatFileSize(context, bytes);
        String exactBytes = NumberFormat.getIntegerInstance().format(bytes);
        return humanSize + " (" + exactBytes + " bytes)";
    }

    public static String resolveAccessibility(File file) {
        if (file == null || !file.exists()) {
            return "Unavailable";
        }
        boolean canRead = file.canRead();
        boolean canWrite = file.canWrite();
        if (canRead && canWrite) {
            return "Readable, Writable";
        } else if (canRead) {
            return "Read-only";
        } else if (canWrite) {
            return "Write-only";
        } else {
            return "Restricted";
        }
    }

    public static AtomicBoolean calculateFolderStatsAsync(
            Context context,
            List<File> roots,
            FolderStatsCallback callback) {

        AtomicBoolean cancelled = new AtomicBoolean(false);
        Context appContext = context.getApplicationContext();

        STATS_EXECUTOR.execute(() -> {
            long[] totals = new long[]{0L, 0L, 0L}; // [bytes, filesCount, foldersCount]
            for (File root : roots) {
                if (cancelled.get()) return;
                if (root == null || !root.exists()) continue;
                if (root.isDirectory()) {
                    File[] children = root.listFiles();
                    if (children != null) {
                        for (File child : children) {
                            walkStats(child, totals, cancelled);
                        }
                    }
                } else {
                    totals[0] += Math.max(0L, root.length());
                    totals[1]++;
                }
            }
            if (cancelled.get()) return;

            String sizeText = formatByteSize(appContext, totals[0]);
            String contentsText = totals[1] + " file" + (totals[1] == 1 ? "" : "s")
                    + ", " + totals[2] + " folder" + (totals[2] == 1 ? "" : "s");

            MAIN_HANDLER.post(() -> {
                if (!cancelled.get() && callback != null) {
                    callback.onStatsCalculated(sizeText, contentsText);
                }
            });
        });

        return cancelled;
    }

    private static void walkStats(File entry, long[] totals, AtomicBoolean cancelled) {
        if (cancelled.get() || entry == null) return;
        if (entry.isDirectory()) {
            totals[2]++;
            File[] children = entry.listFiles();
            if (children != null) {
                for (File child : children) {
                    walkStats(child, totals, cancelled);
                }
            }
        } else {
            totals[1]++;
            totals[0] += Math.max(0L, entry.length());
        }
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
