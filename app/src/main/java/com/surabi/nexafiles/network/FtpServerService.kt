package com.surabi.nexafiles.network

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.documentfile.provider.DocumentFile
import com.surabi.nexafiles.MainActivity
import com.surabi.nexafiles.R

class FtpServerService : Service() {
 companion object {
  private const val CHANNEL = "nexa_ftp_server"
  private const val NOTIFICATION_ID = 7201
  private const val ACTION_STOP = "com.surabi.nexafiles.STOP_FTP"
  fun start(context: Context, uri: Uri, username: String, password: String, port: Int) {
   val intent = Intent(context, FtpServerService::class.java).apply {
    data = uri
    putExtra("username", username); putExtra("password", password); putExtra("port", port)
   }
   if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent) else context.startService(intent)
  }
  fun stop(context: Context) { context.startService(Intent(context, FtpServerService::class.java).setAction(ACTION_STOP)) }
 }
 override fun onBind(intent: Intent?): IBinder? = null
 override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
  if (intent?.action == ACTION_STOP) {
   LocalFtpServer.stop(); stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); return START_NOT_STICKY
  }
  createChannel()
  startForeground(NOTIFICATION_ID, notification("Starting authenticated FTP server"))
  return try {
   val uri = intent?.data ?: error("No shared folder was selected.")
   val root = DocumentFile.fromTreeUri(this, uri) ?: error("Invalid shared folder.")
   LocalFtpServer.start(this, root, intent.getIntExtra("port", 2121), intent.getStringExtra("username").orEmpty(), intent.getStringExtra("password").orEmpty())
   val message = "FTP server listening on port " + intent.getIntExtra("port", 2121)
   val manager = getSystemService(NotificationManager::class.java)
   manager.notify(NOTIFICATION_ID, notification(message))
   START_STICKY
  } catch (e: Exception) {
   stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); START_NOT_STICKY
  }
 }
 override fun onDestroy() { LocalFtpServer.stop(); super.onDestroy() }
 private fun createChannel() {
  if (Build.VERSION.SDK_INT >= 26) {
   val channel = NotificationChannel(CHANNEL, "Nexa Files FTP server", NotificationManager.IMPORTANCE_LOW)
   getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
  }
 }
 private fun notification(text: String): Notification {
  val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
  val stop = PendingIntent.getService(this, 1, Intent(this, FtpServerService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
  return NotificationCompat.Builder(this, CHANNEL)
   .setSmallIcon(android.R.drawable.stat_sys_upload)
   .setContentTitle("Nexa Files · FTP server")
   .setContentText(text)
   .setContentIntent(open)
   .setOngoing(true)
   .addAction(android.R.drawable.ic_media_pause, "Stop", stop)
   .build()
 }
}
