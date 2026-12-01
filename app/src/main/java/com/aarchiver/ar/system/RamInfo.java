package com.aarchiver.ar.system;

import android.app.ActivityManager;
import android.content.Context;
import android.text.format.Formatter;

/**
 * Retrieves real device RAM metrics via Android ActivityManager.MemoryInfo API.
 */
public class RamInfo {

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

    public static Metrics getRamMetrics(Context context) {
        try {
            ActivityManager activityManager =
                    (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            if (activityManager != null) {
                ActivityManager.MemoryInfo memInfo = new ActivityManager.MemoryInfo();
                activityManager.getMemoryInfo(memInfo);
                return new Metrics(context, memInfo.totalMem, memInfo.availMem);
            }
        } catch (Exception ignored) {
        }
        return new Metrics(context, 0L, 0L);
    }
}
