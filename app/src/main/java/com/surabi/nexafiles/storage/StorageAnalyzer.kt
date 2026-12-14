package com.surabi.nexafiles.storage
import androidx.documentfile.provider.DocumentFile
data class StorageReport(val files: Long, val folders: Long, val bytes: Long, val largest: List<Pair<String, Long>>, val extensions: Map<String, Long>)
object StorageAnalyzer {
 fun analyze(root: DocumentFile, maxDepth: Int = 80): StorageReport {
  var files = 0L; var folders = 0L; var bytes = 0L; val largest = mutableListOf<Pair<String, Long>>(); val extensions = mutableMapOf<String, Long>()
  fun walk(dir: DocumentFile, depth: Int) { require(depth <= maxDepth) { "Folder depth limit reached; analysis stopped." }
   dir.listFiles().forEach { item -> if (item.isDirectory) { folders++; walk(item, depth + 1) } else {
    files++; val size = item.length().coerceAtLeast(0); bytes += size; largest.add((item.name ?: "Unnamed") to size)
    val ext = item.name?.substringAfterLast('.', "")?.lowercase()?.takeIf { it.isNotBlank() } ?: "(no extension)"; extensions[ext] = (extensions[ext] ?: 0L) + size
   } }
  }
  walk(root, 0); return StorageReport(files, folders, bytes, largest.sortedByDescending { it.second }.take(10), extensions.toList().sortedByDescending { it.second }.take(12).toMap())
 }
}
