package com.aarchiver.ar;

import java.io.File;
import java.io.IOException;

public class FileCreation {

    public static class Result {
        public final boolean success;
        public final String message;

        public Result(boolean success, String message) {
            this.success = success;
            this.message = message;
        }
    }

    private static String validateName(String rawName) {
        if (rawName == null) {
            return "Name cannot be empty.";
        }
        String trimmed = rawName.trim();
        if (trimmed.isEmpty()) {
            return "Name cannot be empty.";
        }
        if (".".equals(trimmed) || "..".equals(trimmed)) {
            return "Invalid name.";
        }
        if (trimmed.contains("/") || trimmed.contains("\0")) {
            return "Name cannot contain '/' or null characters.";
        }
        String illegalChars = "\\:*?\"<>|";
        for (int i = 0; i < illegalChars.length(); i++) {
            if (trimmed.indexOf(illegalChars.charAt(i)) >= 0) {
                return "Name contains unsupported characters.";
            }
        }
        return null;
    }

    public static Result createFolder(String parentDirPath, String rawFolderName) {
        String validationError = validateName(rawFolderName);
        if (validationError != null) {
            return new Result(false, validationError);
        }
        String folderName = rawFolderName.trim();
        File parentDir = new File(parentDirPath);
        if (!parentDir.exists() || !parentDir.isDirectory() || !parentDir.canWrite()) {
            return new Result(false, "Cannot write to current directory.");
        }

        File targetFolder = new File(parentDir, folderName);
        if (targetFolder.exists()) {
            return new Result(false, "A folder or file with this name already exists.");
        }

        boolean created = targetFolder.mkdir();
        if (created) {
            return new Result(true, "Folder created: " + folderName);
        } else {
            return new Result(false, "Failed to create folder.");
        }
    }

    public static Result createFile(String parentDirPath, String rawFileName) {
        String validationError = validateName(rawFileName);
        if (validationError != null) {
            return new Result(false, validationError);
        }
        String fileName = rawFileName.trim();
        File parentDir = new File(parentDirPath);
        if (!parentDir.exists() || !parentDir.isDirectory() || !parentDir.canWrite()) {
            return new Result(false, "Cannot write to current directory.");
        }

        File targetFile = new File(parentDir, fileName);
        if (targetFile.exists()) {
            return new Result(false, "File already exists. Overwriting prevented.");
        }

        try {
            boolean created = targetFile.createNewFile();
            if (created) {
                return new Result(true, "File created: " + fileName);
            } else {
                return new Result(false, "Failed to create file.");
            }
        } catch (IOException e) {
            return new Result(false, "Error creating file: " + e.getMessage());
        }
    }
}
