package com.aarchiver.ar;

import android.os.StatFs;

import java.io.File;
import java.util.Locale;

public class StorageInfo {

    public static class Snapshot {
        public final long totalBytes;
        public final long availableBytes;
        public final long usedBytes;
        public final int usedPercent;

        public Snapshot(long totalBytes, long availableBytes) {
            this.totalBytes = Math.max(0L, totalBytes);
            this.availableBytes = Math.max(0L, availableBytes);
            this.usedBytes = Math.max(0L, this.totalBytes - this.availableBytes);
            this.usedPercent = (this.totalBytes > 0L)
                    ? (int) Math.min(100L, Math.round((this.usedBytes * 100.0) / this.totalBytes))
                    : 0;
        }
    }

    public static Snapshot getInternalStorageSnapshot(String path) {
        try {
            File target = new File(path);
            if (!target.exists()) {
                target = new File("/storage/emulated/0");
            }
            StatFs statFs = new StatFs(target.getAbsolutePath());
            long total = statFs.getTotalBytes();
            long available = statFs.getAvailableBytes();
            return new Snapshot(total, available);
        } catch (Exception e) {
            return new Snapshot(0L, 0L);
        }
    }

    public static String formatBytes(long bytes) {
        if (bytes < 1024L) {
            return bytes + " B";
        }
        double kb = bytes / 1024.0;
        if (kb < 1024.0) {
            return String.format(Locale.US, "%.1f KB", kb);
        }
        double mb = kb / 1024.0;
        if (mb < 1024.0) {
            return String.format(Locale.US, "%.1f MB", mb);
        }
        double gb = mb / 1024.0;
        if (gb < 1024.0) {
            return String.format(Locale.US, "%.2f GB", gb);
        }
        double tb = gb / 1024.0;
        return String.format(Locale.US, "%.2f TB", tb);
    }
}
