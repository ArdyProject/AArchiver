package com.aarchiver.ar.archive;

import com.aarchiver.ar.model.FileItem;

import java.util.Locale;

/**
 * Lightweight immutable metadata representation of an entry inside an archive.
 * Never holds uncompressed file bytes in RAM.
 */
public final class ArchiveEntryItem {

    private final String name;
    private final String internalPath;
    private final String parentPath;
    private final String rawEntryName;
    private final boolean directory;
    private final boolean syntheticDirectory;
    private final boolean symlink;
    private final boolean unsafePath;
    private final boolean encrypted;
    private final long uncompressedSize;
    private final long compressedSize;
    private final long lastModifiedMillis;
    private final boolean hasCrc;
    private final long crc;
    private final String extension;
    private final FileItem.Category category;

    public ArchiveEntryItem(
            String name,
            String internalPath,
            String parentPath,
            String rawEntryName,
            boolean directory,
            boolean syntheticDirectory,
            boolean symlink,
            boolean unsafePath,
            boolean encrypted,
            long uncompressedSize,
            long compressedSize,
            long lastModifiedMillis,
            boolean hasCrc,
            long crc) {
        this.name = name != null ? name : "";
        this.internalPath = internalPath != null ? internalPath : "";
        this.parentPath = parentPath != null ? parentPath : "";
        this.rawEntryName = rawEntryName;
        this.directory = directory;
        this.syntheticDirectory = syntheticDirectory;
        this.symlink = symlink;
        this.unsafePath = unsafePath;
        this.encrypted = encrypted;
        this.uncompressedSize = uncompressedSize;
        this.compressedSize = compressedSize;
        this.lastModifiedMillis = lastModifiedMillis;
        this.hasCrc = hasCrc;
        this.crc = crc;
        if (directory) {
            this.extension = "";
            this.category = FileItem.Category.FOLDER;
        } else {
            this.extension = FileItem.extractExtension(this.name);
            this.category = resolveCategory(this.extension);
        }
    }

    private static FileItem.Category resolveCategory(String ext) {
        if (ext == null || ext.isEmpty()) return FileItem.Category.GENERIC;
        switch (ext.toLowerCase(Locale.ROOT)) {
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
            case "htm":
            case "log":
            case "yml":
            case "yaml":
            case "properties":
            case "ini":
            case "conf":
            case "java":
            case "kt":
            case "py":
            case "js":
            case "ts":
                return FileItem.Category.DOCUMENT;
            case "jpg":
            case "jpeg":
            case "png":
            case "webp":
            case "gif":
            case "bmp":
            case "svg":
            case "heic":
                return FileItem.Category.IMAGE;
            case "mp3":
            case "wav":
            case "aac":
            case "flac":
            case "ogg":
            case "m4a":
                return FileItem.Category.AUDIO;
            case "mp4":
            case "mkv":
            case "avi":
            case "mov":
            case "webm":
            case "3gp":
                return FileItem.Category.VIDEO;
            case "zip":
            case "7z":
            case "rar":
            case "tar":
            case "tgz":
            case "gz":
            case "bz2":
            case "xz":
                return FileItem.Category.ARCHIVE;
            case "apk":
            case "apks":
            case "xapk":
                return FileItem.Category.APK;
            default:
                return FileItem.Category.GENERIC;
        }
    }

    public String getName() {
        return name;
    }

    public String getInternalPath() {
        return internalPath;
    }

    public String getParentPath() {
        return parentPath;
    }

    public String getRawEntryName() {
        return rawEntryName;
    }

    public boolean isDirectory() {
        return directory;
    }

    public boolean isSyntheticDirectory() {
        return syntheticDirectory;
    }

    public boolean isSymlink() {
        return symlink;
    }

    public boolean isUnsafePath() {
        return unsafePath;
    }

    public boolean isEncrypted() {
        return encrypted;
    }

    public long getUncompressedSize() {
        return uncompressedSize;
    }

    public long getCompressedSize() {
        return compressedSize;
    }

    public long getLastModifiedMillis() {
        return lastModifiedMillis;
    }

    public boolean hasCrc() {
        return hasCrc;
    }

    public long getCrc() {
        return crc;
    }

    public String getExtension() {
        return extension;
    }

    public FileItem.Category getCategory() {
        return category;
    }

    public boolean isTextPreviewCandidate() {
        if (directory || unsafePath || symlink) return false;
        switch (extension) {
            case "txt":
            case "md":
            case "log":
            case "json":
            case "xml":
            case "csv":
            case "yml":
            case "yaml":
            case "properties":
            case "ini":
            case "conf":
            case "cfg":
            case "java":
            case "kt":
            case "py":
            case "js":
            case "ts":
            case "html":
            case "htm":
            case "css":
            case "sh":
            case "gradle":
                return true;
            default:
                return false;
        }
    }
}
