package com.surabi.nexafiles

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import com.surabi.nexafiles.ui.FileBrowserScreen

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
                FileBrowserScreen()
            }
        }
    }
}
