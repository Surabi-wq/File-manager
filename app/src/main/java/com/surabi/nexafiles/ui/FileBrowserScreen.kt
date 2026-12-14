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
import com.surabi.nexafiles.storage.ArchiveEngine
import com.surabi.nexafiles.storage.FileHistoryStore
import java.io.IOException
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileBrowserScreen() {
 val context = LocalContext.current
 var root by remember { mutableStateOf<DocumentFile?>(null) }
 var current by remember { mutableStateOf<DocumentFile?>(null) }
 var path by remember { mutableStateOf(listOf<DocumentFile>()) }
 var refresh by remember { mutableIntStateOf(0) }
 var query by remember { mutableStateOf("") }
 var showHidden by remember { mutableStateOf(false) }
 var selectedUris by remember { mutableStateOf(setOf<String>()) }
 var showCreate by remember { mutableStateOf(false) }
 var newFolderName by remember { mutableStateOf("") }
 var renameTarget by remember { mutableStateOf<DocumentFile?>(null) }
 var renameValue by remember { mutableStateOf("") }
 var deleteTarget by remember { mutableStateOf<DocumentFile?>(null) }
 var propertyTarget by remember { mutableStateOf<DocumentFile?>(null) }
 var message by remember { mutableStateOf<String?>(null) }
 var transferItems by remember { mutableStateOf<List<DocumentFile>>(emptyList()) }
 var transferMove by remember { mutableStateOf(false) }
 var transferring by remember { mutableStateOf(false) }
 var showArchive by remember { mutableStateOf(false) }
 var archiveName by remember { mutableStateOf("Archive") }
 var showMultiDelete by remember { mutableStateOf(false) }
 var showAnalyzer by remember { mutableStateOf(false) }
 var showRoot by remember { mutableStateOf(false) }
 var showUsb by remember { mutableStateOf(false) }
 var showMtp by remember { mutableStateOf(false) }
 var showNetwork by remember { mutableStateOf(false) }
 var showFtpServer by remember { mutableStateOf(false) }
 var showAdb by remember { mutableStateOf(false) }
 var showHistory by remember { mutableStateOf(false) }
 var showDeepSearch by remember { mutableStateOf(false) }
 var previewTarget by remember { mutableStateOf<DocumentFile?>(null) }
 val scope = rememberCoroutineScope()

 val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
  if (uri != null) runCatching {
   context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
   val selected = DocumentFile.fromTreeUri(context, uri)
   root = selected; current = selected; path = listOfNotNull(selected); query = ""; selectedUris = emptySet(); refresh++
  }.onFailure { message = "Folder access could not be saved: " + (it.localizedMessage ?: "unknown error") }
 }
 val transferPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
  val request = transferItems; val move = transferMove; transferItems = emptyList()
  if (uri != null && request.isNotEmpty()) runCatching {
   context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
   val destination = DocumentFile.fromTreeUri(context, uri) ?: error("Invalid destination.")
   require(destination.canWrite()) { "The selected destination is not writable." }
   require(request.none { destination.uri == it.uri || destination.uri.toString().startsWith(it.uri.toString().trimEnd('/') + "/") }) { "A folder cannot be copied into itself or one of its descendants." }
   transferring = true
   scope.launch {
    val result = withContext(Dispatchers.IO) { runCatching {
     var moved = 0
     request.forEach { item ->
      copyDocument(context, item, destination)
      if (move) { if (!item.delete()) error("Copied " + (item.name ?: "item") + " but could not remove its original.") else moved++ }
     }
     if (move) "Moved " + moved + " item(s)." else "Copied " + request.size + " item(s)."
    } }
    transferring = false; refresh++
    message = result.fold({ it }, { "Transfer failed: " + (it.localizedMessage ?: "unknown error") })
   }
  }.onFailure { message = it.localizedMessage ?: "Could not access destination." }
 }

 BackHandler(enabled = path.size > 1 || selectedUris.isNotEmpty()) {
  if (selectedUris.isNotEmpty()) selectedUris = emptySet()
  else { path = path.dropLast(1); current = path.lastOrNull(); query = "" }
 }

 val files = remember(current, refresh, query, showHidden) {
  current?.listFiles()?.filter {
   val name = it.name.orEmpty()
   (showHidden || !name.startsWith(".")) && name.contains(query, ignoreCase = true)
  }?.sortedWith(compareByDescending<DocumentFile> { it.isDirectory }.thenBy { it.name?.lowercase().orEmpty() }).orEmpty()
 }
 val selectedFiles = files.filter { selectedUris.contains(it.uri.toString()) }

 Scaffold(
  containerColor = MaterialTheme.colorScheme.background,
  topBar = {
   TopAppBar(
    title = { Column {
     Text("Nexa Files", fontWeight = FontWeight.Bold)
     Text(current?.name ?: "Your files, organized", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    } },
    actions = {
     IconButton(onClick = { showHistory = true }) { Icon(Icons.Default.Bookmark, contentDescription = "Recent files and bookmarks") }
     IconButton(onClick = { showHidden = !showHidden }) { Icon(if (showHidden) Icons.Default.VisibilityOff else Icons.Default.Visibility, contentDescription = "Toggle hidden files") }
     IconButton(onClick = { selectedUris = if (selectedUris.isEmpty()) files.map { it.uri.toString() }.toSet() else emptySet() }, enabled = current != null) {
      Icon(Icons.Default.CheckCircle, contentDescription = "Select files")
     }
     IconButton(onClick = { showAnalyzer = true }, enabled = root != null) { Icon(Icons.Default.Analytics, contentDescription = "Storage analyzer") }
     IconButton(onClick = { showRoot = true }) { Icon(Icons.Default.Security, contentDescription = "Root explorer") }
     IconButton(onClick = { showUsb = true }) { Icon(Icons.Default.Usb, contentDescription = "USB and OTG") }
     IconButton(onClick = { showAdb = true }) { Icon(Icons.Default.Terminal, contentDescription = "ADB") }
     IconButton(onClick = { showNetwork = true }) { Icon(Icons.Default.Lan, contentDescription = "Network storage") }
     IconButton(onClick = { showFtpServer = true }) { Icon(Icons.Default.CloudUpload, contentDescription = "FTP server") }
     IconButton(onClick = { folderPicker.launch(null) }) { Icon(Icons.Default.FolderOpen, contentDescription = "Choose storage") }
     IconButton(onClick = { refresh++ }, enabled = current != null) { Icon(Icons.Default.Refresh, contentDescription = "Refresh") }
    },
    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
   )
  },
  floatingActionButton = { if (current != null) FloatingActionButton(onClick = { showCreate = true }) { Icon(Icons.Default.CreateNewFolder, contentDescription = "Create folder") } },
  bottomBar = {
   NavigationBar {
    NavigationBarItem(selected = true, onClick = { path = listOfNotNull(root); current = root; query = ""; selectedUris = emptySet() },
     icon = { Icon(Icons.Default.Folder, null) }, label = { Text("Files") })
    NavigationBarItem(selected = false, onClick = { folderPicker.launch(null) },
     icon = { Icon(Icons.Default.SdStorage, null) }, label = { Text("Storage") })
    NavigationBarItem(selected = false, onClick = { showNetwork = true },
     icon = { Icon(Icons.Default.Lan, null) }, label = { Text("Network") })
   }
  }
 ) { padding ->
  Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
   Spacer(Modifier.height(8.dp))
   Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    OutlinedTextField(query, { query = it }, modifier = Modifier.weight(1f),
     placeholder = { Text("Search in this folder") }, leadingIcon = { Icon(Icons.Default.Search, null) },
     trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, "Clear search") } },
     singleLine = true, shape = RoundedCornerShape(18.dp))
    IconButton(onClick = { showDeepSearch = true }) {
     Icon(Icons.Default.ManageSearch, contentDescription = "Search all accessible storage")
    }
   }
   Spacer(Modifier.height(8.dp))
   StorageCapacityCard()
   Spacer(Modifier.height(8.dp))
   if (path.isNotEmpty()) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
     Text("Storage", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
     path.drop(1).forEachIndexed { index, folder ->
      Icon(Icons.Default.ChevronRight, null, modifier = Modifier.size(16.dp))
      Text(folder.name ?: "Folder", maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.clickable {
       path = path.take(index + 2); current = folder; query = ""; selectedUris = emptySet()
      }, style = MaterialTheme.typography.labelLarge)
     }
    }
   }
   if (selectedUris.isNotEmpty()) {
    Spacer(Modifier.height(8.dp))
    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(14.dp)) {
     Column(Modifier.padding(8.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
       Text(selectedUris.size.toString() + " selected", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
       TextButton(onClick = { selectedUris = files.map { it.uri.toString() }.toSet() }) { Text("All") }
       TextButton(onClick = { selectedUris = emptySet() }) { Text("Clear") }
      }
      Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
       TextButton(onClick = { transferItems = selectedFiles; transferMove = false; transferPicker.launch(null) }) { Text("Copy") }
       TextButton(onClick = { transferItems = selectedFiles; transferMove = true; transferPicker.launch(null) }) { Text("Move") }
       TextButton(onClick = { archiveName = "Archive"; showArchive = true }) { Text("ZIP") }
       TextButton(onClick = {
        val archives = selectedFiles.filter { it.name.orEmpty().endsWith(".zip", true) }
        if (archives.isEmpty()) message = "Select one or more ZIP files first."
        else {
         transferring = true
         scope.launch {
          val result = withContext(Dispatchers.IO) { runCatching { archives.sumOf { ArchiveEngine.extractZip(context, it, current ?: error("No destination")) } } }
          transferring = false; refresh++
          message = result.fold({ "Extracted " + it + " file(s)." }, { "Extraction failed: " + (it.localizedMessage ?: "unknown error") })
         }
        }
       }) { Text("Extract") }
       TextButton(onClick = { showMultiDelete = true }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
      }
     }
    }
   }
   Spacer(Modifier.height(8.dp))
   Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Text(files.size.toString() + " items" + if (showHidden) " · hidden shown" else "", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.weight(1f))
    Text(if (transferring) "Working…" else "Name", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
   }
   if (transferring) LinearProgressIndicator(Modifier.fillMaxWidth())
   Spacer(Modifier.height(6.dp))
   if (current == null) WelcomePanel(onChoose = { folderPicker.launch(null) })
   else if (files.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
     Icon(Icons.Default.FolderOff, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(42.dp))
     Spacer(Modifier.height(8.dp)); Text(if (query.isEmpty()) "This folder is empty" else "No matching files")
    }
   } else {
    LazyColumn(contentPadding = PaddingValues(bottom = 88.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
     items(files, key = { it.uri.toString() }) { file ->
      FileRow(file, selectedUris.contains(file.uri.toString()), onSelect = {
       val key = file.uri.toString()
       selectedUris = if (selectedUris.contains(key)) selectedUris - key else selectedUris + key
      }, onOpen = {
       if (selectedUris.isNotEmpty()) {
        val key = file.uri.toString()
        selectedUris = if (selectedUris.contains(key)) selectedUris - key else selectedUris + key
       } else if (file.isDirectory) { current = file; path = path + file; query = "" }
       else try {
        FileHistoryStore.addRecent(context, file)
        val mime = context.contentResolver.getType(file.uri) ?: "*/*"
        context.startActivity(Intent(Intent.ACTION_VIEW).apply { setDataAndType(file.uri, mime); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) })
       } catch (_: Exception) { message = "No app can open this file." }
      }, onPreview = { previewTarget = file }, onBookmark = { FileHistoryStore.addBookmark(context, file); message = "Added to bookmarks." }, onCopy = { transferItems = listOf(file); transferMove = false; transferPicker.launch(null) },
       onMove = { transferItems = listOf(file); transferMove = true; transferPicker.launch(null) },
       onExtract = {
        if (!file.name.orEmpty().endsWith(".zip", true)) message = "Only ZIP archives are supported."
        else {
         transferring = true
         scope.launch {
          val result = withContext(Dispatchers.IO) { runCatching { ArchiveEngine.extractZip(context, file, current ?: error("No destination")) } }
          transferring = false; refresh++
          message = result.fold({ "Extracted " + it + " file(s)." }, { "Extraction failed: " + (it.localizedMessage ?: "unknown error") })
         }
        }
       },
       onProperties = { propertyTarget = file }, onRename = { renameTarget = file; renameValue = file.name.orEmpty() }, onDelete = { deleteTarget = file })
     }
    }
   }
  }
 }

 if (showCreate) AlertDialog(onDismissRequest = { showCreate = false }, title = { Text("New folder") },
  text = { OutlinedTextField(newFolderName, { newFolderName = it }, label = { Text("Folder name") }, singleLine = true) },
  confirmButton = { TextButton(onClick = {
   val name = newFolderName.trim()
   if (name.isNotEmpty() && current?.findFile(name) == null) { if (current?.createDirectory(name) == null) message = "Could not create folder."; refresh++ }
   else message = "Enter a unique folder name."
   newFolderName = ""; showCreate = false
  }) { Text("Create") } }, dismissButton = { TextButton(onClick = { showCreate = false }) { Text("Cancel") } })

 if (showArchive) AlertDialog(onDismissRequest = { showArchive = false }, title = { Text("Create ZIP archive") },
  text = { OutlinedTextField(archiveName, { archiveName = it }, label = { Text("Archive name") }, singleLine = true) },
  confirmButton = { TextButton(onClick = {
   val name = archiveName.trim()
   if (name.isBlank()) message = "Enter an archive name."
   else {
    val sources = selectedFiles
    val destination = current
    transferring = true
    scope.launch {
     val result = withContext(Dispatchers.IO) { runCatching { ArchiveEngine.createZip(context, sources, destination ?: error("No destination"), name) } }
     transferring = false; refresh++
     message = result.fold({ "Created " + (it.name ?: "archive") }, { "ZIP creation failed: " + (it.localizedMessage ?: "unknown error") })
     selectedUris = emptySet()
    }
   }
   showArchive = false
  }) { Text("Create") } }, dismissButton = { TextButton(onClick = { showArchive = false }) { Text("Cancel") } })

 renameTarget?.let { target -> AlertDialog(onDismissRequest = { renameTarget = null }, title = { Text("Rename item") },
  text = { OutlinedTextField(renameValue, { renameValue = it }, label = { Text("New name") }, singleLine = true) },
  confirmButton = { TextButton(onClick = { val name = renameValue.trim()
   if (name.isNotEmpty() && target.renameTo(name)) refresh++ else message = "Rename failed. Check provider permissions."
   renameTarget = null
  }) { Text("Rename") } }, dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Cancel") } }) }

 propertyTarget?.let { target -> AlertDialog(onDismissRequest = { propertyTarget = null }, title = { Text("Properties") },
  text = { Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
   Text(target.name ?: "Unnamed", fontWeight = FontWeight.SemiBold)
   Text(if (target.isDirectory) "Folder" else target.type ?: "Unknown file type")
   Text("Size: " + if (target.isDirectory) "—" else formatSize(target.length()))
   Text("Modified: " + if (target.lastModified() > 0) DateFormat.getDateTimeInstance().format(Date(target.lastModified())) else "Unknown")
   Text("Readable: " + target.canRead() + "   Writable: " + target.canWrite())
   Text("URI: " + target.uri, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
  } }, confirmButton = { TextButton(onClick = { propertyTarget = null }) { Text("Close") } }) }

 deleteTarget?.let { target -> AlertDialog(onDismissRequest = { deleteTarget = null }, title = { Text("Delete item?") },
  text = { Text("'" + target.name + "' will be deleted. This action cannot be undone.") },
  confirmButton = { TextButton(onClick = { if (target.delete()) refresh++ else message = "Delete failed. Check provider permissions."; deleteTarget = null }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
  dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } }) }

 if (showMultiDelete) AlertDialog(onDismissRequest = { showMultiDelete = false }, title = { Text("Delete selected items?") },
  text = { Text("Permanently delete " + selectedFiles.size + " selected item(s)? This cannot be undone.") },
  confirmButton = { TextButton(onClick = {
   val failed = selectedFiles.filterNot { it.delete() }
   refresh++; selectedUris = emptySet(); showMultiDelete = false
   message = if (failed.isEmpty()) "Selected items deleted." else failed.size.toString() + " item(s) could not be deleted."
  }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
  dismissButton = { TextButton(onClick = { showMultiDelete = false }) { Text("Cancel") } })

 if (showAnalyzer) root?.let { AnalyzerDialog(it) { showAnalyzer = false } }
 if (showRoot) RootBrowserDialog { showRoot = false }
 if (showUsb) UsbDevicesDialog(onDismiss = { showUsb = false }, onBrowse = { showUsb = false; folderPicker.launch(null) }, onMtp = { showUsb = false; showMtp = true })
 if (showMtp) MtpExplorerDialog { showMtp = false }
 if (showNetwork) NetworkBrowserDialog { showNetwork = false }
 if (showFtpServer) FtpServerDialog { showFtpServer = false }
 if (showAdb) AdbDialog { showAdb = false }
 if (showHistory) FileHistoryDialog(onDismiss = { showHistory = false }, onOpen = { entry ->
  showHistory = false
  val doc = DocumentFile.fromSingleUri(context, Uri.parse(entry.uri))
  if (doc != null && doc.exists()) {
   if (doc.isDirectory) { root = doc; current = doc; path = listOf(doc); query = ""; selectedUris = emptySet() }
   else runCatching {
    val mime = context.contentResolver.getType(doc.uri) ?: "*/*"
    context.startActivity(Intent(Intent.ACTION_VIEW).apply { setDataAndType(doc.uri, mime); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) })
   }.onFailure { message = "Cannot open this recent file: " + (it.localizedMessage ?: "unknown error") }
  } else message = "This saved location is no longer available. Re-select its storage folder."
 })
 previewTarget?.let { FilePreviewDialog(it) { previewTarget = null } }
 message?.let { msg -> AlertDialog(onDismissRequest = { message = null }, title = { Text("Nexa Files") }, text = { Text(msg) }, confirmButton = { TextButton(onClick = { message = null }) { Text("OK") } }) }
}

@Composable
private fun WelcomePanel(onChoose: () -> Unit) {
 Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
  Box(Modifier.size(92.dp).background(MaterialTheme.colorScheme.surfaceVariant, CircleShape), contentAlignment = Alignment.Center) {
   Icon(Icons.Default.FolderOpen, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
  }
  Spacer(Modifier.height(18.dp)); Text("Browse your files", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
  Spacer(Modifier.height(6.dp)); Text("Choose a folder or storage location to get started.", color = MaterialTheme.colorScheme.onSurfaceVariant)
  Spacer(Modifier.height(18.dp)); Button(onClick = onChoose) { Icon(Icons.Default.FolderOpen, null); Spacer(Modifier.width(8.dp)); Text("Choose folder") }
  Spacer(Modifier.height(10.dp)); Text("Access is granted only to locations you select.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
 }
}

@Composable
private fun FileRow(file: DocumentFile, selected: Boolean, onSelect: () -> Unit, onOpen: () -> Unit, onPreview: () -> Unit, onBookmark: () -> Unit, onCopy: () -> Unit, onMove: () -> Unit, onExtract: () -> Unit, onProperties: () -> Unit, onRename: () -> Unit, onDelete: () -> Unit) {
 var expanded by remember { mutableStateOf(false) }
 val isFolder = file.isDirectory
 val icon = when {
  isFolder -> Icons.Default.Folder
  file.type?.startsWith("image/") == true -> Icons.Default.Image
  file.type?.startsWith("video/") == true -> Icons.Default.Movie
  file.type?.contains("pdf") == true -> Icons.Default.PictureAsPdf
  file.type?.startsWith("audio/") == true -> Icons.Default.AudioFile
  file.name.orEmpty().endsWith(".zip", true) -> Icons.Default.FolderZip
  else -> Icons.Default.InsertDriveFile
 }
 Surface(shape = RoundedCornerShape(16.dp), color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
  Row(Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(start = 8.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
   Checkbox(checked = selected, onCheckedChange = { onSelect() })
   if (file.type?.startsWith("image/") == true || file.type?.startsWith("video/") == true) FileThumbnail(file, Modifier.size(42.dp))
   else Box(Modifier.size(40.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
    Icon(icon, null, tint = if (isFolder) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary)
   }
   Spacer(Modifier.width(10.dp))
   Column(Modifier.weight(1f)) {
    Text(file.name ?: "Unnamed", maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
    Text(if (isFolder) "Folder" else formatSize(file.length()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
   }
   Box {
    IconButton(onClick = { expanded = true }) { Icon(Icons.Default.MoreVert, contentDescription = "More options") }
    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
     DropdownMenuItem(text = { Text("Open") }, onClick = { expanded = false; onOpen() }, leadingIcon = { Icon(Icons.Default.OpenInNew, null) })
     DropdownMenuItem(text = { Text("Preview") }, onClick = { expanded = false; onPreview() }, leadingIcon = { Icon(Icons.Default.Visibility, null) })
     DropdownMenuItem(text = { Text("Add bookmark") }, onClick = { expanded = false; onBookmark() }, leadingIcon = { Icon(Icons.Default.BookmarkAdd, null) })
     DropdownMenuItem(text = { Text("Copy to…") }, onClick = { expanded = false; onCopy() }, leadingIcon = { Icon(Icons.Default.ContentCopy, null) })
     DropdownMenuItem(text = { Text("Move to…") }, onClick = { expanded = false; onMove() }, leadingIcon = { Icon(Icons.Default.DriveFileMove, null) })
     if (file.name.orEmpty().endsWith(".zip", true)) DropdownMenuItem(text = { Text("Extract here") }, onClick = { expanded = false; onExtract() }, leadingIcon = { Icon(Icons.Default.Unarchive, null) })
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
  val target = destination.createDirectory(name) ?: throw IOException("Could not create destination folder: " + name)
  source.listFiles().forEach { child -> copyDocument(context, child, target) }
  return target
 }
 val target = destination.createFile(source.type ?: "application/octet-stream", name) ?: throw IOException("Could not create destination file: " + name)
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
 var index = 1
 while (destination.findFile(original.substring(0, dot) + " (" + index + ")" + original.substring(dot)) != null) index++
 return original.substring(0, dot) + " (" + index + ")" + original.substring(dot)
}
private fun formatSize(bytes: Long): String {
 if (bytes < 1024) return bytes.toString() + " B"
 val kb = bytes / 1024.0
 if (kb < 1024) return String.format("%.1f KB", kb)
 val mb = kb / 1024.0
 if (mb < 1024) return String.format("%.1f MB", mb)
 return String.format("%.2f GB", mb / 1024.0)
}
