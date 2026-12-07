# AArchiver — Phase 4: Archive Browser

Android file manager project for `com.aarchiver.ar`, developed by ARDY LASRO GANDA SIHOMBING (`ArdyProject`), in Java + native Android XML with Gradle and GitHub Actions. Phase 1, Phase 2, and Phase 3 source is retained.

## Archive engine (Phase 3, unchanged)

- Create and extract ZIP, 7Z, TAR, TAR.GZ/TGZ, GZIP, BZIP2, and XZ archives using buffered streaming I/O.
- ZIP creation/extraction supports AES encryption through Zip4j. Passwords are passed in memory only and cleared after operations; TAR/GZIP/BZIP2/XZ/7Z do not offer a password option in this UI.
- GZIP, BZIP2, and XZ creation is one regular file per output. TAR/TAR.GZ/ZIP/7Z preserve nested paths and empty directories.
- Compression-level choices are shown only where implemented: ZIP, BZIP2, and XZ. TAR/GZIP/TAR.GZ/7Z use their format/library defaults.
- Extraction normalizes entry paths, rejects traversal outside the chosen directory, never creates symbolic links, checks available space where entry sizes are known, and stages each file before replacing an existing file. XZ and 7Z decoding are capped at 64 MiB of codec memory; archives requiring more are rejected safely.
- Conflicts reuse the Phase 2 replace/skip/rename/cancel dialog. Progress and cancellation use the Phase 2 operation progress dialog.
- `Test Archive` fully reads supported archive entries; a result is successful only after the read completes without an integrity/decompression error.

## Archive Browser (Phase 4)

Tapping a supported archive in the file manager opens it in the Archive Browser without extracting it. The old per-file sheet (Open, Properties, Phase 3 archive actions) is still reachable through selection mode → More → File actions, and for RAR files by tapping them.

**Browsing.** ZIP (central directory only), 7Z (header only), TAR and TAR.GZ (one streaming pass over the headers), and GZIP/BZIP2/XZ (one entry). An in-memory index (`ArchiveIndex`) of lightweight metadata is built once on a worker thread; opening a folder, breadcrumbs, back navigation and search never touch the archive again. Folders are sorted lazily and cached, only visible rows are bound, and entry counts are capped at 200,000 (an archive with more shows a warning; Extract All still works). Folders that exist only because of entry paths are shown too.

**Selection.** Long-press to select, tap to toggle, Select All / Deselect All. The selection is kept by internal path, so it survives folder navigation and search results and is never discarded silently.

**Selective extraction (`ArchiveExtractor`).** Extract here / to a chosen folder / to a new folder, for one file, many files, one folder (recursively), the current folder, or everything. Output keeps the structure relative to the common parent folder of the selection. It reuses the Phase 3 helpers in `ArchiveManager`: path validation (traversal, absolute and drive paths, symlink escapes), the Phase 2 conflict dialog, free-space check, write-to-temp-then-rename, progress and cancellation. A bad entry does not abort the rest: problems are counted and reported (`PARTIAL`). Symbolic links, hard links and special files are listed but never extracted. ZIP and sequential formats read only what is needed; TAR/7Z extraction stops as soon as every selected file was found. Extract All and Test Archive still use the unchanged Phase 3 operations.

**Passwords.** ZIP entries show a lock icon; listing needs no password. The password is requested only when selected entries are encrypted, checked on the first encrypted entry before anything is written, and the prompt repeats with a message after a wrong password. It is kept in memory for the open archive only, handed to each operation as a fresh copy, wiped afterwards and when the archive is closed, never stored or logged. A password input is offered only for a ZIP that really contains encrypted entries (`ArchiveManager.isPasswordProtected`, central directory only, checked off the UI thread): in the browser, and also in the Phase 3 Extract and Test dialogs, which used to show it for every ZIP. A plain ZIP never asks for a password. The Create dialog keeps its optional password field because that is where a password is set. Encrypted 7Z (as in Phase 3) is not supported and is reported clearly.

**Search.** Case-insensitive search over names, extensions and folder paths of the open archive (`*.txt` matches by extension), debounced and cancellable, ranked by name match, limited to 5,000 results with a notice. Results can be selected, extracted, opened or shown in their folder.

**Open, preview, share.** Single entries are extracted to a random folder in the app's private cache and opened through the existing FileProvider (`cache-path`, so no private path is exposed). Known text types up to 8 MB can be previewed as text (first 64 KB). Selected files (not folders, up to 256 MB) can be shared. Temporary copies are removed by age (6 hours) so an external app is not cut off. **Properties** are available for the archive and for every entry (unavailable metadata is shown as such; folder totals are computed in the background).

**No new dependencies.** Zip4j, Commons Compress and XZ for Java from Phase 3 are reused.

### Known limitations

- RAR cannot be browsed (same reason as Phase 3). Encrypted 7Z cannot be opened or extracted. 7Z and TAR do not store per-entry compressed sizes, GZIP/BZIP2/XZ do not store the uncompressed size; the UI shows "not available" instead of guessing.
- TAR.GZ, TAR and solid 7Z archives have no table of contents: listing and extracting read them sequentially (TAR.GZ and 7Z must decompress), so very large ones take time. Zip4j loads all ZIP headers at once; an archive that exhausts memory is reported instead of crashing.
- Entries with unsafe paths (`..`, drive prefixes) are hidden and never extracted by the browser. The unchanged Phase 3 *Extract All* still refuses the whole archive in that case.
- No media viewer or editor, no device-wide search (Phase 5).

### Verification status

Performed in the authoring workspace: the Phase 4 logic, the Phase 3 archive classes and 45 JUnit tests (11 from Phase 3, 34 new in `ArchiveBrowserTest`) were compiled and **run on a JVM against Zip4j 2.11.5, Commons Compress 1.28.0 and XZ for Java 1.10 built from their official source tags, with JUnit 4.13.2: 45 of 45 pass**. The new tests use real ZIP/7Z/TAR/TAR.GZ/GZIP/BZIP2/XZ files and cover browsing, nesting, sorting, implicit folders, search, folder statistics, single/multiple/folder/current-folder/whole-archive extraction, AES-encrypted ZIP (password required, wrong password, correct password), encrypted 7Z (listed, reported as unsupported), path traversal and link rejection, conflicts, 6,000-entry archives, cancellation and damaged/unsupported files. The UI classes were compile-checked against the Android API 34 `android.jar` with minimal androidx stubs, and all XML/resource references were checked statically.

**Large-archive measurements** (desktop JVM in the authoring workspace, not a phone, so only indicative): a ZIP and a TAR with 100,000 entries were indexed in about 1.0–1.2 s using about 18 MB of heap; opening a folder took 0–2 ms, searching 23–74 ms, folder statistics 7–27 ms, extracting one 100-file folder 0.4–0.9 s. TAR extraction of a file near the start of the archive returned immediately (early exit). With 200,000 entries the entry cap was reached (flagged in the UI) after about 2 s using about 31–34 MB.

**Not performed:** the Gradle/AGP build, the GitHub Actions run, any run on a device or emulator (layouts were never inflated, dialogs and touch flows were never exercised), Phase 1/2/3 UI regression runs, and APK-size measurement. The APK size and the build result are therefore unknown until the workflow runs.

## Explicit format limitations (Phase 3)

RAR is detected but **not extracted**. A legally and technically suitable Android-compatible implementation was not included, so the UI reports it as unavailable. 7Z password encryption is not implemented. No RAR creation is offered. These formats are not represented as supported capabilities.

## Libraries and licenses

- Zip4j 2.11.5 — Apache License 2.0 (ZIP streaming and AES encryption).
- Apache Commons Compress 1.28.0 — Apache License 2.0 (TAR, 7Z, GZIP, BZIP2, XZ codecs and archive support).
- XZ for Java 1.10 — 0BSD (XZ codec).

R8 minification and resource shrinking remain enabled for release builds. The actual APK size is not reported until CI builds the artifact; no APK has been built in this workspace.

## Build and delivery

The existing GitHub Actions workflow (`.github/workflows/build.yml`) runs on push, pull request, and manual dispatch. `assembleDebug` is configured to run `testDebugUnitTest` first, then build, report the APK size, and upload `app/build/outputs/apk/debug/app-debug.apk` as the `AArchiver-Phase4-debug-apk` artifact (renamed from `AArchiver-Phase2-debug-apk`; nothing else in the workflow changed).

No Android SDK or Gradle distribution was available where this phase was written (see *Verification status* above for what was run instead). The workflow is unchanged apart from the artifact name; its build result and the APK size must be checked after pushing.
