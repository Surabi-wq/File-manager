package com.surabi.nexafiles.adb

import android.content.Context
import androidx.documentfile.provider.DocumentFile
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.math.BigInteger
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

object AdbTcpClient {
 private const val CNXN = 0x4e584e43
 private const val AUTH = 0x48545541
 private const val OPEN = 0x4e45504f
 private const val OKAY = 0x59414b4f
 private const val WRTE = 0x45545257
 private const val CLSE = 0x45534c43
 private const val TOKEN = 1
 private const val SIGNATURE = 2
 private const val RSAPUBLICKEY = 3
 private const val MAX_DATA = 1024 * 1024

 fun shell(context: Context, host: String, port: Int, command: String): String {
  require(host.isNotBlank() && port in 1..65535) { "Invalid ADB host or port." }
  require(command.isNotBlank()) { "Enter a shell command." }
  val pair = loadOrCreateKey(context)
  Socket(host, port).use { socket ->
   socket.soTimeout = 12000
   val input = DataInputStream(socket.getInputStream())
   val output = DataOutputStream(socket.getOutputStream())
   send(output, CNXN, 0x01000000, MAX_DATA, "host::features=shell_v2,cmd,stat_v2,ls_v2;".toByteArray() + byteArrayOf(0))
   var connected = false
   var signatureSent = false
   var attempts = 0
   while (!connected && attempts++ < 6) {
    val packet = read(input)
    when (packet.command) {
     CNXN -> connected = true
     AUTH -> if (packet.arg0 == TOKEN) {
      if (!signatureSent) {
       val signer = Signature.getInstance("SHA1withRSA")
       signer.initSign(pair.private); signer.update(packet.data)
       send(output, AUTH, SIGNATURE, 0, signer.sign())
       signatureSent = true
      } else {
       send(output, AUTH, RSAPUBLICKEY, 0, adbPublicKey(pair) + " NexaFiles@Android\u0000".toByteArray())
      }
     } else error("Unsupported ADB authentication challenge.")
     else -> error("Unexpected ADB handshake packet.")
    }
   }
   check(connected) { "ADB authorization was not completed. Accept the RSA authorization prompt on the Android device." }
   val localId = 1
   send(output, OPEN, localId, 0, ("shell:" + command + "\u0000").toByteArray())
   val result = StringBuilder()
   var remoteId = 0
   var opened = false
   var finished = false
   while (!finished) {
    val packet = read(input)
    when (packet.command) {
     OKAY -> { remoteId = packet.arg0; opened = true }
     WRTE -> {
      if (!opened) { remoteId = packet.arg0; opened = true }
      result.append(String(packet.data, Charsets.UTF_8))
      send(output, OKAY, localId, packet.arg0, ByteArray(0))
     }
     CLSE -> {
      if (remoteId == 0) remoteId = packet.arg0
      send(output, CLSE, localId, packet.arg0, ByteArray(0))
      finished = true
     }
     else -> if (!opened) error("ADB shell stream could not be opened.")
    }
   }
   return result.toString()
  }
 }


 fun push(context: Context, host: String, port: Int, source: DocumentFile, remotePath: String) {
  require(remotePath.startsWith("/") && remotePath.isNotBlank()) { "Use an absolute remote device path." }
  val name = source.name ?: "upload.bin"
  val input = context.contentResolver.openInputStream(source.uri) ?: error("Cannot read selected local file.")
  val target = quote(remotePath)
  val parent = quote(remotePath.substringBeforeLast('/').ifBlank { "/" })
  val initialized = shell(context, host, port, "mkdir -p " + parent + " && : > " + target + " && echo NEXA_READY")
  check(initialized.contains("NEXA_READY")) { "ADB could not prepare the destination: " + initialized }
  input.use { stream ->
   val buffer = ByteArray(24 * 1024)
   while (true) {
    val count = stream.read(buffer)
    if (count < 0) break
    if (count == 0) continue
    val encoded = Base64.getEncoder().encodeToString(buffer.copyOf(count))
    val response = shell(context, host, port, "printf '%s' '" + encoded + "' | base64 -d >> " + target + " && echo NEXA_CHUNK_OK")
    check(response.contains("NEXA_CHUNK_OK")) { "ADB transfer stopped while writing " + name + ": " + response }
   }
  }
 }

 fun pull(context: Context, host: String, port: Int, remotePath: String, destination: DocumentFile) {
  require(remotePath.startsWith("/") && remotePath.isNotBlank()) { "Use an absolute remote device path." }
  val target = quote(remotePath)
  val sizeText = shell(context, host, port, "wc -c < " + target).trim()
  val size = sizeText.toLongOrNull() ?: error("ADB could not read remote file size: " + sizeText)
  val output = context.contentResolver.openOutputStream(destination.uri, "wt") ?: error("Cannot open local destination.")
  output.use { stream ->
   val chunkSize = 24 * 1024
   val chunks = ((size + chunkSize - 1) / chunkSize).toInt()
   for (index in 0 until chunks) {
    val encoded = shell(context, host, port, "dd if=" + target + " bs=" + chunkSize + " skip=" + index + " count=1 2>/dev/null | base64")
    val data = runCatching { Base64.getMimeDecoder().decode(encoded) }.getOrElse { error("Invalid base64 data received from ADB.") }
    stream.write(data)
   }
  }
 }

 private fun quote(value: String): String = "'" + value.replace("'", "'\\''") + "'"
 private data class Packet(val command: Int, val arg0: Int, val arg1: Int, val data: ByteArray)
 private fun send(out: DataOutputStream, command: Int, arg0: Int, arg1: Int, data: ByteArray) {
  val header = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
   .putInt(command).putInt(arg0).putInt(arg1).putInt(data.size).putInt(data.sumOf { it.toInt() and 0xff }).putInt(command xor -1).array()
  out.write(header); out.write(data); out.flush()
 }
 private fun read(input: DataInputStream): Packet {
  val header = ByteArray(24); input.readFully(header)
  val b = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
  val command = b.int; val arg0 = b.int; val arg1 = b.int; val length = b.int; val checksum = b.int; val magic = b.int
  require(magic == (command xor -1) && length in 0..MAX_DATA) { "Invalid ADB packet." }
  val data = ByteArray(length); input.readFully(data)
  require(data.sumOf { it.toInt() and 0xff } == checksum) { "ADB packet checksum mismatch." }
  return Packet(command, arg0, arg1, data)
 }
 private fun loadOrCreateKey(context: Context): KeyPair {
  val privateFile = File(context.filesDir, "adb_rsa_private.der")
  val publicFile = File(context.filesDir, "adb_rsa_public.der")
  val factory = KeyFactory.getInstance("RSA")
  if (privateFile.exists() && publicFile.exists()) return KeyPair(
   factory.generatePublic(X509EncodedKeySpec(publicFile.readBytes())),
   factory.generatePrivate(PKCS8EncodedKeySpec(privateFile.readBytes()))
  )
  val generator = KeyPairGenerator.getInstance("RSA")
  generator.initialize(2048)
  val pair = generator.generateKeyPair()
  privateFile.writeBytes(pair.private.encoded); publicFile.writeBytes(pair.public.encoded)
  return pair
 }
 private fun adbPublicKey(pair: KeyPair): ByteArray {
  val key = pair.public as java.security.interfaces.RSAPublicKey
  val n = key.modulus
  val words = 64
  val radix = BigInteger.ONE.shiftLeft(32)
  val n0inv = radix.subtract(n.mod(radix).modInverse(radix)).toLong().toInt()
  val rr = BigInteger.ONE.shiftLeft(4096).mod(n)
  val data = ByteBuffer.allocate(4 + 4 + 256 + 256 + 4).order(ByteOrder.LITTLE_ENDIAN)
  data.putInt(words).putInt(n0inv).put(littleEndian(n, 256)).put(littleEndian(rr, 256)).putInt(key.publicExponent.toInt())
  return Base64.getEncoder().encode(data.array())
 }
 private fun littleEndian(value: BigInteger, length: Int): ByteArray {
  val source = value.toByteArray().let { if (it.size > 1 && it[0] == 0.toByte()) it.copyOfRange(1, it.size) else it }
  val result = ByteArray(length)
  for (i in source.indices.take(length)) result[i] = source[source.size - 1 - i]
  return result
 }
}
