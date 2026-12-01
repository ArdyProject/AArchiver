# AArchiver — Phase 1 (Core File Manager)

- **Package Name:** `com.aarchiver.ar`
- **Developer:** ARDY LASRO GANDA SIHOMBING (`ArdyProject`)
- **Language:** Java (Native Android XML)
- **Build System:** Gradle + GitHub Actions (`./gradlew assembleDebug`)

## Phase 1 Implemented Features
1. Direct launch into `/storage/emulated/0` with zero splash/dashboard delay.
2. Live Storage (`StatFs`) and RAM (`ActivityManager.MemoryInfo`) telemetry.
3. Asynchronous directory scanning, clickable breadcrumbs, parent back-navigation, and graceful handling of empty, restricted, and permission-denied directories.
4. Exact interaction model:
   - **Folder single tap:** Opens folder immediately.
   - **Regular file single tap:** Opens contextual bottom sheet with **Open** (`FileProvider` + `Intent.ACTION_VIEW`) and **Properties** (filename, full path, extension, size, modified date, file type).
   - **Long press:** Enters multi-selection mode with item counter, select all, and deselection.
5. Floating `+` button for **Create Folder** and **Create File** with validation and overwrite protection.
6. Persistent sorting (**Name A–Z**, **Name Z–A**, **Largest first**, **Smallest first**, **Newest first**, **Oldest first**, plus **Folders first**) via `SharedPreferences`.
7. Dark Corporate UI (`#0F1115` background, `#1A1D23` card, `#2A2E36` border, `#0D9488` accent).
