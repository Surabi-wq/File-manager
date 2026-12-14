package com.surabi.nexafiles.storage

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import org.json.JSONArray
import org.json.JSONObject

data class FileHistoryEntry(val uri: String, val name: String, val directory: Boolean)

object FileHistoryStore {
 private const val PREFS = "nexa_file_history"
 private const val RECENT = "recent"
 private const val BOOKMARKS = "bookmarks"
 fun recent(context: Context): List<FileHistoryEntry> = read(context, RECENT)
 fun bookmarks(context: Context): List<FileHistoryEntry> = read(context, BOOKMARKS)
 fun addRecent(context: Context, file: DocumentFile) {
  val item = FileHistoryEntry(file.uri.toString(), file.name ?: "Unnamed", file.isDirectory)
  val items = (listOf(item) + recent(context).filterNot { it.uri == item.uri }).take(50)
  write(context, RECENT, items)
 }
 fun addBookmark(context: Context, file: DocumentFile) {
  val item = FileHistoryEntry(file.uri.toString(), file.name ?: "Unnamed", file.isDirectory)
  write(context, BOOKMARKS, (listOf(item) + bookmarks(context).filterNot { it.uri == item.uri }).take(100))
 }
 fun removeBookmark(context: Context, uri: String) = write(context, BOOKMARKS, bookmarks(context).filterNot { it.uri == uri })
 fun isBookmarked(context: Context, uri: Uri): Boolean = bookmarks(context).any { it.uri == uri.toString() }
 private fun read(context: Context, key: String): List<FileHistoryEntry> = runCatching {
  val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(key, "[]") ?: "[]"
  val json = JSONArray(raw)
  (0 until json.length()).mapNotNull { index ->
   val item = json.optJSONObject(index) ?: return@mapNotNull null
   FileHistoryEntry(item.optString("uri"), item.optString("name"), item.optBoolean("directory"))
  }
 }.getOrDefault(emptyList())
 private fun write(context: Context, key: String, items: List<FileHistoryEntry>) {
  val json = JSONArray()
  items.forEach { item -> json.put(JSONObject().put("uri", item.uri).put("name", item.name).put("directory", item.directory)) }
  context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(key, json.toString()).apply()
 }
}
