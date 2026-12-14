package com.surabi.nexafiles.storage
import java.io.BufferedReader
import java.io.InputStreamReader
data class RootEntry(val name: String, val path: String, val directory: Boolean, val size: Long, val permissions: String)
object RootAccess {
 fun isAvailable(): Boolean = runCatching { execute("id").contains("uid=0") }.getOrDefault(false)
 fun list(path: String): List<RootEntry> {
  val output = execute("ls -lan -- \${quote(path)}")
  return output.lineSequence().drop(1).mapNotNull { line -> val parts = line.trim().split(Regex("\\\\s+"), limit = 9)
   if (parts.size < 9) return@mapNotNull null; val name = parts[8]; if (name == "." || name == "..") return@mapNotNull null
   RootEntry(name, path.trimEnd('/') + "/" + name, parts[0].startsWith("d"), parts[4].toLongOrNull() ?: 0L, parts[0])
  }.toList()
 }
 fun execute(command: String): String {
  val process = ProcessBuilder("su", "-c", command).redirectErrorStream(true).start()
  val output = BufferedReader(InputStreamReader(process.inputStream)).use { it.readText() }; val code = process.waitFor()
  if (code != 0) error(output.ifBlank { "Root command failed ($code)." }); return output
 }
 fun mkdir(path: String) = execute("mkdir -- \${quote(path)}")
 fun rename(from: String, to: String) = execute("mv -- \${quote(from)} \${quote(to)}")
 fun delete(path: String) { require(path !in listOf("/", "/system", "/data", "/vendor", "/apex")) { "Protected system root cannot be deleted." }; execute("rm -rf -- \${quote(path)}") }
 fun copy(from: String, to: String) = execute("cp -a -- \${quote(from)} \${quote(to)}")
 private fun quote(value: String): String = "'" + value.replace("'", "'\\\\''") + "'"
}
