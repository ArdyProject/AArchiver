# AArchiver — Phase 4: Archive Browser

Android file manager project for `com.aarchiver.ar`, developed by ARDY LASRO GANDA SIHOMBING (`ArdyProject`), in Java + native Android XML with Gradle and GitHub Actions. Phase 1, Phase 2, and Phase 3 source is retained.

## Phase 4 — Archive Browser

- Tapping a supported archive in the main file manager opens `ArchiveBrowserActivity` directly without extracting the archive.
- **Supported browsing formats**:
  - `ZIP` (Zip4j): full random-access entry listing, encrypted entry detection, per-entry compressed/uncompressed sizes, CRC, timestamps, and AES/ZipCrypto password support.
  - `7Z` (Apache Commons Compress): entry listing from 7z headers without extracting file payloads, plus encrypted-header password support where supported by Commons Compress.
  - `TAR` and `TAR.GZ` / `TGZ` (Apache Commons Compress): sequential header scanning without loading file payloads into RAM.
  - `GZIP`, `BZIP2`, and `XZ`: single-stream archive view displaying the single compressed stream entry and clear single-stream limitation notice.
  - `RAR`: clearly reported as unavailable (no compatible, legally suitable RAR library included).
- **Navigation & UI**: internal folder hierarchy, clickable breadcrumb trail, root navigation, folders-first sorting, archive info summary card, and incremental RecyclerView pagination (`250` items/page) for large archives with thousands of entries.
- **Multi-selection & Selective Extraction**: persistent selection across breadcrumb navigation, Select All / Deselect All, Extract Here / Extract To… / Extract to New Folder, Copy to external storage, Share via `FileProvider`, and `ArchiveExtractor` supporting selective extraction of single/multiple files, folders, current folder, and full archives without extracting unrelated entries.
- **Password Handling**: in-memory only `ArchivePasswordManager` with show/hide toggle, retry on incorrect password without crashing or discarding browser state, and zero persistent password storage or logging.
- **Open / Preview & Properties**: read-only bounded (`256 KiB`) text preview for text/code files, safe single-entry temporary extraction (`getCacheDir()/archive_preview/`) with `FileProvider` content URIs and `onDestroy()` cleanup, plus full entry and background-computed folder properties.
- **Archive-Local Search**: searches filename, extension, and full internal path across nested folders, with "Open Containing Folder", selection, and selective extraction from search results.
- **Safety**: reuses Phase 3 Zip Slip / path traversal rejection, path normalization, symbolic link blocking, 64 MiB codec memory limits, conflict resolution, and cancellation.

## Libraries reused

- Zip4j `2.11.5` (Apache License 2.0)
- Apache Commons Compress `1.28.0` (Apache License 2.0)
- XZ for Java `1.10` (0BSD)
- No redundant libraries added.

## Build and verification

The existing GitHub Actions workflow (`.github/workflows/build.yml`) builds `./gradlew assembleDebug` (including `testDebugUnitTest`), verifies `app/build/outputs/apk/debug/app-debug.apk`, and uploads the APK artifact on push, pull request, and manual dispatch.

Note: Local Gradle/Android SDK execution is not available in the AI Studio web sandbox, so final compilation, unit test execution, and actual APK size measurement must be verified via GitHub Actions after pushing the feature branch.
