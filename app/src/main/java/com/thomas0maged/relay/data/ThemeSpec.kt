package com.thomas0maged.relay.data

/**
 * One palette, as plain #rrggbb values. Kept out of the UI layer so it can be tested
 * and so nothing here touches Compose.
 */
data class Palette(
    val bg: Long,
    val surface: Long,
    val text: Long,
    val textDim: Long,
    val border: Long,
    val accent: Long,
    val bubbleUser: Long,
    val bubbleAi: Long
)

/**
 * The theme block of the live document: th_<name>_<light|dark>_<slot>, plus theme_names and
 * theme_default. A missing or unreadable palette falls back to the built-in one, so a bad
 * theme can never produce an unreadable screen.
 */
object ThemeSpec {
    val SLOTS = listOf("bg", "surface", "text", "text_dim", "border", "accent", "bubble_user", "bubble_ai")

    /** The app's own dark palette (the OLED tokens the app already shipped with). */
    val BUILT_IN_DARK = Palette(
        bg = 0xFF000000L,
        surface = 0xFF161616L,
        text = 0xFFF0F0F0L,
        textDim = 0xFF8F8F8FL,
        border = 0xFF2A2A2AL,
        accent = 0xFF19C37DL,
        bubbleUser = 0xFF161616L,
        bubbleAi = 0xFF000000L
    )

    /** The app's own light palette, for Light and System-in-light. */
    val BUILT_IN_LIGHT = Palette(
        bg = 0xFFEFEAE2L,
        surface = 0xFFFFFFFFL,
        text = 0xFF111B21L,
        textDim = 0xFF667781L,
        border = 0xFFD1D7DBL,
        accent = 0xFF00A884L,
        bubbleUser = 0xFFD9FDD3L,
        bubbleAi = 0xFFFFFFFFL
    )

    fun builtIn(dark: Boolean): Palette = if (dark) BUILT_IN_DARK else BUILT_IN_LIGHT

    fun names(ui: UiConfig): List<String> = ui.list("theme_names", emptyList())

    /** The worker's own 45 themes (data.themes), newest contract first. */
    fun live(ui: UiConfig): List<LiveTheme> = ui.themes

    fun label(t: LiveTheme, lang: String): String =
        if (lang == "ar") t.nameAr.ifBlank { t.nameEn } else t.nameEn.ifBlank { t.nameAr }

    /**
     * A live theme's palette from the page's tokens: --bg, --bg2, --sf, --sf2, --tx, --mu, --ln, --ac.
     * Missing slots fall back so a partial theme still draws instead of crashing.
     */
    fun paletteOf(t: LiveTheme, dark: Boolean): Palette? {
        fun c(key: String): Long? = parseHex(t.tokens[key] ?: "")
        val bg = c("--bg") ?: return null
        val base = builtIn(dark)
        return Palette(
            bg = bg,
            surface = c("--sf") ?: base.surface,
            text = c("--tx") ?: base.text,
            textDim = c("--mu") ?: base.textDim,
            border = c("--ln") ?: base.border,
            accent = c("--ac") ?: base.accent,
            bubbleUser = c("--sf") ?: base.bubbleUser,
            bubbleAi = bg
        )
    }

    fun defaultName(ui: UiConfig): String = ui.str("theme_default", "")

    /** The palette the document carries for this name and mode, or null when it is not complete. */
    fun palette(ui: UiConfig, name: String, dark: Boolean): Palette? {
        if (name.isEmpty()) return null
        val mode = if (dark) "dark" else "light"
        val vals = HashMap<String, Long>()
        for (slot in SLOTS) {
            val raw = ui.str("th_" + name + "_" + mode + "_" + slot, "")
            val v = parseHex(raw) ?: return null
            vals[slot] = v
        }
        return Palette(
            bg = vals["bg"]!!,
            surface = vals["surface"]!!,
            text = vals["text"]!!,
            textDim = vals["text_dim"]!!,
            border = vals["border"]!!,
            accent = vals["accent"]!!,
            bubbleUser = vals["bubble_user"]!!,
            bubbleAi = vals["bubble_ai"]!!
        )
    }

    /** #rrggbb only. Anything else is not a colour and is rejected. */
    fun parseHex(raw: String): Long? {
        val s = raw.trim()
        if (s.length != 7 || s[0] != '#') return null
        var v = 0L
        for (i in 1..6) {
            val c = s[i]
            val d = when (c) {
                in '0'..'9' -> c - '0'
                in 'a'..'f' -> c - 'a' + 10
                in 'A'..'F' -> c - 'A' + 10
                else -> return null
            }
            v = v * 16 + d
        }
        return 0xFF000000L or v
    }

    /** WCAG relative luminance of an #rrggbb-with-alpha colour. */
    fun luminance(c: Long): Double {
        fun ch(shift: Int): Double {
            val v = ((c shr shift) and 0xFF).toDouble() / 255.0
            return if (v <= 0.03928) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * ch(16) + 0.7152 * ch(8) + 0.0722 * ch(0)
    }

    fun contrast(a: Long, b: Long): Double {
        val la = luminance(a)
        val lb = luminance(b)
        val hi = if (la > lb) la else lb
        val lo = if (la > lb) lb else la
        return (hi + 0.05) / (lo + 0.05)
    }

    /**
     * The guard: body text needs 4.5:1 against its background, dim text needs 3:1, the accent needs 2:1 (it is a fill, not body text), and
     * both bubbles need 4.5:1 so a message is never unreadable.
     */
    fun readable(p: Palette): Boolean =
        contrast(p.text, p.bg) >= 4.5 &&
            contrast(p.textDim, p.bg) >= 3.0 &&
            contrast(p.accent, p.bg) >= 2.0 &&
            contrast(p.text, p.bubbleUser) >= 4.5 &&
            contrast(p.text, p.bubbleAi) >= 4.5

    /** The palette to actually draw with: the document's if it is complete and readable. */
    fun resolve(ui: UiConfig, name: String, dark: Boolean): Palette {
        ui.themes.firstOrNull { it.id == name }?.let { t ->
            val live = paletteOf(t, t.dark)
            if (live != null && readable(live)) return live
        }
        val p = palette(ui, name, dark)
        if (p != null && readable(p)) return p
        return builtIn(dark)
    }
}
