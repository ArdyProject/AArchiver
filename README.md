# AArchiver — Phase 2 (Core + Advanced File Operations)

- **Package Name:** `com.aarchiver.ar`
- **Developer:** ARDY LASRO GANDA SIHOMBING (`ArdyProject`)
- **Language:** Java (Native Android XML)
- **Build System:** Gradle + GitHub Actions (`./gradlew assembleDebug`)

## Implemented Features (Phase 1 + Phase 2)
1. **Direct Storage Browsing & Telemetry:** Launches directly into `/storage/emulated/0` with live `StatFs` storage and `ActivityManager.MemoryInfo` RAM cards, clickable breadcrumbs, asynchronous directory scanning, and persistent sorting.
2. **Multi-Selection & Contextual Action Toolbar:** Supports file, folder, and mixed selections with **Copy**, **Cut**, **Move**, **Delete**, **Share**, and **More** (**Rename** for single item, **Properties**, **Select All**, **Deselect All**).
3. **Application-Level Clipboard (Copy, Cut & Paste):** Queues source items across directory navigation, visually dims cut items, displays a persistent Clipboard Status Bar with one-tap **Paste**, and safely removes cut originals only after destination transfer succeeds.
4. **Move To Destination Picker:** Interactive folder browser with parent navigation, in-picker folder creation, and circular containment guards preventing moving a folder into itself or its subfolders.
5. **Recursive Delete & Confirmation:** Confirmation dialog displaying selected item count, item names, and permanent deletion warning with progress and partial-failure reporting.
6. **Smart Rename:** Preserves file extensions by default, allows explicit extension editing, validates filenames, and requires confirmation before replacing existing files.
7. **Native Android Sharing:** Shares single (`ACTION_SEND`) and multiple (`ACTION_SEND_MULTIPLE`) files securely via `FileProvider` content URIs without exposing raw filesystem paths.
8. **File Conflict Management & Real Operation Progress:** Reusable conflict dialog (**Replace**, **Skip**, **Rename Auto**, **Cancel**, plus *Apply to all*) and real-time progress dialog with byte counters and cancellation support.
