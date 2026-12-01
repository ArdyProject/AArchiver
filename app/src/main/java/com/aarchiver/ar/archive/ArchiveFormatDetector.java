package com.aarchiver.ar.archive;

import java.io.File;
import java.util.Locale;

public final class ArchiveFormatDetector {
    public enum Format {
        ZIP("ZIP", ".zip", true, true),
        SEVEN_Z("7Z", ".7z", true, true),
        TAR("TAR", ".tar", true, true),
        TAR_GZ("TAR.GZ", ".tar.gz", true, true),
        GZIP("GZIP", ".gz", true, true),
        BZIP2("BZIP2", ".bz2", true, true),
        XZ("XZ", ".xz", true, true),
        RAR("RAR", ".rar", false, false),
        UNSUPPORTED("Unsupported", "", false, false);

        public final String label;
        public final String suffix;
        public final boolean canCreate;
        public final boolean canExtract;

        Format(String label, String suffix, boolean canCreate, boolean canExtract) {
            this.label = label;
            this.suffix = suffix;
            this.canCreate = canCreate;
            this.canExtract = canExtract;
        }
    }

    private ArchiveFormatDetector() {}

    public static Format detect(File file) {
        if (file == null) return Format.UNSUPPORTED;
        String name = file.getName().toLowerCase(Locale.ROOT);
        if (name.endsWith(".tar.gz")) return Format.TAR_GZ;
        if (name.endsWith(".tgz")) return Format.TAR_GZ;
        if (name.endsWith(".zip")) return Format.ZIP;
        if (name.endsWith(".7z")) return Format.SEVEN_Z;
        if (name.endsWith(".tar")) return Format.TAR;
        if (name.endsWith(".gz")) return Format.GZIP;
        if (name.endsWith(".bz2")) return Format.BZIP2;
        if (name.endsWith(".xz")) return Format.XZ;
        if (name.endsWith(".rar")) return Format.RAR;
        return Format.UNSUPPORTED;
    }

    public static boolean isSupportedArchive(File file) {
        Format format = detect(file);
        return format.canExtract;
    }
}
