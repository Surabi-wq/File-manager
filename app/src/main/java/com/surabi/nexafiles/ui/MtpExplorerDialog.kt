package com.surabi.nexafiles.ui

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.mtp.MtpConstants
import android.mtp.MtpDevice
import android.mtp.MtpObjectInfo
import android.os.Build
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MTP_PERMISSION_ACTION = "com.surabi.nexafiles.USB_MTP_PERMISSION"
private data class MtpRow(val handle: Int, val name: String, val folder: Boolean, val size: Long)

@Composable
fun MtpExplorerDialog(onDismiss: () -> Unit) {
 val context = LocalContext.current
 val manager = remember { context.getSystemService(Context.USB_SERVICE) as UsbManager }
 val scope = rememberCoroutineScope()
 var devices by remember { mutableStateOf(manager.deviceList.values.filter { d -> (0 until d.interfaceCount).any { d.getInterface(it).interfaceClass == UsbConstants.USB_CLASS_STILL_IMAGE } }) }
 var mtp by remember { mutableStateOf<MtpDevice?>(null) }
 var storageIds by remember { mutableStateOf<List<Pair<Int, String>>>(emptyList()) }
 var storageId by remember { mutableIntStateOf(0) }
 var stack by remember { mutableStateOf(listOf(-1 to "Storage root")) }
 var rows by remember { mutableStateOf<List<MtpRow>>(emptyList()) }
 var status by remember { mutableStateOf("Connect a camera, phone or MTP device through USB OTG.") }
 var busy by remember { mutableStateOf(false) }
 var deleteTarget by remember { mutableStateOf<MtpRow?>(null) }
 var createFolder by remember { mutableStateOf(false) }
 var folderName by remember { mutableStateOf("") }
 var selectedForDownload by remember { mutableStateOf<MtpRow?>(null) }

 fun refresh() {
  val device = mtp ?: return
  val parent = stack.last().first
  scope.launch {
   busy = true
   val result = withContext(Dispatchers.IO) { runCatching {
    (device.getObjectHandles(storageId, 0, parent) ?: intArrayOf()).mapNotNull { handle ->
     device.getObjectInfo(handle)?.let { info -> MtpRow(handle, info.name, info.format == MtpConstants.FORMAT_ASSOCIATION, info.compressedSizeLong) }
    }.sortedWith(compareByDescending<MtpRow> { it.folder }.thenBy { it.name.lowercase() })
   } }
   result.onSuccess { rows = it; status = "" }.onFailure { status = it.localizedMessage ?: "MTP listing failed." }
   busy = false
  }
 }

 fun connect(device: UsbDevice) {
  scope.launch {
   busy = true; status = "Opening USB MTP session…"
   val result = withContext(Dispatchers.IO) { runCatching {
    val connection = manager.openDevice(device) ?: error("Android could not open this USB device.")
    val candidate = MtpDevice(device)
    if (!candidate.open(connection)) error("The device did not accept an MTP session.")
    val ids = candidate.storageIds ?: error("The MTP device exposes no storage.")
    candidate to ids.map { id -> id to (candidate.getStorageInfo(id)?.description ?: ("Storage " + id)) }
   } }
   result.onSuccess { (candidate, ids) ->
    mtp?.close(); mtp = candidate; storageIds = ids; storageId = ids.first().first
    stack = listOf(-1 to "Storage root"); status = "Connected to " + (candidate.deviceInfo?.model ?: device.deviceName)
    refresh()
   }.onFailure { status = it.localizedMessage ?: "MTP connection failed." }
   busy = false
  }
 }

 DisposableEffect(context) {
  val receiver = object : BroadcastReceiver() {
   override fun onReceive(ctx: Context, intent: Intent) {
    if (intent.action != MTP_PERMISSION_ACTION) return
    val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
    val device = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
     else @Suppress("DEPRECATION") (intent.getParcelableExtra(UsbManager.EXTRA_DEVICE) as? UsbDevice)
    if (granted && device != null) connect(device) else status = "USB permission was denied."
   }
  }
  val filter = IntentFilter(MTP_PERMISSION_ACTION)
  if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED) else context.registerReceiver(receiver, filter)
  onDispose { runCatching { context.unregisterReceiver(receiver) }; mtp?.close(); mtp = null }
 }

 val uploadPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
  val device = mtp
  if (uri != null && device != null) scope.launch {
   busy = true
   val result = withContext(Dispatchers.IO) { runCatching {
    val doc = DocumentFile.fromSingleUri(context, uri) ?: error("Cannot read selected file metadata.")
    val pfd = context.contentResolver.openFileDescriptor(uri, "r") ?: error("Cannot open selected file.")
    pfd.use {
     val size = it.statSize
     require(size >= 0) { "The selected file size is unknown; MTP upload cannot proceed safely." }
     val info = MtpObjectInfo.Builder().setStorageId(storageId).setParent(stack.last().first)
      .setName(doc.name ?: "upload.bin").setFormat(MtpConstants.FORMAT_UNDEFINED).setCompressedSize(size).build()
     val created = device.sendObjectInfo(info) ?: error("MTP device rejected the new file.")
     if (!device.sendObject(created.objectHandle, size, it)) error("MTP data transfer failed.")
    }
   } }
   busy = false; status = result.fold({ "Upload completed." }, { it.localizedMessage ?: "MTP upload failed." }); refresh()
  }
 }
 val downloadPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
  val device = mtp; val row = selectedForDownload
  if (uri != null && device != null && row != null) scope.launch {
   busy = true
   val result = withContext(Dispatchers.IO) { runCatching {
    val pfd = context.contentResolver.openFileDescriptor(uri, "w") ?: error("Cannot open local destination.")
    pfd.use { if (!device.importFile(row.handle, it)) error("MTP device could not transfer the file.") }
   } }
   busy = false; status = result.fold({ "Download completed." }, { it.localizedMessage ?: "MTP download failed." }); selectedForDownload = null
  }
 }

 Dialog(onDismissRequest = onDismiss) {
  Surface(shape = MaterialTheme.shapes.extraLarge, modifier = Modifier.fillMaxWidth().heightIn(max = 720.dp)) {
   Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text("USB MTP explorer", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    if (mtp == null) {
     Text("MTP/PTP access uses Android USB host permission. Some phones expose MTP only through the system file picker.", style = MaterialTheme.typography.bodySmall)
     devices.forEach { device ->
      ListItem(headlineContent = { Text(device.productName ?: device.deviceName) },
       supportingContent = { Text("VID " + device.vendorId + " · PID " + device.productId) },
       leadingContent = { Icon(Icons.Default.Usb, null) },
       trailingContent = { TextButton(onClick = {
        if (manager.hasPermission(device)) connect(device) else {
         val pending = PendingIntent.getBroadcast(context, device.deviceId, Intent(MTP_PERMISSION_ACTION).setPackage(context.packageName),
          PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
         manager.requestPermission(device, pending)
        }
       }) { Text("Connect") } })
     }
     if (devices.isEmpty()) Text("No USB MTP/PTP interface detected. Connect a compatible device using an OTG adapter.")
    } else {
     Row(verticalAlignment = Alignment.CenterVertically) {
      Text("MTP storage", modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
      TextButton(onClick = { mtp?.close(); mtp = null; rows = emptyList(); storageIds = emptyList() }) { Text("Disconnect") }
     }
     var storageMenu by remember { mutableStateOf(false) }
     Box {
      OutlinedButton(onClick = { storageMenu = true }) { Text(storageIds.firstOrNull { it.first == storageId }?.second ?: "Storage") }
      DropdownMenu(expanded = storageMenu, onDismissRequest = { storageMenu = false }) {
       storageIds.forEach { pair -> DropdownMenuItem(text = { Text(pair.second) }, onClick = {
        storageId = pair.first; stack = listOf(-1 to "Storage root"); storageMenu = false; refresh()
       }) }
      }
     }
     Row(verticalAlignment = Alignment.CenterVertically) {
      Text(stack.joinToString(" / ") { it.second }, modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
      TextButton(onClick = { if (stack.size > 1) { stack = stack.dropLast(1); refresh() } }) { Text("Up") }
     }
     Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      TextButton(onClick = { createFolder = true }) { Text("New folder") }
      TextButton(onClick = { uploadPicker.launch(arrayOf("*/*")) }) { Text("Upload") }
      TextButton(onClick = { refresh() }) { Text("Refresh") }
     }
     LazyColumn(Modifier.weight(1f, fill = false).heightIn(max = 380.dp)) {
      items(rows, key = { it.handle }) { row ->
       ListItem(
        headlineContent = { Text(row.name, maxLines = 1) },
        supportingContent = { Text(if (row.folder) "Folder" else mtpHumanSize(row.size)) },
        leadingContent = { Icon(if (row.folder) Icons.Default.Folder else Icons.Default.InsertDriveFile, null) },
        trailingContent = {
         Row {
          if (!row.folder) IconButton(onClick = { selectedForDownload = row; downloadPicker.launch(row.name) }) { Icon(Icons.Default.Download, "Download") }
          IconButton(onClick = { deleteTarget = row }) { Icon(Icons.Default.Delete, "Delete") }
         }
        },
        modifier = Modifier.clickable(enabled = row.folder) { stack = stack + (row.handle to row.name); refresh() }
       )
      }
     }
    }
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { TextButton(onClick = onDismiss) { Text("Close") } }
   }
  }
 }
 if (createFolder) AlertDialog(onDismissRequest = { createFolder = false }, title = { Text("Create MTP folder") },
  text = { OutlinedTextField(folderName, { folderName = it }, label = { Text("Folder name") }, singleLine = true) },
  confirmButton = { TextButton(onClick = {
   val device = mtp
   if (device != null && folderName.isNotBlank()) scope.launch {
    busy = true
    val result: Result<List<MtpRow>> = withContext(Dispatchers.IO) {
     runCatching<List<MtpRow>> {
      val handles: IntArray = device.getObjectHandles(storageId, 0, parent) ?: intArrayOf()
      val mapped: List<MtpRow> = handles.mapNotNull { handle: Int ->
       val info: MtpObjectInfo? = device.getObjectInfo(handle)
       if (info == null) null else MtpRow(handle, info.name, info.format == MtpConstants.FORMAT_ASSOCIATION, info.compressedSizeLong)
      }
      mapped.sortedWith(compareByDescending<MtpRow> { it.folder }.thenBy { it.name.lowercase() })
     }
    }
    result.onSuccess { found: List<MtpRow> -> rows = found; status = "" }
     .onFailure { failure: Throwable -> status = failure.localizedMessage ?: "MTP listing failed." }
    busy = false; status = result.fold({ "Folder created." }, { it.localizedMessage ?: "Folder creation failed." }); folderName = ""; refresh()
   }
   createFolder = false
  }) { Text("Create") } }, dismissButton = { TextButton(onClick = { createFolder = false }) { Text("Cancel") } })
 deleteTarget?.let { row -> AlertDialog(onDismissRequest = { deleteTarget = null }, title = { Text("Delete MTP item?") },
  text = { Text("Delete " + row.name + " from the connected device?") },
  confirmButton = { TextButton(onClick = {
   val device = mtp
   if (device != null) scope.launch {
    busy = true
    val result = withContext(Dispatchers.IO) { runCatching { if (!device.deleteObject(row.handle)) error("MTP device refused deletion.") } }
    busy = false; status = result.fold({ "Deleted." }, { it.localizedMessage ?: "Delete failed." }); refresh()
   }
   deleteTarget = null
  }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
  dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } })
 }
}

private fun mtpHumanSize(bytes: Long): String {
 if (bytes < 1024) return bytes.toString() + " B"
 if (bytes < 1024L * 1024) return String.format("%.1f KB", bytes / 1024.0)
 if (bytes < 1024L * 1024 * 1024) return String.format("%.1f MB", bytes / (1024.0 * 1024))
 return String.format("%.2f GB", bytes / (1024.0 * 1024 * 1024))
}
