package com.surabi.nexafiles.network

import android.content.Context
import androidx.documentfile.provider.DocumentFile
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.JSch
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import org.w3c.dom.Element
import java.util.Properties
import java.util.Vector
import java.util.concurrent.TimeUnit
import javax.xml.parsers.DocumentBuilderFactory

enum class RemoteProtocol { FTP, SFTP, WEBDAV }
data class RemoteConnection(val protocol: RemoteProtocol, val host: String, val port: Int, val username: String, val password: String, val basePath: String = "/", val knownHostsPath: String = "")
data class RemoteEntry(val name: String, val path: String, val directory: Boolean, val size: Long)

object NetworkStorage {
 private val http = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()

 fun list(c: RemoteConnection, path: String): List<RemoteEntry> = when (c.protocol) {
  RemoteProtocol.FTP -> withFtp(c) { ftp ->
   if (!ftp.changeWorkingDirectory(path)) error(ftp.replyString)
   ftp.listFiles().filter { it.name != "." && it.name != ".." }.map { RemoteEntry(it.name, path.trimEnd('/') + "/" + it.name, it.isDirectory, it.size) }
  }
  RemoteProtocol.SFTP -> withSftp(c) { channel ->
   channel.cd(path)
   @Suppress("UNCHECKED_CAST")
   (channel.ls(".") as Vector<ChannelSftp.LsEntry>).filter { it.filename != "." && it.filename != ".." }.map { RemoteEntry(it.filename, path.trimEnd('/') + "/" + it.filename, it.attrs.isDir, it.attrs.size) }
  }
  RemoteProtocol.WEBDAV -> webDav(c, path, "PROPFIND", "<d:propfind xmlns:d=\"DAV:\"><d:prop><d:resourcetype/><d:getcontentlength/></d:prop></d:propfind>".toByteArray(), "Depth" to "1").use { response ->
   if (!response.isSuccessful) error("WebDAV PROPFIND failed, HTTP " + response.code)
   val factory = DocumentBuilderFactory.newInstance().apply { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
   val nodes = factory.newDocumentBuilder().parse(response.body?.byteStream() ?: error("Empty WebDAV response")).getElementsByTagNameNS("DAV:", "response")
   (0 until nodes.length).mapNotNull { i ->
    val element = nodes.item(i) as Element
    val href = element.getElementsByTagNameNS("DAV:", "href").item(0)?.textContent ?: return@mapNotNull null
    val decoded = java.net.URLDecoder.decode(href, "UTF-8").trimEnd('/')
    if (decoded == path.trimEnd('/')) return@mapNotNull null
    val prop = element.getElementsByTagNameNS("DAV:", "prop").item(0) as? Element
    val isDir = (prop?.getElementsByTagNameNS("DAV:", "collection")?.length ?: 0) > 0
    val size = prop?.getElementsByTagNameNS("DAV:", "getcontentlength")?.item(0)?.textContent?.toLongOrNull() ?: 0L
    RemoteEntry(decoded.substringAfterLast('/'), decoded, isDir, size)
   }
  }
 }

 fun mkdir(c: RemoteConnection, path: String) = when (c.protocol) {
  RemoteProtocol.FTP -> withFtp(c) { if (!it.makeDirectory(path)) error(it.replyString) }
  RemoteProtocol.SFTP -> withSftp(c) { it.mkdir(path) }
  RemoteProtocol.WEBDAV -> webDav(c, path, "MKCOL").use { if (!it.isSuccessful) error("WebDAV MKCOL failed, HTTP " + it.code) }
 }
 fun delete(c: RemoteConnection, path: String, directory: Boolean) = when (c.protocol) {
  RemoteProtocol.FTP -> withFtp(c) { val ok = if (directory) it.removeDirectory(path) else it.deleteFile(path); if (!ok) error(it.replyString) }
  RemoteProtocol.SFTP -> withSftp(c) { if (directory) it.rmdir(path) else it.rm(path) }
  RemoteProtocol.WEBDAV -> webDav(c, path, "DELETE").use { if (!it.isSuccessful) error("WebDAV DELETE failed, HTTP " + it.code) }
 }
 fun rename(c: RemoteConnection, from: String, to: String) = when (c.protocol) {
  RemoteProtocol.FTP -> withFtp(c) { if (!it.rename(from, to)) error(it.replyString) }
  RemoteProtocol.SFTP -> withSftp(c) { it.rename(from, to) }
  RemoteProtocol.WEBDAV -> webDav(c, from, "MOVE", null, "Destination" to url(c, to), "Overwrite" to "F").use { if (!it.isSuccessful) error("WebDAV MOVE failed, HTTP " + it.code) }
 }
 fun download(context: Context, c: RemoteConnection, remotePath: String, destination: DocumentFile) {
  val output = context.contentResolver.openOutputStream(destination.uri) ?: error("Cannot open local output")
  output.use { out -> when (c.protocol) {
   RemoteProtocol.FTP -> withFtp(c) { if (!it.retrieveFile(remotePath, out)) error(it.replyString) }
   RemoteProtocol.SFTP -> withSftp(c) { it.get(remotePath, out) }
   RemoteProtocol.WEBDAV -> webDav(c, remotePath, "GET").use { response -> if (!response.isSuccessful) error("WebDAV GET failed, HTTP " + response.code); response.body?.byteStream()?.use { it.copyTo(out) } ?: error("Empty response") }
  } }
 }
 fun upload(context: Context, c: RemoteConnection, source: DocumentFile, remotePath: String) {
  val input = context.contentResolver.openInputStream(source.uri) ?: error("Cannot read local file")
  input.use { stream -> when (c.protocol) {
   RemoteProtocol.FTP -> withFtp(c) { if (!it.storeFile(remotePath, stream)) error(it.replyString) }
   RemoteProtocol.SFTP -> withSftp(c) { it.put(stream, remotePath) }
   RemoteProtocol.WEBDAV -> webDav(c, remotePath, "PUT", stream.readBytes()).use { if (!it.isSuccessful) error("WebDAV PUT failed, HTTP " + it.code) }
  } }
 }
 private fun <T> withFtp(c: RemoteConnection, block: (FTPClient) -> T): T {
  val ftp = FTPClient()
  try {
   ftp.connectTimeout = 15000; ftp.connect(c.host, c.port)
   if (!ftp.login(c.username, c.password)) error("FTP login rejected: " + ftp.replyString)
   ftp.enterLocalPassiveMode(); ftp.setFileType(FTP.BINARY_FILE_TYPE)
   return block(ftp)
  } finally { runCatching { if (ftp.isConnected) { ftp.logout(); ftp.disconnect() } } }
 }
 private fun <T> withSftp(c: RemoteConnection, block: (ChannelSftp) -> T): T {
  require(c.knownHostsPath.isNotBlank()) { "SFTP requires a known_hosts file selected by the user." }
  val jsch = JSch(); jsch.setKnownHosts(c.knownHostsPath)
  val session = jsch.getSession(c.username, c.host, c.port); session.setPassword(c.password)
  session.setConfig(Properties().apply { put("StrictHostKeyChecking", "yes") }); session.connect(15000)
  val channel = session.openChannel("sftp") as ChannelSftp
  try { channel.connect(15000); return block(channel) } finally { channel.disconnect(); session.disconnect() }
 }
 private fun webDav(c: RemoteConnection, path: String, method: String, body: ByteArray? = null, vararg headers: Pair<String, String>): okhttp3.Response {
  val parsed = c.host.toHttpUrlOrNull() ?: error("Enter a valid WebDAV URL.")
  require(parsed.isHttps) { "WebDAV connections must use HTTPS to protect credentials and file contents." }
  val full = parsed.newBuilder().port(c.port).addPathSegments(path.trim('/')).build().toString()
  val builder = Request.Builder().url(full).header("Authorization", Credentials.basic(c.username, c.password))
  headers.forEach { builder.header(it.first, it.second) }
  val requestBody = body?.toRequestBody()
  builder.method(method, when (method) { "GET", "DELETE", "PROPFIND" -> requestBody; else -> requestBody ?: ByteArray(0).toRequestBody() })
  return http.newCall(builder.build()).execute()
 }
 private fun url(c: RemoteConnection, path: String): String { val parsed = c.host.toHttpUrlOrNull() ?: error("Invalid WebDAV URL."); return parsed.newBuilder().port(c.port).addPathSegments(path.trim('/')).build().toString() }
}
