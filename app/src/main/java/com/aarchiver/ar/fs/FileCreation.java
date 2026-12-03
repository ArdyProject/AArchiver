package com.aarchiver.ar.fs;

import java.io.File;
import java.io.IOException;

/**
 * Validates user input and safely creates new directories and empty files
 * while preventing duplicate names and accidental overwrites.
 */
public class FileCreation {

    public static class OperationResult {
        public final boolean success;
        public final String message;

        public OperationResult(boolean success, String message) {
            this.success = success;
            this.message = message;
        }
    }

    public static String validateName(String rawName) {
        if (rawName == null) {
            return "Name cannot be empty";
        }
        String trimmed = rawName.trim();
        if (trimmed.isEmpty()) {
            return "Name cannot be empty";
        }
        if (".".equals(trimmed) || "..".equals(trimmed)) {
            return "Invalid name";
        }
        if (trimmed.contains("/") || trimmed.contains("\0")) {
            return "Name cannot contain '/' or null characters";
        }
        if (trimmed.length() > 255) {
            return "Name exceeds 255 characters";
        }
        return null;
    }

    public static OperationResult createFolder(String parentPath, String folderName) {
        String validationError = validateName(folderName);
        if (validationError != null) {
            return new OperationResult(false, validationError);
        }

        String cleanName = folderName.trim();
        File parentDir = new File(parentPath);
        if (!parentDir.exists() || !parentDir.isDirectory() || !parentDir.canWrite()) {
            return new OperationResult(false, "Cannot write to current directory");
        }

        File newFolder = new File(parentDir, cleanName);
        if (newFolder.exists()) {
            return new OperationResult(false, "A file or folder with this name already exists");
        }

        try {
            boolean created = newFolder.mkdir();
            if (created) {
                return new OperationResult(true, "Folder created");
            } else {
                return new OperationResult(false, "Failed to create folder");
            }
        } catch (SecurityException e) {
            return new OperationResult(false, "Permission denied while creating folder");
        }
    }

    public static OperationResult createFile(String parentPath, String fileName) {
        String validationError = validateName(fileName);
        if (validationError != null) {
            return new OperationResult(false, validationError);
        }

        String cleanName = fileName.trim();
        File parentDir = new File(parentPath);
        if (!parentDir.exists() || !parentDir.isDirectory() || !parentDir.canWrite()) {
            return new OperationResult(false, "Cannot write to current directory");
        }

        File newFile = new File(parentDir, cleanName);
        if (newFile.exists()) {
            return new OperationResult(false, "A file or folder with this name already exists");
        }

        try {
            boolean created = newFile.createNewFile();
            if (created) {
                return new OperationResult(true, "File created");
            } else {
                return new OperationResult(false, "Failed to create file");
            }
        } catch (IOException | SecurityException e) {
            return new OperationResult(false, "Error creating file: " + e.getMessage());
        }
    }
}
