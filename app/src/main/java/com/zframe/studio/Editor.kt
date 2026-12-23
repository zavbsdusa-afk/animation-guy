package com.zframe.studio

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.PointF
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

class ViewState {
    var zoom by mutableFloatStateOf(1f)
    var pan by mutableStateOf(Offset.Zero)
    fun reset() { zoom = 1f; pan = Offset.Zero }
}

private val palette = listOf(0xFFFFFFFF, 0xFF000000, 0xFFE63946, 0xFFF77F00, 0xFFFCBF49, 0xFF80ED99, 0xFF2A9D8F,
    0xFF4CC9F0, 0xFF4361EE, 0xFF7209B7, 0xFFF72585, 0xFF8D5B3B, 0xFF9AA0A6).map { it.toInt() }

@Composable
fun EditorScreen(store: Store, id: String, onBack: () -> Unit) {
    val doc by produceState<Doc?>(null, id) { value = withContext(Dispatchers.IO) { Doc.open(store.dir(id)) } }
    val d = doc
    if (d == null) Box(Modifier.fillMaxSize().background(Bg), Alignment.Center) { CircularProgressIndicator(color = Accent) }
    else Editor(d, onBack)
}

@OptIn(FlowPreview::class)
@Composable
private fun Editor(d: Doc, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var playing by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf(false) }
    var showLayers by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var showExport by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val view = remember { ViewState() }

    LaunchedEffect(d) {
        snapshotFlow { d.rev }.drop(1).onEach { saving = true }.debounce(1200).collect {
            val write = d.snapshot(); withContext(Dispatchers.IO) { write() }; saving = false
        }
    }
    LaunchedEffect(playing) {
        while (playing) {
            delay(1000L * d.holds[d.frame.coerceAtMost(d.holds.size - 1)] / d.fps)
            d.frame = (d.frame + 1) % d.holds.size
        }
    }
    fun exit() { scope.launch { val write = d.snapshot(); withContext(Dispatchers.IO) { write() }; onBack() } }
    BackHandler { if (preview) { preview = false; playing = false } else exit() }

    Column(Modifier.fillMaxSize().background(Bg).statusBarsPadding().navigationBarsPadding()) {
        if (!preview) Row(Modifier.fillMaxWidth().background(Panel).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ exit() }) { Icon(Icons.Default.ArrowBack, "Back", tint = Txt) }
            Column(Modifier.weight(1f)) {
                Text(d.name, color = Txt, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (saving) "Saving…" else "Saved", color = Mute, fontSize = 11.sp)
            }
            TextButton({ d.undo() }, enabled = d.undoSize > 0) { Text("↶", fontSize = 22.sp) }
            TextButton({ d.redo() }, enabled = d.redoSize > 0) { Text("↷", fontSize = 22.sp) }
            Btn("Preview") { playing = true; preview = true; d.frame = 0 }
            Btn("Export") { playing = false; showExport = true }
            Box {
                IconButton({ menu = true }) { Icon(Icons.Default.Settings, "Settings", tint = Txt) }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text("Onion skin: " + if (d.onion) "on" else "off") }, { d.onion = !d.onion; d.touch() })
                    DropdownMenuItem({ Text("Onion frames each side: ${d.onionCount}") }, { d.onionCount = d.onionCount % 3 + 1; d.touch() })
                    Text("Onion opacity", color = Mute, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp))
                    Slider(d.onionAlpha, { d.onionAlpha = it; d.touch() }, Modifier.width(200.dp).padding(horizontal = 12.dp), valueRange = 0.1f..0.8f)
                    DropdownMenuItem({ Text("Grid: " + if (d.grid) "on" else "off") }, { d.grid = !d.grid; d.touch() })
                    DropdownMenuItem({ Text("Reset zoom and pan") }, { view.reset(); menu = false })
                }
            }
        }
        CanvasArea(d, view, playing, preview, { preview = false; playing = false }, Modifier.weight(1f).fillMaxWidth())
        if (!preview) {
            ToolPanel(d, showLayers) { showLayers = !showLayers }
            if (showLayers) LayerPanel(d)
            Timeline(d, playing) { playing = it }
        }
    }
    if (showExport) ExportDialog(d) { showExport = false }
}

@Composable
private fun CanvasArea(d: Doc, view: ViewState, playing: Boolean, preview: Boolean, onExitPreview: () -> Unit, modifier: Modifier) {
    var sz by remember { mutableStateOf(IntSize.Zero) }
    fun fit() = minOf(sz.width / d.w.toFloat(), sz.height / d.h.toFloat()) * 0.96f
    fun toDoc(p: Offset): PointF {
        val s = fit() * view.zoom
        val ox = (sz.width - d.w * s) / 2 + view.pan.x; val oy = (sz.height - d.h * s) / 2 + view.pan.y
        return PointF((p.x - ox) / s, (p.y - oy) / s)
    }
    Canvas(
        modifier.background(Color(0xFF0A0B0E)).onSizeChanged { sz = it }.pointerInput(d, preview) {
            if (preview) detectTapGestures { onExitPreview() }
            else awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                var multi = false
                val started = d.begin(toDoc(down.position))
                do {
                    val ev = awaitPointerEvent()
                    if (ev.changes.count { it.pressed } > 1) {          // two fingers: pinch zoom and pan, cancel the stroke
                        if (!multi) { multi = true; if (started) d.cancel() }
                        view.zoom = (view.zoom * ev.calculateZoom()).coerceIn(0.4f, 16f)
                        view.pan += ev.calculatePan()
                        ev.changes.forEach { it.consume() }
                    } else if (!multi) {
                        val c = ev.changes.first()
                        if (started) d.move(toDoc(c.position))
                        c.consume()
                    }
                } while (ev.changes.any { it.pressed })
                if (!multi && started) d.end()
            }
        }
    ) {
        d.rev
        val s = fit() * view.zoom
        val ox = (size.width - d.w * s) / 2 + view.pan.x; val oy = (size.height - d.h * s) / 2 + view.pan.y
        drawIntoCanvas { cv ->
            val c = cv.nativeCanvas
            c.save(); c.translate(ox, oy); c.scale(s, s)
            d.drawComposite(c, d.frame, d.onion && !playing && !preview, true)
            if (d.grid && !preview) {
                val gp = android.graphics.Paint().apply { color = 0x33FFFFFF; strokeWidth = 1f / s }
                var x = 0; while (x <= d.w) { c.drawLine(x.toFloat(), 0f, x.toFloat(), d.h.toFloat(), gp); x += 64 }
                var y = 0; while (y <= d.h) { c.drawLine(0f, y.toFloat(), d.w.toFloat(), y.toFloat(), gp); y += 64 }
            }
            c.restore()
        }
    }
}

@Composable
private fun ToolPanel(d: Doc, showLayers: Boolean, onLayers: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(Panel).padding(horizontal = 8.dp, vertical = 4.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            Tool.values().forEach { t -> Btn(t.name.lowercase().replaceFirstChar { it.uppercase() }.let { if (t == Tool.PICK) "Eyedropper" else it }, d.tool == t) { d.tool = t } }
            Btn("Layers", showLayers, onClick = onLayers)
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            palette.forEach { c ->
                Box(Modifier.size(28.dp).clip(CircleShape).background(Color(c)).border(if (c == d.color) 3.dp else 1.dp, if (c == d.color) Accent else Line, CircleShape).clickable { d.color = c })
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Size ${d.size.toInt()}", color = Mute, fontSize = 11.sp, modifier = Modifier.width(52.dp))
            Slider(d.size, { d.size = it }, Modifier.weight(1f), valueRange = 1f..80f)
            Text("Opacity ${(d.opacity * 100).toInt()}", color = Mute, fontSize = 11.sp, modifier = Modifier.width(68.dp).padding(start = 8.dp))
            Slider(d.opacity, { d.opacity = it }, Modifier.weight(1f), valueRange = 0.05f..1f)
        }
    }
}

@Composable
private fun LayerPanel(d: Doc) {
    var rename by remember { mutableStateOf<Layer?>(null) }
    Column(Modifier.fillMaxWidth().heightIn(max = 230.dp).background(Panel2).padding(8.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            Btn("Add") { d.addLayer() }
            Btn("Duplicate") { d.dupLayer() }
            Btn("Delete", enabled = d.layers.size > 1) { d.delLayer() }
            Btn("Merge down", enabled = d.active > 0) { d.mergeDown() }
            Btn("Move up", enabled = d.active < d.layers.size - 1) { d.moveLayer(1) }
            Btn("Move down", enabled = d.active > 0) { d.moveLayer(-1) }
            Btn("Rename") { rename = d.layers[d.active] }
        }
        d.layers.getOrNull(d.active)?.let { l ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Layer opacity ${(l.opacity * 100).toInt()}", color = Mute, fontSize = 11.sp, modifier = Modifier.width(110.dp))
                Slider(l.opacity, { l.opacity = it; d.touch() }, valueRange = 0f..1f)
            }
        }
        LazyColumn {
            items(d.layers.size) { n ->
                val idx = d.layers.size - 1 - n; val l = d.layers[idx]
                Row(Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                    .background(if (idx == d.active) Color(0xFF2E3440) else Color.Transparent).clickable { d.active = idx }.padding(4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Canvas(Modifier.width(48.dp).aspectRatio(d.w / d.h.toFloat()).background(Color(0xFF3A3F4B))) {
                        if (idx == d.active) d.rev
                        val cel = l.frames.getOrNull(d.frame)
                        if (cel != null) drawIntoCanvas { cv ->
                            val c = cv.nativeCanvas; c.save(); c.scale(size.width / d.w, size.width / d.w)
                            c.drawBitmap(cel.bmp, 0f, 0f, null); c.restore()
                        }
                    }
                    Text(l.name, color = if (l.visible) Txt else Mute, modifier = Modifier.weight(1f).padding(horizontal = 10.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Btn(if (l.visible) "Hide" else "Show") { l.visible = !l.visible; d.touch() }
                    Btn(if (l.locked) "Unlock" else "Lock", l.locked) { l.locked = !l.locked }
                }
            }
        }
    }
    rename?.let { l -> TextDialog("Rename layer", l.name, { rename = null }) { l.name = it; rename = null; d.touch() } }
}

@Composable
private fun Timeline(d: Doc, playing: Boolean, setPlaying: (Boolean) -> Unit) {
    var cellW by remember { mutableIntStateOf(64) }
    var fpsMenu by remember { mutableStateOf(false) }
    val ls = rememberLazyListState()
    LaunchedEffect(d.frame) {
        val i = d.frame.coerceIn(0, d.holds.size - 1)
        if (playing) ls.scrollToItem(i) else ls.animateScrollToItem(i)
    }
    Column(Modifier.fillMaxWidth().background(Panel)) {
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Btn("⏮") { setPlaying(false); d.frame = (d.frame + d.holds.size - 1) % d.holds.size }
            Btn(if (playing) "⏸ Pause" else "▶ Play", playing) { setPlaying(!playing) }
            Btn("⏭") { setPlaying(false); d.frame = (d.frame + 1) % d.holds.size }
            Box {
                Btn("${d.fps} fps") { fpsMenu = true }
                DropdownMenu(fpsMenu, { fpsMenu = false }) {
                    listOf(6, 8, 12, 15, 24, 30).forEach { f -> DropdownMenuItem({ Text("$f fps") }, { d.fps = f; d.touch(); fpsMenu = false }) }
                }
            }
            Btn("+ Frame") { setPlaying(false); d.addFrame() }
            Btn("Duplicate") { setPlaying(false); d.dupFrame() }
            Btn("Delete") { setPlaying(false); d.delFrame() }
            Btn("Hold −", enabled = d.holds[d.frame.coerceAtMost(d.holds.size - 1)] > 1) { d.addHold(-1) }
            Btn("Hold +") { d.addHold(1) }
            Btn("Zoom −") { cellW = (cellW - 16).coerceAtLeast(40) }
            Btn("Zoom +") { cellW = (cellW + 16).coerceAtMost(128) }
        }
        LazyRow(state = ls, contentPadding = PaddingValues(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            itemsIndexed(d.holds) { i, hold ->
                Column(Modifier.width(cellW.dp).clickable { setPlaying(false); d.frame = i }) {
                    Canvas(Modifier.fillMaxWidth().aspectRatio(d.w / d.h.toFloat()).border(2.dp, if (i == d.frame) Accent else Line)) {
                        if (i == d.frame) d.rev
                        drawIntoCanvas { cv ->
                            val c = cv.nativeCanvas; c.save(); c.scale(size.width / d.w, size.width / d.w)
                            d.drawComposite(c, i, false, true); c.restore()
                        }
                    }
                    Text("${i + 1}" + if (hold > 1) "  ×$hold" else "", color = if (i == d.frame) Accent else Mute, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun ExportDialog(d: Doc, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var transparent by remember { mutableStateOf(false) }
    var scale by remember { mutableFloatStateOf(1f) }
    var busy by remember { mutableStateOf(false) }
    var done by remember { mutableIntStateOf(0) }
    var finished by remember { mutableStateOf(false) }
    val total = d.holds.sum()
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Export PNG frames") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${(d.w * scale).toInt()} × ${(d.h * scale).toInt()} px, $total images at ${d.fps} fps.\nSaved to Pictures/ZFrame/${d.name}.", color = Mute, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0.5f, 1f, 2f).forEach { s -> FilterChip(scale == s, { if (!busy) scale = s }, { Text("${s}x") }) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(transparent, { if (!busy) transparent = it }); Text("Transparent background")
                }
                if (busy || finished) {
                    LinearProgressIndicator({ done / total.toFloat() }, Modifier.fillMaxWidth(), color = Accent)
                    Text(if (finished) "Done: $done images saved." else "Exporting $done / $total", color = Mute, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            TextButton({
                busy = true; finished = false
                scope.launch {
                    withContext(Dispatchers.Default) { exportPng(ctx, d, scale, transparent) { done = it } }
                    busy = false; finished = true
                }
            }, enabled = !busy) { Text("Export") }
        },
        dismissButton = { TextButton(onDismiss, enabled = !busy) { Text("Close") } }
    )
}

private fun exportPng(ctx: Context, d: Doc, scale: Float, transparent: Boolean, onProgress: (Int) -> Unit) {
    val ow = (d.w * scale).toInt(); val oh = (d.h * scale).toInt()
    val folder = "Pictures/ZFrame/" + d.name.replace(Regex("[^A-Za-z0-9 _-]"), "_")
    var n = 0
    for (i in d.holds.indices) {
        val bmp = Bitmap.createBitmap(ow, oh, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp); c.scale(scale, scale)
        d.drawComposite(c, i, false, !transparent)
        repeat(d.holds[i]) {
            n++
            val cv = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "frame_%04d.png".format(n))
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, folder)
            }
            val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv) ?: return
            ctx.contentResolver.openOutputStream(uri)?.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            onProgress(n)
        }
        bmp.recycle()
    }
}
