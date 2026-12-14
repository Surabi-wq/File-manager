package com.surabi.nexafiles.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.platform.LocalContext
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
 var output by remember { mutableStateOf("") }
 var busy by remember { mutableStateOf(false) }
 val scope = rememberCoroutineScope()
 Dialog(onDismissRequest = onDismiss) {
  Surface(shape = MaterialTheme.shapes.extraLarge, modifier = Modifier.fillMaxWidth()) {
   Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Text("ADB over network", style = MaterialTheme.typography.titleLarge)
    Text("Enable Android Developer options and ADB TCP/IP on the target device first. This uses the legacy authenticated TCP transport; modern Wireless Debugging pairing is not implemented here.", style = MaterialTheme.typography.bodySmall)
    OutlinedTextField(host, { host = it }, label = { Text("Device IP address") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(port, { port = it.filter(Char::isDigit) }, label = { Text("ADB TCP port (usually 5555)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(command, { command = it }, label = { Text("Shell command") }, modifier = Modifier.fillMaxWidth())
    Button(enabled = !busy && host.isNotBlank() && port.toIntOrNull() != null, onClick = {
     busy = true; output = "Connecting and waiting for device authorization…"
     scope.launch {
      val result = withContext(Dispatchers.IO) { runCatching { AdbTcpClient.shell(context, host.trim(), port.toInt(), command) } }
      output = result.fold({ it.ifBlank { "(no output)" } }, { "ADB error: " + (it.localizedMessage ?: "Connection failed") })
      busy = false
     }
    }, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Connecting…" else "Run command") }
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (output.isNotBlank()) Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.medium) {
     Text(output, Modifier.fillMaxWidth().padding(10.dp), style = MaterialTheme.typography.bodySmall)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { TextButton(onClick = onDismiss) { Text("Close") } }
   }
  }
 }
}
