package com.aarchiver.ar.archive;

import com.aarchiver.ar.ui.OperationProgressManager;

import java.io.File;

public final class ArchiveValidator {
    private ArchiveValidator() {}

    public static ArchiveManager.Result test(File archive, char[] password,
                                             OperationProgressManager progress) {
        if (archive == null || !archive.isFile() || !archive.canRead()) {
            return ArchiveManager.Result.failed("Archive file cannot be read.", 0);
        }
        return ArchiveManager.test(archive, password, progress);
    }
}
