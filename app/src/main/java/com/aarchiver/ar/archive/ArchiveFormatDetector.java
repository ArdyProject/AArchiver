package com.aarchiver.ar.archive;

import java.io.File;
import java.util.Locale;

public final class ArchiveFormatDetector {
    public enum Format {
        ZIP("ZIP", ".zip", true, true, true, false),
        SEVEN_Z("7Z", ".7z", true, true, true, false),
        TAR("TAR", ".tar", true, true, true, false),
        TAR_GZ("TAR.GZ", ".tar.gz", true, true, true, false),
        GZIP("GZIP", ".gz", true, true, true, true),
        BZIP2("BZIP2", ".bz2", true, true, true, true),
        XZ("XZ", ".xz", true, true, true, true),
        RAR("RAR", ".rar", false, false, false, false),
        UNSUPPORTED("Unsupported", "", false, false, false, false);

        public final String label;
        public final String suffix;
        public final boolean canCreate;
        public final boolean canExtract;
        public final boolean canBrowse;
        public final boolean singleStream;

        Format(String label, String suffix, boolean canCreate, boolean canExtract,
               boolean canBrowse, boolean singleStream) {
            this.label = label;
            this.suffix = suffix;
            this.canCreate = canCreate;
            this.canExtract = canExtract;
            this.canBrowse = canBrowse;
            this.singleStream = singleStream;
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

    public static boolean isBrowsableArchive(File file) {
        Format format = detect(file);
        return format.canBrowse;
    }
}
