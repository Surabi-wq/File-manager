package com.surabi.nexafiles.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.platform.LocalContext
import androidx.documentfile.provider.DocumentFile
import com.surabi.nexafiles.adb.AdbTcpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun AdbDialog(onDismiss: () -> Unit) {
 val context = LocalContext.current
 var host by remember { mutableStateOf("") }
 var port by remember { mutableStateOf("5555") }
 var command by remember { mutableStateOf("id") }
 var remotePath by remember { mutableStateOf("/sdcard/Download/") }
 var output by remember { mutableStateOf("") }
 var busy by remember { mutableStateOf(false) }
 val scope = rememberCoroutineScope()

 val uploadPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
  val p = port.toIntOrNull()
  if (uri != null && p != null) {
   val source = DocumentFile.fromSingleUri(context, uri)
   if (source == null) output = "Cannot read selected file."
   else scope.launch {
    busy = true; output = "Pushing file through authenticated ADB…"
    val result = withContext(Dispatchers.IO) { runCatching { AdbTcpClient.push(context, host.trim(), p, source, remotePath.trim()) } }
    busy = false; output = result.fold({ "Push completed." }, { "Push failed: " + (it.localizedMessage ?: "unknown error") })
   }
  }
 }
 val downloadPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
  val p = port.toIntOrNull()
  if (uri != null && p != null) {
   val target = DocumentFile.fromSingleUri(context, uri)
   if (target == null) output = "Cannot open local destination."
   else scope.launch {
    busy = true; output = "Pulling file through authenticated ADB…"
    val result = withContext(Dispatchers.IO) { runCatching { AdbTcpClient.pull(context, host.trim(), p, remotePath.trim(), target) } }
    busy = false; output = result.fold({ "Pull completed." }, { "Pull failed: " + (it.localizedMessage ?: "unknown error") })
   }
  }
 }

 Dialog(onDismissRequest = onDismiss) {
  Surface(shape = MaterialTheme.shapes.extraLarge, modifier = Modifier.fillMaxWidth()) {
   Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Text("ADB over network", style = MaterialTheme.typography.titleLarge)
    Text("Enable Developer options and ADB TCP/IP on the target device first. This uses the legacy authenticated TCP transport (usually port 5555). Modern Wireless Debugging pairing is not supported. Accept the RSA authorization prompt on the target device.", style = MaterialTheme.typography.bodySmall)
    OutlinedTextField(host, { host = it }, label = { Text("Device IP address") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(port, { port = it.filter(Char::isDigit) }, label = { Text("ADB TCP port (usually 5555)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(remotePath, { remotePath = it }, label = { Text("Absolute remote file path") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
     OutlinedButton(enabled = !busy && host.isNotBlank() && port.toIntOrNull() != null && remotePath.startsWith("/"), onClick = { uploadPicker.launch(arrayOf("*/*")) }, modifier = Modifier.weight(1f)) { Text("Push file") }
     OutlinedButton(enabled = !busy && host.isNotBlank() && port.toIntOrNull() != null && remotePath.startsWith("/"), onClick = {
      downloadPicker.launch(remotePath.substringAfterLast('/').ifBlank { "adb-download.bin" })
     }, modifier = Modifier.weight(1f)) { Text("Pull file") }
    }
    OutlinedTextField(command, { command = it }, label = { Text("Shell command") }, modifier = Modifier.fillMaxWidth())
    Button(enabled = !busy && host.isNotBlank() && port.toIntOrNull() != null, onClick = {
     busy = true; output = "Connecting and waiting for device authorization…"
     scope.launch {
      val result = withContext(Dispatchers.IO) { runCatching { AdbTcpClient.shell(context, host.trim(), port.toInt(), command) } }
      output = result.fold({ it.ifBlank { "(no output)" } }, { "ADB error: " + (it.localizedMessage ?: "Connection failed") })
      busy = false
     }
    }, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Working…" else "Run shell command") }
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (output.isNotBlank()) Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.medium) {
     Text(output, Modifier.fillMaxWidth().padding(10.dp), style = MaterialTheme.typography.bodySmall)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { TextButton(onClick = onDismiss) { Text("Close") } }
   }
  }
 }
}
