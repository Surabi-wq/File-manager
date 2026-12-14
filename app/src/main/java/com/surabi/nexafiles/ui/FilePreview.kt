package com.surabi.nexafiles.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.Environment
import android.os.StatFs
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

@Composable
fun FileThumbnail(file: DocumentFile, modifier: Modifier = Modifier) {
 val context = LocalContext.current
 val type = file.type.orEmpty()
 val bitmap by produceState<Bitmap?>(initialValue = null, file.uri, type) {
  value = withContext(Dispatchers.IO) {
   runCatching {
    if (type.startsWith("image/")) {
     val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
     context.contentResolver.openInputStream(file.uri).use { BitmapFactory.decodeStream(it, null, bounds) }
     var sample = 1
     while (bounds.outWidth / sample > 256 || bounds.outHeight / sample > 256) sample *= 2
     val options = BitmapFactory.Options().apply { inSampleSize = sample.coerceAtLeast(1) }
     context.contentResolver.openInputStream(file.uri).use { BitmapFactory.decodeStream(it, null, options) }
    } else if (type.startsWith("video/")) {
     val retriever = MediaMetadataRetriever()
     try {
      retriever.setDataSource(context, file.uri)
      val frame = if (Build.VERSION.SDK_INT >= 27) retriever.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 256, 256)
       else retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
      if (frame != null && (frame.width > 256 || frame.height > 256)) {
       val scale = minOf(256f / frame.width, 256f / frame.height)
       Bitmap.createScaledBitmap(frame, (frame.width * scale).toInt().coerceAtLeast(1), (frame.height * scale).toInt().coerceAtLeast(1), true)
      } else frame
     } finally { retriever.release() }
    } else null
   }.getOrNull()
  }
 }
 if (bitmap != null) Image(bitmap!!.asImageBitmap(), contentDescription = file.name, contentScale = ContentScale.Crop, modifier = modifier.clip(RoundedCornerShape(12.dp)))
 else Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
  Icon(if (type.startsWith("image/")) Icons.Default.Image else if (type.startsWith("video/")) Icons.Default.Movie else Icons.Default.InsertDriveFile,
   contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
 }
}

@Composable
fun StorageCapacityCard() {
 val stats = remember { runCatching { StatFs(Environment.getDataDirectory().path) }.getOrNull() }
 val total = stats?.totalBytes ?: 0L
 val free = stats?.availableBytes ?: 0L
 val used = (total - free).coerceAtLeast(0)
 if (total > 0) Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(14.dp)) {
  Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
   Row(verticalAlignment = Alignment.CenterVertically) {
    Text("Internal storage", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
    Text(humanSize(used) + " / " + humanSize(total), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
   }
   LinearProgressIndicator(progress = { (used.toFloat() / total.toFloat()).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
   Text(humanSize(free) + " available", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
  }
 }
}

@Composable
fun FilePreviewDialog(file: DocumentFile, onDismiss: () -> Unit) {
 val context = LocalContext.current
 val type = file.type.orEmpty()
 val isText = type.startsWith("text/") || file.name.orEmpty().substringAfterLast('.', "").lowercase() in setOf("json", "xml", "md", "log", "kt", "java", "csv", "ini", "yaml", "yml")
 var text by remember(file.uri) { mutableStateOf<String?>(null) }
 var previewError by remember(file.uri) { mutableStateOf<String?>(null) }
 LaunchedEffect(file.uri) {
  if (isText) {
   val result = withContext(Dispatchers.IO) { runCatching {
    context.contentResolver.openInputStream(file.uri).use { input ->
     val source = input ?: error("Cannot read this file.")
     val output = ByteArrayOutputStream()
     val buffer = ByteArray(8192)
     var remaining = 512 * 1024
     while (remaining > 0) {
      val count = source.read(buffer, 0, minOf(buffer.size, remaining))
      if (count < 0) break
      output.write(buffer, 0, count); remaining -= count
     }
     String(output.toByteArray(), Charsets.UTF_8) + if (remaining == 0) "\n\n[Preview truncated at 512 KB]" else ""
    }
   } }
   result.onSuccess { text = it }.onFailure { previewError = it.localizedMessage ?: "Preview unavailable." }
  }
 }
 AlertDialog(onDismissRequest = onDismiss, title = { Text(file.name ?: "Preview", maxLines = 1) },
  text = {
   when {
    type.startsWith("image/") || type.startsWith("video/") -> FileThumbnail(file, Modifier.fillMaxWidth().height(260.dp))
    isText -> when {
     text != null -> Text(text!!, Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()), style = MaterialTheme.typography.bodySmall)
     previewError != null -> Text(previewError!!, color = MaterialTheme.colorScheme.error)
     else -> CircularProgressIndicator()
    }
    else -> Text("This format is not rendered inside Nexa Files. Use Open to launch a compatible Android app.")
   }
  },
  confirmButton = { TextButton(onClick = {
   runCatching {
    val mime = context.contentResolver.getType(file.uri) ?: "*/*"
    context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
     setDataAndType(file.uri, mime); addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
    })
   }
   onDismiss()
  }) { Text("Open with…") } },
  dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } })
}

private fun humanSize(bytes: Long): String {
 if (bytes < 1024) return bytes.toString() + " B"
 if (bytes < 1024L * 1024) return String.format("%.1f KB", bytes / 1024.0)
 if (bytes < 1024L * 1024 * 1024) return String.format("%.1f MB", bytes / (1024.0 * 1024))
 return String.format("%.2f GB", bytes / (1024.0 * 1024 * 1024))
}
