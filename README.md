AARCHIVER — PHASE 1

CORE FILE MANAGER DEVELOPMENT

You are a senior Android developer responsible for building a complete native Android application.

Your task is to implement PHASE 1 ONLY of AArchiver.

IMPORTANT: This is a real Android application development project, NOT a UI prototype.

Every feature specified in this phase must have a functional implementation.

Do not skip requirements, create fake functionality, or return incomplete source code.

==================================================

1. PROJECT IDENTITY
   ==================================================

Application Name: AArchiver

Package Name:
com.aarchiver.ar

Developer:
ARDY LASRO GANDA SIHOMBING

GitHub Username:
ArdyProject

Programming Language:
Java

UI Framework:
Native Android XML

Build System:
Gradle

Build Environment:
GitHub Actions

Target APK Size:
Under 10 MB if technically achievable.

The application must be lightweight, professional, maintainable, and compatible with modern Android versions.

==================================================
2. MANDATORY GITHUB ACTIONS BUILD SYSTEM

IMPORTANT:

I develop and build this application through a GitHub repository workflow.

ALL APK BUILDS MUST BE PERFORMED THROUGH GITHUB ACTIONS.

Do not require Android Studio or local Android SDK installation on my device.

Create a complete Gradle Android project.

Include:

- settings.gradle
- build.gradle
- app/build.gradle
- gradle.properties
- Gradle Wrapper
- gradlew
- gradlew.bat
- AndroidManifest.xml
- .github/workflows/build.yml

Create a GitHub Actions workflow that:

1. Checks out the repository.
2. Sets up the required JDK.
3. Configures Android SDK.
4. Accepts Android SDK licenses.
5. Uses the included Gradle Wrapper.
6. Builds the debug APK.
7. Uploads the generated APK as a GitHub Actions artifact.

Build command:

./gradlew assembleDebug

Expected APK path:

app/build/outputs/apk/debug/app-debug.apk

Workflow requirements:

- Trigger on push.
- Trigger on pull request.
- Support manual workflow_dispatch.
- Upload APK as downloadable artifact.
- Display build failures clearly.

The project must be ready to build after being pushed to GitHub.

Do not just provide instructions. Create the actual workflow file.

==================================================
3. MAIN APPLICATION SCREEN

When AArchiver launches, immediately open:

/storage/emulated/0

Do not create an unnecessary welcome screen.

Do not show a fake dashboard.

The main screen must immediately display the real contents of shared internal storage.

Main interface components:

A. Application Header

- Application name AArchiver.
- Search icon placeholder for future Phase 5 integration.
- Overflow menu.
- Current directory breadcrumb.

B. Storage Information

- Total internal storage.
- Used storage.
- Available storage.
- Storage usage progress bar.

C. RAM Information

- Total RAM.
- Used RAM.
- Available RAM.
- RAM usage indicator.

All information must be obtained from actual Android system APIs.

Never use hardcoded values.

D. File Listing

- Display real folders and files.
- Appropriate file icons.
- Filename.
- File size.
- Modification date.
- Folder/file distinction.

E. Floating Action Button

- Floating + button.
- Create New Folder.
- Create New File.

==================================================
4. FILE SYSTEM AND NAVIGATION

The initial directory must be:

/storage/emulated/0

Implement:

- Read directory contents.
- Open folders.
- Navigate into subfolders.
- Navigate back to parent folders.
- Update current path.
- Breadcrumb navigation.
- Refresh directory contents.
- Empty folder state.
- Permission error state.
- Inaccessible directory handling.

When users tap a breadcrumb segment, navigate directly to that location.

The application must not crash when accessing unavailable paths.

==================================================
5. CRITICAL FILE INTERACTION BEHAVIOR

THIS SECTION MUST BE FOLLOWED EXACTLY.

Do not confuse single tap, long press, and selection behavior.

FOLDER — SINGLE TAP:

When the user taps a folder:

- Open the folder.
- Navigate into its contents.
- Update the current directory path.

REGULAR FILE — SINGLE TAP:

When the user taps a regular file:

- DO NOT immediately open the file.
- Display a contextual bottom sheet or dialog.
- Show actions appropriate to the file.

Implement these actions in Phase 1:

1. Open.
2. Properties.

Other actions will be implemented in Phase 2.

OPEN ACTION:

Use Android Intent and FileProvider where appropriate.

Allow compatible external applications to open the selected file.

PROPERTIES ACTION:

Display:

- Filename.
- Full path.
- Extension.
- File size.
- Last modified date.
- File type.

LONG PRESS:

When the user long-presses a file or folder:

- Enter selection mode.
- Select the pressed item.
- Display selected-item count.
- Allow selecting additional items.
- Allow deselecting previously selected items.

For Phase 1, implement selection and deselection only.

Do not implement copy, cut, delete, or compression yet.

==================================================
6. FLOATING ACTION BUTTON

Create a floating + button.

When pressed, show:

1. Create Folder.
2. Create File.

CREATE FOLDER:

- Display an input dialog.
- Accept folder name.
- Validate input.
- Create the folder in the current directory.
- Prevent duplicate names.
- Refresh file listing.
- Display success or error feedback.

CREATE FILE:

- Display filename input.
- Support file extensions.
- Create an empty file.
- Validate filename.
- Prevent accidental overwriting.
- Refresh file listing.
- Display success or error feedback.

==================================================
7. FILE SORTING

Implement real sorting.

Options:

- Name A-Z.
- Name Z-A.
- Largest first.
- Smallest first.
- Newest first.
- Oldest first.

Additional option:

- Folders first.

Sorting must immediately update the displayed list.

Persist sorting preferences using SharedPreferences.

==================================================
8. STORAGE AND RAM MONITOR

Use actual Android APIs.

STORAGE:

- Total capacity.
- Used capacity.
- Available capacity.

RAM:

- Total RAM.
- Available RAM.
- Used RAM.

Refresh information when appropriate.

No root access required.

Never display invented information.

==================================================
9. ANDROID STORAGE PERMISSIONS

Support modern Android storage behavior.

Use the appropriate Android storage APIs and permission strategy.

Requirements:

- Handle permission requests correctly.
- Handle permission denial gracefully.
- Do not crash when permission is unavailable.
- Do not assume unrestricted filesystem access.
- Evaluate Android scoped storage restrictions.
- Use Storage Access Framework or appropriate Android APIs where necessary.

If MANAGE_EXTERNAL_STORAGE is required for the intended full file-manager functionality, implement it only after considering Android compatibility and distribution policy.

==================================================
10. USER INTERFACE DESIGN

Create an original professional dark-mode interface.

Design direction:

- Modern.
- Minimalist.
- Dark corporate.
- Clean typography.
- Compact file listing.
- Consistent spacing.
- Subtle borders.
- Small professional icons.

COLOR PALETTE:

Background: #0F1115

Card: #1A1D23

Border: #2A2E36

Accent: #0D9488

Primary Text: #F1F5F9

Secondary Text: #94A3B8

AVOID:

- Neon colors.
- Excessive gradients.
- Glassmorphism.
- Oversized icons.
- Excessive rounded cards.
- Unnecessary visual decorations.

The application must look like a real premium Android utility application.

==================================================
11. CODE ARCHITECTURE

Use modular Java classes.

Suggested structure:

MainActivity
FileManager
FileAdapter
FileItem
StorageInfo
RamInfo
FileProperties
FileNavigation
FileCreation
PermissionManager
PreferencesManager

You may improve the architecture when technically justified.

Keep file operations, UI logic, and system information retrieval separated.

==================================================
12. PERFORMANCE AND STABILITY

Requirements:

- Never block the main UI thread.
- Use background execution for directory scanning.
- Efficiently update file lists.
- Avoid memory leaks.
- Handle exceptions.
- Handle inaccessible files.
- Handle invalid filenames.
- Handle empty folders.
- Handle duplicate names.
- Handle permission denial.
- Maintain application stability.

Do not introduce unnecessary third-party libraries.

==================================================
13. PHASE 1 FEATURE RESTRICTIONS

DO NOT IMPLEMENT THESE FEATURES YET:

- ZIP compression.
- 7Z compression.
- TAR compression.
- RAR extraction.
- Archive preview.
- Archive password protection.
- Search engine.
- Advanced copy/cut/paste.
- Advanced file operations.
- Full About page.
- Full Settings page.

These features belong to future phases.

Do not add large dependencies for features that are not currently being implemented.

However, maintain an architecture that allows these features to be integrated later without rewriting the entire application.

==================================================
14. BUILD AND TEST REQUIREMENTS

Before declaring Phase 1 complete:

1. Build the project through GitHub Actions.
2. Verify Gradle compilation.
3. Verify APK generation.
4. Verify application launch.
5. Verify storage permissions.
6. Verify internal storage listing.
7. Verify folder navigation.
8. Verify breadcrumb navigation.
9. Verify file single-tap actions.
10. Verify long-press selection.
11. Verify folder creation.
12. Verify file creation.
13. Verify sorting.
14. Verify storage information.
15. Verify RAM information.

Do not claim successful testing unless it was actually performed.

Fix compilation errors before delivery.

==================================================
15. DELIVERY REQUIREMENTS

Deliver a complete Android project inside the GitHub repository.

Include all necessary:

- Java files.
- XML layouts.
- Android resources.
- AndroidManifest.xml.
- Gradle configuration.
- Gradle Wrapper.
- GitHub Actions workflow.

The workflow must generate:

app/build/outputs/apk/debug/app-debug.apk

Upload the APK as a GitHub Actions artifact.

Do not return:

- Pseudocode only.
- UI mockups only.
- Incomplete ZIP files.
- Isolated code snippets.
- Non-compilable projects.

If a requirement cannot be implemented, clearly explain the limitation.

==================================================
FINAL OBJECTIVE

Build Phase 1 of AArchiver as a real, functional, native Android File Manager.

The application must launch directly into shared internal storage, display actual storage and RAM information, support directory navigation, provide correct file interaction behavior, create files and folders, and support sorting.

The complete project must be buildable through GitHub Actions without requiring local Android Studio.

Preserve the architecture for future development phases.

AARCHIVER — PHASE 2

ADVANCED FILE OPERATIONS

You are continuing the existing AArchiver Android application.

Your task is to implement PHASE 2 ONLY.

IMPORTANT:

Continue developing the existing Phase 1 project.

DO NOT create a new Android project.

DO NOT change the package name.

DO NOT replace the existing UI design.

DO NOT remove or break any previously working Phase 1 functionality.

First inspect the existing source code and understand its architecture.

Then implement the following features.

==================================================

1. PROJECT IDENTITY
   ==================================================

Application Name: AArchiver

Package:
com.aarchiver.ar

Language: Java

UI: Native Android XML

Build System: Gradle

Build Environment: GitHub Actions

Developer:
ARDY LASRO GANDA SIHOMBING

GitHub:
ArdyProject

==================================================
2. FILE SELECTION SYSTEM

Improve and complete the existing multi-selection system.

Requirements:

- Long press an item to enter selection mode.
- Automatically select the pressed item.
- Tap another item to add it to selection.
- Tap an already selected item to deselect it.
- Display the total number of selected items.
- Select All.
- Deselect All.
- Exit selection mode.

Selection must support:

- Files.
- Folders.
- Multiple files.
- Multiple folders.
- Mixed file and folder selections.

Selection state must remain consistent when performing operations.

==================================================
3. CONTEXTUAL ACTION TOOLBAR

When selection mode is active, display a contextual toolbar.

Required actions:

1. Copy.
2. Cut.
3. Move.
4. Delete.
5. Share.
6. More.

The More menu should include:

- Rename, when exactly one item is selected.
- Properties.
- Select All.
- Deselect All.

Compress will be implemented in Phase 3.

Use a compact and professional toolbar.

Do not overcrowd the interface.

==================================================
4. COPY SYSTEM

Implement real file and folder copying.

Requirements:

- Copy one file.
- Copy multiple files.
- Copy folders.
- Copy multiple folders.
- Support mixed selections.
- Preserve filenames.
- Preserve directory structure.
- Handle large files.
- Handle nested directories.

After pressing Copy:

- Store the selected source paths in an application-level clipboard.
- Display a clear clipboard status.
- Allow navigation to another folder.
- Allow Paste in the destination folder.

Do not perform the actual copy until Paste is pressed.

==================================================
5. CUT SYSTEM

Implement a real Cut operation.

Requirements:

- Cut one or multiple files.
- Cut folders.
- Cut multiple folders.
- Support mixed selections.
- Store source paths in the clipboard.
- Visually distinguish cut items from normal items where practical.

After Paste succeeds:

- Remove the original source items.
- Ensure the destination contains the transferred items.
- Clear the clipboard after successful completion.

If an operation fails, do not silently delete the original source.

Use safe move logic.

==================================================
6. PASTE SYSTEM

Implement a functional Paste action.

Paste must work in the currently opened directory.

Support:

- Copy and Paste.
- Cut and Paste.
- Multiple items.
- Folder trees.
- Large files.

Before pasting, check for filename conflicts.

Display a conflict dialog with:

1. Replace.
2. Skip.
3. Rename Automatically.
4. Cancel.

Support multiple conflict handling where practical.

Prevent:

- Copying a folder into itself.
- Moving a folder into its own descendant.
- Infinite recursive copying.
- Accidental overwriting without confirmation.

Refresh the destination listing after completion.

==================================================
7. MOVE SYSTEM

Implement a Move To interface.

Requirements:

- Select destination directory.
- Navigate through folders.
- Confirm destination.
- Move selected files and folders.
- Preserve directory structure.
- Handle filename conflicts.
- Show progress.

Do not allow moving a folder into itself or its descendants.

==================================================
8. DELETE SYSTEM

Implement actual deletion.

Requirements:

- Delete one file.
- Delete multiple files.
- Delete folders.
- Delete multiple folders.
- Support recursive directory deletion.

Before deleting:

Display a confirmation dialog.

The dialog must show:

- Number of selected items.
- Item names where practical.
- Warning that deletion may be permanent.

After deletion:

- Refresh the file listing.
- Update storage information.
- Display success or error feedback.

Handle inaccessible files and partial failures safely.

==================================================
9. RENAME SYSTEM

Implement Rename.

Requirements:

- Rename individual files.
- Rename individual folders.
- Preserve file extensions by default.
- Allow editing the extension if explicitly requested.
- Validate filenames.
- Prevent duplicate names.
- Handle invalid characters.
- Refresh the file listing after success.

Do not allow renaming an item to an existing name without confirmation.

==================================================
10. SHARE SYSTEM

Implement Android native sharing.

Requirements:

- Share one file.
- Share multiple files.
- Support compatible file types.
- Use ACTION_SEND for one item.
- Use ACTION_SEND_MULTIPLE for multiple items.
- Use FileProvider or supported content URIs.
- Set appropriate MIME types.
- Grant temporary URI read permissions.

Do not expose unrestricted raw filesystem paths to external applications.

Folders should not be directly shared as ordinary files. If folder sharing is needed, explain that archive support belongs to Phase 3.

Launch Android's native sharing interface.

==================================================
11. FILE PROPERTIES

Improve the existing Properties interface.

Display:

- Name.
- Full path.
- File extension.
- File type.
- File size.
- Last modified date.
- Is directory.
- Number of contained files and folders where practical.
- Read/write accessibility where available.

For folders, calculate aggregate size only when practical and do so in the background.

==================================================
12. OPERATION PROGRESS

Create a reusable operation progress component.

Use it for:

- Copy.
- Cut/Move.
- Paste.
- Delete.
- Large folder operations.

Display:

- Operation name.
- Current filename.
- Source path.
- Destination path.
- Progress bar.
- Percentage where determinable.
- Processed bytes.
- Total bytes where available.
- Cancel button.

Requirements:

- Run file operations off the main UI thread.
- Keep the interface responsive.
- Handle cancellation.
- Handle partial failures.
- Report actual progress.
- Never use fake progress.

If the total size cannot be determined, show an indeterminate progress indicator.

Use an appropriate background execution strategy for long-running tasks.

==================================================
13. FILE CONFLICT MANAGEMENT

Create a reusable file conflict manager.

When a destination already contains the same filename, provide:

- Replace.
- Skip.
- Rename Automatically.
- Cancel.

Never overwrite user data silently.

For multiple conflicts, provide a practical option to apply the chosen action to subsequent conflicts.

==================================================
14. ANDROID STORAGE COMPATIBILITY

Maintain compatibility with the existing storage access implementation.

Support modern Android storage restrictions.

Use the appropriate filesystem APIs or Storage Access Framework document operations.

Requirements:

- Handle permission denial.
- Handle unavailable paths.
- Handle read-only directories.
- Handle failed transfers.
- Handle insufficient storage.
- Handle inaccessible source and destination items.

Do not require root access.

Do not bypass Android security restrictions.

==================================================
15. UI REQUIREMENTS

Preserve the existing AArchiver design.

Color palette:

Background: #0F1115
Card: #1A1D23
Border: #2A2E36
Accent: #0D9488
Primary Text: #F1F5F9
Secondary Text: #94A3B8

Design requirements:

- Compact contextual toolbar.
- Clear selection indicators.
- Professional confirmation dialogs.
- Clean progress interface.
- Consistent icons.
- No oversized controls.
- No excessive gradients.
- No unnecessary UI redesign.

==================================================
16. ARCHITECTURE

Create reusable modules where appropriate.

Suggested classes:

FileOperationManager
FileClipboardManager
FileCopyManager
FileMoveManager
FileDeleteManager
FileRenameManager
FileShareManager
FileConflictManager
OperationProgressManager
SelectionManager

Reuse existing Phase 1 classes where possible.

Do not duplicate existing functionality unnecessarily.

==================================================
17. GITHUB ACTIONS BUILD REQUIREMENTS

MANDATORY:

All APK builds must run through GitHub Actions.

Continue using the existing GitHub repository and workflow.

Do not replace the existing project with a new repository.

Do not require Android Studio or local Android SDK installation.

Preserve:

- Gradle Wrapper.
- Existing Gradle configuration.
- Existing GitHub Actions workflow.

Build using:

./gradlew assembleDebug

Expected output:

app/build/outputs/apk/debug/app-debug.apk

Upload the generated APK as a GitHub Actions artifact.

Trigger builds on:

- Push.
- Pull request.
- Manual workflow_dispatch.

Do not remove a working workflow unnecessarily.

==================================================
18. TESTING REQUIREMENTS

Test the following:

1. Copy one file.
2. Copy multiple files.
3. Copy a folder.
4. Copy multiple folders.
5. Paste into another directory.
6. Cut and Paste.
7. Move folders.
8. Delete files.
9. Delete folders recursively.
10. Rename files.
11. Rename folders.
12. Share one file.
13. Share multiple files.
14. Handle filename conflicts.
15. Cancel operations.
16. Handle insufficient storage.
17. Handle inaccessible files.
18. Verify clipboard behavior.
19. Verify multi-selection behavior.
20. Verify that Phase 1 features still work.

Do not claim testing that was not actually performed.

==================================================
19. PHASE 2 RESTRICTIONS

Do not implement:

- ZIP compression.
- 7Z compression.
- TAR compression.
- RAR extraction.
- Archive preview.
- Archive password protection.
- Archive browser.

These belong to Phase 3 and Phase 4.

Do not introduce archive libraries yet.

==================================================
20. DELIVERY

Modify the existing GitHub repository.

Deliver the complete updated source code.

Ensure all project files remain present.

Ensure the project builds successfully through GitHub Actions.

Provide the resulting APK as a downloadable GitHub Actions artifact.

Report:

- Implemented features.
- Files modified.
- Build result.
- Any known limitations.

FINAL OBJECTIVE:

Complete Phase 2 of AArchiver with reliable copy, cut, paste, move, delete, rename, share, properties, multi-selection, clipboard management, conflict handling, and operation progress.

Preserve all Phase 1 functionality and prepare the application for Phase 3 archive engine integration.


AARCHIVER — PHASE 3

ARCHIVE ENGINE DEVELOPMENT

You are continuing the existing AArchiver Android project.

Your task is to implement PHASE 3 ONLY: ARCHIVE ENGINE.

IMPORTANT:

Continue the existing Phase 1 and Phase 2 project.

Do not create a new Android project.

Do not change the package name.

Do not remove existing functionality.

Do not redesign the entire application.

First inspect the existing source code, architecture, dependencies, and file operation managers.

Implement the archive engine as a modular component that integrates with the existing FileOperationManager and OperationProgressManager.

==================================================

1. PROJECT IDENTITY
   ==================================================

Application: AArchiver

Package:
com.aarchiver.ar

Developer:
ARDY LASRO GANDA SIHOMBING

GitHub:
ArdyProject

Language: Java

UI: Native Android XML

Build: Gradle

Build Environment: GitHub Actions

==================================================
2. ARCHIVE ENGINE ARCHITECTURE

Create a modular archive processing engine.

Suggested components:

ArchiveManager
ArchiveCompressor
ArchiveExtractor
ArchiveFormatDetector
ArchivePasswordManager
ArchiveProgressManager
ArchiveConflictManager
ArchiveValidator

Use suitable established libraries.

Evaluate:

- Java ZIP APIs.
- Apache Commons Compress.
- A suitable 7z implementation.
- A suitable RAR extraction implementation.

Check library maintenance, Android compatibility, licensing, encryption support, and APK size impact before integration.

Do not invent unsupported APIs.

Do not claim a format is supported unless its implementation actually works.

==================================================
3. SUPPORTED ARCHIVE FORMATS

Implement support for as many of these formats as practical:

ZIP
7Z
TAR
TAR.GZ
TGZ
GZIP
BZIP2
XZ
RAR

Separate compression and extraction capabilities.

RAR extraction is a priority.

Do not implement RAR creation unless a legally usable and technically compatible implementation is available.

Provide clear unsupported-format messages.

==================================================
4. ARCHIVE CREATION

Implement archive creation from the existing file manager.

Users must be able to select one or multiple files and folders.

When the user selects Compress, display an archive creation interface.

Required fields:

- Archive filename.
- Archive format.
- Destination folder.
- Compression level.
- Password, if supported.
- Confirm button.
- Cancel button.

Supported output formats:

- ZIP.
- 7Z.
- TAR.
- TAR.GZ.
- GZIP.
- BZIP2.
- XZ.

Only display formats that have actual working implementations.

Requirements:

- Preserve directory structure.
- Preserve filenames.
- Support nested directories.
- Support large files.
- Handle empty folders.
- Handle duplicate entries.
- Handle invalid filenames.
- Handle insufficient storage.
- Handle source read errors.

Do not block the main UI thread.

==================================================
5. COMPRESSION LEVEL

Provide compression level settings where supported:

- Store / No Compression.
- Fast.
- Normal.
- Maximum.

Map these settings to actual library compression parameters.

Do not display settings that are ignored by the selected format.

Explain when a format does not support a particular compression setting.

==================================================
6. PASSWORD PROTECTION

Implement optional archive passwords.

Requirements:

- Password input.
- Password confirmation.
- Show/hide password.
- Password-protected archive creation.
- Encrypted archive extraction.
- Incorrect password handling.

Important:

Do not assume every archive format supports password encryption.

ZIP:

Use a library that explicitly supports encrypted ZIP creation and extraction.

7Z:

Use a compatible implementation that supports the selected encryption method.

TAR:

TAR itself does not provide native password encryption.

If encrypted TAR output is offered, use an explicitly supported outer encryption/compression container and clearly explain its format.

GZIP, BZIP2, and XZ must not display a native password option.

Never create a fake password-protection feature.

Never store user passwords in persistent preferences or logs.

==================================================
7. ARCHIVE EXTRACTION

Implement:

- Extract Here.
- Extract To.
- Extract to New Folder.

Requirements:

- Support all implemented archive formats.
- Support encrypted archives where supported.
- Prompt for password when needed.
- Handle incorrect passwords.
- Handle corrupted archives.
- Handle incomplete archives.
- Handle unsupported compression methods.
- Handle insufficient storage.
- Preserve folder structure.
- Preserve file names.

Integrate with the existing FileOperationManager.

==================================================
8. FILE CONFLICT HANDLING

Reuse the Phase 2 FileConflictManager.

When extraction encounters an existing filename, provide:

1. Replace.
2. Skip.
3. Rename Automatically.
4. Cancel.

For multiple conflicts, allow applying the chosen action to subsequent conflicts where practical.

Never overwrite user files silently.

==================================================
9. ARCHIVE VALIDATION

Implement archive integrity checks where supported.

Provide a Test Archive operation.

The engine should detect:

- Corrupted archives.
- Invalid headers.
- Unsupported methods.
- Truncated data.
- Incorrect passwords.
- Extraction errors.

Display meaningful error messages.

Do not report an archive as valid if integrity verification failed or was not performed.

==================================================
10. OPERATION PROGRESS

Reuse the existing Phase 2 OperationProgressManager.

Display:

- Current operation.
- Archive filename.
- Current entry.
- Destination directory.
- Progress bar.
- Percentage when determinable.
- Processed bytes.
- Total bytes where available.
- Cancel button.

Requirements:

- Background execution.
- Responsive interface.
- Actual progress reporting.
- Safe cancellation.
- Resource cleanup.
- Error reporting.

Integrate with Keep Screen On when the existing setting is enabled.

Automatically release the screen-awake flag after completion, failure, or cancellation.

Do not use fake progress.

==================================================
11. ARCHIVE SAFETY

This section is mandatory.

Prevent Zip Slip and path traversal attacks.

Before extracting any archive entry:

- Normalize the destination path.
- Verify the resolved output path remains inside the selected extraction directory.
- Reject entries attempting to escape the destination.
- Handle absolute paths safely.
- Handle ../ path traversal.
- Handle symbolic links safely.
- Prevent unexpected overwrites.

Do not blindly trust archive entry filenames.

Avoid excessive memory allocation.

Avoid extracting extremely large files without checking available storage.

Handle suspicious archives safely.

==================================================
12. LARGE FILE SUPPORT

Support large archives and files.

Requirements:

- Use streaming I/O.
- Avoid loading entire archives into memory.
- Use buffered streams.
- Close resources properly.
- Handle interruption.
- Handle storage limitations.
- Provide meaningful errors.

Do not assume the device has unlimited RAM.

==================================================
13. UI INTEGRATION

Preserve the existing AArchiver design.

When one or multiple files are selected, expose the Compress action.

When a supported archive is selected, expose:

- Extract Here.
- Extract To.
- Extract to New Folder.
- Test Archive.
- Properties.

Create professional interfaces for:

- Compression settings.
- Password input.
- Extraction destination.
- Extraction progress.
- Compression progress.
- Archive errors.

Use the existing color palette:

Background: #0F1115
Card: #1A1D23
Border: #2A2E36
Accent: #0D9488
Primary Text: #F1F5F9
Secondary Text: #94A3B8

Do not redesign the entire application.

==================================================
14. APK SIZE OPTIMIZATION

The target APK size remains below 10 MB if technically achievable.

This is an important requirement.

Before adding each archive dependency:

- Evaluate its size.
- Avoid duplicate libraries.
- Avoid unnecessary native binaries.
- Avoid bundling unused architectures.
- Enable R8 where safe.
- Enable resource shrinking.
- Inspect dependency trees.

Do not sacrifice archive compatibility or data integrity merely to achieve the size target.

Report the actual resulting APK size.

If the target cannot be achieved, explain which dependencies contribute most to the size and recommend practical optimizations.

==================================================
15. GITHUB ACTIONS BUILD

MANDATORY:

All APK builds must run through GitHub Actions.

Continue using the existing repository and workflow.

Do not create a new project.

Preserve Gradle Wrapper and workflow configuration.

Build using:

./gradlew assembleDebug

Expected APK:

app/build/outputs/apk/debug/app-debug.apk

Upload the APK as a GitHub Actions artifact.

Trigger on push, pull request, and manual workflow dispatch.

Resolve all compilation errors before delivery.

==================================================
16. TESTING REQUIREMENTS

Test actual operations using real archive files.

Required tests:

1. Create ZIP.
2. Extract ZIP.
3. Create password-protected ZIP.
4. Extract password-protected ZIP.
5. Test incorrect ZIP password.
6. Create 7Z.
7. Extract 7Z.
8. Create TAR.
9. Extract TAR.
10. Create TAR.GZ.
11. Extract TAR.GZ.
12. Extract RAR.
13. Extract GZIP.
14. Extract BZIP2.
15. Extract XZ.
16. Test corrupted archive.
17. Test filename conflicts.
18. Test large files.
19. Test nested folders.
20. Test cancellation.
21. Test insufficient storage.
22. Test path traversal protection.
23. Verify existing Phase 1 and Phase 2 functionality.

Do not claim support or successful tests that were not performed.

If a format cannot be implemented or tested, report it honestly.

==================================================
17. PHASE 3 RESTRICTIONS

Do not implement the full Archive Browser interface yet.

Do not implement archive internal navigation or selective extraction from inside the archive.

Those belong to Phase 4.

Do not implement the complete recursive search engine.

That belongs to Phase 5.

==================================================
18. DELIVERY

Modify the existing GitHub repository.

Provide the complete updated source code.

Include all required dependency configurations.

Ensure the project builds through GitHub Actions.

Upload the resulting APK as a GitHub Actions artifact.

Report:

- Implemented archive formats.
- Compression capabilities.
- Extraction capabilities.
- Password capabilities.
- Libraries used and their licenses.
- Actual APK size.
- Build result.
- Known limitations.

FINAL OBJECTIVE:

Deliver a fully functional modular archive engine for AArchiver, supporting archive creation, extraction, optional encryption where supported, integrity testing, progress reporting, conflict management, and safe archive extraction.

Preserve all existing Phase 1 and Phase 2 functionality.






AARCHIVER — PHASE 4

ARCHIVE BROWSER / ARCHIVE PREVIEW

You are continuing the existing AArchiver Android project.

Implement PHASE 4 ONLY: ARCHIVE BROWSER.

IMPORTANT:
Continue the existing Phase 1, Phase 2, and Phase 3 implementation.

Do not create a new project.
Do not change the package name.
Do not remove existing functionality.
Do not redesign the entire application.
Do not replace the existing archive engine with a new one.

First inspect the current project architecture and reuse the existing ArchiveManager, ArchiveExtractor, ArchiveFormatDetector, ArchivePasswordManager, FileOperationManager, and related components.

==================================================

1. PROJECT IDENTITY
   ==================================================

Application: AArchiver

Package:
com.aarchiver.ar

Developer:
ARDY LASRO GANDA SIHOMBING

GitHub:
ArdyProject

Language: Java

UI: Native Android XML

Build: Gradle

Build Environment: GitHub Actions

==================================================
2. MAIN OBJECTIVE

Create an Archive Browser that allows users to inspect archive contents without extracting the entire archive.

When a user taps a supported archive in the main file manager:

Open the Archive Browser screen.

Do not automatically extract the archive.

Display its internal directory structure and file entries.

Users must be able to navigate folders, select entries, inspect properties, and extract selected entries.

==================================================
3. ARCHIVE FORMAT COMPATIBILITY

Reuse the actual format capabilities implemented in Phase 3.

Support archive browsing for every format whose library allows reliable entry listing and navigation.

Potential formats:

ZIP
7Z
TAR
TAR.GZ
TGZ
GZIP
BZIP2
XZ
RAR

Important:

Do not claim that every format supports browsing.

Some stream-based formats such as GZIP, BZIP2, and XZ may contain only one compressed stream rather than a multi-entry archive.

For these formats, display an appropriate single-file archive view when possible.

If the engine cannot list entries for a format, explain the limitation clearly.

Do not break existing compression or extraction functionality.

==================================================
4. ARCHIVE BROWSER UI

Create a professional archive browsing interface.

Header:

- Back button.
- Archive filename.
- Archive format indicator.
- More menu.

Information section:

- Archive size.
- Total entries.
- Total folders.
- Total files.
- Compressed size where available.
- Uncompressed size where available.

Navigation:

- Internal archive breadcrumb.
- Current internal path.
- Back navigation to parent folder.
- Root navigation.

File list:

- Folder icons.
- File-type icons.
- Filename.
- File extension.
- Uncompressed size where available.
- Compressed size where available.
- Modified date where available.

Use the existing AArchiver design system.

Background: #0F1115
Card: #1A1D23
Border: #2A2E36
Accent: #0D9488
Primary Text: #F1F5F9
Secondary Text: #94A3B8

Keep the interface compact and readable on small Android screens.

==================================================
5. INTERNAL FOLDER NAVIGATION

Implement archive directory navigation.

Requirements:

- Tap folder to enter.
- Back button returns to parent archive folder.
- Breadcrumb allows navigation to ancestor folders.
- Root breadcrumb returns to archive root.
- Preserve current browsing path when opening properties and returning.
- Handle empty directories.
- Handle deeply nested directory structures.
- Sort folders before files by default.

Never extract files just to display folder contents.

==================================================
6. FILE SELECTION

Implement multi-selection inside archives.

Interaction:

- Long press an entry to enter selection mode.
- Tap other entries to select or deselect them.
- Display selected item count.
- Select All.
- Deselect All.
- Support selecting both files and folders.

Selection toolbar:

- Extract.
- Copy to external storage.
- Share, where supported.
- More actions.
- Cancel selection.

Ensure selections remain valid when navigating only where intended.

Do not silently discard a user's selection.

==================================================
7. SELECTIVE EXTRACTION

This is a critical feature.

Users must be able to extract:

- One file.
- Multiple selected files.
- One folder.
- Multiple selected folders.
- All contents of the current internal folder.
- All archive contents.

Provide destination options:

- Extract Here.
- Extract To.
- Extract to New Folder.

Use the existing Phase 3 ArchiveExtractor.

Requirements:

- Extract only selected entries.
- Preserve relative directory structure.
- Do not extract unrelated archive entries.
- Handle nested folders recursively.
- Handle filename conflicts.
- Handle encrypted archives.
- Handle incorrect passwords.
- Handle corrupted entries.
- Support cancellation.
- Report partial failures.

Do not extract everything into a temporary directory just to simulate selective extraction.

Use the archive library's entry-reading capabilities.

==================================================
8. PASSWORD-PROTECTED ARCHIVES

When opening an encrypted archive:

- Prompt for password when required.
- Provide show/hide password.
- Allow retry after incorrect password.
- Provide Cancel.
- Do not crash or close the application after an incorrect password.
- Keep the archive browser state when possible.

Do not store passwords persistently.

Do not log passwords.

Reuse the Phase 3 password manager.

==================================================
9. ENTRY PROPERTIES

When users select Properties for an archive entry, display:

- Filename.
- Full internal path.
- File extension.
- Entry type.
- Uncompressed size.
- Compressed size, if available.
- Compression ratio, if calculable.
- Modified date, if available.
- Encryption status, if available.
- CRC/checksum, if available.
- Archive filename.

For folders, display:

- Folder path.
- Number of contained files.
- Number of contained folders.
- Total uncompressed size when reliably calculable.

Do not calculate expensive folder statistics on the UI thread.

Clearly indicate unavailable metadata.

==================================================
10. OPEN AND PREVIEW ENTRIES

Allow users to explicitly open supported entries.

Examples:

- Text files: open using a text viewer if implemented.
- Images: open using a compatible image viewer.
- Audio/video: share or open using Android compatible applications.
- Other file types: extract to a temporary or user-selected location before opening through Android intents.

Important:

Never pretend that an archive entry is already a normal filesystem file.

Use safe temporary storage where needed.

Clean up temporary files according to a safe lifecycle.

Use FileProvider or an equivalent content URI mechanism.

Do not expose private filesystem paths.

==================================================
11. SEARCH INSIDE ARCHIVE

Add archive-local search.

Search:

- Filename.
- Extension.
- Folder path.

Requirements:

- Search current archive only.
- Include nested folders.
- Display full internal paths in search results.
- Allow opening the containing folder.
- Allow selecting search results.
- Allow selective extraction from search results.

Search must not require full archive extraction.

If a format cannot support efficient random-access searching, implement an appropriate indexed or streaming strategy and explain its performance limitations.

Do not load all file contents into RAM.

==================================================
12. ARCHIVE OPERATIONS MENU

Archive Browser More menu should include:

- Extract All.
- Extract Current Folder.
- Test Archive.
- Archive Properties.
- Refresh or Reopen.
- Close Archive.

Only show operations that are actually supported.

Do not duplicate or break Phase 3 archive operations.

==================================================
13. ARCHIVE SAFETY

Reuse Phase 3 archive extraction security.

Mandatory:

- Prevent Zip Slip.
- Normalize internal paths.
- Reject path traversal.
- Prevent absolute path extraction.
- Prevent output outside selected destination.
- Handle malicious entry names.
- Handle symbolic links safely.
- Avoid unexpected overwrites.
- Avoid excessive memory allocation.

Every selective extraction operation must use the same security validation as full extraction.

Never trust archive entry paths.

==================================================
14. PERFORMANCE

Archive browsing must be optimized for Android devices with limited RAM.

Requirements:

- Avoid loading archive contents into memory all at once.
- Use lazy loading or pagination for large entry lists.
- Use RecyclerView.
- Use background threads for archive scanning.
- Avoid blocking the main thread.
- Cache lightweight entry metadata where appropriate.
- Release archive handles and streams properly.
- Handle very large archives.
- Handle thousands of entries.
- Preserve responsive scrolling.
- Avoid rescanning the archive unnecessarily.

Do not keep large byte arrays in memory.

==================================================
15. ANDROID UI AND NAVIGATION

Integrate Archive Browser into the existing file manager.

Expected behavior:

Main file manager:
Tap supported archive → Archive Browser.

Archive Browser:
Tap folder → enter folder.
Tap file → show contextual actions or explicit preview action.
Long press → selection mode.
Back → parent archive folder.
Back at archive root → return to main file manager.

Preserve existing application navigation.

==================================================
16. GITHUB ACTIONS BUILD

MANDATORY:

Continue using the existing GitHub repository and workflow.

Do not create a new project.

Do not remove the Gradle Wrapper.

Build through GitHub Actions.

Command:

./gradlew assembleDebug

Expected APK:

app/build/outputs/apk/debug/app-debug.apk

Upload the APK as a GitHub Actions artifact.

Workflow must continue supporting:

- Push.
- Pull request.
- Manual workflow dispatch.

Resolve all compilation errors.

==================================================
17. TESTING REQUIREMENTS

Test with real archive files.

Required tests:

1. Open ZIP without extracting it.
2. Browse ZIP root.
3. Navigate nested ZIP folders.
4. Navigate back using breadcrumbs.
5. Browse 7Z.
6. Browse TAR.
7. Browse TAR.GZ where supported.
8. Browse RAR where supported.
9. Handle GZIP/BZIP2/XZ single-stream formats.
10. Select one entry.
11. Select multiple entries.
12. Select all.
13. Extract one file.
14. Extract multiple files.
15. Extract one folder.
16. Extract nested folders.
17. Extract current folder.
18. Extract entire archive.
19. Handle encrypted archives.
20. Handle incorrect passwords.
21. Test archive-local search.
22. Open entry properties.
23. Open or share supported file types.
24. Handle corrupted archives.
25. Handle thousands of entries.
26. Test cancellation.
27. Verify path traversal protection.
28. Verify Phase 1 functionality.
29. Verify Phase 2 functionality.
30. Verify Phase 3 functionality.

Do not claim tests passed if they were not performed.

==================================================
18. APK SIZE OPTIMIZATION

Maintain the existing target of below 10 MB if feasible.

Do not add redundant libraries.

Reuse Phase 3 dependencies.

Inspect dependency size.

Use R8 and resource shrinking where safe.

Report the actual APK size.

Do not sacrifice archive integrity or format support just to meet the size target.

==================================================
19. PHASE 4 RESTRICTIONS

Do not implement a complete media viewer.

Do not implement a full document editor.

Do not redesign the main file manager.

Do not rewrite Phase 1, Phase 2, or Phase 3.

Do not implement the full device-wide search engine.

That belongs to Phase 5.

==================================================
20. DELIVERY

Modify the existing GitHub repository.

Provide complete updated source code.

Keep the project modular.

Ensure GitHub Actions builds successfully.

Upload the APK as an artifact.

Report:

- Supported archive browsing formats.
- Selective extraction capabilities.
- Password handling.
- Search capabilities.
- Large archive performance.
- Libraries reused.
- Actual APK size.
- Build result.
- Known limitations.

FINAL OBJECTIVE:

Deliver a reliable Archive Browser for AArchiver that can inspect archive contents without full extraction, navigate internal folders, search entries, select individual files or folders, and extract only the selected content safely.

Preserve all existing Phase 1, Phase 2, and Phase 3 functionality.









AARCHIVER — PHASE 5

ADVANCED SEARCH & SORTING ENGINE

You are continuing the existing AArchiver Android project.

Implement PHASE 5 ONLY: ADVANCED SEARCH AND SORTING.

IMPORTANT:

Continue the existing Phase 1, Phase 2, Phase 3, and Phase 4 implementation.

Do not create a new Android project.
Do not change the package name.
Do not remove existing features.
Do not redesign the entire application.
Do not replace the existing file manager or archive engine.

First inspect the existing project architecture and reuse existing file management, archive browsing, archive extraction, and UI components.

==================================================

1. PROJECT IDENTITY
   ==================================================

Application: AArchiver

Package:
com.aarchiver.ar

Developer:
ARDY LASRO GANDA SIHOMBING

GitHub:
ArdyProject

Language: Java

UI: Native Android XML

Build: Gradle

Build Environment: GitHub Actions

==================================================
2. MAIN OBJECTIVE

Build a powerful and efficient search engine for AArchiver.

Users must be able to search for files and folders in:

- Current directory.
- Any selected directory.
- Shared internal storage.
- Nested directories.
- Supported archive contents.

Search must work without root access.

Respect Android storage permissions and scoped storage restrictions.

Do not claim access to directories that Android does not allow the application to read.

==================================================
3. SEARCH INTERFACE

Create a professional search interface.

Required elements:

- Search input.
- Clear button.
- Search scope selector.
- Filter button.
- Sort button.
- Search progress indicator.
- Result count.
- Empty state.
- No permission state.
- Search error state.

Search scopes:

1. Current Folder.
2. Selected Folder.
3. Entire Accessible Internal Storage.
4. Current Archive.
5. Selected Archive, where supported.

Search should begin after user input, with a short debounce to avoid excessive scanning.

Support manual search submission.

Do not freeze the UI during searches.

==================================================
4. FILE AND FOLDER SEARCH

Search by:

- Full filename.
- Partial filename.
- Folder name.
- File extension.
- Relative path.

Support case-insensitive matching.

Support filenames containing spaces and non-English characters.

Allow exact-match search as an optional mode.

Examples:

- index.php
- download
- backup.zip
- .jpg
- project/assets
- document.pdf

Search must return both files and folders.

==================================================
5. RECURSIVE STORAGE SEARCH

Implement recursive search for all accessible internal storage directories.

Requirements:

- Traverse nested folders.
- Avoid infinite directory recursion.
- Handle inaccessible folders.
- Handle symbolic links safely.
- Avoid duplicate results.
- Handle deleted or renamed files during search.
- Allow cancellation.
- Provide actual search progress where determinable.

Use background execution.

Do not recursively scan inaccessible Android private application directories.

Do not require root.

Support Android storage permission models.

Use Storage Access Framework when necessary.

If Android permissions prevent scanning part of the storage, report the limitation rather than silently pretending the search is complete.

==================================================
6. ARCHIVE CONTENT SEARCH

Integrate with the Phase 4 Archive Browser.

Allow searching inside supported archives without extracting their entire contents.

Search:

- Internal filenames.
- Folder names.
- Extensions.
- Internal paths.

Support archive-local results.

When an archive result is selected:

- Open the corresponding archive.
- Navigate to the entry's parent folder.
- Highlight the matching entry.
- Allow selective extraction.

For archive formats without efficient random access, use an appropriate streaming or indexed approach.

Do not load entire archives into RAM.

Do not claim support for archive formats whose libraries cannot list or search entries.

==================================================
7. SEARCH FILTERS

Provide filter categories:

- All Files.
- Folders.
- Images.
- Videos.
- Audio.
- Documents.
- Archives.
- APK Files.
- Code Files.
- Other Files.

Support extension-based filtering.

Include useful extension groups, for example:

Images:
jpg, jpeg, png, gif, webp, bmp, svg

Videos:
mp4, mkv, avi, mov, webm

Audio:
mp3, wav, flac, ogg, m4a, aac

Documents:
pdf, doc, docx, xls, xlsx, ppt, pptx, txt, md

Archives:
zip, 7z, rar, tar, gz, bz2, xz, tgz

Android:
apk, apks, xapk

Code:
php, html, css, js, java, xml, json, py, c, cpp

Allow multiple filter selection where appropriate.

Do not rely exclusively on MIME type because some files have incorrect or missing MIME metadata.

Use extension and file metadata together.

==================================================
8. ADVANCED FILTERS

Implement optional filters:

File size:

- Any size.
- Less than 1 MB.
- 1 MB to 10 MB.
- 10 MB to 100 MB.
- 100 MB to 1 GB.
- Greater than 1 GB.
- Custom range where practical.

Modified date:

- Any date.
- Today.
- Last 7 days.
- Last 30 days.
- Custom date range where practical.

Additional options:

- Files only.
- Folders only.
- Hidden files.
- Include or exclude selected directories.

==================================================
9. SEARCH RESULT UI

Display results in a professional list.

Each result should show:

- File or folder icon.
- Name.
- Extension or category.
- Size where applicable.
- Modified date.
- Parent directory.
- Archive indicator for archive entries.

Allow users to:

- Open containing folder.
- Open file explicitly.
- Show properties.
- Rename.
- Delete.
- Copy.
- Move.
- Share.
- Select multiple results.
- Extract archive entries where supported.

Reuse Phase 2 file operation managers.

For archive entries, reuse Phase 4 selective extraction.

Do not attempt ordinary filesystem operations directly on virtual archive entries.

==================================================
10. SEARCH SORTING

Provide sorting by:

- Name A-Z.
- Name Z-A.
- Largest first.
- Smallest first.
- Newest first.
- Oldest first.
- Extension.
- File type.

Provide a folders-first option where appropriate.

Maintain the chosen sorting configuration while the user remains in the search screen.

==================================================
11. SEARCH PERFORMANCE

Optimize for Android devices with limited RAM and CPU resources.

Requirements:

- Background scanning.
- RecyclerView.
- Incremental result display.
- Debounced input.
- Efficient filename matching.
- Avoid unnecessary metadata queries.
- Avoid retaining large result objects in memory.
- Support large directories.
- Support cancellation.
- Avoid duplicate scanning.
- Avoid excessive battery usage.

Use pagination or incremental loading for large result sets.

Do not block the main thread.

Do not use excessive parallel threads.

==================================================
12. SEARCH HISTORY

Implement optional recent search history.

Requirements:

- Save recent search terms.
- Allow clearing individual history entries.
- Allow clearing all history.
- Do not store sensitive file contents.
- Provide an option to disable search history.

Use lightweight local storage.

Do not store file contents in search history.

==================================================
13. SEARCH RESULT SELECTION

Support multi-selection in search results.

Requirements:

- Long press to enter selection mode.
- Tap to select or deselect.
- Selected item count.
- Select All visible results.
- Deselect All.
- Copy.
- Move.
- Delete.
- Share.
- Properties.

Handle operations on files from different directories safely.

Prevent invalid move operations and accidental overwrites.

Reuse Phase 2 conflict handling.

==================================================
14. MAIN FILE MANAGER SORTING

Improve sorting in the main file manager.

Options:

- Name A-Z.
- Name Z-A.
- Largest first.
- Smallest first.
- Newest first.
- Oldest first.
- Extension.
- File type.

Add settings:

- Folders first.
- Show hidden files.
- Directories before files.
- Remember last sorting choice.

Persist sorting preferences.

Ensure sorting does not break breadcrumb navigation or file operations.

==================================================
15. ANDROID STORAGE COMPATIBILITY

Support modern Android storage behavior.

Requirements:

- No root.
- No unrestricted filesystem assumptions.
- Use supported storage APIs.
- Handle permission denial.
- Handle revoked permissions.
- Handle SAF-selected directories.
- Handle inaccessible folders.
- Handle storage removal or unavailability.

Never bypass Android security restrictions.

==================================================
16. UI DESIGN

Preserve existing AArchiver design.

Background: #0F1115
Card: #1A1D23
Border: #2A2E36
Accent: #0D9488
Primary Text: #F1F5F9
Secondary Text: #94A3B8

Keep the UI compact, professional, and readable.

Do not redesign the entire application.

==================================================
17. GITHUB ACTIONS BUILD

MANDATORY:

Continue using the existing GitHub repository and workflow.

Do not create a new project.

Preserve Gradle Wrapper.

Build using:

./gradlew assembleDebug

Expected APK:

app/build/outputs/apk/debug/app-debug.apk

Upload the APK as a GitHub Actions artifact.

Workflow must support:

- Push.
- Pull request.
- Manual workflow dispatch.

Resolve all compilation errors.

==================================================
18. TESTING REQUIREMENTS

Test:

1. Search filename in current folder.
2. Search partial filename.
3. Search folders.
4. Search by extension.
5. Search entire accessible internal storage.
6. Search nested directories.
7. Search archive contents.
8. Search non-English filenames.
9. Search files with spaces.
10. Filter images.
11. Filter videos.
12. Filter audio.
13. Filter documents.
14. Filter archives.
15. Filter APK files.
16. Filter code files.
17. Filter by size.
18. Filter by modified date.
19. Sort by name.
20. Sort by size.
21. Sort by date.
22. Sort by extension.
23. Cancel ongoing search.
24. Handle permission denial.
25. Handle inaccessible directories.
26. Handle deleted files during scanning.
27. Handle duplicate filenames in different folders.
28. Search result file operations.
29. Archive entry selective extraction.
30. Test performance with large directories.
31. Verify Phase 1 functionality.
32. Verify Phase 2 functionality.
33. Verify Phase 3 functionality.
34. Verify Phase 4 functionality.

Do not claim tests passed if they were not performed.

==================================================
19. DELIVERY

Modify the existing GitHub repository.

Provide complete updated source code.

Keep the architecture modular.

Build through GitHub Actions.

Upload the APK as an artifact.

Report:

- Search scopes supported.
- Archive search capabilities.
- Available filters.
- Sorting options.
- Android storage limitations.
- Performance optimizations.
- Actual APK size.
- Build result.
- Known limitations.

FINAL OBJECTIVE:

Deliver a reliable advanced search and sorting system for AArchiver that can search files and folders recursively across accessible internal storage, filter and sort results, and search supported archive contents without extracting everything.

Preserve all Phase 1, Phase 2, Phase 3, and Phase 4 functionality.






AARCHIVER — PHASE 6

SETTINGS, ABOUT, DEVICE INFORMATION & KEEP SCREEN AWAKE

You are continuing the existing AArchiver Android project.

Implement PHASE 6 ONLY.

IMPORTANT:

Continue the existing Phase 1, Phase 2, Phase 3, Phase 4, and Phase 5 implementation.

Do not create a new project.
Do not change the package name.
Do not remove existing features.
Do not redesign the entire application.
Do not rewrite working modules unnecessarily.

First inspect the existing project architecture, settings, file operation managers, archive engine, search engine, and application navigation.

Reuse existing components whenever possible.

==================================================

1. PROJECT IDENTITY
   ==================================================

Application: AArchiver

Package:
com.aarchiver.ar

Developer:
ARDY LASRO GANDA SIHOMBING

GitHub:
ArdyProject

Language: Java

UI: Native Android XML

Build: Gradle

Build Environment: GitHub Actions

==================================================
2. SETTINGS MAIN SCREEN

Create a professional Settings screen.

Organize settings into categories:

GENERAL
FILE MANAGER
ARCHIVE
SEARCH
OPERATIONS
STORAGE
ABOUT

Use grouped settings cards or clean separated sections.

Every setting must work.

Do not create decorative switches that do nothing.

==================================================
3. GENERAL SETTINGS

Implement:

- Theme selection where supported.
- Language selection where translations exist.
- Confirm before deleting.
- Confirm before overwriting.
- Show operation notifications.
- Remember last opened directory.
- Remember last navigation state where practical.

If only dark theme is implemented, do not display nonfunctional theme choices.

Persist settings locally.

==================================================
4. FILE MANAGER SETTINGS

Implement:

- Show hidden files.
- Folders first.
- Default sorting method.
- Remember sorting choice.
- Default list/grid view if both layouts exist.
- Show file extensions.
- Show file size.
- Show modified date.

Changes must immediately affect the file manager where appropriate.

Do not break existing file navigation or sorting.

==================================================
5. ARCHIVE SETTINGS

Implement:

- Default archive format.
- Default compression level.
- Default extraction destination behavior.
- Ask before overwriting.
- Preserve directory structure.
- Automatically create extraction folder where selected.
- Show archive operation notifications.

Only offer formats and options that are actually implemented by Phase 3.

Do not expose unsupported compression or encryption options.

==================================================
6. SEARCH SETTINGS

Implement:

- Search history enabled/disabled.
- Clear search history.
- Default search scope.
- Include hidden files in search.
- Search archive contents where supported.
- Search behavior preferences.

Reuse Phase 5 search implementation.

Do not store file contents or passwords in search history.

==================================================
7. OPERATIONS SETTINGS

Implement:

- Confirm before deleting.
- Confirm before replacing.
- Background operation notifications where supported.
- Keep screen awake during long operations.
- Optional operation sound only if a real sound implementation exists.

Reuse Phase 2 and Phase 3 operation managers.

==================================================
8. KEEP SCREEN AWAKE — IMPORTANT

Implement a configurable Keep Screen Awake feature.

Purpose:

Prevent the device screen from turning off while long archive operations are running.

Required settings:

A. Keep screen awake during extraction.
B. Keep screen awake during compression.

Optional:

C. Keep screen awake during long file copy or move operations.

Default behavior:

Use sensible defaults and allow the user to change them.

Technical implementation:

Use Android Window FLAG_KEEP_SCREEN_ON or an appropriate lifecycle-safe mechanism for the visible operation screen.

If the application uses a background operation that must continue after the UI is no longer visible, evaluate an appropriate foreground service and notification design. Do not assume a window flag alone keeps background execution alive.

Requirements:

- Enable when an eligible operation starts.
- Keep active while the operation is running.
- Release automatically when completed.
- Release automatically when failed.
- Release automatically when cancelled.
- Release when the operation is terminated.
- Do not leave the flag enabled permanently.
- Do not create duplicate screen-awake locks.
- Handle multiple simultaneous or queued operations safely.

Important:

Use a centralized reference-counted or operation-state-based manager if multiple operations can overlap.

The feature must respect the individual extraction and compression settings.

Show the current setting state clearly.

==================================================
9. STORAGE SETTINGS

Display:

- Current accessible storage location.
- Permission status.
- Storage access method.
- Selected SAF directories if applicable.
- Reauthorize or select directory action where needed.

Allow users to review and update storage permissions through supported Android flows.

Do not claim unrestricted access to Android storage.

Do not require root.

==================================================
10. DEVICE INFORMATION

Create a Device Information screen.

Display information that Android makes available to the application.

DEVICE:

- Manufacturer.
- Brand.
- Model.
- Device name where accessible.
- Android version.
- Android SDK level.
- Build ID where accessible.

PROCESSOR:

- Supported CPU architecture / ABI.
- Available processor count.
- Processor information where accessible.

MEMORY:

- Total RAM.
- Available RAM.
- Used RAM, calculated from total and available RAM where meaningful.

STORAGE:

- Internal storage total.
- Used storage.
- Available storage.
- Display accessible storage information accurately.

DISPLAY:

- Screen resolution.
- Display density.
- Density DPI.

SYSTEM:

- Kernel version where accessible.
- App version.
- App version code.
- Package name.

Use Android APIs such as:

Build
Build.VERSION
ActivityManager.MemoryInfo
StatFs
DisplayMetrics
PackageManager

Only display values that can actually be retrieved.

If information is unavailable, display "Unavailable".

Do not invent CPU model information.

Do not require root.

Do not use restricted system files as the only source of device information.

Do not promise GPU temperature, battery health, or other restricted metrics unless a reliable permitted API exists.

==================================================
11. ABOUT AARCHIVER

Create a professional About screen.

Display:

Application name:
AArchiver

Developer:
ARDY LASRO GANDA SIHOMBING

GitHub:
ArdyProject

Package:
com.aarchiver.ar

App version:
Read dynamically from the installed application.

Version code:
Read dynamically from package metadata.

Include:

- App logo.
- Application description.
- Developer credit.
- GitHub repository link if the exact repository URL is configured.
- Open-source library acknowledgements.
- Licenses and third-party notices.
- Privacy information if implemented.

Do not invent a GitHub repository URL.

Do not claim that the app is open source unless its repository and license confirm it.

==================================================
12. THIRD-PARTY LICENSES

List the actual third-party libraries used by AArchiver.

Include:

- Library name.
- Version.
- License.
- Official project link where available.

Respect each dependency's license obligations.

Do not omit required notices.

Do not invent licenses.

==================================================
13. UI DESIGN

Preserve the existing AArchiver visual identity.

Background:
#0F1115

Card:
#1A1D23

Border:
#2A2E36

Accent:
#0D9488

Primary Text:
#F1F5F9

Secondary Text:
#94A3B8

Use:

- Clean section headers.
- Consistent icons.
- Compact settings rows.
- Proper switch controls.
- Clear descriptions.
- Readable typography.
- Consistent spacing.

Avoid neon effects, excessive gradients, and oversized cards.

Do not redesign the main file manager.

==================================================
14. PERSISTENCE AND SETTINGS ARCHITECTURE

Create a centralized settings manager.

Suggested classes:

AppSettingsManager
GeneralSettings
FileManagerSettings
ArchiveSettings
SearchSettings
OperationSettings
KeepScreenAwakeManager
DeviceInfoManager
AboutManager
LicenseManager

Use SharedPreferences or another lightweight local persistence solution where appropriate.

Requirements:

- Settings persist after application restart.
- Invalid stored values fall back to safe defaults.
- Changes are reflected in relevant screens.
- Do not store archive passwords.
- Do not store sensitive file contents.

Avoid duplicating settings across unrelated classes.

==================================================
15. TESTING REQUIREMENTS

Test:

1. Open Settings.
2. Change file manager settings.
3. Change default sorting.
4. Toggle hidden files.
5. Change archive defaults.
6. Change search settings.
7. Clear search history.
8. Toggle Keep Screen Awake for extraction.
9. Toggle Keep Screen Awake for compression.
10. Verify screen remains awake during extraction.
11. Verify screen remains awake during compression.
12. Verify screen-awake state releases after success.
13. Verify release after failure.
14. Verify release after cancellation.
15. Verify no persistent screen-awake state.
16. Test storage permission status.
17. Display device information.
18. Display actual app version and package.
19. Open About screen.
20. Verify third-party license information.
21. Verify settings persist after app restart.
22. Verify Phase 1 functionality.
23. Verify Phase 2 functionality.
24. Verify Phase 3 functionality.
25. Verify Phase 4 functionality.
26. Verify Phase 5 functionality.

Do not claim tests passed if they were not performed.

==================================================
16. GITHUB ACTIONS BUILD

MANDATORY:

Continue using the existing GitHub repository and workflow.

Do not create a new project.

Preserve the Gradle Wrapper.

Build using:

./gradlew assembleDebug

Expected APK:

app/build/outputs/apk/debug/app-debug.apk

Upload the APK as a GitHub Actions artifact.

Workflow must support:

- Push.
- Pull request.
- Manual workflow dispatch.

Resolve all compilation errors.

==================================================
17. DELIVERY

Modify the existing GitHub repository.

Provide complete updated source code.

Keep all modules modular.

Ensure all settings actually work.

Build through GitHub Actions.

Upload the resulting APK as an artifact.

Report:

- Implemented settings.
- Keep Screen Awake behavior.
- Device information fields available.
- Storage permission limitations.
- Third-party licenses.
- Actual APK size.
- Build result.
- Known limitations.

FINAL OBJECTIVE:

Deliver a complete Settings, About, Device Information, and Keep Screen Awake system for AArchiver.

All settings must be functional and persistent.

Keep Screen Awake must automatically release after every operation outcome.

Preserve all Phase 1 through Phase 5 functionality.


AARCHIVER — PHASE 7

FINAL OPTIMIZATION, STABILITY AUDIT & RELEASE PREPARATION

You are continuing the existing AArchiver Android project.

Implement PHASE 7: FINAL OPTIMIZATION AND RELEASE PREPARATION.

This is the final development and quality assurance phase.

IMPORTANT:

Do not create a new project.

Do not replace the existing project with a simplified implementation.

Do not remove working features.

Do not change the application package name.

Do not redesign the entire application.

Do not rewrite stable modules without a technical reason.

Your first task is to inspect the complete existing project and audit all implementations from Phase 1 through Phase 6.

The goal is to deliver a stable, optimized, tested, and release-ready AArchiver application.

==================================================

1. PROJECT IDENTITY
   ==================================================

Application:
AArchiver

Package:
com.aarchiver.ar

Developer:
ARDY LASRO GANDA SIHOMBING

GitHub:
ArdyProject

Language:
Java

UI:
Native Android XML

Build:
Gradle

Build environment:
GitHub Actions

==================================================
2. FULL PROJECT AUDIT

Audit all existing modules.

PHASE 1 — CORE FILE MANAGER

Verify:

- Shared internal storage access.
- File and folder listing.
- Directory navigation.
- Breadcrumb navigation.
- Storage information.
- RAM information.
- Create folder.
- Create empty file.
- File and folder selection.
- Sorting.

PHASE 2 — ADVANCED FILE OPERATIONS

Verify:

- Copy.
- Cut.
- Paste.
- Move.
- Rename.
- Delete.
- Share.
- Properties.
- Multi-selection.
- Conflict handling.
- Progress reporting.
- Cancellation.

PHASE 3 — ARCHIVE ENGINE

Verify:

- Archive creation.
- Archive extraction.
- Supported archive formats.
- Password protection.
- Compression levels.
- Archive validation.
- Conflict handling.
- Progress reporting.
- Cancellation.
- Extraction security.

PHASE 4 — ARCHIVE BROWSER

Verify:

- Open archive without full extraction.
- Browse internal folders.
- Browse entries.
- Multi-selection.
- Selective extraction.
- Archive properties.
- Archive-local navigation.
- Password handling.
- Internal entry preview where implemented.

PHASE 5 — SEARCH AND SORTING

Verify:

- Current folder search.
- Recursive storage search.
- Extension search.
- Folder search.
- Archive-local search.
- Search filters.
- Sorting.
- Search history.
- Search cancellation.

PHASE 6 — SETTINGS AND DEVICE INFORMATION

Verify:

- General settings.
- File manager settings.
- Archive settings.
- Search settings.
- Storage settings.
- About screen.
- Device information.
- Third-party licenses.
- Keep Screen Awake.

Do not merely inspect whether classes exist.

Verify that features are connected to the actual UI and perform real operations.

==================================================
3. BUG FIXING

Find and fix:

- Application crashes.
- Null pointer exceptions.
- Illegal state exceptions.
- File permission errors.
- Invalid path handling.
- Incorrect file sizes.
- Incorrect storage calculations.
- Incorrect archive metadata.
- Failed archive extraction.
- Incorrect password handling.
- UI freezes.
- Memory leaks.
- Resource leaks.
- Incorrect navigation.
- Duplicate search results.
- Broken selection state.
- Incorrect progress calculations.
- Operations that silently fail.
- Settings that do not persist.

Check Android lifecycle behavior.

Handle activity recreation and navigation safely.

Do not hide errors using empty catch blocks.

Log useful technical information without exposing passwords or sensitive user file contents.

==================================================
4. PERFORMANCE OPTIMIZATION

Optimize for Android devices with limited RAM and CPU resources.

Requirements:

- Background file operations.
- Background archive operations.
- Background search.
- Efficient RecyclerView adapters.
- ViewHolder reuse.
- Incremental result loading.
- Avoid unnecessary rescanning.
- Avoid unnecessary file metadata queries.
- Avoid loading large files into memory.
- Use buffered streaming.
- Close streams and archive handles.
- Avoid excessive parallel threads.
- Avoid unnecessary object allocations.
- Release resources after operations.
- Avoid blocking the main thread.

Do not introduce premature optimization that reduces reliability.

==================================================
5. MEMORY MANAGEMENT

Audit memory consumption.

Requirements:

- Avoid storing entire archives in RAM.
- Avoid storing large file byte arrays.
- Use streaming compression and extraction.
- Release temporary objects.
- Prevent activity and context leaks.
- Avoid retaining obsolete search results.
- Avoid retaining unnecessary archive handles.
- Handle low-memory conditions.
- Handle large directories.
- Handle archives containing thousands of entries.

Use Android memory diagnostics where appropriate.

Do not claim exact RAM usage improvements without measurements.

==================================================
6. APK SIZE OPTIMIZATION

The preferred target is an APK smaller than 10 MB if technically achievable.

Inspect:

- APK contents.
- Dependency tree.
- Duplicate dependencies.
- Unused libraries.
- Unused resources.
- Native libraries.
- Multiple CPU architectures.
- Debug-only dependencies.

Apply safe optimizations:

- R8 code shrinking.
- Resource shrinking.
- Remove unused resources.
- Remove unnecessary dependencies.
- Avoid duplicate libraries.
- Optimize resource files.
- Avoid unnecessary native binaries.

Preserve all required archive capabilities.

Do not remove useful archive formats just to reach the size target.

Report:

- Actual APK size.
- APK size before and after optimization if baseline exists.
- Largest dependencies.
- Native library size contribution.
- Remaining optimization opportunities.

Do not fabricate APK size measurements.

==================================================
7. SECURITY AUDIT

Perform a security review.

FILE OPERATIONS:

- Validate file paths.
- Prevent accidental overwrites.
- Handle permission failures.
- Avoid deleting source files before successful move completion.
- Prevent unsafe recursive operations.
- Handle symbolic links safely.

ARCHIVE OPERATIONS:

- Prevent Zip Slip.
- Prevent path traversal.
- Normalize extraction paths.
- Prevent extraction outside the selected destination.
- Avoid unsafe symbolic link extraction.
- Handle malformed archives.
- Handle corrupted entries.
- Avoid unbounded memory allocation.
- Check available storage where practical.

PASSWORDS:

- Never log archive passwords.
- Never store passwords persistently without explicit secure design.
- Clear temporary password references where practical.

ANDROID STORAGE:

- Respect scoped storage.
- Respect SAF permissions.
- Do not require root.
- Do not bypass Android permission restrictions.

==================================================
8. ANDROID COMPATIBILITY

Review:

- Minimum supported Android version.
- Target SDK.
- Runtime permissions.
- Scoped storage.
- SAF.
- FileProvider.
- Android notification permissions where needed.
- Foreground service requirements if implemented.
- Background execution restrictions.

Fix deprecated API usage where practical.

Do not increase minimum Android version without a strong technical reason.

Test on supported Android versions where actual devices or emulators are available.

Clearly report untested Android versions.

==================================================
9. UI AND UX FINAL POLISH

Preserve the existing AArchiver visual identity.

Background:
#0F1115

Card:
#1A1D23

Border:
#2A2E36

Accent:
#0D9488

Primary Text:
#F1F5F9

Secondary Text:
#94A3B8

Audit:

- Consistent margins.
- Consistent spacing.
- Icon alignment.
- Typography.
- Touch target sizes.
- Dialog behavior.
- Bottom sheets.
- Loading states.
- Empty states.
- Error messages.
- Progress screens.
- Selection toolbar.
- Navigation behavior.
- Small screen compatibility.

Avoid:

- Neon effects.
- Excessive gradients.
- Unnecessary animations.
- Oversized cards.
- Cluttered layouts.

Do not redesign working screens unnecessarily.

==================================================
10. FILE OPERATION RELIABILITY

Verify critical file operation behavior.

COPY:

- Preserve source files.
- Preserve folder structure.
- Handle large files.
- Handle nested folders.
- Handle conflicts.

MOVE:

- Never delete source data before destination data has been safely written.
- Verify destination success before source cleanup.
- Handle partial failure.

DELETE:

- Confirm destructive operations according to settings.
- Handle recursive deletion safely.
- Report partial failures.

RENAME:

- Validate names.
- Handle duplicate filenames.
- Preserve extensions by default.

SHARE:

- Use valid content URIs.
- Use FileProvider where necessary.
- Grant temporary read permissions.

==================================================
11. ARCHIVE ENGINE RELIABILITY

Test real archive operations.

Verify every format separately.

Distinguish:

- Compression support.
- Extraction support.
- Entry browsing support.
- Encryption support.

Do not claim universal support.

Verify:

- ZIP creation and extraction.
- Encrypted ZIP.
- 7Z creation and extraction where implemented.
- TAR.
- TAR.GZ.
- GZIP.
- BZIP2.
- XZ.
- RAR extraction where implemented.

Test:

- Empty folders.
- Unicode filenames.
- Large files.
- Nested directories.
- Corrupted archives.
- Incorrect passwords.
- Filename conflicts.
- Cancellation.
- Insufficient storage.
- Path traversal protection.

Document any unsupported capability honestly.

==================================================
12. KEEP SCREEN AWAKE AUDIT

Verify the Phase 6 implementation.

Test:

- Screen stays awake during enabled extraction.
- Screen stays awake during enabled compression.
- Screen returns to normal after success.
- Screen returns to normal after failure.
- Screen returns to normal after cancellation.
- No stale window flags or wake locks.
- Multiple operations do not incorrectly release another active operation's screen-awake state.

Respect the user's settings.

Do not keep the screen awake permanently.

==================================================
13. AUTOMATED TESTING

Add or improve unit tests and instrumentation tests where practical.

Test important components:

- Path validation.
- File conflict manager.
- File operation manager.
- Archive format detector.
- Archive extraction security.
- Search matching.
- Sorting.
- Settings persistence.
- Keep Screen Awake state management.

Add regression tests for fixed bugs.

Do not write tests that merely assert hardcoded success without exercising real logic.

==================================================
14. FINAL BUILD CONFIGURATION

Review:

- settings.gradle.
- Root build.gradle.
- app/build.gradle.
- gradle.properties.
- Gradle Wrapper.
- AndroidManifest.xml.
- ProGuard/R8 configuration.
- Resource shrinking.
- Dependency versions.

Ensure release and debug build configurations are valid.

Do not disable required features through incorrect R8 rules.

Do not remove required classes through overaggressive shrinking.

==================================================
15. GITHUB ACTIONS — FINAL BUILD

MANDATORY:

All APK builds must run through GitHub Actions.

Continue using the existing repository.

Do not require the user to build locally with Android Studio.

Maintain:

- Push trigger.
- Pull request trigger.
- Manual workflow dispatch.

Build debug APK using:

./gradlew assembleDebug

Also configure a release build if signing configuration is available.

Expected debug APK:

app/build/outputs/apk/debug/app-debug.apk

Expected release APK, if configured:

app/build/outputs/apk/release/app-release.apk

Upload available APKs as GitHub Actions artifacts.

Do not expose signing passwords or private keys.

Do not commit keystores or secrets into the repository.

If signing credentials are not configured, report that the release APK is unsigned or explain the required setup.

==================================================
16. RELEASE DOCUMENTATION

Create or update:

README.md

Include:

- Project overview.
- Application features.
- Supported archive formats.
- Android requirements.
- Build instructions.
- GitHub Actions instructions.
- Known limitations.
- Third-party libraries.
- License information where established.
- Developer credit.

Create a CHANGELOG.md documenting Phase 1 through Phase 7 changes.

Do not invent release history or claim unverified features.

==================================================
17. FINAL REGRESSION TEST

Run a complete regression test.

FILE MANAGER:

- Open storage.
- Navigate folders.
- Create folder.
- Create file.
- Rename.
- Delete.
- Properties.

FILE OPERATIONS:

- Copy.
- Cut.
- Paste.
- Move.
- Share.
- Multi-selection.
- Conflict handling.

ARCHIVES:

- Compress.
- Extract.
- Password handling.
- Archive testing.
- Selective extraction.
- Archive browsing.

SEARCH:

- Current folder.
- Recursive storage.
- Archive contents.
- Filters.
- Sorting.
- Cancellation.

SETTINGS:

- Persistent preferences.
- Device information.
- About screen.
- Keep Screen Awake.

BUILD:

- Debug build.
- Release build where signing is configured.
- GitHub Actions artifacts.

Do not claim a test passed unless it was actually executed.

If physical device testing is unavailable, distinguish automated tests from device tests.

==================================================
18. FINAL DELIVERY REPORT

Provide a final report containing:

1. Project build status.
2. Implemented features.
3. Fixed bugs.
4. Performance improvements.
5. Memory improvements.
6. Security audit findings.
7. Supported archive formats and exact capabilities.
8. Android compatibility.
9. Actual debug APK size.
10. Actual release APK size if generated.
11. GitHub Actions result.
12. Tests executed and their results.
13. Known limitations.
14. Remaining issues, if any.

Do not claim the application is fully release-ready if critical tests remain unverified.

==================================================
19. FINAL OBJECTIVE

Deliver AArchiver as a stable, optimized Android file manager and archive manager.

Preserve all functionality from Phase 1 through Phase 6.

Prioritize data integrity, reliable file operations, archive security, low memory usage, and compatibility with non-root Android devices.

The final project must build through GitHub Actions and provide downloadable APK artifacts.

Do not fabricate test results, performance measurements, APK sizes, or supported formats.





