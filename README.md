# Nexa Files

Nexa Files is a native Android file manager built with Kotlin and Jetpack Compose. Its design follows familiar Android file-management patterns while keeping advanced access behind explicit user actions.

- Application ID: `com.surabi.nexafiles`
- Version: `1.2.2`
- Minimum Android: 8.0 (API 26)
- Target SDK: 35
- UI: Kotlin + Jetpack Compose + Material 3

## Implemented capabilities

### Standard file management
- SAF tree selection with persistable user-granted access.
- Folder navigation, breadcrumb navigation, in-folder search and refresh.\n- Deep recursive filename search inside the user-selected SAF tree; with explicit Android All files access, search the primary shared internal-storage tree. The search is cancellable and bounded to 500 results, 50,000 folders and 80 levels, and reports inaccessible folders.
- Hidden dot-file visibility toggle (subject to what the selected document provider exposes).
- Multi-select, select visible items, copy, move and confirmed delete.
- Create folder, rename and file/folder properties.
- Image and video thumbnails; text, image and video preview; other formats open through Android handlers.
- Recent files and bookmarks.
- Internal storage capacity indicator and recursive analysis of the selected SAF tree.

### Archive
- Create ZIP archives from one or more selected files/folders entirely inside Nexa Files.
- Extract ZIP archives into the current selected directory entirely inside Nexa Files.
- ZIP extraction rejects absolute paths, traversal, malformed path segments and file/folder collisions; it uses collision-safe names and removes files/folders created by a failed extraction.\n- ZIP extraction is bounded to 20,000 entries, 512 MiB per file and 2 GiB total uncompressed data to reduce ZIP-bomb and resource-exhaustion risk.
- 7z, RAR, TAR and split-volume archive support are not implemented yet; this build must not be described as a full ZArchiver replacement.
- Extraction rejects absolute paths and parent-directory traversal entries and uses collision-safe names.

### Root explorer
- Optional root explorer using `su`; no root request is made until the user opens it.
- Browse root filesystem and inspect permission strings and sizes.
- Root create-folder, rename, copy and delete actions.
- Writes to protected system trees such as `/system`, `/data`, `/vendor`, `/apex`, `/proc` and `/sys` are blocked. Device policy, SELinux and the installed superuser manager still determine effective access.

### USB, OTG and MTP
- USB device detection through Android USB Host APIs.
- Direct MTP/PTP explorer for compatible still-image USB interfaces, with device authorization, storage selection, browsing, folder creation, upload, download and delete.
- USB mass-storage/OTG and Android phone MTP providers can also be opened through Android's system document-tree picker. Device support and cable/host capability vary.

### ADB
- Authenticated legacy ADB-over-TCP shell, using an app-generated RSA key and the target device's authorization prompt.
- ADB push/pull file transfer using chunked base64 over the authenticated shell stream.
- Requires ADB TCP/IP to be enabled on the target (commonly port 5555). Android 11+ Wireless Debugging QR/pairing transport and direct USB ADB transport are not implemented in this milestone.

### Network storage
- FTP client: browse, upload, download, create folder, rename and delete.
- SFTP client: browse, upload, download, create folder, rename and delete; server identity is checked against an imported `known_hosts` file.
- WebDAV client: browse, upload, download, create folder, rename and delete; HTTPS is required.
- Local FTP server: runs as a foreground service, exposes only a folder explicitly selected through SAF, and requires a username and a password of at least 10 characters.
- FTP is unencrypted. Use the FTP client/server only on a trusted network; prefer SFTP or HTTPS WebDAV where possible.

## Access and safety model

- Android 11+ all-files access is declared and can be explicitly granted by the user from the in-app Storage permissions entry, which opens the system's per-app permission page. The OS still excludes certain app-private and protected locations.
- When all-files access is not granted, standard browsing uses Android's Storage Access Framework and only the selected tree is exposed.
- Root explorer runs a real `su -c` identity check and uses the superuser manager's authorization prompt. Root requires a device already rooted with a working `su`; Nexa Files cannot root an unrooted phone. Root operations require approval and are still subject to SELinux and device policy. Nexa Files blocks destructive writes under protected system trees.
- MTP and USB access require explicit Android USB permission.
- ADB access requires explicit RSA authorization on the target device.
- Network servers and clients are user initiated. Local FTP server access is scoped to the chosen SAF directory and protected by login credentials.
- File operations can still fail when a document provider, remote server, USB device, root manager or Android policy denies the requested operation.

## Build and distribution

The GitHub Actions workflow uses JDK 17 and Gradle 8.9:

```bash
gradle --no-daemon :app:assembleDebug
```

CI uploads an artifact named `Nexa-Files` containing `Nexa-Files.apk`. This is a debug-signed test build renamed for distribution, not a production release signed with an owner-controlled release key. A production release requires a securely supplied signing key and device-level QA.

## Quality status and remaining validation

The repository CI verifies compilation and APK packaging. Physical-device QA is still required for USB/MTP device compatibility, root/SU variations, ADB target configurations, FTP passive-mode routing, SFTP host-key provisioning and WebDAV server interoperability. The application does not claim these device-dependent paths have been tested across every Android vendor or version.
