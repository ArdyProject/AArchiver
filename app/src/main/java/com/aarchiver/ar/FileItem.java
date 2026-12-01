package com.aarchiver.ar;

import java.io.File;
import java.util.Locale;

public class FileItem {

    private final File file;
    private final String name;
    private final String path;
    private final boolean isDirectory;
    private final long size;
    private final long lastModified;
    private final String extension;
    private final int childCount;

    public FileItem(File file) {
        this.file = file;
        this.name = file.getName();
        this.path = file.getAbsolutePath();
        this.isDirectory = file.isDirectory();
        this.lastModified = file.lastModified();
        if (this.isDirectory) {
            this.size = 0L;
            this.extension = "";
            String[] children = file.list();
            this.childCount = (children != null) ? children.length : 0;
        } else {
            this.size = file.length();
            this.extension = extractExtension(this.name);
            this.childCount = 0;
        }
    }

    private static String extractExtension(String filename) {
        int lastDot = filename.lastIndexOf('.');
        if (lastDot > 0 && lastDot < filename.length() - 1) {
            return filename.substring(lastDot + 1).toLowerCase(Locale.ROOT);
        }
        return "";
    }

    public File getFile() {
        return file;
    }

    public String getName() {
        return name;
    }

    public String getPath() {
        return path;
    }

    public boolean isDirectory() {
        return isDirectory;
    }

    public long getSize() {
        return size;
    }

    public long getLastModified() {
        return lastModified;
    }

    public String getExtension() {
        return extension;
    }

    public int getChildCount() {
        return childCount;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        FileItem fileItem = (FileItem) o;
        return path.equals(fileItem.path);
    }

    @Override
    public int hashCode() {
        return path.hashCode();
    }
}
