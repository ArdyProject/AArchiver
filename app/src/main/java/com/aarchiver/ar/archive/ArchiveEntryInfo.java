package com.aarchiver.ar.archive;

import com.aarchiver.ar.model.FileItem;

/**
 * Lightweight metadata of one archive entry (file or folder). Holds no file contents.
 * Sizes, dates and checksums that an archive format does not record are {@link #UNKNOWN}.
 */
public final class ArchiveEntryInfo {
    public static final long UNKNOWN = -1L;

    private static final int FLAG_DIRECTORY = 1;
    private static final int FLAG_IMPLICIT = 2;
    private static final int FLAG_ENCRYPTED = 4;
    private static final int FLAG_LINK = 8;

    /** Normalised internal path (see {@link ArchivePaths}). */
    public final String path;
    private final int nameStart;
    private int flags;
    private long size;
    private long compressedSize;
    private long modifiedMillis;
    private long crc;

    ArchiveEntryInfo(String path, boolean directory, boolean implicit, long size, long compressedSize,
                     long modifiedMillis, boolean encrypted, long crc, boolean link) {
        this.path = path;
        this.nameStart = path.lastIndexOf('/') + 1;
        int value = 0;
        if (directory) value |= FLAG_DIRECTORY;
        if (implicit) value |= FLAG_IMPLICIT;
        if (encrypted) value |= FLAG_ENCRYPTED;
        if (link) value |= FLAG_LINK;
        this.flags = value;
        this.size = directory ? UNKNOWN : size;
        this.compressedSize = compressedSize;
        this.modifiedMillis = modifiedMillis;
        this.crc = crc;
    }

    /** An explicit folder entry replaces a folder that was only implied by the paths of its children. */
    void promoteToExplicit(long compressedSize, long modifiedMillis, boolean encrypted, long crc) {
        flags &= ~FLAG_IMPLICIT;
        if (encrypted) flags |= FLAG_ENCRYPTED;
        this.compressedSize = compressedSize;
        this.modifiedMillis = modifiedMillis;
        this.crc = crc;
    }

    public String name() {
        return path.substring(nameStart);
    }

    int nameStart() {
        return nameStart;
    }

    public String parentPath() {
        return nameStart == 0 ? "" : path.substring(0, nameStart - 1);
    }

    /** Lower-case extension without the dot, or "" for folders and names without one. */
    public String extension() {
        return isDirectory() ? "" : FileItem.extractExtension(name());
    }

    public boolean isDirectory() {
        return (flags & FLAG_DIRECTORY) != 0;
    }

    /** True for a folder that exists only because other entries live inside it. */
    public boolean isImplicit() {
        return (flags & FLAG_IMPLICIT) != 0;
    }

    public boolean isEncrypted() {
        return (flags & FLAG_ENCRYPTED) != 0;
    }

    /** Symbolic link, hard link or special file. These are shown but never extracted. */
    public boolean isLink() {
        return (flags & FLAG_LINK) != 0;
    }

    public long size() {
        return size;
    }

    public long compressedSize() {
        return compressedSize;
    }

    public long modifiedMillis() {
        return modifiedMillis;
    }

    public long crc() {
        return crc;
    }

    /** Compressed size as a percentage of the original size, or -1 when it cannot be calculated. */
    public double compressedPercent() {
        if (isDirectory() || size <= 0 || compressedSize < 0) return -1;
        return compressedSize * 100.0 / size;
    }

    /** Case-insensitive comparison of the last path segment without allocating substrings. */
    static int compareNames(ArchiveEntryInfo a, ArchiveEntryInfo b) {
        int i = a.nameStart;
        int j = b.nameStart;
        int endA = a.path.length();
        int endB = b.path.length();
        while (i < endA && j < endB) {
            char x = a.path.charAt(i);
            char y = b.path.charAt(j);
            if (x != y) {
                x = Character.toUpperCase(x);
                y = Character.toUpperCase(y);
                if (x != y) {
                    x = Character.toLowerCase(x);
                    y = Character.toLowerCase(y);
                    if (x != y) return x - y;
                }
            }
            i++;
            j++;
        }
        int lengthDifference = (endA - i) - (endB - j);
        if (lengthDifference != 0) return lengthDifference;
        return a.path.compareTo(b.path);
    }

    @Override
    public String toString() {
        return path + (isDirectory() ? "/" : "");
    }
}
