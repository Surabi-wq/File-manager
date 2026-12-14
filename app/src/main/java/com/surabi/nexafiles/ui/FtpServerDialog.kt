package com.surabi.nexafiles.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.documentfile.provider.DocumentFile
import com.surabi.nexafiles.network.FtpServerService
import com.surabi.nexafiles.network.LocalFtpServer

@Composable
fun FtpServerDialog(onDismiss: () -> Unit) {
 val context = LocalContext.current
 var root by remember { mutableStateOf<DocumentFile?>(null) }
 var username by remember { mutableStateOf("nexa") }
 var password by remember { mutableStateOf("") }
 var port by remember { mutableStateOf("2121") }
 var running by remember { mutableStateOf(LocalFtpServer.isRunning()) }
 var message by remember { mutableStateOf("") }
 val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
  if (uri != null) runCatching {
   context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
   root = DocumentFile.fromTreeUri(context, uri)
  }.onFailure { message = it.localizedMessage ?: "Could not grant folder access." }
 }
 Dialog(onDismissRequest = onDismiss) {
  Surface(shape = MaterialTheme.shapes.extraLarge, modifier = Modifier.fillMaxWidth()) {
   Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Text("Local FTP server", style = MaterialTheme.typography.titleLarge)
    Text("Shares only the folder you explicitly select. FTP traffic is not encrypted; use it only on a trusted local network and choose a strong password.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    OutlinedButton(onClick = { picker.launch(null) }, modifier = Modifier.fillMaxWidth()) { Text(root?.name ?: "Choose shared folder") }
    OutlinedTextField(username, { username = it }, label = { Text("FTP username") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(password, { password = it }, label = { Text("FTP password (10+ characters)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(port, { port = it.filter(Char::isDigit) }, label = { Text("Port (1024–65535)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    if (running) {
     Text("Server active: " + LocalFtpServer.endpoint(), style = MaterialTheme.typography.bodyMedium)
     Button(onClick = { FtpServerService.stop(context); running = false; message = "FTP server stopped." }, modifier = Modifier.fillMaxWidth()) { Text("Stop server") }
    } else {
     Button(enabled = root != null && password.length >= 10 && port.toIntOrNull()?.let { it in 1024..65535 } == true, onClick = {
      runCatching {
       FtpServerService.start(context, root!!.uri, username.trim(), password, port.toInt())
       running = true
       message = "FTP server is starting. Check the persistent notification for status."
      }.onFailure { message = it.localizedMessage ?: "Could not start FTP server." }
     }, modifier = Modifier.fillMaxWidth()) { Text("Start FTP server") }
    }
    if (message.isNotBlank()) Text(message, style = MaterialTheme.typography.bodySmall)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { TextButton(onClick = onDismiss) { Text("Close") } }
   }
  }
 }
}
