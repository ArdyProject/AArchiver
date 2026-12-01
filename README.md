# AArchiver — Phase 2 (Advanced File Operations)

- **Package Name:** `com.aarchiver.ar`
- **Developer:** ARDY LASRO GANDA SIHOMBING (`ArdyProject`)
- **Language:** Java (Native Android XML)
- **Build System:** Gradle + GitHub Actions (`./gradlew assembleDebug`)

## Phase 1 & Phase 2 Implemented Features
1. Direct launch into `/storage/emulated/0` with real-time Storage (`StatFs`) and RAM (`ActivityManager.MemoryInfo`) telemetry.
2. Multi-selection engine (`SelectionManager`) supporting files, folders, and mixed selections with Select All, Deselect All, and item counter.
3. Contextual action toolbar with **Copy**, **Cut**, **Move**, **Delete**, **Share**, and **More** (**Rename**, **Properties**, **Select All**, **Deselect All**).
4. Persistent clipboard banner (`FileClipboardManager`) supporting cross-folder **Copy -> Paste** and **Cut -> Paste** with dimmed visual indicator for cut items.
5. Interactive **Move To** destination folder browser (`MoveToDialog`) with parent navigation, inline folder creation, and self/descendant recursion loop protection.
6. Buffered recursive file/directory Copy (`FileCopyManager`), atomic/cross-volume Move (`FileMoveManager`), and recursive Delete (`FileDeleteManager`) running asynchronously off the main thread.
7. Real-time operation progress dialog (`OperationProgressManager`) showing active filename, source/destination paths, exact bytes processed, percentage, and cancellation support.
8. Filename conflict resolution dialog (`FileConflictManager`) with **Replace**, **Skip**, **Rename Automatically**, **Cancel**, and **Apply to all remaining conflicts**.
9. Single-item **Rename** (`FileRenameManager`) preserving file extensions by default (with optional extension edit toggle) and duplicate name overwrite confirmation.
10. Native Android **Share** (`FileShareManager`) via `FileProvider` (`ACTION_SEND` / `ACTION_SEND_MULTIPLE`) with Phase 3 notice for folders.
11. Enhanced **Properties** inspector (`FileProperties`) displaying file/directory metadata, read/write accessibility, and asynchronous recursive folder size & content counts.
