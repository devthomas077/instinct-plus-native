package com.thomas0maged.relay.voice

import java.util.Calendar
import java.util.TimeZone

/**
 * The voices he can pick between, what each one costs, and which one speaks when the one he picked
 * cannot. The picker in the settings is drawn from [all]; the answer path asks [route] what is
 * allowed to speak right now.
 *
 * Nothing here touches the network, the disk or the phone: the caller hands in what it knows (is
 * the model on the phone, did the cloud answer) so every decision below is a value a test holds.
 */
object Choices {

    /** What the free plan gives in a month, in characters. */
    const val CLOUD_FREE_CHARS = 10_000

    enum class Kind {
        /** A voice on the worker: costs characters and needs the network. */
        CLOUD,

        /** The model on the phone: free, no network, and it was one download. */
        ON_DEVICE,

        /** Whatever speech engine the phone ships. */
        DEVICE
    }

    data class Choice(
        val id: String,
        val label: String,
        val kind: Kind,
        /** What it actually sounds like, so the picker does not promise an accent it lacks. */
        val note: String,
        /** The worker's name for a cloud voice; empty for a voice that runs on the phone. */
        val route: String = ""
    )

    /**
     * Every voice that was heard saying a sentence: three cloud voices, the one Arabic model that
     * runs on the phone, and the phone's own engine. KemeTone is not listed and nothing says
     * "coming soon": a picker that offers a voice which may come out as noise is worse than a
     * shorter picker.
     */
    val all: List<Choice> = listOf(
        Choice("el_sarah", "سارة", Kind.CLOUD, "أوضح واحدة في التجربة. بتقرا فصحى، مش لهجة.", "el_sarah"),
        Choice("el_antoni", "أنتوني", Kind.CLOUD, "صوت رجالي هادي. فصحى، مش لهجة.", "el_antoni"),
        Choice("el_adam", "آدم", Kind.CLOUD, "صوت رجالي أعمق. فصحى، مش لهجة.", "el_adam"),
        Choice("miro", "ميرو ٢ · على الجهاز", Kind.ON_DEVICE, "فصحى واضحة من غير نت. مش مصري.", ""),
        Choice("device", "صوت التليفون", Kind.DEVICE, "اللي التليفون بيديه، من غير نت.", "")
    )

    /** What speaks before he picks: Sarah, per his «حط كله». */
    const val DEFAULT_ID = "el_sarah"

    fun byId(id: String): Choice = all.firstOrNull { it.id == id } ?: all.first { it.id == DEFAULT_ID }

    fun kindOf(id: String): Kind = byId(id).kind

    /**
     * Which path speaks now. A cloud voice with no network, a refused key or an empty month falls
     * back to the phone: he asked for the answer to be read, not for a report about the reading.
     */
    fun route(pick: Kind, cloudOk: Boolean, modelReady: Boolean): Kind = when (pick) {
        Kind.CLOUD -> if (cloudOk) Kind.CLOUD else local(modelReady)
        Kind.ON_DEVICE -> local(modelReady)
        Kind.DEVICE -> Kind.DEVICE
    }

    private fun local(modelReady: Boolean): Kind = if (modelReady) Kind.ON_DEVICE else Kind.DEVICE

    /** Characters left this month, floored at zero: the count is ours, the plan's is not. */
    fun left(spent: Int): Int = (CLOUD_FREE_CHARS - spent).coerceAtLeast(0)

    /** The month a spend belongs to, so a new month starts the count again. */
    fun monthKey(epochMillis: Long, zone: TimeZone = TimeZone.getDefault()): String {
        val c = Calendar.getInstance(zone)
        c.timeInMillis = epochMillis
        val m = c.get(Calendar.MONTH) + 1
        return "" + c.get(Calendar.YEAR) + (if (m < 10) "-0" else "-") + m
    }

    /** What is left of a stored count, when the stored month is not the one we are in. */
    fun spentIn(storedMonth: String, storedChars: Int, nowMonth: String): Int =
        if (storedMonth == nowMonth) storedChars.coerceAtLeast(0) else 0

    /** The cost line under a voice's name. The cloud number counts what left this phone. */
    fun costLine(kind: Kind, leftChars: Int, lang: String): String = when (kind) {
        Kind.CLOUD ->
            if (lang == "ar") "من " + group(CLOUD_FREE_CHARS) + " حرف في الشهر · فاضل تقديريًا " + group(leftChars)
            else group(leftChars) + " of " + group(CLOUD_FREE_CHARS) + " characters left this month (estimate)"
        Kind.ON_DEVICE ->
            if (lang == "ar") "مجاني · على الجهاز، من غير نت" else "Free · on the phone, no network"
        Kind.DEVICE ->
            if (lang == "ar") "مجاني · صوت التليفون" else "Free · the phone's own voice"
    }

    /** Why the cloud did not answer, in the few words the settings row has room for. */
    fun whyLine(code: Int, error: String, lang: String): String {
        val e = error.lowercase()
        val ar = lang == "ar"
        return when {
            code == 401 || e.contains("401") || e.contains("unauthor") || e.contains("permission") ->
                if (ar) "المفتاح مرفوض (401)" else "the key was refused (401)"
            code == 429 || e.contains("429") || e.contains("rate limit") ->
                if (ar) "طلبات كتير ورا بعض (429)" else "too many calls at once (429)"
            e.contains("quota") || e.contains("credit") || e.contains("limit") ->
                if (ar) "حصة الشهر خلصت" else "the month's characters are used up"
            code >= 500 || e.contains("http 5") ->
                if (ar) "السيرفر وقع" else "the server failed"
            e.isBlank() -> if (ar) "مفيش رد" else "no answer"
            else -> error.take(80)
        }
    }

    /** 10000 -> "10,000": the line reads as a number, not as a wall of digits. */
    fun group(n: Int): String {
        val s = Math.abs(n).toString()
        val out = StringBuilder()
        for (i in s.indices) {
            if (i > 0 && (s.length - i) % 3 == 0) out.append(',')
            out.append(s[i])
        }
        return if (n < 0) "-" + out else out.toString()
    }
}
