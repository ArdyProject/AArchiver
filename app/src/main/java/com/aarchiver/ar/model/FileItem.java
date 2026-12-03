package com.aarchiver.ar.model;

import java.io.File;
import java.util.Locale;

/**
 * Immutable representation of a filesystem entry (directory or regular file) in AArchiver.
 */
public class FileItem {

    public enum Category {
        FOLDER,
        DOCUMENT,
        IMAGE,
        AUDIO,
        VIDEO,
        ARCHIVE,
        APK,
        GENERIC
    }

    private final String name;
    private final String path;
    private final boolean directory;
    private final long sizeBytes;
    private final long lastModified;
    private final int childCount;
    private final String extension;
    private final Category category;

    public FileItem(File file) {
        this.name = file.getName();
        this.path = file.getAbsolutePath();
        this.directory = file.isDirectory();
        this.lastModified = file.lastModified();

        if (this.directory) {
            this.sizeBytes = 0L;
            this.extension = "";
            this.category = Category.FOLDER;
            String[] children = file.list();
            this.childCount = (children != null) ? children.length : -1;
        } else {
            this.sizeBytes = file.length();
            this.childCount = 0;
            this.extension = extractExtension(this.name);
            this.category = resolveCategory(this.extension);
        }
    }

    public static String extractExtension(String filename) {
        if (filename == null) return "";
        int lastDot = filename.lastIndexOf('.');
        if (lastDot > 0 && lastDot < filename.length() - 1) {
            return filename.substring(lastDot + 1).toLowerCase(Locale.ROOT);
        }
        return "";
    }

    /** File category for an extension, for entries that do not exist as files (for example inside an archive). */
    public static Category categoryForExtension(String extension) {
        return resolveCategory(extension == null ? "" : extension);
    }

    private static Category resolveCategory(String ext) {
        switch (ext) {
            case "pdf":
            case "doc":
            case "docx":
            case "txt":
            case "md":
            case "rtf":
            case "csv":
            case "xls":
            case "xlsx":
            case "ppt":
            case "pptx":
            case "json":
            case "xml":
            case "html":
            case "log":
                return Category.DOCUMENT;
            case "jpg":
            case "jpeg":
            case "png":
            case "webp":
            case "gif":
            case "bmp":
            case "svg":
            case "heic":
                return Category.IMAGE;
            case "mp3":
            case "wav":
            case "aac":
            case "flac":
            case "ogg":
            case "m4a":
                return Category.AUDIO;
            case "mp4":
            case "mkv":
            case "avi":
            case "mov":
            case "webm":
            case "3gp":
                return Category.VIDEO;
            case "zip":
            case "7z":
            case "rar":
            case "tar":
            case "tgz":
            case "gz":
            case "bz2":
            case "xz":
                return Category.ARCHIVE;
            case "apk":
            case "apks":
            case "xapk":
                return Category.APK;
            default:
                return Category.GENERIC;
        }
    }

    public String getName() {
        return name;
    }

    public String getPath() {
        return path;
    }

    public boolean isDirectory() {
        return directory;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public long getLastModified() {
        return lastModified;
    }

    public int getChildCount() {
        return childCount;
    }

    public String getExtension() {
        return extension;
    }

    public Category getCategory() {
        return category;
    }

    public File toFile() {
        return new File(path);
    }
}
