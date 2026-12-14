package com.surabi.nexafiles.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import com.surabi.nexafiles.storage.DeepSearchEngine
import com.surabi.nexafiles.storage.DeepSearchReport
import com.surabi.nexafiles.storage.DeepSearchResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

@Composable
fun DeepSearchDialog(
    selectedRoot: DocumentFile?,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var sharedStorage by remember { mutableStateOf(DeepSearchEngine.hasSharedStorageAccess()) }
    var includeHidden by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var scanned by remember { mutableIntStateOf(0) }
    var report by remember { mutableStateOf<DeepSearchReport?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Deep search", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it; report = null; error = null },
                    label = { Text("File or folder name") },
                    placeholder = { Text("Example: invoice, .pdf, backup") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Search scope", style = MaterialTheme.typography.labelLarge)
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    RadioButton(
                        selected = !sharedStorage,
                        onClick = { sharedStorage = false },
                        enabled = selectedRoot != null
                    )
                    Column(Modifier.weight(1f)) {
                        Text("Selected folder")
                        Text("Recursively search the folder granted through Android's picker.", style = MaterialTheme.typography.bodySmall)
                    }
                }
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    RadioButton(
                        selected = sharedStorage,
                        onClick = { sharedStorage = true },
                        enabled = DeepSearchEngine.hasSharedStorageAccess()
                    )
                    Column(Modifier.weight(1f)) {
                        Text("Entire shared storage")
                        Text(
                            if (DeepSearchEngine.hasSharedStorageAccess()) "Search shared internal storage and accessible removable volumes."
                            else "Requires Android's special All files access permission.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Checkbox(checked = includeHidden, onCheckedChange = { includeHidden = it })
                    Text("Include hidden files and folders")
                }
                if (!DeepSearchEngine.hasSharedStorageAccess()) {
                    TextButton(onClick = {
                        if (Build.VERSION.SDK_INT >= 30) {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                                        .setData(Uri.parse("package:${context.packageName}"))
                                )
                            }.onFailure {
                                context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                            }
                        }
                    }) { Text("Open Android storage access settings") }
                }
                if (busy) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("Scanned $scanned folders…", style = MaterialTheme.typography.bodySmall)
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                report?.let { result ->
                    Text(
                        "${result.results.size} matches · ${result.scannedDirectories} folders scanned · ${result.inaccessibleDirectories} inaccessible",
                        style = MaterialTheme.typography.labelMedium
                    )
                    if (result.truncated) {
                        Text("Results are limited to 500 matches, 50,000 folders and 80 folder levels.", color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.bodySmall)
                    }
                    LazyColumn(Modifier.heightIn(max = 280.dp)) {
                        items(result.results, key = { it.path }) { item ->
                            DeepSearchResultRow(item)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && query.isNotBlank() && (sharedStorage || selectedRoot != null),
                onClick = {
                    busy = true
                    scanned = 0
                    report = null
                    error = null
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            runCatching {
                                if (sharedStorage) {
                                    DeepSearchEngine.searchSharedStorage(query, includeHidden) { scanned = it }
                                } else {
                                    DeepSearchEngine.searchSafTree(
                                        selectedRoot ?: error("Choose a folder first."),
                                        query,
                                        includeHidden
                                    ) { scanned = it }
                                }
                            }
                        }
                        busy = false
                        result.onSuccess { report = it }.onFailure {
                            error = it.localizedMessage ?: "Search failed."
                        }
                    }
                }
            ) { Text(if (busy) "Searching…" else "Search") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Close") } }
    )
}

@Composable
private fun DeepSearchResultRow(item: DeepSearchResult) {
    val context = LocalContext.current
    Column(
        Modifier.fillMaxWidth().clickable {
            if (item.path.startsWith("content://")) {
                runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(Uri.parse(item.path), context.contentResolver.getType(Uri.parse(item.path)) ?: "*/*")
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                    )
                }
            } else if (!item.directory) {
                runCatching {
                    val file = java.io.File(item.path)
                    val uri = androidx.core.content.FileProvider.getUriForFile(
                        context,
                        context.packageName + ".fileprovider",
                        file
                    )
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(uri, "*/*")
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                    )
                }
            }
        }.padding(vertical = 6.dp)
    ) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Icon(if (item.directory) Icons.Default.Folder else Icons.Default.InsertDriveFile, null)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(item.name, fontWeight = FontWeight.Medium, maxLines = 1)
                Text(item.path, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                if (!item.directory) Text(
                    android.text.format.Formatter.formatFileSize(context, item.size) + " · " +
                        if (item.modified > 0) DateFormat.getDateTimeInstance().format(Date(item.modified)) else "Unknown date",
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}
