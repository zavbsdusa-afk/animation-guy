package com.zframe.studio

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Bg = Color(0xFF0F1115)
val Panel = Color(0xFF171A20)
val Panel2 = Color(0xFF20242C)
val Line = Color(0xFF2A2F39)
val Accent = Color(0xFFF2A93B)
val Txt = Color(0xFFE6E9EF)
val Mute = Color(0xFF8E96A3)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val store = Store(applicationContext)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Accent, onPrimary = Color.Black, background = Bg, surface = Panel,
                onSurface = Txt, surfaceVariant = Panel2, onSurfaceVariant = Mute, outline = Line)) {
                var open by rememberSaveable { mutableStateOf<String?>(null) }
                val id = open
                if (id == null) HomeScreen(store) { open = it } else EditorScreen(store, id) { open = null }
            }
        }
    }
}

@Composable
fun Btn(t: String, on: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.padding(2.dp).clip(RoundedCornerShape(8.dp)).background(if (on) Accent else Panel2)
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 12.dp, vertical = 9.dp),
        Alignment.Center
    ) { Text(t, color = if (on) Color.Black else if (enabled) Txt else Mute, fontSize = 13.sp, fontWeight = FontWeight.Medium) }
}
