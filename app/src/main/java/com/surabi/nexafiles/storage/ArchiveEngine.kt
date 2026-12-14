package com.surabi.nexafiles.storage
import android.content.Context
import androidx.documentfile.provider.DocumentFile
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
object ArchiveEngine {
 fun createZip(context: Context, sources: List<DocumentFile>, destination: DocumentFile, archiveName: String): DocumentFile {
  require(sources.isNotEmpty()) { "Select at least one item." }
  val target = destination.createFile("application/zip", if (archiveName.endsWith(".zip", true)) archiveName else "$archiveName.zip") ?: error("Cannot create ZIP.")
  try { ZipOutputStream(BufferedOutputStream(context.contentResolver.openOutputStream(target.uri) ?: error("Cannot open archive output"))).use { zip -> sources.forEach { addDocument(context, zip, it, it.name ?: "item") } } }
  catch (e: Exception) { target.delete(); throw e }
  return target
 }
 private fun addDocument(context: Context, zip: ZipOutputStream, doc: DocumentFile, entryName: String) {
  if (doc.isDirectory) { val prefix = entryName.trimEnd('/') + "/"; zip.putNextEntry(ZipEntry(prefix)); zip.closeEntry(); doc.listFiles().forEach { addDocument(context, zip, it, prefix + (it.name ?: "item")) } }
  else { zip.putNextEntry(ZipEntry(entryName)); context.contentResolver.openInputStream(doc.uri)?.use { it.copyTo(zip) } ?: error("Cannot read \${doc.name}"); zip.closeEntry() }
 }
 fun extractZip(context: Context, archive: DocumentFile, destination: DocumentFile): Int {
  require(destination.canWrite()) { "Destination is not writable." }; var count = 0
  context.contentResolver.openInputStream(archive.uri).use { raw -> ZipInputStream(BufferedInputStream(raw ?: error("Cannot read ZIP"))).use { zip ->
   while (true) { val entry = zip.nextEntry ?: break; val clean = entry.name.replace('\\\\', '/').trimEnd('/')
    require(clean.isNotBlank() && !clean.startsWith("/") && clean.split('/').none { it == ".." || it.isBlank() }) { "Unsafe ZIP entry rejected: \${entry.name}" }
    val parts = clean.split('/'); var parent = destination
    parts.dropLast(1).forEach { part -> parent = parent.findFile(part) ?: parent.createDirectory(part) ?: error("Cannot create folder $part") }
    val leaf = parts.last()
    if (entry.isDirectory) parent.findFile(leaf) ?: parent.createDirectory(leaf) ?: error("Cannot create folder $leaf")
    else { val out = parent.createFile("application/octet-stream", uniqueName(parent, leaf)) ?: error("Cannot create $leaf")
     context.contentResolver.openOutputStream(out.uri).use { output -> (output ?: error("Cannot write $leaf")).also { zip.copyTo(it) } }; count++ }
    zip.closeEntry()
   }
  } }
  return count
 }
 private fun uniqueName(parent: DocumentFile, name: String): String {
  if (parent.findFile(name) == null) return name
  val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length; var i = 1
  while (parent.findFile("\${name.substring(0, dot)} ($i)\${name.substring(dot)}") != null) i++
  return "\${name.substring(0, dot)} ($i)\${name.substring(dot)}"
 }
}
