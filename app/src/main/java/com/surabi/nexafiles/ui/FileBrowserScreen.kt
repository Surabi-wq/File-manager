package com.surabi.nexafiles.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileBrowserScreen() {
    val context = LocalContext.current
    var root by remember { mutableStateOf<DocumentFile?>(null) }
    var current by remember { mutableStateOf<DocumentFile?>(null) }
    var path by remember { mutableStateOf(listOf<DocumentFile>()) }
    var refresh by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var showCreate by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<DocumentFile?>(null) }
    var renameValue by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<DocumentFile?>(null) }
    var propertyTarget by remember { mutableStateOf<DocumentFile?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var transferRequest by remember { mutableStateOf<Pair<DocumentFile, Boolean>?>(null) }
    var transferring by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val transferPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val request = transferRequest
        transferRequest = null
        if (uri != null && request != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
                val destination = DocumentFile.fromTreeUri(context, uri)
                if (destination == null || !destination.canWrite()) {
                    message = "The selected destination is not writable."
                } else {
                    transferring = true
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            runCatching {
                                val copied = copyDocument(context, request.first, destination)
                                if (request.second && !request.first.delete()) {
                                    "Copied successfully, but the original could not be deleted."
                                } else {
                                    if (request.second) "Move completed." else "Copy completed."
                                }
                            }.getOrElse { "Transfer failed: ${it.localizedMessage ?: "unknown error"}" }
                        }
                        transferring = false
                        refresh++
                        message = result
                    }
                }
            } catch (e: Exception) {
                message = "Could not access destination: ${e.localizedMessage}"
            }
        }
    }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
                val selected = DocumentFile.fromTreeUri(context, uri)
                root = selected
                current = selected
                path = listOfNotNull(selected)
                query = ""
                refresh++
            } catch (e: Exception) {
                message = "Folder access could not be saved: ${e.localizedMessage}"
            }
        }
    }

    BackHandler(enabled = path.size > 1) {
        path = path.dropLast(1)
        current = path.lastOrNull()
        query = ""
    }

    val files = remember(current, refresh, query) {
        current?.listFiles()?.filter { it.name.orEmpty().contains(query, ignoreCase = true) }
            ?.sortedWith(compareByDescending<DocumentFile> { it.isDirectory }.thenBy { it.name?.lowercase().orEmpty() })
            .orEmpty()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Nexa Files", fontWeight = FontWeight.Bold)
                        Text(current?.name ?: "Your files, organized", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                actions = {
                    IconButton(onClick = { folderPicker.launch(null) }) {
                        Icon(Icons.Default.FolderOpen, contentDescription = "Choose storage")
                    }
                    IconButton(onClick = { refresh++ }, enabled = current != null) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        floatingActionButton = {
            if (current != null) {
                FloatingActionButton(onClick = { showCreate = true }) {
                    Icon(Icons.Default.CreateNewFolder, contentDescription = "Create folder")
                }
            }
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(selected = true, onClick = { path = listOfNotNull(root); current = root; query = "" },
                    icon = { Icon(Icons.Default.Folder, contentDescription = null) }, label = { Text("Files") })
                NavigationBarItem(selected = false, onClick = { folderPicker.launch(null) },
                    icon = { Icon(Icons.Default.SdStorage, contentDescription = null) }, label = { Text("Storage") })
                NavigationBarItem(selected = false, onClick = { message = "Network connections will be added in a later milestone." },
                    icon = { Icon(Icons.Default.Lan, contentDescription = null) }, label = { Text("Network") })
            }
        },
        snackbarHost = { SnackbarHost(remember { SnackbarHostState() }) }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Search in this folder") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, contentDescription = "Clear search") } },
                singleLine = true, shape = RoundedCornerShape(18.dp)
            )
            Spacer(Modifier.height(12.dp))
            if (path.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text("Storage", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                    path.drop(1).forEachIndexed { index, folder ->
                        Icon(Icons.Default.ChevronRight, null, modifier = Modifier.size(16.dp))
                        Text(folder.name ?: "Folder", maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.clickable {
                                path = path.take(index + 2)
                                current = folder
                                query = ""
                            }, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            if (current == null) {
                WelcomePanel(onChoose = { folderPicker.launch(null) })
            } else {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("${files.size} items", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.weight(1f))
                    Text("Name", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(6.dp))
                if (files.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.FolderOff, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(42.dp))
                            Spacer(Modifier.height(8.dp))
                            Text(if (query.isEmpty()) "This folder is empty" else "No matching files")
                        }
                    }
                } else {
                    LazyColumn(contentPadding = PaddingValues(bottom = 88.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(files, key = { it.uri.toString() }) { file ->
                            FileRow(file = file, onOpen = {
                                if (file.isDirectory) {
                                    current = file
                                    path = path + file
                                    query = ""
                                } else {
                                    try {
                                        val mime = context.contentResolver.getType(file.uri) ?: "*/*"
                                        val intent = Intent(Intent.ACTION_VIEW).apply {
                                            setDataAndType(file.uri, mime)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(intent)
                                    } catch (_: Exception) {
                                        message = "No app can open this file."
                                    }
                                }
                            }, onCopy = { transferRequest = file to false; transferPicker.launch(null) },
                                onMove = { transferRequest = file to true; transferPicker.launch(null) },
                                onProperties = { propertyTarget = file },
                                onRename = {
                                renameTarget = file
                                renameValue = file.name.orEmpty()
                            }, onDelete = { deleteTarget = file })
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        AlertDialog(onDismissRequest = { showCreate = false }, title = { Text("New folder") },
            text = { OutlinedTextField(value = newFolderName, onValueChange = { newFolderName = it }, label = { Text("Folder name") }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = {
                    val name = newFolderName.trim()
                    if (name.isNotEmpty() && current?.findFile(name) == null) {
                        if (current?.createDirectory(name) == null) message = "Could not create folder."
                        refresh++
                    } else message = "Enter a unique folder name."
                    newFolderName = ""; showCreate = false
                }) { Text("Create") }
            }, dismissButton = { TextButton(onClick = { showCreate = false }) { Text("Cancel") } })
    }

    renameTarget?.let { target ->
        AlertDialog(onDismissRequest = { renameTarget = null }, title = { Text("Rename item") },
            text = { OutlinedTextField(value = renameValue, onValueChange = { renameValue = it }, label = { Text("New name") }, singleLine = true) },
            confirmButton = { TextButton(onClick = {
                val name = renameValue.trim()
                if (name.isNotEmpty() && target.renameTo(name)) refresh++ else message = "Rename failed. Check provider permissions."
                renameTarget = null
            }) { Text("Rename") } },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Cancel") } })
    }

    propertyTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { propertyTarget = null },
            title = { Text("Properties") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(target.name ?: "Unnamed", fontWeight = FontWeight.SemiBold)
                    Text(if (target.isDirectory) "Folder" else target.type ?: "Unknown file type")
                    Text("Size: ${if (target.isDirectory) "—" else formatSize(target.length())}")
                    Text("Modified: ${if (target.lastModified() > 0) DateFormat.getDateTimeInstance().format(Date(target.lastModified())) else "Unknown"}")
                    Text("Readable: ${target.canRead()}   Writable: ${target.canWrite()}")
                    Text("URI: ${target.uri}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = { TextButton(onClick = { propertyTarget = null }) { Text("Close") } }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(onDismissRequest = { deleteTarget = null }, title = { Text("Delete item?") },
            text = { Text("'${target.name}' will be deleted. This action cannot be undone.") },
            confirmButton = { TextButton(onClick = {
                if (target.delete()) refresh++ else message = "Delete failed. Check provider permissions."
                deleteTarget = null
            }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } })
    }

    message?.let { msg ->
        AlertDialog(onDismissRequest = { message = null }, title = { Text("Nexa Files") }, text = { Text(msg) },
            confirmButton = { TextButton(onClick = { message = null }) { Text("OK") } })
    }
}

@Composable
private fun WelcomePanel(onChoose: () -> Unit) {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(Modifier.size(92.dp).background(MaterialTheme.colorScheme.surfaceVariant, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.FolderOpen, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
        }
        Spacer(Modifier.height(18.dp))
        Text("Browse your files", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text("Choose a folder or storage location to get started.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(18.dp))
        Button(onClick = onChoose) { Icon(Icons.Default.FolderOpen, null); Spacer(Modifier.width(8.dp)); Text("Choose folder") }
        Spacer(Modifier.height(10.dp))
        Text("Access is granted only to locations you select.", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun FileRow(file: DocumentFile, onOpen: () -> Unit, onCopy: () -> Unit, onMove: () -> Unit, onProperties: () -> Unit, onRename: () -> Unit, onDelete: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val isFolder = file.isDirectory
    val icon = when {
        isFolder -> Icons.Default.Folder
        file.type?.startsWith("image/") == true -> Icons.Default.Image
        file.type?.startsWith("video/") == true -> Icons.Default.Movie
        file.type?.contains("pdf") == true -> Icons.Default.PictureAsPdf
        file.type?.startsWith("audio/") == true -> Icons.Default.AudioFile
        else -> Icons.Default.InsertDriveFile
    }
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = if (isFolder) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(file.name ?: "Unnamed", maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                val detail = if (isFolder) "Folder" else formatSize(file.length())
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Box {
                IconButton(onClick = { expanded = true }) { Icon(Icons.Default.MoreVert, contentDescription = "More options") }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    DropdownMenuItem(text = { Text("Open") }, onClick = { expanded = false; onOpen() }, leadingIcon = { Icon(Icons.Default.OpenInNew, null) })
                    DropdownMenuItem(text = { Text("Copy to…") }, onClick = { expanded = false; onCopy() }, leadingIcon = { Icon(Icons.Default.ContentCopy, null) })
                    DropdownMenuItem(text = { Text("Move to…") }, onClick = { expanded = false; onMove() }, leadingIcon = { Icon(Icons.Default.DriveFileMove, null) })
                    DropdownMenuItem(text = { Text("Properties") }, onClick = { expanded = false; onProperties() }, leadingIcon = { Icon(Icons.Default.Info, null) })
                    DropdownMenuItem(text = { Text("Rename") }, onClick = { expanded = false; onRename() }, leadingIcon = { Icon(Icons.Default.Edit, null) })
                    DropdownMenuItem(text = { Text("Delete") }, onClick = { expanded = false; onDelete() }, leadingIcon = { Icon(Icons.Default.Delete, null) })
                }
            }
        }
    }
}

private fun copyDocument(context: android.content.Context, source: DocumentFile, destination: DocumentFile): DocumentFile {
    val name = uniqueName(destination, source.name ?: "Untitled")
    if (source.isDirectory) {
        val target = destination.createDirectory(name) ?: throw IOException("Could not create destination folder: $name")
        source.listFiles().forEach { child -> copyDocument(context, child, target) }
        return target
    }
    val target = destination.createFile(source.type ?: "application/octet-stream", name)
        ?: throw IOException("Could not create destination file: $name")
    context.contentResolver.openInputStream(source.uri).use { input ->
        if (input == null) throw IOException("Cannot read source file.")
        context.contentResolver.openOutputStream(target.uri, "w").use { output ->
            if (output == null) throw IOException("Cannot write destination file.")
            input.copyTo(output)
        }
    }
    return target
}

private fun uniqueName(destination: DocumentFile, original: String): String {
    if (destination.findFile(original) == null) return original
    val dot = original.lastIndexOf('.').takeIf { it > 0 } ?: original.length
    val base = original.substring(0, dot)
    val extension = original.substring(dot)
    var index = 1
    while (destination.findFile("$base ($index)$extension") != null) index++
    return "$base ($index)$extension"
}

private fun formatSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format("%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format("%.1f MB", mb)
    return String.format("%.2f GB", mb / 1024.0)
}
