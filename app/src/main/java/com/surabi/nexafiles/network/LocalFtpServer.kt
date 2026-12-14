package com.surabi.nexafiles.network

import android.content.Context
import androidx.documentfile.provider.DocumentFile
import java.net.ServerSocket
import java.net.Socket
import java.net.NetworkInterface
import java.nio.charset.Charset
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

object LocalFtpServer {
 private val running = AtomicBoolean(false)
 private var listener: ServerSocket? = null
 private var acceptThread: Thread? = null
 private val workers = Executors.newCachedThreadPool()
 private val clients = ConcurrentHashMap.newKeySet<Socket>()
 @Volatile private var address: String = ""
 @Volatile private var activePort: Int = 0

 fun isRunning() = running.get()
 fun endpoint() = address + ":" + activePort
 private fun localIpv4(): String = runCatching {
  NetworkInterface.getNetworkInterfaces().toList().flatMap { it.inetAddresses.toList() }
   .firstOrNull { it is java.net.Inet4Address && !it.isLoopbackAddress && it.isSiteLocalAddress }?.hostAddress ?: "Device IP"
 }.getOrDefault("Device IP")

 @Synchronized fun start(context: Context, root: DocumentFile, port: Int, username: String, password: String) {
  require(root.isDirectory && root.canRead() && root.canWrite()) { "Select a readable and writable folder." }
  require(username.isNotBlank() && password.length >= 10) { "FTP username is required and password must contain at least 10 characters." }
  require(port in 1024..65535) { "Use an unprivileged port from 1024 to 65535." }
  stop()
  val server = ServerSocket(port)
  listener = server; activePort = port; running.set(true)
  acceptThread = Thread {
   while (running.get()) {
    try {
     val client = server.accept()
     clients.add(client)
     workers.execute { try { ClientSession(context, root, client, username, password).run() } finally { clients.remove(client) } }
    } catch (_: Exception) { if (running.get()) running.set(false) }
   }
  }.apply { name = "Nexa-FTP-Acceptor"; isDaemon = true; start() }
  address = localIpv4()
 }
 @Synchronized fun stop() {
  running.set(false)
  runCatching { listener?.close() }
  clients.forEach { runCatching { it.close() } }; clients.clear()
  listener = null; acceptThread = null; activePort = 0; address = ""
 }

 private class ClientSession(private val context: Context, private val root: DocumentFile, private val socket: Socket, private val user: String, private val pass: String) : Runnable {
  private var authenticated = false
  private var current = ""
  private var pendingRename: DocumentFile? = null
  private var passive: ServerSocket? = null
  override fun run() {
   socket.use { client ->
    client.soTimeout = 300000
    val reader = client.getInputStream().bufferedReader(Charsets.UTF_8)
    val writer = client.getOutputStream().bufferedWriter(Charsets.UTF_8)
    fun reply(code: Int, text: String) { writer.write(code.toString() + " " + text + "\r\n"); writer.flush() }
    reply(220, "Nexa Files FTP service ready")
    try {
     while (true) {
      val line = reader.readLine() ?: break
      val command = line.substringBefore(' ').uppercase(Locale.ROOT)
      val argument = line.substringAfter(' ', "").trim()
      if (!authenticated && command !in listOf("USER", "PASS", "QUIT", "SYST", "FEAT", "NOOP")) {
       reply(530, "Please log in"); continue
      }
      when (command) {
       "USER" -> { lastUser = argument; reply(331, "Password required") }
       "PASS" -> { authenticated = argument == pass && lastUser == user; reply(if (authenticated) 230 else 530, if (authenticated) "Login successful" else "Authentication failed") }
       "SYST" -> reply(215, "UNIX Type: L8")
       "FEAT" -> { writer.write("211-Features\r\n SIZE\r\n UTF8\r\n211 End\r\n"); writer.flush() }
       "NOOP" -> reply(200, "OK")
       "TYPE", "MODE", "STRU" -> reply(200, "Command accepted")
       "PWD", "XPWD" -> reply(257, "\"/" + current + "\"")
       "CWD", "XCWD" -> {
        val target = resolve(argument)
        if (target?.isDirectory == true) { current = normalize(argument); reply(250, "Directory changed") }
        else reply(550, "Directory unavailable")
       }
       "CDUP" -> { current = current.substringBeforeLast('/', ""); reply(200, "Moved to parent") }
       "PASV" -> {
        closePassive(); passive = ServerSocket(0, 1, client.localAddress)
        val ip = client.localAddress.hostAddress.split('.').mapNotNull { it.toIntOrNull() }
        val p = passive!!.localPort
        if (ip.size == 4) reply(227, "Entering Passive Mode (" + ip.joinToString(",") + "," + (p / 256) + "," + (p % 256) + ")")
        else reply(425, "Use EPSV")
       }
       "EPSV" -> { closePassive(); passive = ServerSocket(0, 1, client.localAddress); reply(229, "Entering Extended Passive Mode (|||" + passive!!.localPort + "|)") }
       "LIST", "NLST" -> {
        val target = if (argument.isBlank()) resolve(current) else resolve(argument)
        if (target == null || !target.isDirectory) reply(550, "Directory unavailable")
        else transfer(::reply, client) { data ->
         val rows = target.listFiles().joinToString("") { item ->
          val name = item.name ?: "unnamed"
          if (command == "NLST") name + "\r\n"
          else (if (item.isDirectory) "drwxr-xr-x" else "-rw-r--r--") + " 1 ftp ftp " + item.length() + " Jan 01 00:00 " + name + "\r\n"
         }
         data.getOutputStream().write(rows.toByteArray(Charsets.UTF_8))
        }
       }
       "RETR" -> {
        val file = resolve(argument)
        if (file == null || file.isDirectory) reply(550, "File unavailable")
        else transfer(::reply, client) { data ->
         context.contentResolver.openInputStream(file.uri).use { input -> (input ?: error("Cannot read source file")).copyTo(data.getOutputStream()) }
        }
       }
       "STOR" -> {
        val name = argument.substringAfterLast('/')
        if (name.isBlank() || name == "." || name == "..") reply(553, "Invalid file name")
        else {
         val parent = resolve(parentPath(argument))
         if (parent == null || !parent.isDirectory || !parent.canWrite()) reply(550, "Destination unavailable")
         else transfer(::reply, client) { data ->
          val existing = parent.findFile(name)
          require(existing == null || !existing.isDirectory) { "A folder already has this name." }
          val out = existing ?: parent.createFile("application/octet-stream", name) ?: error("Cannot create destination")
          context.contentResolver.openOutputStream(out.uri, "wt").use { stream -> (stream ?: error("Cannot write destination")).also { data.getInputStream().copyTo(it) } }
         }
        }
       }
       "MKD", "XMKD" -> {
        val name = argument.substringAfterLast('/')
        val parent = resolve(argument.substringBeforeLast('/', "").ifBlank { current })
        val made = if (parent != null && name.isNotBlank() && !name.contains("..")) parent.createDirectory(name) else null
        if (made != null) reply(257, "Directory created") else reply(550, "Cannot create directory")
       }
       "DELE" -> { val file = resolve(argument); if (file != null && !file.isDirectory && file.delete()) reply(250, "File deleted") else reply(550, "Delete failed") }
       "RMD", "XRMD" -> { val dir = resolve(argument); if (dir != null && dir.isDirectory && dir.delete()) reply(250, "Directory removed") else reply(550, "Remove failed") }
       "RNFR" -> { pendingRename = resolve(argument); reply(if (pendingRename != null) 350 else 550, "Rename source") }
       "RNTO" -> {
        val source = pendingRename; pendingRename = null
        val name = argument.substringAfterLast('/')
        val parent = resolve(argument.substringBeforeLast('/', "").ifBlank { current })
        if (source != null && parent != null && parent.uri == source.parentFile?.uri && source.renameTo(name)) reply(250, "Rename complete") else reply(550, "Rename failed")
       }
       "SIZE" -> { val file = resolve(argument); if (file != null && !file.isDirectory) reply(213, file.length().toString()) else reply(550, "File unavailable") }
       "QUIT" -> { reply(221, "Goodbye"); break }
       else -> reply(502, "Command not implemented")
      }
     }
    } catch (_: Exception) { runCatching { reply(451, "Operation failed") } }
    finally { closePassive() }
   }
  }
  private var lastUser: String = ""
  private fun transfer(reply: (Int, String) -> Unit, control: Socket, block: (Socket) -> Unit) {
   val dataServer = passive ?: run { reply(425, "Use PASV or EPSV first"); return }
   passive = null
   try {
    reply(150, "Opening data connection")
    dataServer.soTimeout = 15000
    dataServer.accept().use { data -> block(data) }
    reply(226, "Transfer complete")
   } catch (e: Exception) { reply(550, e.localizedMessage ?: "Transfer failed") }
   finally { runCatching { dataServer.close() } }
  }
  private fun closePassive() { runCatching { passive?.close() }; passive = null }
  private fun parentPath(raw: String): String { val parent = raw.substringBeforeLast('/', ""); return if (parent.isBlank()) { if (raw.startsWith("/")) "/" else current } else parent }
  private fun normalize(raw: String): String {
   val parts = if (raw.startsWith("/")) mutableListOf() else current.split('/').filter { it.isNotBlank() }.toMutableList()
   raw.split('/').forEach { part ->
    when (part) {
     "", "." -> Unit
     ".." -> { if (parts.isNotEmpty()) parts.removeAt(parts.lastIndex) }
     else -> parts.add(part)
    }
   }
   return parts.joinToString("/")
  }
  private fun resolve(raw: String): DocumentFile? {
   var item = root
   val normalized = normalize(raw)
   if (normalized.isBlank()) return root
   for (part in normalized.split('/')) item = item?.findFile(part) ?: return null
   return item
  }
 }

}
