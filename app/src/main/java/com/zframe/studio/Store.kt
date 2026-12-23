package com.zframe.studio

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.util.UUID

class Store(ctx: Context) {
    data class Meta(val id: String, val name: String, val w: Int, val h: Int, val modified: Long)

    private val root = File(ctx.filesDir, "projects").apply { mkdirs() }
    fun dir(id: String) = File(root, id)

    fun list(): List<Meta> = root.listFiles().orEmpty().mapNotNull { d ->
        runCatching {
            val j = JSONObject(File(d, "project.json").readText())
            Meta(j.getString("id"), j.getString("name"), j.getInt("w"), j.getInt("h"), j.getLong("modified"))
        }.getOrNull()
    }.sortedByDescending { it.modified }

    fun create(name: String, w: Int, h: Int, bg: Int, fps: Int): String {
        val id = UUID.randomUUID().toString()
        Doc.create(dir(id), id, name, w, h, bg, fps).snapshot()()
        return id
    }

    private fun patch(id: String, f: (JSONObject) -> Unit) {
        val file = File(dir(id), "project.json")
        val j = JSONObject(file.readText()); f(j); file.writeText(j.toString())
    }

    fun rename(id: String, name: String) = patch(id) { it.put("name", name).put("modified", System.currentTimeMillis()) }

    fun duplicate(id: String) {
        val nid = UUID.randomUUID().toString()
        dir(id).copyRecursively(dir(nid))
        patch(nid) { it.put("id", nid).put("name", it.getString("name") + " copy").put("modified", System.currentTimeMillis()) }
    }

    fun delete(id: String) { dir(id).deleteRecursively() }
}
