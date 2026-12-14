package com.surabi.nexafiles.ui

import android.content.Context
import java.io.FileOutputStream
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.documentfile.provider.DocumentFile
import com.surabi.nexafiles.network.NetworkStorage
import com.surabi.nexafiles.network.RemoteConnection
import com.surabi.nexafiles.network.RemoteEntry
import com.surabi.nexafiles.network.RemoteProtocol
import com.surabi.nexafiles.storage.RootAccess
import com.surabi.nexafiles.storage.RootEntry
import com.surabi.nexafiles.storage.StorageAnalyzer
import com.surabi.nexafiles.storage.StorageReport
import com.surabi.nexafiles.storage.UsbAccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun AnalyzerDialog(root: DocumentFile, onDismiss: () -> Unit) {
 var report by remember { mutableStateOf<StorageReport?>(null) }
 var error by remember { mutableStateOf<String?>(null) }
 LaunchedEffect(root.uri) {
  runCatching { withContext(Dispatchers.IO) { StorageAnalyzer.analyze(root) } }
   .onSuccess { report = it }.onFailure { error = it.localizedMessage ?: "Analysis failed" }
 }
 AlertDialog(onDismissRequest = onDismiss, title = { Text("Storage analysis") },
  text = { Column(Modifier.heightIn(max = 480.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
   if (report == null && error == null) { CircularProgressIndicator(); Text("Scanning selected directory…") }
   error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
   report?.let { r ->
    Text("Files: " + r.files + "   Folders: " + r.folders)
    Text("Total size: " + advancedHumanSize(r.bytes), fontWeight = FontWeight.Bold)
    Text("Largest files", style = MaterialTheme.typography.titleSmall)
    r.largest.forEach { Text(it.first + " · " + advancedHumanSize(it.second), style = MaterialTheme.typography.bodySmall) }
    Text("By file type", style = MaterialTheme.typography.titleSmall)
    r.extensions.forEach { Text(it.key + " · " + advancedHumanSize(it.value), style = MaterialTheme.typography.bodySmall) }
   }
  } },
  confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } })
}

@Composable
fun RootBrowserDialog(onDismiss: () -> Unit) {
 var path by remember { mutableStateOf("/") }
 var entries by remember { mutableStateOf<List<RootEntry>>(emptyList()) }
 var status by remember { mutableStateOf("Checking root authorization…") }
 var available by remember { mutableStateOf(false) }
 var refresh by remember { mutableIntStateOf(0) }
 var newFolder by remember { mutableStateOf("") }
 var renameTarget by remember { mutableStateOf<RootEntry?>(null) }
 var renameValue by remember { mutableStateOf("") }
 var deleteTarget by remember { mutableStateOf<RootEntry?>(null) }
 var copyTarget by remember { mutableStateOf<RootEntry?>(null) }
 var copyDestination by remember { mutableStateOf("") }
 val scope = rememberCoroutineScope()
 LaunchedEffect(path, refresh) {
  status = "Loading…"
  val result = withContext(Dispatchers.IO) { runCatching { RootAccess.isAvailable() to RootAccess.list(path) } }
  result.onSuccess { (ok, list) -> available = ok; entries = list; status = if (ok) "" else "Root authorization was not granted." }
   .onFailure { available = false; status = it.localizedMessage ?: "Root access unavailable." }
 }
 AlertDialog(onDismissRequest = onDismiss, title = { Text("Root explorer") },
  text = { Column(Modifier.heightIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
   Text(path, style = MaterialTheme.typography.labelMedium)
   if (status.isNotBlank()) Text(status, color = MaterialTheme.colorScheme.error)
   if (available) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
     TextButton(onClick = { path = path.substringBeforeLast('/', "").ifBlank { "/" } }) { Text("Up") }
     TextButton(onClick = { refresh++ }) { Text("Refresh") }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
     OutlinedTextField(newFolder, { newFolder = it }, modifier = Modifier.weight(1f), label = { Text("New folder") }, singleLine = true)
     TextButton(onClick = {
      val name = newFolder.trim()
      if (name.isNotBlank() && !name.contains('/')) scope.launch {
       val result = withContext(Dispatchers.IO) { runCatching { RootAccess.mkdir(path.trimEnd('/') + "/" + name) } }
       status = result.fold({ "Folder created." }, { it.localizedMessage ?: "Create failed." })
       newFolder = ""; refresh++
      }
     }) { Text("Create") }
    }
    LazyColumn(Modifier.heightIn(max = 330.dp)) {
     items(entries, key = { it.path }) { item ->
      var menu by remember { mutableStateOf(false) }
      ListItem(
       headlineContent = { Text(item.name, maxLines = 1) },
       supportingContent = { Text(item.permissions + " · " + if (item.directory) "Folder" else advancedHumanSize(item.size)) },
       leadingContent = { Icon(if (item.directory) Icons.Default.Folder else Icons.Default.InsertDriveFile, null) },
       trailingContent = {
        Box {
         IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Root item actions") }
         DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
          DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; renameTarget = item; renameValue = item.name })
          DropdownMenuItem(text = { Text("Copy path") }, onClick = { menu = false; copyTarget = item; copyDestination = path.trimEnd('/') + "/" + item.name + ".copy" })
          DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; deleteTarget = item })
         }
        }
       },
       modifier = Modifier.clickable(enabled = item.directory) { path = item.path }
      )
     }
    }
   }
  } },
  confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } })
 renameTarget?.let { item ->
  AlertDialog(onDismissRequest = { renameTarget = null }, title = { Text("Rename root item") },
   text = { OutlinedTextField(renameValue, { renameValue = it }, label = { Text("New name") }, singleLine = true) },
   confirmButton = { TextButton(onClick = {
    val name = renameValue.trim()
    if (name.isNotBlank() && !name.contains('/')) scope.launch {
     val target = item.path.substringBeforeLast('/').let { if (it.isBlank()) "/" else it } + if (item.path.substringBeforeLast('/').isBlank()) name else "/" + name
     val result = withContext(Dispatchers.IO) { runCatching { RootAccess.rename(item.path, target) } }
     status = result.fold({ "Renamed." }, { it.localizedMessage ?: "Rename failed." }); refresh++
    }
    renameTarget = null
   }) { Text("Rename") } },
   dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Cancel") } })
 }
 deleteTarget?.let { item ->
  AlertDialog(onDismissRequest = { deleteTarget = null }, title = { Text("Delete with root privileges?") },
   text = { Text("Delete " + item.path + " permanently? Android system paths are protected. This operation cannot be undone.") },
   confirmButton = { TextButton(onClick = {
    scope.launch {
     val result = withContext(Dispatchers.IO) { runCatching { RootAccess.delete(item.path) } }
     status = result.fold({ "Deleted." }, { it.localizedMessage ?: "Delete failed." }); refresh++
    }
    deleteTarget = null
   }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
   dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } })
 }
 copyTarget?.let { item ->
  AlertDialog(onDismissRequest = { copyTarget = null }, title = { Text("Copy with root privileges") },
   text = { OutlinedTextField(copyDestination, { copyDestination = it }, label = { Text("Destination path") }) },
   confirmButton = { TextButton(onClick = {
    scope.launch {
     val result = withContext(Dispatchers.IO) { runCatching { RootAccess.copy(item.path, copyDestination.trim()) } }
     status = result.fold({ "Copied." }, { it.localizedMessage ?: "Copy failed." }); refresh++
    }
    copyTarget = null
   }) { Text("Copy") } },
   dismissButton = { TextButton(onClick = { copyTarget = null }) { Text("Cancel") } })
 }
}

@Composable
fun UsbDevicesDialog(onDismiss: () -> Unit, onBrowse: () -> Unit, onMtp: () -> Unit) {
 val context = LocalContext.current
 val devices = remember { UsbAccess.attachedDevices(context) }
 AlertDialog(onDismissRequest = onDismiss, title = { Text("USB / OTG devices") },
  text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
   if (devices.isEmpty()) Text("No USB device is currently detected by Android.")
   else devices.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
   Text("MTP phones and cameras are exposed by Android through the system document picker when supported by the device. OTG storage may appear as a selectable document tree.")
  } },
  confirmButton = { Row { TextButton(onClick = onBrowse) { Text("System picker") }; TextButton(onClick = onMtp) { Text("Direct MTP") } } },
  dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } })
}

@Composable
fun NetworkBrowserDialog(onDismiss: () -> Unit) {
 val context = LocalContext.current
 var protocol by remember { mutableStateOf(RemoteProtocol.FTP) }
 var host by remember { mutableStateOf("") }
 var port by remember { mutableStateOf("21") }
 var username by remember { mutableStateOf("") }
 var password by remember { mutableStateOf("") }
 var basePath by remember { mutableStateOf("/") }
 var knownHosts by remember { mutableStateOf("") }
 var status by remember { mutableStateOf("") }
 val knownHostsPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
  if (uri != null) runCatching {
   val target = java.io.File(context.filesDir, "sftp_known_hosts")
   context.contentResolver.openInputStream(uri).use { input -> FileOutputStream(target).use { output -> (input ?: error("Cannot read known_hosts")).copyTo(output) } }
   knownHosts = target.absolutePath
  }.onFailure { status = it.localizedMessage ?: "Could not import known_hosts." }
 }
 var connection by remember { mutableStateOf<RemoteConnection?>(null) }
 var path by remember { mutableStateOf("/") }
 var entries by remember { mutableStateOf<List<RemoteEntry>>(emptyList()) }
 var busy by remember { mutableStateOf(false) }
 var selected by remember { mutableStateOf<RemoteEntry?>(null) }
 var createRemoteFolder by remember { mutableStateOf(false) }
 var remoteFolderName by remember { mutableStateOf("") }
 var renameRemoteTarget by remember { mutableStateOf<RemoteEntry?>(null) }
 var renameRemoteValue by remember { mutableStateOf("") }
 var deleteRemoteTarget by remember { mutableStateOf<RemoteEntry?>(null) }
 val scope = rememberCoroutineScope()
 val uploadPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
  val c = connection
  if (uri != null && c != null) scope.launch {
   busy = true
   val doc = DocumentFile.fromSingleUri(context, uri)
   val result = withContext(Dispatchers.IO) { runCatching {
    require(doc != null) { "Invalid selected file." }
    NetworkStorage.upload(context, c, doc, path.trimEnd('/') + "/" + (doc.name ?: "upload.bin"))
   } }
   busy = false; status = result.fold({ "Upload completed." }, { it.localizedMessage ?: "Upload failed." })
  }
 }
 val savePicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
  val c = connection; val item = selected
  if (uri != null && c != null && item != null) scope.launch {
   busy = true
   val doc = DocumentFile.fromSingleUri(context, uri)
   val result = withContext(Dispatchers.IO) { runCatching {
    require(doc != null) { "Invalid destination." }; NetworkStorage.download(context, c, item.path, doc)
   } }
   busy = false; status = result.fold({ "Download completed." }, { it.localizedMessage ?: "Download failed." })
  }
 }
 fun refresh() {
  val c = connection ?: return
  scope.launch {
   busy = true
   val result = withContext(Dispatchers.IO) { runCatching { NetworkStorage.list(c, path) } }
   result.onSuccess { entries = it; status = "" }.onFailure { status = it.localizedMessage ?: "Connection failed." }
   busy = false
  }
 }
 Dialog(onDismissRequest = onDismiss) {
  Surface(shape = MaterialTheme.shapes.extraLarge, tonalElevation = 4.dp, modifier = Modifier.fillMaxWidth().heightIn(max = 700.dp)) {
   Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text("Network storage", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    if (connection == null) {
     SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
      RemoteProtocol.values().forEachIndexed { index, p ->
       SegmentedButton(selected = protocol == p, onClick = {
        protocol = p; port = when (p) { RemoteProtocol.FTP -> "21"; RemoteProtocol.SFTP -> "22"; RemoteProtocol.WEBDAV -> "443" }
       }, shape = SegmentedButtonDefaults.itemShape(index, RemoteProtocol.values().size)) { Text(p.name) }
      }
     }
     OutlinedTextField(host, { host = it }, label = { Text(if (protocol == RemoteProtocol.WEBDAV) "Base URL (https://…)" else "Host name / IP") }, singleLine = true)
     OutlinedTextField(port, { port = it.filter(Char::isDigit) }, label = { Text("Port") }, singleLine = true)
     OutlinedTextField(username, { username = it }, label = { Text("Username") }, singleLine = true)
     OutlinedTextField(password, { password = it }, label = { Text("Password") }, singleLine = true)
     OutlinedTextField(basePath, { basePath = it }, label = { Text("Base path") }, singleLine = true)
     if (protocol == RemoteProtocol.SFTP) {
      Text("SFTP verifies the server against a known_hosts file. Import the host key file before connecting.", style = MaterialTheme.typography.bodySmall)
      OutlinedTextField(knownHosts, { knownHosts = it }, label = { Text("Imported known_hosts file") }, singleLine = true, readOnly = true)
      TextButton(onClick = { knownHostsPicker.launch(arrayOf("*/*")) }) { Text("Import known_hosts") }
     }
     Text("FTP may transmit credentials without encryption. Prefer SFTP or HTTPS WebDAV on untrusted networks.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
     Button(onClick = {
      val p = port.toIntOrNull()
      if (host.isBlank() || p == null || username.isBlank()) status = "Enter a valid host, port and username."
      else {
       connection = RemoteConnection(protocol, host.trim(), p, username, password, basePath.ifBlank { "/" }, knownHosts)
       path = basePath.ifBlank { "/" }; refresh()
      }
     }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Connect") }
    } else {
     Row(verticalAlignment = Alignment.CenterVertically) {
      Text(protocol.name + " · " + host, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
      TextButton(onClick = { connection = null; entries = emptyList(); status = "" }) { Text("Disconnect") }
     }
     Text(path, style = MaterialTheme.typography.labelMedium)
     Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      TextButton(onClick = { path = path.substringBeforeLast('/', "").ifBlank { "/" }; refresh() }) { Text("Up") }
      TextButton(onClick = { refresh() }) { Text("Refresh") }
      TextButton(onClick = { uploadPicker.launch(arrayOf("*/*")) }) { Text("Upload") }
      TextButton(onClick = { createRemoteFolder = true; remoteFolderName = "" }) { Text("New folder") }
     }
     LazyColumn(Modifier.weight(1f, fill = false).heightIn(max = 330.dp)) {
      items(entries, key = { it.path }) { item ->
       ListItem(
        headlineContent = { Text(item.name, maxLines = 1) },
        supportingContent = { Text(if (item.directory) "Folder" else advancedHumanSize(item.size)) },
        leadingContent = { Icon(if (item.directory) Icons.Default.Folder else Icons.Default.InsertDriveFile, null) },
        trailingContent = {
         Row {
          if (!item.directory) IconButton(onClick = { selected = item; savePicker.launch(item.name) }) { Icon(Icons.Default.Download, "Download") }
          var menu by remember { mutableStateOf(false) }
          Box {
           IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Remote actions") }
           DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            if (!item.directory) DropdownMenuItem(text = { Text("Download") }, onClick = { menu = false; selected = item; savePicker.launch(item.name) })
            DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; renameRemoteTarget = item; renameRemoteValue = item.name })
            DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; deleteRemoteTarget = item })
           }
          }
         }
        },
        modifier = Modifier.clickable { if (item.directory) { path = item.path; refresh() } else { selected = item; savePicker.launch(item.name) } }
       )
      }
     }
    }
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { TextButton(onClick = onDismiss) { Text("Close") } }
   }
  }
 }
 if (createRemoteFolder) AlertDialog(onDismissRequest = { createRemoteFolder = false }, title = { Text("Create remote folder") },
  text = { OutlinedTextField(remoteFolderName, { remoteFolderName = it }, label = { Text("Folder name") }, singleLine = true) },
  confirmButton = { TextButton(onClick = {
   val c = connection; val name = remoteFolderName.trim()
   if (c != null && name.isNotBlank() && !name.contains('/')) scope.launch {
    busy = true
    val result = withContext(Dispatchers.IO) { runCatching { NetworkStorage.mkdir(c, path.trimEnd('/') + "/" + name) } }
    busy = false; status = result.fold({ "Remote folder created." }, { it.localizedMessage ?: "Create failed." }); refresh()
   }
   createRemoteFolder = false
  }) { Text("Create") } },
  dismissButton = { TextButton(onClick = { createRemoteFolder = false }) { Text("Cancel") } })
 renameRemoteTarget?.let { item -> AlertDialog(onDismissRequest = { renameRemoteTarget = null }, title = { Text("Rename remote item") },
  text = { OutlinedTextField(renameRemoteValue, { renameRemoteValue = it }, label = { Text("New name") }, singleLine = true) },
  confirmButton = { TextButton(onClick = {
   val c = connection; val name = renameRemoteValue.trim()
   if (c != null && name.isNotBlank() && !name.contains('/')) scope.launch {
    busy = true
    val parent = item.path.substringBeforeLast('/').ifBlank { "/" }
    val target = parent.trimEnd('/') + "/" + name
    val result = withContext(Dispatchers.IO) { runCatching { NetworkStorage.rename(c, item.path, target) } }
    busy = false; status = result.fold({ "Remote item renamed." }, { it.localizedMessage ?: "Rename failed." }); refresh()
   }
   renameRemoteTarget = null
  }) { Text("Rename") } },
  dismissButton = { TextButton(onClick = { renameRemoteTarget = null }) { Text("Cancel") } })
 deleteRemoteTarget?.let { item -> AlertDialog(onDismissRequest = { deleteRemoteTarget = null }, title = { Text("Delete remote item?") },
  text = { Text("Delete " + item.name + " from the remote server?") },
  confirmButton = { TextButton(onClick = {
   val c = connection
   if (c != null) scope.launch {
    busy = true
    val result = withContext(Dispatchers.IO) { runCatching { NetworkStorage.delete(c, item.path, item.directory) } }
    busy = false; status = result.fold({ "Remote item deleted." }, { it.localizedMessage ?: "Delete failed." }); refresh()
   }
   deleteRemoteTarget = null
  }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
  dismissButton = { TextButton(onClick = { deleteRemoteTarget = null }) { Text("Cancel") } })
 }
}

}

private fun advancedHumanSize(bytes: Long): String {
 if (bytes < 1024) return bytes.toString() + " B"
 if (bytes < 1024L * 1024) return String.format("%.1f KB", bytes / 1024.0)
 if (bytes < 1024L * 1024 * 1024) return String.format("%.1f MB", bytes / (1024.0 * 1024))
 return String.format("%.2f GB", bytes / (1024.0 * 1024 * 1024))
}
