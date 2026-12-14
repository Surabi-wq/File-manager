package com.surabi.nexafiles.storage

import android.content.Context
import androidx.documentfile.provider.DocumentFile
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * ZIP operations backed by Android's Storage Access Framework.
 *
 * Extraction limits are deliberate safeguards against ZIP bombs and pathological
 * archives. They are not intended as a replacement for device free-space checks.
 */
object ArchiveEngine {
    private const val BUFFER_SIZE = 32 * 1024
    private const val MAX_ENTRIES = 20_000
    private const val MAX_ENTRY_BYTES = 512L * 1024 * 1024
    private const val MAX_TOTAL_BYTES = 2L * 1024 * 1024 * 1024
    private const val MAX_PATH_LENGTH = 4_096
    private const val MAX_SEGMENT_LENGTH = 255
    private const val MAX_PATH_DEPTH = 64

    fun createZip(
        context: Context,
        sources: List<DocumentFile>,
        destination: DocumentFile,
        archiveName: String
    ): DocumentFile {
        require(sources.isNotEmpty()) { "Select at least one item." }
        require(destination.isDirectory && destination.canWrite()) { "Destination is not writable." }
        val safeName = archiveName.trim().ifBlank { "Archive" }
            .let { if (it.endsWith(".zip", true)) it else "$it.zip" }
        require('/' !in safeName && '\\' !in safeName && safeName != "." && safeName != "..") {
            "Invalid archive name."
        }
        val target = destination.createFile("application/zip", safeName)
            ?: error("Cannot create ZIP. A file with that name may already exist.")
        try {
            ZipOutputStream(
                BufferedOutputStream(
                    context.contentResolver.openOutputStream(target.uri)
                        ?: error("Cannot open archive output.")
                )
            ).use { zip ->
                sources.forEach { source ->
                    addDocument(context, zip, source, source.name ?: "item", 0)
                }
            }
        } catch (e: Exception) {
            target.delete()
            throw e
        }
        return target
    }

    private fun addDocument(
        context: Context,
        zip: ZipOutputStream,
        doc: DocumentFile,
        entryName: String,
        depth: Int
    ) {
        require(depth <= MAX_PATH_DEPTH) { "Folder nesting is too deep to archive safely." }
        val normalized = entryName.replace('\\', '/')
        require(normalized.length <= MAX_PATH_LENGTH && normalized.split('/').none {
            it.isBlank() || it == "." || it == ".." || it.length > MAX_SEGMENT_LENGTH
        }) { "Invalid file path in archive: $entryName" }

        if (doc.isDirectory) {
            val prefix = normalized.trimEnd('/') + "/"
            zip.putNextEntry(ZipEntry(prefix))
            zip.closeEntry()
            doc.listFiles().forEach { child ->
                addDocument(context, zip, child, "$prefix${child.name ?: "item"}", depth + 1)
            }
        } else {
            zip.putNextEntry(ZipEntry(normalized))
            context.contentResolver.openInputStream(doc.uri)?.use { input ->
                input.copyTo(zip, BUFFER_SIZE)
            } ?: error("Cannot read ${doc.name}.")
            zip.closeEntry()
        }
    }

    fun extractZip(context: Context, archive: DocumentFile, destination: DocumentFile): Int {
        require(destination.isDirectory && destination.canWrite()) {
            "Destination is not a writable folder."
        }

        var count = 0
        var extractedFiles = 0
        var totalBytes = 0L
        val created = mutableListOf<DocumentFile>()

        try {
            context.contentResolver.openInputStream(archive.uri).use { raw ->
                ZipInputStream(BufferedInputStream(raw ?: error("Cannot read ZIP."))).use { zip ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        count++
                        require(count <= MAX_ENTRIES) {
                            "Archive contains too many entries (limit: $MAX_ENTRIES)."
                        }

                        val clean = validateEntryPath(entry.name)
                        val parts = clean.split('/')
                        var parent = destination

                        parts.dropLast(1).forEach { part ->
                            val existing = parent.findFile(part)
                            parent = if (existing != null) {
                                require(existing.isDirectory) {
                                    "Cannot extract: '$part' conflicts with an existing file."
                                }
                                existing
                            } else {
                                (parent.createDirectory(part)
                                    ?: error("Cannot create folder '$part'.")).also(created::add)
                            }
                        }

                        val leaf = parts.last()
                        if (entry.isDirectory) {
                            val existing = parent.findFile(leaf)
                            if (existing != null) {
                                require(existing.isDirectory) {
                                    "Cannot extract: '$leaf' conflicts with an existing file."
                                }
                            } else {
                                created += parent.createDirectory(leaf)
                                    ?: error("Cannot create folder '$leaf'.")
                            }
                        } else {
                            val outputName = uniqueName(parent, leaf)
                            val output = parent.createFile("application/octet-stream", outputName)
                                ?: error("Cannot create '$outputName'.")
                            created += output
                            var entryBytes = 0L
                            context.contentResolver.openOutputStream(output.uri).use { stream ->
                                val target = stream ?: error("Cannot write '$outputName'.")
                                while (true) {
                                    val read = zip.read(buffer)
                                    if (read < 0) break
                                    entryBytes += read
                                    totalBytes += read
                                    require(entryBytes <= MAX_ENTRY_BYTES) {
                                        "Entry '$leaf' exceeds the 512 MiB extraction limit."
                                    }
                                    require(totalBytes <= MAX_TOTAL_BYTES) {
                                        "Archive exceeds the 2 GiB extraction limit."
                                    }
                                    target.write(buffer, 0, read)
                                }
                            }
                            extractedFiles++
                        }
                        zip.closeEntry()
                    }
                }
            }
        } catch (e: Exception) {
            created.asReversed().forEach { runCatching { it.delete() } }
            throw e
        }
        return extractedFiles
    }

    private fun validateEntryPath(entryName: String): String {
        val clean = entryName.replace('\\', '/').trimEnd('/')
        require(clean.isNotBlank() && clean.length <= MAX_PATH_LENGTH && !clean.startsWith('/')) {
            "Unsafe ZIP path rejected."
        }
        val parts = clean.split('/')
        require(parts.size <= MAX_PATH_DEPTH + 1 && parts.all { part ->
            part.isNotBlank() && part != "." && part != ".." &&
                part.length <= MAX_SEGMENT_LENGTH &&
                !part.contains(':') &&
                part.none { it == '\u0000' || it.code < 0x20 }
        }) { "Unsafe ZIP entry rejected: $entryName" }
        return clean
    }

    private fun uniqueName(parent: DocumentFile, name: String): String {
        if (parent.findFile(name) == null) return name
        val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
        var index = 1
        while (parent.findFile("${name.substring(0, dot)} ($index)${name.substring(dot)}") != null) {
            index++
        }
        return "${name.substring(0, dot)} ($index)${name.substring(dot)}"
    }
}
