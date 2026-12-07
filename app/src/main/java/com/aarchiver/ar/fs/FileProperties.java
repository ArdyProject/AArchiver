package com.aarchiver.ar.fs;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.format.Formatter;
import android.webkit.MimeTypeMap;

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
 * Extracts and formats complete file and folder metadata for the Properties inspector,
 * including asynchronous recursive size and item-count calculation for directories.
 */
public class FileProperties {

    public static class FolderStats {
        public final long totalBytes;
        public final int fileCount;
        public final int folderCount;

        public FolderStats(long totalBytes, int fileCount, int folderCount) {
            this.totalBytes = totalBytes;
            this.fileCount = fileCount;
            this.folderCount = folderCount;
        }
    }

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
        File file = item.toFile();
        String ext = item.getExtension();
        String displayExt = item.isDirectory()
                ? "Directory"
                : (ext.isEmpty() ? "None" : "." + ext);

        String combinedSize;
        if (item.isDirectory()) {
            combinedSize = "Calculating…";
        } else {
            String humanSize = Formatter.formatFileSize(context, item.getSizeBytes());
            String exactBytes = NumberFormat.getIntegerInstance().format(item.getSizeBytes());
            combinedSize = humanSize + " (" + exactBytes + " bytes)";
        }

        SimpleDateFormat sdf = new SimpleDateFormat("dd MMM yyyy, HH:mm:ss", Locale.getDefault());
        String formattedDate = sdf.format(new Date(item.getLastModified()));

        String resolvedMime = resolveMimeType(ext);
        String resolvedType = resolveHumanType(item, resolvedMime);
        String access = "Readable: " + (file.canRead() ? "Yes" : "No")
                + " • Writable: " + (file.canWrite() ? "Yes" : "No");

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

    public static void calculateFolderStatsAsync(
            final Context context,
            final List<File> targets,
            final AtomicBoolean cancelled,
            final FolderStatsCallback callback) {

        final Context appContext = context.getApplicationContext();
        final ExecutorService executor = Executors.newSingleThreadExecutor();
        final Handler mainHandler = new Handler(Looper.getMainLooper());

        executor.execute(() -> {
            long totalBytes = 0L;
            int files = 0;
            int folders = 0;

            for (File target : targets) {
                if (cancelled != null && cancelled.get()) break;
                if (target.isDirectory()) {
                    FolderStats sub = scanFolder(target, cancelled);
                    totalBytes += sub.totalBytes;
                    files += sub.fileCount;
                    folders += sub.folderCount;
                    if (targets.size() > 1) {
                        folders += 1;
                    }
                } else if (target.isFile()) {
                    totalBytes += target.length();
                    files += 1;
                }
            }

            if (cancelled == null || !cancelled.get()) {
                String humanSize = Formatter.formatFileSize(appContext, totalBytes);
                String exactBytes = NumberFormat.getIntegerInstance().format(totalBytes);
                final String sizeText = humanSize + " (" + exactBytes + " bytes)";
                final String contentsText = files + " file(s), " + folders + " folder(s)";

                mainHandler.post(() -> {
                    if (callback != null) {
                        callback.onStatsCalculated(sizeText, contentsText);
                    }
                });
            }
            executor.shutdown();
        });
    }

    private static FolderStats scanFolder(File dir, AtomicBoolean cancelled) {
        long bytes = 0L;
        int files = 0;
        int folders = 0;

        if (cancelled != null && cancelled.get()) {
            return new FolderStats(0L, 0, 0);
        }

        File[] children = dir.listFiles();
        if (children != null) {
            for (File child : children) {
                if (cancelled != null && cancelled.get()) break;
                if (child.isDirectory()) {
                    folders++;
                    FolderStats nested = scanFolder(child, cancelled);
                    bytes += nested.totalBytes;
                    files += nested.fileCount;
                    folders += nested.folderCount;
                } else {
                    files++;
                    bytes += child.length();
                }
            }
        }
        return new FolderStats(bytes, files, folders);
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
