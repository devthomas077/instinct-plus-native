package com.thomas0maged.relay.data

/**
 * Effort levels use the same channel the page uses: a trailing
 * "\n\n[Relay options: effort=mid]" block on the message text, which the worker reads.
 * Nothing is invented here and there is no second parameter.
 */
const val EFFORT_NORMAL = "low"
const val EFFORT_BALANCED = "mid"
const val EFFORT_DEEP = "high"
const val EFFORT_MAX = "max"

private val OPTIONS_RE = Regex("\\n\\n\\[Relay options:[^\\n]*\\]\\s*$")

fun effortTag(level: String): String = when (level) {
    EFFORT_MAX -> "\n\n[Relay options: effort=high; think longer (\"reason carefully before answering, take the time you need, and check the answer before you send it\")]"
    EFFORT_BALANCED -> "\n\n[Relay options: effort=mid]"
    EFFORT_DEEP -> "\n\n[Relay options: effort=high; think longer (\"reason carefully before answering and take the time you need\")]"
    else -> ""
}

fun withEffort(text: String, level: String): String = text + effortTag(level)

/** Hides the options block in the bubble, exactly like the page does before drawing a message. */
fun stripOptions(text: String): String = OPTIONS_RE.replace(text, "")

/**
 * One vocabulary for the four levels everywhere (spec 16:08): the strip, the effort sheet and
 * the cost line all read these names, so a level picked in one place is ticked in the other.
 */
fun effortLabel(level: String, lang: String): String = when (level) {
    EFFORT_MAX -> if (lang == "ar") "أقصى" else "Max"
    EFFORT_DEEP -> if (lang == "ar") "عالي" else "High"
    EFFORT_BALANCED -> if (lang == "ar") "متوسط" else "Medium"
    else -> if (lang == "ar") "منخفض" else "Low"
}

/** Shown under the chips when the level costs more, in the page's own words. */
fun effortWarning(level: String, lang: String, model: String): String = when (level) {
    EFFORT_MAX -> if (lang == "ar") "أقصى جهد شغال. أعمق رد وأبطأ واحد، وبيستهلك كوتة أكتر."
    else "Max effort is on. The deepest and slowest answer, and it uses more of the free quota."
    EFFORT_DEEP -> if (lang == "ar") {
        if (model == "instinct") "العالي شغال. Instinct بياخد وقت يفكر الأول، وبيستهلك كوتة أكتر."
        else "العالي شغال. موديل تفكير هو اللي بيرد: أبطأ، وبيستهلك كوتة أكتر."
    } else {
        if (model == "instinct") "High is on. Instinct is asked to reason before answering, and it uses more of the free quota."
        else "High is on. A reasoning model answers first: slower, and it uses more of the free quota."
    }
    EFFORT_BALANCED -> if (lang == "ar") "المتوسط شغال. مساحة تفكير أكبر شوية، وأبطأ شوية." else "Medium is on. A little more room to think, a little slower."
    else -> ""
}
