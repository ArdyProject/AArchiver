package com.aarchiver.ar.archive;

import java.util.Arrays;
import java.util.Collection;
import java.util.Set;

/**
 * Normalisation and safety helpers for paths stored inside archives.
 * Internal paths use '/' separators, never start or end with '/', and never contain "." or ".." segments.
 * Pure Java: no Android dependencies, so it can be unit tested on the JVM.
 */
public final class ArchivePaths {
    public static final int MAX_PATH_LENGTH = 4096;

    private static final int OK = 0;
    private static final int EMPTY = 1;
    private static final int UNSAFE = 2;

    private ArchivePaths() {}

    /** Canonical internal path, or null when the raw name is empty or unsafe. */
    public static String normalize(String raw) {
        StringBuilder out = new StringBuilder();
        return scan(raw, out) == OK ? out.toString() : null;
    }

    /**
     * True when the raw entry name must never be extracted: it contains a ".." segment, a Windows
     * drive prefix, a NUL character, or is unreasonably long. Empty names are not "unsafe", just unusable.
     */
    public static boolean isUnsafe(String raw) {
        return scan(raw, new StringBuilder()) == UNSAFE;
    }

    private static int scan(String raw, StringBuilder out) {
        if (raw == null || raw.isEmpty()) return EMPTY;
        if (raw.length() > MAX_PATH_LENGTH || raw.indexOf('\0') >= 0) return UNSAFE;
        String value = raw.replace('\\', '/');
        int length = value.length();
        int start = 0;
        while (start < length && value.charAt(start) == '/') start++;
        if (length - start >= 2 && isAsciiLetter(value.charAt(start)) && value.charAt(start + 1) == ':') {
            return UNSAFE;
        }
        int i = start;
        while (i <= length) {
            int next = value.indexOf('/', i);
            if (next < 0) next = length;
            int segment = next - i;
            if (segment > 0) {
                boolean dot = segment == 1 && value.charAt(i) == '.';
                boolean dotDot = segment == 2 && value.charAt(i) == '.' && value.charAt(i + 1) == '.';
                if (dotDot) return UNSAFE;
                if (!dot) {
                    if (out.length() > 0) out.append('/');
                    out.append(value, i, next);
                }
            }
            i = next + 1;
        }
        return out.length() == 0 ? EMPTY : OK;
    }

    private static boolean isAsciiLetter(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
    }

    /** Parent directory of a normalised path; "" for top-level entries and for the root itself. */
    public static String parent(String path) {
        int index = path.lastIndexOf('/');
        return index < 0 ? "" : path.substring(0, index);
    }

    /** Last segment of a normalised path. */
    public static String name(String path) {
        return path.substring(path.lastIndexOf('/') + 1);
    }

    public static String join(String directory, String name) {
        return directory.isEmpty() ? name : directory + "/" + name;
    }

    /** True when path equals ancestor or lives somewhere below it. The empty ancestor is the archive root. */
    public static boolean isSameOrUnder(String ancestor, String path) {
        return ancestor.isEmpty() || path.equals(ancestor) || isUnder(ancestor, path);
    }

    /** True when path lives strictly below the directory. */
    public static boolean isUnder(String directory, String path) {
        if (directory.isEmpty()) return !path.isEmpty();
        return path.length() > directory.length()
                && path.charAt(directory.length()) == '/'
                && path.startsWith(directory);
    }

    /** Path relative to base. Falls back to the full path when path is not below base. */
    public static String relativize(String base, String path) {
        if (base.isEmpty()) return path;
        if (path.equals(base)) return "";
        if (isUnder(base, path)) return path.substring(base.length() + 1);
        return path;
    }

    /** True when the path, or any of its ancestors, is part of the selection. "" selects everything. */
    public static boolean isSelected(Set<String> selection, String path) {
        if (selection.isEmpty()) return false;
        if (selection.contains("")) return true;
        String current = path;
        while (true) {
            if (selection.contains(current)) return true;
            int index = current.lastIndexOf('/');
            if (index < 0) return false;
            current = current.substring(0, index);
        }
    }

    /** Deepest directory that contains every given path ("" when they share nothing). */
    public static String commonParent(Collection<String> paths) {
        String[] common = null;
        for (String path : paths) {
            String parent = parent(path);
            String[] segments = parent.isEmpty() ? new String[0] : parent.split("/");
            if (common == null) {
                common = segments;
            } else {
                int shared = 0;
                while (shared < common.length && shared < segments.length
                        && common[shared].equals(segments[shared])) {
                    shared++;
                }
                common = Arrays.copyOf(common, shared);
            }
        }
        if (common == null || common.length == 0) return "";
        StringBuilder builder = new StringBuilder();
        for (String segment : common) {
            if (builder.length() > 0) builder.append('/');
            builder.append(segment);
        }
        return builder.toString();
    }
}
