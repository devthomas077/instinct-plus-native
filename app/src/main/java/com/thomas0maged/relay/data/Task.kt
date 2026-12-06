package com.thomas0maged.relay.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * A task lives beside the chat: it keeps its own memory (notes), the schedules made from it,
 * and the names of the files attached while it was open. Stored on the phone, one file.
 */
data class Task(
    val id: String,
    val title: String,
    val notes: List<String> = emptyList(),
    val files: List<String> = emptyList(),
    /** The text of each file above, same order; "" when the file was not readable as text. */
    val fileTexts: List<String> = emptyList(),
    val schedIds: List<String> = emptyList()
)

object TaskStore {
    private const val FILE = "relay.tasks.json"
    private const val CURRENT = "task.current"

    private fun read(context: Context): MutableList<Task> {
        val out = ArrayList<Task>()
        try {
            val f = java.io.File(context.filesDir, FILE)
            if (!f.exists()) return out
            val arr = JSONArray(f.readText())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(
                    Task(
                        id = o.optString("id", ""),
                        title = o.optString("title", ""),
                        notes = strings(o.optJSONArray("notes")),
                        files = strings(o.optJSONArray("files")),
                        fileTexts = strings(o.optJSONArray("fileTexts")),
                        schedIds = strings(o.optJSONArray("schedIds"))
                    )
                )
            }
        } catch (e: Exception) {
        }
        return out
    }

    private fun strings(a: JSONArray?): List<String> {
        if (a == null) return emptyList()
        val out = ArrayList<String>(a.length())
        for (i in 0 until a.length()) out.add(a.optString(i, ""))
        return out
    }

    private fun json(t: Task): JSONObject = JSONObject()
        .put("id", t.id)
        .put("title", t.title)
        .put("notes", JSONArray(t.notes))
        .put("files", JSONArray(t.files))
        .put("fileTexts", JSONArray(t.fileTexts))
        .put("schedIds", JSONArray(t.schedIds))

    fun all(context: Context): List<Task> = read(context)

    fun save(context: Context, tasks: List<Task>) {
        try {
            val arr = JSONArray()
            for (t in tasks) arr.put(json(t))
            java.io.File(context.filesDir, FILE).writeText(arr.toString())
        } catch (e: Exception) {
        }
    }

    fun add(context: Context, title: String): Task {
        val list = read(context)
        val t = Task(
            id = "t" + System.currentTimeMillis(),
            title = title.ifBlank { "مهمة" }
        )
        list.add(t)
        save(context, list)
        setCurrent(context, t.id)
        return t
    }

    fun update(context: Context, t: Task) {
        val list = read(context)
        val i = list.indexOfFirst { it.id == t.id }
        if (i >= 0) list[i] = t else list.add(t)
        save(context, list)
    }

    fun current(context: Context): Task? {
        val id = Prefs.get(context, CURRENT, "")
        if (id.isEmpty()) return null
        return read(context).firstOrNull { it.id == id }
    }

    fun setCurrent(context: Context, id: String) = Prefs.put(context, CURRENT, id)
}
