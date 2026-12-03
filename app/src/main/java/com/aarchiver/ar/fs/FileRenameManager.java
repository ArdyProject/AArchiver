package com.aarchiver.ar.fs;

import com.aarchiver.ar.model.FileItem;

import java.io.File;

/**
 * Validates and executes single file and folder rename operations with extension preservation
 * and duplicate-name conflict checks.
 */
public class FileRenameManager {

    public enum Status {
        SUCCESS,
        INVALID_NAME,
        CONFLICT_EXISTS,
        SAME_NAME,
        FAILED
    }

    public static class RenameResult {
        public final Status status;
        public final String message;
        public final File targetFile;

        public RenameResult(Status status, String message, File targetFile) {
            this.status = status;
            this.message = message;
            this.targetFile = targetFile;
        }
    }

    public static String buildFinalFilename(
            FileItem item,
            String userInput,
            boolean preserveExtension) {

        String trimmed = (userInput != null) ? userInput.trim() : "";
        if (item.isDirectory() || !preserveExtension) {
            return trimmed;
        }

        String originalExt = item.getExtension();
        if (originalExt == null || originalExt.isEmpty()) {
            return trimmed;
        }

        String suffix = "." + originalExt;
        if (trimmed.toLowerCase().endsWith(suffix.toLowerCase())
                && trimmed.length() > suffix.length()) {
            return trimmed;
        }
        return trimmed + suffix;
    }

    public static RenameResult rename(
            FileItem item,
            String finalNewName,
            boolean allowOverwrite) {

        String validationError = FileCreation.validateName(finalNewName);
        if (validationError != null) {
            return new RenameResult(Status.INVALID_NAME, validationError, null);
        }

        File sourceFile = item.toFile();
        File parentDir = sourceFile.getParentFile();
        if (parentDir == null || !parentDir.canWrite()) {
            return new RenameResult(Status.FAILED, "Current directory is not writable", null);
        }

        if (sourceFile.getName().equals(finalNewName)) {
            return new RenameResult(Status.SAME_NAME, "Name unchanged", sourceFile);
        }

        File targetFile = new File(parentDir, finalNewName);

        // Case-insensitive filesystem collision check (e.g., Android shared storage FUSE/FAT)
        boolean sameCaseVariant = sourceFile.getName().equalsIgnoreCase(finalNewName);
        if (targetFile.exists() && !sameCaseVariant) {
            if (!allowOverwrite) {
                return new RenameResult(
                        Status.CONFLICT_EXISTS,
                        "An item with this name already exists",
                        targetFile
                );
            }
            if (targetFile.isDirectory()) {
                return new RenameResult(
                        Status.FAILED,
                        "Cannot overwrite an existing folder",
                        targetFile
                );
            }
            if (!targetFile.delete()) {
                return new RenameResult(
                        Status.FAILED,
                        "Unable to replace existing file",
                        targetFile
                );
            }
        }

        try {
            if (sourceFile.renameTo(targetFile)) {
                return new RenameResult(Status.SUCCESS, "Renamed successfully", targetFile);
            } else {
                return new RenameResult(Status.FAILED, "Rename operation failed", targetFile);
            }
        } catch (SecurityException e) {
            return new RenameResult(Status.FAILED, "Permission denied while renaming", targetFile);
        }
    }
}
