package com.thomas0maged.relay.data

import android.content.Context
import com.thomas0maged.relay.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * One skill as the worker publishes it. The list is the same 77 the web shows, so the app
 * stops carrying nine hard-coded ones and calling that the skills.
 */
data class RemoteSkill(
    val key: String,
    val category: String,
    val icon: String,
    val title: String,
    val titleAr: String,
    val hint: String,
    val hintAr: String,
    val prompt: String,
    val isNew: Boolean
)

/**
 * Reads api/skills, keeps the last good copy on the phone, and hands back whatever it has:
 * the fresh list when the network answers, the saved one when it does not.
 */
object SkillBook {

    private const val CACHE = "skills_json"

    suspend fun load(context: Context): List<RemoteSkill> = withContext(Dispatchers.IO) {
        val fresh = try {
            RelayApi("", provider = { RelayLink.get(context) }).raw("api/skills")
        } catch (e: Exception) {
            ""
        }
        if (fresh.isNotBlank()) {
            val parsed = parse(fresh)
            if (parsed.isNotEmpty()) {
                Prefs.put(context, CACHE, fresh)
                return@withContext parsed
            }
        }
        parse(Prefs.get(context, CACHE, ""))
    }

    fun parse(json: String): List<RemoteSkill> {
        if (json.isBlank()) return emptyList()
        val arr = try {
            JSONObject(json).optJSONArray("skills") ?: return emptyList()
        } catch (e: Exception) {
            return emptyList()
        }
        val out = ArrayList<RemoteSkill>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val key = o.optString("k")
            if (key.isBlank()) continue
            out.add(
                RemoteSkill(
                    key = key,
                    category = o.optString("c").ifBlank { "life" },
                    icon = o.optString("i"),
                    title = o.optString("t"),
                    titleAr = o.optString("ta").ifBlank { o.optString("t") },
                    hint = o.optString("h"),
                    hintAr = o.optString("ha").ifBlank { o.optString("h") },
                    prompt = o.optString("p").ifBlank { o.optString("t") },
                    isNew = o.optString("nw") == "1" || o.optString("nw") == "true"
                )
            )
        }
        return out
    }

    /** The categories in the order the server sends them, each with its own skills. */
    fun grouped(skills: List<RemoteSkill>): List<Pair<String, List<RemoteSkill>>> {
        val order = ArrayList<String>()
        val byCat = HashMap<String, MutableList<RemoteSkill>>()
        for (s in skills) {
            if (!byCat.containsKey(s.category)) {
                order.add(s.category)
                byCat[s.category] = ArrayList()
            }
            byCat.getValue(s.category).add(s)
        }
        return order.map { it to byCat.getValue(it).toList() }
    }

    /** The category name in his language: an English word inside the Arabic screen is the mix he hates. */
    fun categoryLabel(category: String, lang: String): String {
        if (lang != "ar") {
            return when (category) {
                "career" -> "Career"
                "code" -> "Code"
                "creative" -> "Creative"
                "data" -> "Data"
                "health" -> "Health"
                "language" -> "Language"
                "life" -> "Everyday"
                "reading" -> "Reading"
                "research" -> "Research"
                "work" -> "Work"
                "writing" -> "Writing"
                else -> category.replaceFirstChar { it.uppercase() }
            }
        }
        return when (category) {
            "career" -> "الكارير"
            "code" -> "كود"
            "creative" -> "إبداع"
            "data" -> "بيانات"
            "health" -> "صحة"
            "language" -> "لغة"
            "life" -> "حياة يومية"
            "reading" -> "قراءة"
            "research" -> "بحث"
            "work" -> "الشغل"
            "writing" -> "كتابة"
            else -> category
        }
    }
}
