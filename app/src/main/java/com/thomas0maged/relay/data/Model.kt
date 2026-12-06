package com.thomas0maged.relay.data

/** A model row from api/models, with the one-line description the page shows. */
data class Model(
    val id: String,
    val label: String,
    val dAr: String,
    val dEn: String,
    /** What api/models says right now: "ok", "default", "skip" ... empty when the field is absent. */
    val state: String = "",
    val skipLeftS: Int = 0
)

/** Arabic when the app is in Arabic, English otherwise; falls back to whichever exists. */
fun modelDescription(m: Model, lang: String): String {
    val ar = m.dAr.trim()
    val en = m.dEn.trim()
    return if (lang == "ar") ar.ifEmpty { en } else en.ifEmpty { ar }
}

/**
 * Remembers the models that were in the list last time, so one that disappears from the worker is
 * said to him once with its name and the day it went, instead of just vanishing.
 */
object ModelRoster {
    private const val KEY = "models.seen"

    fun missing(context: android.content.Context, now: List<Model>): List<String> {
        val before = read(context)
        val ids = now.map { it.id }.toSet()
        val gone = ArrayList<String>()
        for ((id, label) in before) {
            if (id !in ids) gone.add(label.ifBlank { id })
        }
        if (now.isNotEmpty()) write(context, now)
        return gone
    }

    private fun read(context: android.content.Context): List<Pair<String, String>> {
        val raw = Prefs.get(context, KEY, "")
        if (raw.isBlank()) return emptyList()
        val out = ArrayList<Pair<String, String>>()
        for (row in raw.split("\u001f")) {
            val parts = row.split("\u001e")
            if (parts.size == 2 && parts[0].isNotBlank()) out.add(parts[0] to parts[1])
        }
        return out
    }

    private fun write(context: android.content.Context, now: List<Model>) {
        Prefs.put(context, KEY, now.joinToString("\u001f") { it.id + "\u001e" + it.label })
    }
}
