package com.surabi.nexafiles.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.surabi.nexafiles.storage.FileHistoryEntry
import com.surabi.nexafiles.storage.FileHistoryStore

@Composable
fun FileHistoryDialog(onDismiss: () -> Unit, onOpen: (FileHistoryEntry) -> Unit) {
 val context = LocalContext.current
 var tab by remember { mutableIntStateOf(0) }
 var refresh by remember { mutableIntStateOf(0) }
 val entries = remember(tab, refresh) {
  if (tab == 0) FileHistoryStore.recent(context) else FileHistoryStore.bookmarks(context)
 }
 Dialog(onDismissRequest = onDismiss) {
  Surface(shape = MaterialTheme.shapes.extraLarge, modifier = Modifier.fillMaxWidth().heightIn(max = 620.dp)) {
   Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text("Your files", style = MaterialTheme.typography.titleLarge)
    TabRow(selectedTabIndex = tab) {
     Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Recent") }, icon = { Icon(Icons.Default.History, null) })
     Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Bookmarks") }, icon = { Icon(Icons.Default.Bookmark, null) })
    }
    if (entries.isEmpty()) Text(if (tab == 0) "No recently opened files." else "No bookmarks yet.", modifier = Modifier.padding(16.dp))
    else LazyColumn(Modifier.heightIn(max = 450.dp)) {
     items(entries, key = { it.uri }) { item ->
      ListItem(
       headlineContent = { Text(item.name, maxLines = 1) },
       supportingContent = { Text(if (item.directory) "Folder" else "File") },
       leadingContent = { Icon(if (item.directory) Icons.Default.Folder else Icons.Default.InsertDriveFile, null) },
       trailingContent = {
        if (tab == 1) IconButton(onClick = { FileHistoryStore.removeBookmark(context, item.uri); refresh++ }) { Icon(Icons.Default.Delete, "Remove bookmark") }
       },
       modifier = Modifier.clickable { onOpen(item) }
      )
     }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { TextButton(onClick = onDismiss) { Text("Close") } }
   }
  }
 }
}
