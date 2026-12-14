package com.surabi.nexafiles

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.surabi.nexafiles.storage.RootAccess
import com.surabi.nexafiles.ui.FileBrowserScreen
import com.surabi.nexafiles.ui.RootBrowserDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val NexaColors = lightColorScheme(
    primary = Color(0xFF246BFD),
    onPrimary = Color.White,
    secondary = Color(0xFF53627A),
    background = Color(0xFFF7F8FC),
    surface = Color.White,
    surfaceVariant = Color(0xFFEAF0FF)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = NexaColors) {
                var showAccess by remember { mutableStateOf(false) }
                var showRoot by remember { mutableStateOf(false) }
                var refresh by remember { mutableIntStateOf(0) }
                val owner = LocalLifecycleOwner.current
                DisposableEffect(owner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) refresh++
                    }
                    owner.lifecycle.addObserver(observer)
                    onDispose { owner.lifecycle.removeObserver(observer) }
                }
                Column(Modifier.fillMaxSize()) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(onClick = { showAccess = true }, modifier = Modifier.weight(1f)) {
                            Text(if (Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager()) "Storage: full access" else "Storage permissions")
                        }
                        Button(onClick = { showRoot = true }, modifier = Modifier.weight(1f)) {
                            Text("Root explorer")
                        }
                    }
                    FileBrowserScreen()
                }
                if (showAccess) {
                    AlertDialog(
                        onDismissRequest = { showAccess = false },
                        title = { Text("Nexa Files · Storage access") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    if (Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager())
                                        "All-files access is enabled. Android may still protect special app and system directories."
                                    else
                                        "Grant Android's special All files access permission to let Nexa Files manage shared storage. Android does not expose every private app directory."
                                )
                                Text("Folder access through Android's system picker remains available as a scoped alternative.")
                            }
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                if (Build.VERSION.SDK_INT >= 30) {
                                    runCatching {
                                        startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
                                    }.onFailure {
                                        startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                                    }
                                }
                                showAccess = false
                            }) { Text("Open Android settings") }
                        },
                        dismissButton = { TextButton(onClick = { showAccess = false }) { Text("Close") } }
                    )
                }
                if (showRoot) RootBrowserDialog(onDismiss = { showRoot = false })
            }
        }
    }
}
