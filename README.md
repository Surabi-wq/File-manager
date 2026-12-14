# Nexa Files

**Nexa Files** is a native Android file manager with a familiar, Material-based interface.

- Application ID: `com.surabi.nexafiles`
- Version: `1.0.0`
- Minimum Android: 8.0 (API 26)
- Target SDK: 35
- Language/UI: Kotlin + Jetpack Compose

## Current implementation

The first implementation milestone provides:

- SAF folder selection with persistable user-granted access.
- Folder navigation and breadcrumb navigation.
- Search within the currently opened directory.
- File-type icons and file-size labels.
- Opening files through Android's installed document handlers.
- Create folder, rename and delete, with confirmation before deletion.
- SAF-to-SAF copy and move for files and folders, with collision-safe destination names.
- File/folder properties: MIME type, size, modification time, read/write capability and document URI.
- A custom Nexa Files launcher icon.
- GitHub Actions build that publishes an artifact named `Nexa-Files` containing `Nexa-Files.apk`.

## Build

The workflow uses JDK 17 and Gradle 8.9:

```bash
gradle --no-daemon :app:assembleDebug
```

The CI artifact is an unsigned debug-build APK renamed for distribution. It is not a signed production release. A production release requires a securely supplied signing key.

## Access model and safety

Broad storage access is not silently granted. The initial file browser uses Android's Storage Access Framework, so users choose the directory tree the app may access. Access is limited by Android, the selected document provider, and the device's permissions.

## Planned milestones

The following are not yet implemented and must not be treated as available features:

1. Multi-select, copy/move, archive extraction/creation and storage analysis.
2. SD card/USB OTG refinements and advanced metadata/hidden-file support.
3. Optional root adapter with explicit user authorization and protected system-path warnings.
4. MTP/ADB integration with user-authorized device connections.
5. Authenticated FTP/SFTP/WebDAV clients and controlled local sharing.
6. Device/API-level QA, accessibility and performance testing.

Network, root, ADB and MTP UI entry points are not presented as working integrations until their respective engines are implemented and tested.
