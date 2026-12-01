package com.aarchiver.ar;

import android.app.ActivityManager;
import android.content.Context;

public class RamInfo {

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

    public static Snapshot getRamSnapshot(Context context) {
        try {
            ActivityManager activityManager =
                    (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            if (activityManager != null) {
                ActivityManager.MemoryInfo memoryInfo = new ActivityManager.MemoryInfo();
                activityManager.getMemoryInfo(memoryInfo);
                return new Snapshot(memoryInfo.totalMem, memoryInfo.availMem);
            }
        } catch (Exception ignored) {
        }
        return new Snapshot(0L, 0L);
    }
}
