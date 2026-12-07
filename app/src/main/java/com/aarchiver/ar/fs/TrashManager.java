package com.aarchiver.ar.fs;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Lightweight app-private recycle bin based on atomic renames and sidecar metadata. */
public final class TrashManager {

    public static final class Entry {
        public final File trashFile;
        public final File metadataFile;
        public final String originalPath;

        Entry(File trashFile, File metadataFile, String originalPath) {
            this.trashFile = trashFile;
            this.metadataFile = metadataFile;
            this.originalPath = originalPath;
        }

        public String getDisplayName() {
            return new File(originalPath).getName();
        }
    }

    private TrashManager() {}

    private static File trashDirectory(Context context) {
        File dir = new File(context.getFilesDir(), "recycle_bin");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    public static int moveToTrash(Context context, List<File> sources) {
        int moved = 0;
        File dir = trashDirectory(context);
        for (File source : sources) {
            if (source == null || !source.exists()) continue;
            File trashFile = new File(dir, UUID.randomUUID() + "_" + source.getName());
            File metadata = new File(dir, trashFile.getName() + ".meta");
            try {
                String original = source.getAbsolutePath();
                if (source.renameTo(trashFile)) {
                    try (FileWriter writer = new FileWriter(metadata, false)) {
                        writer.write(original);
                    }
                    moved++;
                }
            } catch (IOException ignored) {
                if (trashFile.exists()) trashFile.renameTo(source);
            } catch (SecurityException ignored) {
                // Keep the original file when storage permissions prevent moving it.
            }
        }
        return moved;
    }

    public static List<Entry> list(Context context) {
        List<Entry> result = new ArrayList<>();
        File dir = trashDirectory(context);
        File[] files = dir.listFiles();
        if (files == null) return result;
        for (File file : files) {
            if (!file.isFile() || file.getName().endsWith(".meta")) continue;
            File metadata = new File(file.getParentFile(), file.getName() + ".meta");
            String original = readMetadata(metadata);
            if (original != null && !original.isEmpty()) {
                result.add(new Entry(file, metadata, original));
            }
        }
        return result;
    }

    public static boolean restore(Entry entry) {
        if (entry == null || !entry.trashFile.exists()) return false;
        File original = new File(entry.originalPath);
        File parent = original.getParentFile();
        if (parent == null || (!parent.exists() && !parent.mkdirs())) return false;
        if (original.exists()) return false;
        boolean restored = entry.trashFile.renameTo(original);
        if (restored) entry.metadataFile.delete();
        return restored;
    }

    public static boolean permanentlyDelete(Entry entry) {
        if (entry == null) return false;
        boolean deleted = FileDeleteManager.deleteRecursively(entry.trashFile, null);
        if (deleted) entry.metadataFile.delete();
        return deleted;
    }

    private static String readMetadata(File file) {
        if (!file.exists()) return null;
        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            return reader.readLine();
        } catch (IOException ignored) {
            return null;
        }
    }
}
