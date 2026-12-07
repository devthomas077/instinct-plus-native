package com.thomas0maged.relay

import com.thomas0maged.relay.data.ThemeSpec
import com.thomas0maged.relay.data.UiConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The worker's 45-theme block: hyphenated ids, tokens, and a readable palette. */
class LiveThemeTest {

    private val body = """
        {"version":4,"data":{"theme_count":2,"themes":[
          {"id":"d-default","name_ar":"الداكن الأصلي","name_en":"Original dark","dark":true,
           "bg":"#212121","accent":"#19c37d",
           "tokens":{"--bg":"#212121","--bg2":"#171717","--sf":"#2f2f2f","--sf2":"#3a3a3a",
                     "--tx":"#ececec","--mu":"#868686","--ln":"#3d3d3d","--ac":"#19c37d"}},
          {"id":"l-paper","name_ar":"ورق","name_en":"Paper","dark":false,
           "tokens":{"--bg":"#efeae2","--sf":"#ffffff","--tx":"#111b21","--mu":"#667781",
                     "--ln":"#d1d7db","--ac":"#00a884"}}
        ]}}
    """.trimIndent()

    @Test
    fun hyphenatedIdsSurvive() {
        val ui = UiConfig.parse(body)
        assertNotNull(ui)
        assertEquals(2, ui!!.themes.size)
        assertEquals("d-default", ui.themes[0].id)
        assertEquals("l-paper", ui.themes[1].id)
    }

    @Test
    fun namesFollowTheLanguage() {
        val ui = UiConfig.parse(body)!!
        assertEquals("الداكن الأصلي", ThemeSpec.label(ui.themes[0], "ar"))
        assertEquals("Original dark", ThemeSpec.label(ui.themes[0], "en"))
    }

    @Test
    fun paletteComesFromTheTokens() {
        val ui = UiConfig.parse(body)!!
        val p = ThemeSpec.paletteOf(ui.themes[0], true)
        assertNotNull(p)
        assertEquals(0xFF212121L, p!!.bg)
        assertEquals(0xFF2F2F2FL, p.surface)
        assertEquals(0xFFECECECL, p.text)
        assertEquals(0xFF19C37DL, p.accent)
    }

    @Test
    fun resolveUsesTheLiveThemeBeforeTheOldKeys() {
        val ui = UiConfig.parse(body)!!
        val p = ThemeSpec.resolve(ui, "l-paper", true)
        assertEquals(0xFFEFEAE2L, p.bg)
        assertTrue(ThemeSpec.readable(p))
    }

    @Test
    fun aBrokenEntryIsDroppedNotCrashing() {
        val bad = """{"data":{"themes":[{"id":"has space","name_en":"x"},{"id":"ok-one","name_en":"y","tokens":{"--bg":"#000000","--tx":"#ffffff"}}]}}"""
        val ui = UiConfig.parse(bad)!!
        assertEquals(1, ui.themes.size)
        assertEquals("ok-one", ui.themes[0].id)
    }
}
