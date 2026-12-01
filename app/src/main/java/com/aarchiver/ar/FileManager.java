package com.aarchiver.ar;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

public class FileManager {

    public enum Status {
        SUCCESS,
        EMPTY,
        INACCESSIBLE
    }

    public static class DirectoryResult {
        public final Status status;
        public final List<FileItem> items;

        public DirectoryResult(Status status, List<FileItem> items) {
            this.status = status;
            this.items = items;
        }
    }

    public static DirectoryResult listDirectory(String directoryPath, int sortMode, boolean foldersFirst) {
        try {
            File dir = new File(directoryPath);
            if (!dir.exists() || !dir.isDirectory() || !dir.canRead()) {
                return new DirectoryResult(Status.INACCESSIBLE, Collections.emptyList());
            }

            File[] rawFiles = dir.listFiles();
            if (rawFiles == null) {
                return new DirectoryResult(Status.INACCESSIBLE, Collections.emptyList());
            }

            if (rawFiles.length == 0) {
                return new DirectoryResult(Status.EMPTY, Collections.emptyList());
            }

            List<FileItem> items = new ArrayList<>(rawFiles.length);
            for (File f : rawFiles) {
                if (f != null) {
                    items.add(new FileItem(f));
                }
            }

            sortItems(items, sortMode, foldersFirst);
            return new DirectoryResult(Status.SUCCESS, items);
        } catch (SecurityException e) {
            return new DirectoryResult(Status.INACCESSIBLE, Collections.emptyList());
        } catch (Exception e) {
            return new DirectoryResult(Status.INACCESSIBLE, Collections.emptyList());
        }
    }

    public static void sortItems(List<FileItem> items, int sortMode, boolean foldersFirst) {
        if (items == null || items.size() <= 1) {
            return;
        }
        Collections.sort(items, new Comparator<FileItem>() {
            @Override
            public int compare(FileItem a, FileItem b) {
                if (foldersFirst && a.isDirectory() != b.isDirectory()) {
                    return a.isDirectory() ? -1 : 1;
                }

                int result;
                switch (sortMode) {
                    case PreferencesManager.SORT_NAME_DESC:
                        result = b.getName().compareToIgnoreCase(a.getName());
                        break;
                    case PreferencesManager.SORT_SIZE_DESC:
                        result = Long.compare(b.getSize(), a.getSize());
                        break;
                    case PreferencesManager.SORT_SIZE_ASC:
                        result = Long.compare(a.getSize(), b.getSize());
                        break;
                    case PreferencesManager.SORT_DATE_DESC:
                        result = Long.compare(b.getLastModified(), a.getLastModified());
                        break;
                    case PreferencesManager.SORT_DATE_ASC:
                        result = Long.compare(a.getLastModified(), b.getLastModified());
                        break;
                    case PreferencesManager.SORT_NAME_ASC:
                    default:
                        result = a.getName().compareToIgnoreCase(b.getName());
                        break;
                }

                if (result == 0) {
                    return a.getName().compareToIgnoreCase(b.getName());
                }
                return result;
            }
        });
    }
}
