package com.zframe.studio

import android.graphics.BitmapFactory
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.text.DateFormat
import java.util.Date

@Composable
fun HomeScreen(store: Store, onOpen: (String) -> Unit) {
    var metas by remember { mutableStateOf(store.list()) }
    var showNew by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Store.Meta?>(null) }
    var deleting by remember { mutableStateOf<Store.Meta?>(null) }
    fun refresh() { metas = store.list() }

    Scaffold(
        containerColor = Bg,
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = { showNew = true }, containerColor = Accent, contentColor = Color.Black) {
                Icon(Icons.Default.Add, null); Spacer(Modifier.width(8.dp)); Text("New project", fontWeight = FontWeight.SemiBold)
            }
        }
    ) { pad ->
        Column(Modifier.padding(pad).statusBarsPadding().padding(horizontal = 16.dp)) {
            Text("Z-Frame Studio", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Txt, modifier = Modifier.padding(top = 20.dp))
            Text("Recent projects", color = Mute, modifier = Modifier.padding(top = 2.dp, bottom = 12.dp))
            if (metas.isEmpty()) {
                Box(Modifier.fillMaxSize(), Alignment.Center) { Text("No projects yet. Tap New project to start animating.", color = Mute) }
            } else LazyVerticalGrid(GridCells.Adaptive(160.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 96.dp)) {
                items(metas, key = { it.id }) { m ->
                    ProjectCard(store, m, { onOpen(m.id) }, { renaming = m }, { store.duplicate(m.id); refresh() }, { deleting = m })
                }
            }
        }
    }

    if (showNew) NewProjectDialog({ showNew = false }) { name, w, h, bg, fps -> showNew = false; onOpen(store.create(name, w, h, bg, fps)) }
    renaming?.let { m -> TextDialog("Rename project", m.name, { renaming = null }) { store.rename(m.id, it); renaming = null; refresh() } }
    deleting?.let { m ->
        AlertDialog(onDismissRequest = { deleting = null }, title = { Text("Delete project?") },
            text = { Text("\"${m.name}\" and all of its frames will be permanently deleted.") },
            confirmButton = { TextButton({ store.delete(m.id); deleting = null; refresh() }) { Text("Delete", color = Color(0xFFFF6B6B)) } },
            dismissButton = { TextButton({ deleting = null }) { Text("Cancel") } })
    }
}

@Composable
private fun ProjectCard(store: Store, m: Store.Meta, onOpen: () -> Unit, onRename: () -> Unit, onDup: () -> Unit, onDel: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val thumb = remember(m.id, m.modified) { BitmapFactory.decodeFile(File(store.dir(m.id), "thumb.png").path)?.asImageBitmap() }
    val date = remember(m.modified) { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(m.modified)) }
    Column(Modifier.clip(RoundedCornerShape(12.dp)).background(Panel).clickable(onClick = onOpen)) {
        Box(Modifier.fillMaxWidth().aspectRatio(4 / 3f).background(Panel2), Alignment.Center) {
            if (thumb != null) Image(thumb, null, Modifier.fillMaxSize().padding(6.dp), contentScale = ContentScale.Fit)
        }
        Row(Modifier.padding(start = 12.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(m.name, color = Txt, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                Text(date, color = Mute, fontSize = 11.sp, maxLines = 1)
            }
            Box {
                IconButton({ menu = true }) { Icon(Icons.Default.MoreVert, "Project menu", tint = Mute) }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text("Rename") }, { menu = false; onRename() })
                    DropdownMenuItem({ Text("Duplicate") }, { menu = false; onDup() })
                    DropdownMenuItem({ Text("Delete") }, { menu = false; onDel() })
                }
            }
        }
    }
}

@Composable
fun TextDialog(title: String, initial: String, onDismiss: () -> Unit, onOk: (String) -> Unit) {
    var v by remember { mutableStateOf(initial) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) },
        text = { OutlinedTextField(v, { v = it }, singleLine = true) },
        confirmButton = { TextButton({ if (v.isNotBlank()) onOk(v.trim()) }) { Text("OK") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } })
}

@Composable
private fun NewProjectDialog(onDismiss: () -> Unit, onCreate: (String, Int, Int, Int, Int) -> Unit) {
    val presets = listOf(Triple("16:9", 1280, 720), Triple("9:16", 720, 1280), Triple("1:1", 1080, 1080), Triple("4:3", 1024, 768))
    val bgs = listOf(0xFFFFFFFF, 0xFF000000, 0xFFF5EBD7, 0xFF1E2A44, 0xFFB7E4C7).map { Color(it) }
    var name by remember { mutableStateOf("My animation") }
    var w by remember { mutableStateOf("1280") }
    var h by remember { mutableStateOf("720") }
    var bg by remember { mutableStateOf(bgs[0]) }
    var fps by remember { mutableIntStateOf(12) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("New project") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Project name") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    presets.forEach { (l, pw, ph) -> FilterChip(w == "$pw" && h == "$ph", { w = "$pw"; h = "$ph" }, { Text(l) }) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(w, { w = it.filter(Char::isDigit).take(4) }, Modifier.weight(1f), label = { Text("Width") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    OutlinedTextField(h, { h = it.filter(Char::isDigit).take(4) }, Modifier.weight(1f), label = { Text("Height") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                }
                Text("Background", color = Mute, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    bgs.forEach { c ->
                        Box(Modifier.size(32.dp).clip(CircleShape).background(c).border(if (c == bg) 3.dp else 1.dp, if (c == bg) Accent else Line, CircleShape).clickable { bg = c })
                    }
                }
                Text("Frame rate", color = Mute, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(8, 12, 15, 24, 30).forEach { f -> FilterChip(fps == f, { fps = f }, { Text("$f") }) }
                }
            }
        },
        confirmButton = {
            TextButton({
                onCreate(name.ifBlank { "Untitled" }, (w.toIntOrNull() ?: 1280).coerceIn(64, 2048), (h.toIntOrNull() ?: 720).coerceIn(64, 2048), bg.toArgb(), fps)
            }) { Text("Create project") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } })
}
