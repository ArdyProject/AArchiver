package com.aarchiver.ar.fs;

import java.io.File;
import java.io.IOException;

/**
 * Validates and safely executes single-item renames while preventing silent overwrites
 * and supporting default file extension preservation.
 */
public class FileRenameManager {

    public static class RenameResult {
        public final boolean success;
        public final boolean requiresOverwriteConfirmation;
        public final String message;
        public final File renamedFile;

        public RenameResult(
                boolean success,
                boolean requiresOverwriteConfirmation,
                String message,
                File renamedFile) {
            this.success = success;
            this.requiresOverwriteConfirmation = requiresOverwriteConfirmation;
            this.message = message;
            this.renamedFile = renamedFile;
        }
    }

    public static String validateNewName(File sourceFile, String rawNewName) {
        String baseError = FileCreation.validateName(rawNewName);
        if (baseError != null) {
            return baseError;
        }
        if (sourceFile == null || !sourceFile.exists()) {
            return "Original item no longer exists";
        }
        String trimmed = rawNewName.trim();
        if (trimmed.equals(sourceFile.getName())) {
            return "New name must be different from current name";
        }
        return null;
    }

    public static RenameResult rename(File sourceFile, String rawNewName, boolean overwriteConfirmed) {
        String validationError = validateNewName(sourceFile, rawNewName);
        if (validationError != null) {
            return new RenameResult(false, false, validationError, null);
        }

        String cleanName = rawNewName.trim();
        File parentDir = sourceFile.getParentFile();
        if (parentDir == null || !parentDir.canWrite()) {
            return new RenameResult(false, false, "Directory is not writable", null);
        }

        File targetFile = new File(parentDir, cleanName);

        // Distinguish case-only rename on the same file (e.g., notes.txt -> Notes.txt on FUSE/sdcardfs)
        boolean isSameUnderlyingFile = false;
        try {
            isSameUnderlyingFile = sourceFile.getCanonicalFile().equals(targetFile.getCanonicalFile());
        } catch (IOException ignored) {
        }

        if (targetFile.exists() && !isSameUnderlyingFile) {
            if (!overwriteConfirmed) {
                return new RenameResult(
                        false,
                        true,
                        "An item named "" + cleanName + "" already exists",
                        targetFile
                );
            }
            if (!FileDeleteManager.deleteRecursivelyQuiet(targetFile)) {
                return new RenameResult(
                        false,
                        false,
                        "Unable to replace existing item "" + cleanName + """,
                        null
                );
            }
        }

        try {
            if (sourceFile.renameTo(targetFile)) {
                return new RenameResult(true, false, "Renamed to " + cleanName, targetFile);
            } else {
                return new RenameResult(false, false, "Failed to rename item", null);
            }
        } catch (SecurityException e) {
            return new RenameResult(false, false, "Permission denied while renaming", null);
        }
    }
}
