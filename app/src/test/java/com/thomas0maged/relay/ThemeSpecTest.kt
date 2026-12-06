package com.thomas0maged.relay

import com.thomas0maged.relay.data.ThemeSpec
import com.thomas0maged.relay.data.UiConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeSpecTest {

    private val body = """
        {"version": 3, "data": {
          "theme_names": ["default", "paper"],
          "theme_default": "default",
          "th_default_dark_bg": "#0b141a", "th_default_dark_surface": "#111b21",
          "th_default_dark_text": "#e9edef", "th_default_dark_text_dim": "#8fa6a0",
          "th_default_dark_border": "#1f2c33", "th_default_dark_accent": "#00a884",
          "th_default_dark_bubble_user": "#005c4b", "th_default_dark_bubble_ai": "#111b21",
          "th_paper_dark_bg": "#1b1814", "th_paper_dark_surface": "#221e19",
          "th_paper_dark_text": "#efe7da", "th_paper_dark_text_dim": "#a1937f",
          "th_paper_dark_border": "#322b22", "th_paper_dark_accent": "#d98f5a",
          "th_paper_dark_bubble_user": "#3a2e21", "th_paper_dark_bubble_ai": "#221e19"
        }}
    """.trimIndent()

    @Test
    fun readsTheAgreedKeys() {
        val ui = UiConfig.parse(body)!!
        assertEquals(listOf("default", "paper"), ThemeSpec.names(ui))
        assertEquals("default", ThemeSpec.defaultName(ui))
        val p = ThemeSpec.palette(ui, "default", dark = true)!!
        assertEquals(0xFF0B141AL, p.bg)
        assertEquals(0xFF00A884L, p.accent)
    }

    @Test
    fun aMissingSlotMeansNoPaletteNotAGuess() {
        val ui = UiConfig.parse("""{"version":1,"data":{"th_x_dark_bg":"#000000"}}""")!!
        assertNull(ThemeSpec.palette(ui, "x", dark = true))
        assertEquals(ThemeSpec.BUILT_IN_DARK, ThemeSpec.resolve(ui, "x", dark = true))
    }

    @Test
    fun onlySixDigitHexIsAColour() {
        assertNull(ThemeSpec.parseHex("red"))
        assertNull(ThemeSpec.parseHex("#12345"))
        assertNull(ThemeSpec.parseHex("0b141a"))
        assertNull(ThemeSpec.parseHex("#gggggg"))
        assertEquals(0xFF0B141AL, ThemeSpec.parseHex("#0b141a"))
        assertEquals(0xFF0B141AL, ThemeSpec.parseHex("#0B141A"))
    }

    @Test
    fun contrastGuardRejectsAnUnreadableTheme() {
        // black text on a black background
        val bad = ThemeSpec.BUILT_IN_DARK.copy(text = 0xFF000000L, textDim = 0xFF010101L)
        assertTrue(!ThemeSpec.readable(bad))
        assertTrue(ThemeSpec.readable(ThemeSpec.BUILT_IN_DARK))
        assertTrue(ThemeSpec.readable(ThemeSpec.BUILT_IN_LIGHT))
    }

    @Test
    fun anUnreadableDocumentThemeFallsBackToTheBuiltIn() {
        val ui = UiConfig.parse(
            """{"version":9,"data":{
              "th_evil_dark_bg":"#000000","th_evil_dark_surface":"#000000",
              "th_evil_dark_text":"#000000","th_evil_dark_text_dim":"#000000",
              "th_evil_dark_border":"#000000","th_evil_dark_accent":"#000000",
              "th_evil_dark_bubble_user":"#000000","th_evil_dark_bubble_ai":"#000000"}}"""
        )!!
        assertEquals(ThemeSpec.BUILT_IN_DARK, ThemeSpec.resolve(ui, "evil", dark = true))
    }

    @Test
    fun aReadableDocumentThemeWins() {
        val ui = UiConfig.parse(body)!!
        val p = ThemeSpec.resolve(ui, "paper", dark = true)
        assertEquals(0xFF1B1814L, p.bg)
        assertTrue(ThemeSpec.readable(p))
    }

    @Test
    fun lightAndDarkAreSeparatePalettesNotOneFiltered() {
        val ui = UiConfig.parse(body)!!
        assertNull(ThemeSpec.palette(ui, "default", dark = false))
        assertEquals(ThemeSpec.BUILT_IN_LIGHT, ThemeSpec.resolve(ui, "default", dark = false))
        assertTrue(ThemeSpec.resolve(ui, "default", dark = true) != ThemeSpec.BUILT_IN_LIGHT)
    }

    @Test
    fun missingThemeBlockLooksExactlyLikeToday() {
        val ui = UiConfig.parse("""{"version":1,"data":{"app_title":"x"}}""")!!
        assertTrue(ThemeSpec.names(ui).isEmpty())
        assertEquals(ThemeSpec.BUILT_IN_DARK, ThemeSpec.resolve(ui, "", dark = true))
    }
}
