package com.zframe.studio

import android.graphics.*
import androidx.compose.runtime.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** One drawing: a single bitmap on one layer at one frame. Files are named by id, so frame moves never rename files. */
class Cel(val id: String = UUID.randomUUID().toString(), val bmp: Bitmap, @Volatile var dirty: Boolean = true)

class Layer(val id: String = UUID.randomUUID().toString(), name: String, val frames: ArrayList<Cel?>) {
    var name by mutableStateOf(name)
    var visible by mutableStateOf(true)
    var locked by mutableStateOf(false)
    var opacity by mutableFloatStateOf(1f)
}

class Edit(val layer: Layer, val frame: Int, val before: Cel?, val after: Cel?)
enum class Tool { BRUSH, PENCIL, ERASER, FILL, PICK }

class Doc(val id: String, val dir: File, name: String, val w: Int, val h: Int, val bg: Int, fps: Int) {
    var name by mutableStateOf(name)
    var fps by mutableIntStateOf(fps)
    val layers = mutableStateListOf<Layer>()
    val holds = mutableStateListOf<Int>()          // frame durations in ticks (1 tick = 1/fps s)
    var frame by mutableIntStateOf(0)
    var active by mutableIntStateOf(0)
    var rev by mutableIntStateOf(0)                // bumped on every visible change; drives redraw and autosave
    var tool by mutableStateOf(Tool.BRUSH)
    var color by mutableIntStateOf(Color.WHITE)
    var size by mutableFloatStateOf(8f)
    var opacity by mutableFloatStateOf(1f)
    var onion by mutableStateOf(true)
    var onionCount by mutableIntStateOf(1)
    var onionAlpha by mutableFloatStateOf(0.35f)
    var grid by mutableStateOf(false)
    var undoSize by mutableIntStateOf(0)
    var redoSize by mutableIntStateOf(0)
    var modified = System.currentTimeMillis()

    private val undoStack = ArrayList<Edit>()
    private val redoStack = ArrayList<Edit>()
    private var before: Cel? = null
    private var working: Cel? = null
    private var cv: Canvas? = null
    private var snap: Bitmap? = null
    private var sp = PointF()
    private val path = Path()
    private var pend: PointF? = null
    private var strokeLayer: Layer? = null
    private var strokeFrame = 0

    private fun sync() { undoSize = undoStack.size; redoSize = redoStack.size; rev++ }
    private fun resetHistory() { undoStack.clear(); redoStack.clear(); sync() }
    private fun push(e: Edit) { undoStack.add(e); if (undoStack.size > 25) undoStack.removeAt(0); redoStack.clear(); sync() }

    // ---------- rendering ----------
    private fun drawFrame(c: Canvas, f: Int, alpha: Float = 1f, tint: Int? = null) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        if (tint != null) p.colorFilter = PorterDuffColorFilter(tint, PorterDuff.Mode.SRC_IN)
        for (l in layers) {
            if (!l.visible) continue
            val cel = l.frames.getOrNull(f) ?: continue
            p.alpha = (255 * l.opacity * alpha).toInt().coerceIn(0, 255)
            c.drawBitmap(cel.bmp, 0f, 0f, p)
        }
    }

    fun drawComposite(c: Canvas, f: Int, onionOn: Boolean, bgOn: Boolean = true) {
        if (bgOn) c.drawColor(bg)
        if (onionOn) for (i in onionCount downTo 1) {
            val a = onionAlpha * (1f - (i - 1) * 0.25f)
            if (f - i >= 0) drawFrame(c, f - i, a, 0xFFFF4D4D.toInt())
            if (f + i < holds.size) drawFrame(c, f + i, a, 0xFF3DDC84.toInt())
        }
        drawFrame(c, f)
    }

    // ---------- drawing ----------
    private fun strokePaint() = Paint().apply {
        isAntiAlias = tool != Tool.PENCIL
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        strokeWidth = if (tool == Tool.PENCIL) maxOf(1f, size * 0.5f) else size
        if (tool == Tool.ERASER) xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
        else { this.color = this@Doc.color; alpha = (255 * opacity).toInt() }
    }

    fun begin(p: PointF): Boolean {
        val l = layers.getOrNull(active) ?: return false
        if (l.locked || !l.visible) return false
        if (tool == Tool.FILL || tool == Tool.PICK) { pend = PointF(p.x, p.y); return true }
        strokeLayer = l; strokeFrame = frame; before = l.frames[frame]
        val b = before?.bmp?.copy(Bitmap.Config.ARGB_8888, true) ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        working = Cel(bmp = b); l.frames[frame] = working
        val c = Canvas(b); cv = c
        snap = if (tool != Tool.ERASER && opacity < 1f) b.copy(Bitmap.Config.ARGB_8888, false) else null
        path.reset(); path.moveTo(p.x, p.y); sp = PointF(p.x, p.y)
        c.drawPoint(p.x, p.y, strokePaint())
        rev++; return true
    }

    fun move(p: PointF) {
        pend?.let { it.set(p.x, p.y); return }
        val c = cv ?: return
        val s = PointF(sp.x + (p.x - sp.x) * 0.6f, sp.y + (p.y - sp.y) * 0.6f)   // light stabilizer
        val paint = strokePaint()
        val sn = snap
        if (sn == null) c.drawLine(sp.x, sp.y, s.x, s.y, paint)
        else {   // translucent strokes: redraw whole path once so overlaps don't darken
            path.quadTo(sp.x, sp.y, (sp.x + s.x) / 2, (sp.y + s.y) / 2)
            c.drawColor(0, PorterDuff.Mode.CLEAR); c.drawBitmap(sn, 0f, 0f, null); c.drawPath(path, paint)
        }
        sp = s; rev++
    }

    fun end() {
        val pe = pend
        if (pe != null) { pend = null; if (tool == Tool.FILL) fill(pe) else pick(pe); return }
        val l = strokeLayer ?: return
        val wk = working ?: return
        wk.dirty = true
        push(Edit(l, strokeFrame, before, wk)); clearStroke()
    }

    fun cancel() {
        pend = null
        strokeLayer?.let { it.frames[strokeFrame] = before }
        clearStroke(); rev++
    }

    private fun clearStroke() { cv = null; snap = null; working = null; before = null; strokeLayer = null }

    private fun pick(p: PointF) {
        val x = p.x.toInt(); val y = p.y.toInt()
        if (x !in 0 until w || y !in 0 until h) return
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        drawComposite(Canvas(b), frame, false, true)
        color = b.getPixel(x, y) or (0xFF shl 24); b.recycle(); tool = Tool.BRUSH
    }

    private fun fill(p: PointF) {
        val l = layers[active]; val x = p.x.toInt(); val y = p.y.toInt()
        if (x !in 0 until w || y !in 0 until h) return
        val old = l.frames[frame]
        val b = old?.bmp?.copy(Bitmap.Config.ARGB_8888, true) ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val px = IntArray(w * h); b.getPixels(px, 0, w, 0, 0, w, h)
        val target = px[y * w + x]
        val fc = (color and 0x00FFFFFF) or ((255 * opacity).toInt() shl 24)
        if (target == fc) return
        val q = java.util.ArrayDeque<Int>(); q.add(y * w + x)
        while (q.isNotEmpty()) {
            val i = q.removeLast(); val yy = i / w
            if (px[i] != target) continue
            var lo = i % w; while (lo > 0 && px[yy * w + lo - 1] == target) lo--
            var hi = i % w; while (hi < w - 1 && px[yy * w + hi + 1] == target) hi++
            for (k in lo..hi) {
                px[yy * w + k] = fc
                if (yy > 0 && px[(yy - 1) * w + k] == target) q.add((yy - 1) * w + k)
                if (yy < h - 1 && px[(yy + 1) * w + k] == target) q.add((yy + 1) * w + k)
            }
        }
        b.setPixels(px, 0, w, 0, 0, w, h)
        val c = Cel(bmp = b); l.frames[frame] = c
        push(Edit(l, frame, old, c))
    }

    fun undo() {
        if (undoStack.isEmpty()) return
        val e = undoStack.removeAt(undoStack.lastIndex)
        e.layer.frames[e.frame] = e.before; e.before?.dirty = true
        redoStack.add(e); frame = e.frame; active = layers.indexOf(e.layer).coerceAtLeast(0); sync()
    }

    fun redo() {
        if (redoStack.isEmpty()) return
        val e = redoStack.removeAt(redoStack.lastIndex)
        e.layer.frames[e.frame] = e.after; e.after?.dirty = true
        undoStack.add(e); frame = e.frame; active = layers.indexOf(e.layer).coerceAtLeast(0); sync()
    }

    // ---------- frames (structure changes clear undo history) ----------
    private fun copyCel(c: Cel?) = c?.let { Cel(bmp = it.bmp.copy(Bitmap.Config.ARGB_8888, true)) }

    fun addFrame() { val i = frame + 1; layers.forEach { it.frames.add(i, null) }; holds.add(i, 1); frame = i; resetHistory() }
    fun dupFrame() {
        val i = frame
        layers.forEach { it.frames.add(i + 1, copyCel(it.frames[i])) }
        holds.add(i + 1, holds[i]); frame = i + 1; resetHistory()
    }
    fun delFrame() {
        if (holds.size == 1) layers.forEach { it.frames[0] = null }
        else { layers.forEach { it.frames.removeAt(frame) }; holds.removeAt(frame); frame = frame.coerceAtMost(holds.size - 1) }
        resetHistory()
    }
    fun addHold(d: Int) { holds[frame] = (holds[frame] + d).coerceIn(1, 24); rev++ }

    // ---------- layers ----------
    fun addLayer() {
        val fr = ArrayList<Cel?>().apply { repeat(holds.size) { add(null) } }
        layers.add(active + 1, Layer(name = "Layer ${layers.size + 1}", frames = fr)); active += 1; resetHistory()
    }
    fun dupLayer() {
        val src = layers[active]
        val n = Layer(name = src.name + " copy", frames = ArrayList(src.frames.map { copyCel(it) }))
        n.opacity = src.opacity; layers.add(active + 1, n); active += 1; resetHistory()
    }
    fun delLayer() { if (layers.size > 1) { layers.removeAt(active); active = active.coerceAtMost(layers.size - 1); resetHistory() } }
    fun moveLayer(d: Int) {
        val j = active + d
        if (j in layers.indices) { val l = layers.removeAt(active); layers.add(j, l); active = j; resetHistory() }
    }
    fun mergeDown() {
        if (active == 0) return
        val top = layers[active]; val low = layers[active - 1]
        for (i in holds.indices) {
            val t = top.frames[i] ?: continue
            val nb = low.frames[i]?.bmp?.copy(Bitmap.Config.ARGB_8888, true) ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val p = Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = (255 * top.opacity).toInt() }
            Canvas(nb).drawBitmap(t.bmp, 0f, 0f, p); low.frames[i] = Cel(bmp = nb)
        }
        layers.removeAt(active); active -= 1; resetHistory()
    }
    fun touch() { rev++ }

    // ---------- persistence ----------
    /** Captures structure on the calling thread; the returned lambda does the file IO and can run on any thread. */
    fun snapshot(): () -> Unit {
        modified = System.currentTimeMillis()
        val j = JSONObject().put("id", id).put("name", name).put("w", w).put("h", h).put("bg", bg).put("fps", fps).put("modified", modified)
        j.put("holds", JSONArray(holds.toList()))
        val la = JSONArray(); val cels = ArrayList<Cel>()
        for (l in layers) {
            val ca = JSONArray()
            for (c in l.frames) { if (c == null) ca.put(JSONObject.NULL) else { ca.put(c.id); cels.add(c) } }
            la.put(JSONObject().put("id", l.id).put("name", l.name).put("visible", l.visible).put("locked", l.locked).put("opacity", l.opacity.toDouble()).put("cels", ca))
        }
        j.put("layers", la)
        val tw = 320; val th = (tw.toFloat() * h / w).toInt().coerceAtLeast(1)
        val thumb = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
        Canvas(thumb).apply { scale(tw.toFloat() / w, tw.toFloat() / w); drawComposite(this, 0, false, true) }
        val keep = cels.map { it.id }.toSet()
        return {
            dir.mkdirs()
            for (c in cels) {
                val f = File(dir, "${c.id}.png")
                if (c.dirty || !f.exists()) { f.outputStream().use { c.bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }; c.dirty = false }
            }
            dir.listFiles()?.forEach { if (it.name.endsWith(".png") && it.name != "thumb.png" && it.nameWithoutExtension !in keep) it.delete() }
            File(dir, "thumb.png").outputStream().use { thumb.compress(Bitmap.CompressFormat.PNG, 90, it) }
            val tmp = File(dir, "project.json.tmp"); tmp.writeText(j.toString())
            tmp.renameTo(File(dir, "project.json"))
        }
    }

    companion object {
        fun create(dir: File, id: String, name: String, w: Int, h: Int, bg: Int, fps: Int): Doc {
            val d = Doc(id, dir, name, w, h, bg, fps)
            d.layers.add(Layer(name = "Layer 1", frames = arrayListOf(null))); d.holds.add(1)
            return d
        }

        fun open(dir: File): Doc {
            val j = JSONObject(File(dir, "project.json").readText())
            val d = Doc(j.getString("id"), dir, j.getString("name"), j.getInt("w"), j.getInt("h"), j.getInt("bg"), j.getInt("fps"))
            d.modified = j.getLong("modified")
            val hs = j.getJSONArray("holds"); for (i in 0 until hs.length()) d.holds.add(hs.getInt(i))
            val ls = j.getJSONArray("layers")
            val opts = BitmapFactory.Options().apply { inMutable = true; inPreferredConfig = Bitmap.Config.ARGB_8888 }
            for (i in 0 until ls.length()) {
                val lj = ls.getJSONObject(i); val cj = lj.getJSONArray("cels"); val fr = ArrayList<Cel?>()
                for (k in 0 until cj.length()) {
                    val cid = if (cj.isNull(k)) "" else cj.getString(k)
                    val f = File(dir, "$cid.png")
                    fr.add(if (cid.isNotEmpty() && f.exists()) BitmapFactory.decodeFile(f.path, opts)?.let { Cel(cid, it, false) } else null)
                }
                while (fr.size < d.holds.size) fr.add(null)
                val l = Layer(lj.getString("id"), lj.getString("name"), fr)
                l.visible = lj.getBoolean("visible"); l.locked = lj.getBoolean("locked"); l.opacity = lj.getDouble("opacity").toFloat()
                d.layers.add(l)
            }
            if (d.layers.isEmpty()) { d.layers.add(Layer(name = "Layer 1", frames = ArrayList<Cel?>().apply { repeat(d.holds.size) { add(null) } })) }
            return d
        }
    }
}
