package com.aarchiver.ar.archive;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.security.SecureRandom;

/**
 * Temporary copies of archive entries that are opened or shared. They live in the app's private cache folder,
 * one random session folder per request, and are removed by age so an external app that is still reading a
 * file is not cut off when the browser closes.
 */
public final class ArchiveTempStore {
    public static final String DIRECTORY_NAME = "archive-preview";
    public static final long DEFAULT_MAX_AGE_MILLIS = 6L * 60L * 60L * 1000L;

    private static final SecureRandom RANDOM = new SecureRandom();

    private ArchiveTempStore() {}

    public static File root(File cacheDir) {
        return new File(cacheDir, DIRECTORY_NAME);
    }

    /** Creates a new, empty, uniquely named folder below root. */
    public static File newSessionDir(File root) throws IOException {
        if (!root.isDirectory() && !root.mkdirs() && !root.isDirectory()) {
            throw new IOException("Cannot create the temporary folder.");
        }
        for (int attempt = 0; attempt < 5; attempt++) {
            File dir = new File(root, Long.toHexString(System.currentTimeMillis()) + "-"
                    + Long.toHexString(RANDOM.nextLong() & Long.MAX_VALUE));
            if (dir.mkdir()) return dir;
        }
        throw new IOException("Cannot create a temporary folder.");
    }

    /** Deletes session folders that were last modified more than maxAgeMillis before nowMillis. */
    public static void cleanup(File root, long maxAgeMillis, long nowMillis) {
        File[] children = root.listFiles();
        if (children == null) return;
        for (File child : children) {
            if (nowMillis - child.lastModified() > maxAgeMillis) deleteTree(child);
        }
    }

    /** Deletes a file or folder tree. Symbolic links are removed, never followed. */
    public static void deleteTree(File file) {
        try {
            if (file.isDirectory() && !Files.isSymbolicLink(file.toPath())) {
                File[] children = file.listFiles();
                if (children != null) {
                    for (File child : children) deleteTree(child);
                }
            }
        } catch (RuntimeException ignored) {
            // Fall through and try to delete the entry itself.
        }
        file.delete();
    }
}
