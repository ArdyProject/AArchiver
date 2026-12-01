# AArchiver — Phase 3: Archive Engine

Android file manager project for `com.aarchiver.ar`, developed by ARDY LASRO GANDA SIHOMBING (`ArdyProject`), in Java + native Android XML with Gradle and GitHub Actions. Phase 1 and Phase 2 source is retained.

## Archive engine

- Create and extract ZIP, 7Z, TAR, TAR.GZ/TGZ, GZIP, BZIP2, and XZ archives using buffered streaming I/O.
- ZIP creation/extraction supports AES encryption through Zip4j. Passwords are passed in memory only and cleared after operations; TAR/GZIP/BZIP2/XZ/7Z do not offer a password option in this UI.
- GZIP, BZIP2, and XZ creation is one regular file per output. TAR/TAR.GZ/ZIP/7Z preserve nested paths and empty directories.
- Compression-level choices are shown only where implemented: ZIP, BZIP2, and XZ. TAR/GZIP/TAR.GZ/7Z use their format/library defaults.
- Extraction normalizes entry paths, rejects traversal outside the chosen directory, never creates symbolic links, checks available space where entry sizes are known, and stages each file before replacing an existing file. XZ and 7Z decoding are capped at 64 MiB of codec memory; archives requiring more are rejected safely.
- Conflicts reuse the Phase 2 replace/skip/rename/cancel dialog. Progress and cancellation use the Phase 2 operation progress dialog.
- `Test Archive` fully reads supported archive entries; a result is successful only after the read completes without an integrity/decompression error.

## Explicit format limitations

RAR is detected but **not extracted**. A legally and technically suitable Android-compatible implementation was not included, so the UI reports it as unavailable. 7Z password encryption is not implemented. No RAR creation is offered. These formats are not represented as supported capabilities.

## Libraries and licenses

- Zip4j 2.11.5 — Apache License 2.0 (ZIP streaming and AES encryption).
- Apache Commons Compress 1.28.0 — Apache License 2.0 (TAR, 7Z, GZIP, BZIP2, XZ codecs and archive support).
- XZ for Java 1.10 — 0BSD (XZ codec).

R8 minification and resource shrinking remain enabled for release builds. The actual APK size is not reported until CI builds the artifact; no APK has been built in this workspace.

## Build and delivery

The existing GitHub Actions workflow (`.github/workflows/build.yml`) runs on push, pull request, and manual dispatch. It builds with `./gradlew assembleDebug`, reports the APK size, and uploads `app/build/outputs/apk/debug/app-debug.apk` as the `AArchiver-Phase2-debug-apk` artifact. The archive round-trip tests are included under `app/src/test`, but are not yet invoked by that preserved workflow.

The agent sandbox has no installed JDK or Android SDK, so local Gradle execution and APK-size measurement were unavailable. This GitHub App lacks permission to modify workflow files; the existing workflow is being preserved, and its build/artifact result must be checked after the feature branch push.
