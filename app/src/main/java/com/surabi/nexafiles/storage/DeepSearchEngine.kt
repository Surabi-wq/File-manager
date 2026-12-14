package com.surabi.nexafiles.storage

import android.os.Build
import android.os.Environment
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File

data class DeepSearchResult(
    val name: String,
    val path: String,
    val directory: Boolean,
    val size: Long,
    val modified: Long
)

data class DeepSearchReport(
    val results: List<DeepSearchResult>,
    val scannedDirectories: Int,
    val inaccessibleDirectories: Int,
    val truncated: Boolean
)

/**
 * Bounded, cancellable recursive name search.
 *
 * Shared-storage mode is available only with Android's explicit all-files
 * access. SAF mode is confined to the directory tree the user selected.
 */
object DeepSearchEngine {
    private const val MAX_RESULTS = 500
    private const val MAX_DIRECTORIES = 50_000
    private const val MAX_DEPTH = 80

    fun hasSharedStorageAccess(): Boolean =
        Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager()

    suspend fun searchSharedStorage(
        query: String,
        includeHidden: Boolean,
        onProgress: (Int) -> Unit = {}
    ): DeepSearchReport {
        require(hasSharedStorageAccess()) {
            "Grant Android's All files access first, or search inside a folder selected through Android's system picker."
        }
        val root = Environment.getExternalStorageDirectory()
        require(root.exists() && root.isDirectory && root.canRead()) {
            "Shared storage is not readable on this device."
        }
        return searchFiles(root, query, includeHidden, onProgress)
    }

    suspend fun searchSafTree(
        root: DocumentFile,
        query: String,
        includeHidden: Boolean,
        onProgress: (Int) -> Unit = {}
    ): DeepSearchReport {
        require(root.isDirectory && root.canRead()) { "Selected folder is not readable." }
        val results = mutableListOf<DeepSearchResult>()
        val stack = ArrayDeque<Pair<DocumentFile, Int>>()
        stack.addLast(root to 0)
        var scanned = 0
        var inaccessible = 0
        var truncated = false
        val needle = query.trim()

        while (stack.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            if (scanned >= MAX_DIRECTORIES || results.size >= MAX_RESULTS) {
                truncated = true
                break
            }
            val (folder, depth) = stack.removeLast()
            val children = runCatching { folder.listFiles().toList() }.getOrElse {
                inaccessible++
                emptyList()
            }
            scanned++
            if (scanned % 25 == 0) onProgress(scanned)
            children.forEach { child ->
                currentCoroutineContext().ensureActive()
                if (results.size >= MAX_RESULTS) {
                    truncated = true
                    return@forEach
                }
                val name = child.name ?: return@forEach
                if (!includeHidden && name.startsWith(".")) return@forEach
                if (name.contains(needle, ignoreCase = true)) {
                    results += DeepSearchResult(
                        name = name,
                        path = child.uri.toString(),
                        directory = child.isDirectory,
                        size = if (child.isDirectory) 0L else child.length().coerceAtLeast(0L),
                        modified = child.lastModified()
                    )
                }
                if (child.isDirectory) {
                    if (depth < MAX_DEPTH) stack.addLast(child to depth + 1)
                    else truncated = true
                }
            }
        }
        onProgress(scanned)
        return DeepSearchReport(results, scanned, inaccessible, truncated || stack.isNotEmpty())
    }

    private suspend fun searchFiles(
        root: File,
        query: String,
        includeHidden: Boolean,
        onProgress: (Int) -> Unit
    ): DeepSearchReport {
        val results = mutableListOf<DeepSearchResult>()
        val stack = ArrayDeque<Pair<File, Int>>()
        val visited = HashSet<String>()
        stack.addLast(root to 0)
        var scanned = 0
        var inaccessible = 0
        var truncated = false
        val needle = query.trim()

        while (stack.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            if (scanned >= MAX_DIRECTORIES || results.size >= MAX_RESULTS) {
                truncated = true
                break
            }
            val (folder, depth) = stack.removeLast()
            val canonical = try {
                folder.canonicalPath
            } catch (_: Exception) {
                inaccessible++
                continue
            }
            if (!visited.add(canonical)) continue
            val children = folder.listFiles()
            if (children == null) {
                inaccessible++
                continue
            }
            scanned++
            if (scanned % 25 == 0) onProgress(scanned)
            for (child in children) {
                currentCoroutineContext().ensureActive()
                val name = child.name
                if (!includeHidden && name.startsWith(".")) continue
                if (name.contains(needle, ignoreCase = true)) {
                    results += DeepSearchResult(
                        name = name,
                        path = child.absolutePath,
                        directory = child.isDirectory,
                        size = if (child.isFile) child.length().coerceAtLeast(0L) else 0L,
                        modified = child.lastModified()
                    )
                    if (results.size >= MAX_RESULTS) {
                        truncated = true
                        break
                    }
                }
                if (child.isDirectory) {
                    if (depth < MAX_DEPTH) stack.addLast(child to depth + 1)
                    else truncated = true
                }
            }
        }
        onProgress(scanned)
        return DeepSearchReport(
            results = results.sortedWith(compareBy<DeepSearchResult> { !it.directory }.thenBy { it.name.lowercase() }),
            scannedDirectories = scanned,
            inaccessibleDirectories = inaccessible,
            truncated = truncated || stack.isNotEmpty()
        )
    }
}
