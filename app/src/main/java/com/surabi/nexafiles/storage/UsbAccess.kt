package com.surabi.nexafiles.storage
import android.content.Context
import android.hardware.usb.UsbManager
object UsbAccess {
 fun attachedDevices(context: Context): List<String> {
  val manager = context.getSystemService(Context.USB_SERVICE) as UsbManager
  return manager.deviceList.values.map { device -> "\${device.deviceName} · VID \${device.vendorId} · PID \${device.productId}" }
 }
}
