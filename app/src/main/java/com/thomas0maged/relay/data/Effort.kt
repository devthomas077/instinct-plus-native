package com.thomas0maged.relay.data

/**
 * Effort levels use the same channel the page uses: a trailing
 * "\n\n[Relay options: effort=mid]" block on the message text, which the worker reads.
 * Nothing is invented here and there is no second parameter.
 */
const val EFFORT_NORMAL = "low"
const val EFFORT_BALANCED = "mid"
const val EFFORT_DEEP = "high"

private val OPTIONS_RE = Regex("\\n\\n\\[Relay options:[^\\n]*\\]\\s*$")

fun effortTag(level: String): String = when (level) {
    EFFORT_BALANCED -> "\n\n[Relay options: effort=mid]"
    EFFORT_DEEP -> "\n\n[Relay options: effort=high; think longer (\"reason carefully before answering and take the time you need\")]"
    else -> ""
}

fun withEffort(text: String, level: String): String = text + effortTag(level)

/** Hides the options block in the bubble, exactly like the page does before drawing a message. */
fun stripOptions(text: String): String = OPTIONS_RE.replace(text, "")

/** The chips keep their own names: the cost warning below quotes «المتوازن» and «العميق» by name. */
fun effortLabel(level: String, lang: String): String = when (level) {
    EFFORT_BALANCED -> if (lang == "ar") "متوازن" else "Balanced"
    EFFORT_DEEP -> if (lang == "ar") "عميق" else "Deep"
    else -> if (lang == "ar") "عادي" else "Normal"
}

/** Shown under the chips when the level costs more, in the page's own words. */
fun effortWarning(level: String, lang: String, model: String): String = when (level) {
    EFFORT_DEEP -> if (lang == "ar") {
        if (model == "instinct") "العميق شغال. Instinct بياخد وقت يفكر الأول، وبيستهلك كوتة أكتر."
        else "العميق شغال. موديل تفكير هو اللي بيرد: أبطأ، وبيستهلك كوتة أكتر."
    } else {
        if (model == "instinct") "Deep is on. Instinct is asked to reason before answering, and it uses more of the free quota."
        else "Deep is on. A reasoning model answers first: slower, and it uses more of the free quota."
    }
    EFFORT_BALANCED -> if (lang == "ar") "المتوازن شغال. مساحة تفكير أكبر شوية، وأبطأ شوية." else "Balanced is on. A little more room to think, a little slower."
    else -> ""
}
