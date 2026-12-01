package com.aarchiver.ar.system;

import android.content.Context;
import android.os.StatFs;
import android.text.format.Formatter;

import java.io.File;

/**
 * Retrieves real internal shared storage capacity metrics using Android StatFs API.
 */
public class StorageInfo {

    public static class Metrics {
        public final long totalBytes;
        public final long availableBytes;
        public final long usedBytes;
        public final int usagePercent;
        public final String formattedUsed;
        public final String formattedTotal;
        public final String formattedAvailable;

        public Metrics(Context context, long totalBytes, long availableBytes) {
            this.totalBytes = Math.max(0L, totalBytes);
            this.availableBytes = Math.max(0L, Math.min(availableBytes, this.totalBytes));
            this.usedBytes = Math.max(0L, this.totalBytes - this.availableBytes);
            this.usagePercent = (this.totalBytes > 0L)
                    ? (int) Math.round((this.usedBytes * 100.0) / this.totalBytes)
                    : 0;
            this.formattedUsed = Formatter.formatShortFileSize(context, this.usedBytes);
            this.formattedTotal = Formatter.formatShortFileSize(context, this.totalBytes);
            this.formattedAvailable = Formatter.formatShortFileSize(context, this.availableBytes);
        }
    }

    public static Metrics getInternalStorageMetrics(Context context, String storagePath) {
        try {
            File target = new File(storagePath);
            if (!target.exists()) {
                target = new File("/storage/emulated/0");
            }
            StatFs statFs = new StatFs(target.getAbsolutePath());
            long total = statFs.getTotalBytes();
            long available = statFs.getAvailableBytes();
            return new Metrics(context, total, available);
        } catch (Exception e) {
            return new Metrics(context, 0L, 0L);
        }
    }
}
