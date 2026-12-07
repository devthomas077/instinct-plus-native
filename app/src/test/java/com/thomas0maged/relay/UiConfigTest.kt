package com.thomas0maged.relay

import com.thomas0maged.relay.data.UiConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UiConfigTest {

    @Test
    fun parsesTheAgreedShape() {
        val body = """
            {"version": 7, "updated_at": "2026-12-06T16:00:00Z", "data": {
              "app_title": "Instinct+",
              "quota_mid_pct": 60,
              "quota_low_pct": 90,
              "empty_suggestions": ["لخص لي", "اكتب كود"],
              "quota_color_mid": "#E0A030"
            }}
        """.trimIndent()
        val ui = UiConfig.parse(body)!!
        assertEquals(7, ui.version)
        assertEquals("Instinct+", ui.str("app_title", "x"))
        assertEquals(60, ui.num("quota_mid_pct", 1))
        assertEquals(2, ui.list("empty_suggestions", emptyList()).size)
        assertEquals(0xFFE0A030L, ui.color("quota_color_mid", 0L))
    }

    @Test
    fun missingKeyKeepsTheBuiltInDefault() {
        val ui = UiConfig.parse("""{"version":1,"data":{"app_title":"A"}}""")!!
        assertEquals("فاضل", ui.str("quota_label", "فاضل"))
        assertEquals(60, ui.num("quota_mid_pct", 60))
        assertTrue(ui.list("empty_suggestions", emptyList()).isEmpty())
        assertEquals(0xFF2FD37FL, ui.color("quota_color_ok", 0xFF2FD37FL))
    }

    @Test
    fun brokenBodiesFallBackToNothing() {
        assertNull(UiConfig.parse(null))
        assertNull(UiConfig.parse(""))
        assertNull(UiConfig.parse("not json"))
        assertNull(UiConfig.parse("""{"version":3}"""))
        assertNull(UiConfig.parse("""{"version":3,"data":"text"}"""))
    }

    @Test
    fun unknownKeysAndBadValuesAreIgnored() {
        val ui = UiConfig.parse(
            """{"version":2,"data":{"Bad-Key":"x","ok":"y","quota_mid_pct":"sixty","quota_color_ok":"red","list":[1,2]}}"""
        )!!
        assertTrue(ui.strings.containsKey("ok"))
        assertTrue(!ui.strings.containsKey("Bad-Key"))
        assertEquals(60, ui.num("quota_mid_pct", 60))
        assertEquals(0xFF2FD37FL, ui.color("quota_color_ok", 0xFF2FD37FL))
        assertTrue(ui.lists.isEmpty())
    }

    @Test
    fun hugeStringsAreRejectedNotRendered() {
        val long = "a".repeat(500)
        val ui = UiConfig.parse("""{"version":1,"data":{"app_title":"$long"}}""")!!
        assertEquals("fallback", ui.str("app_title", "fallback"))
    }

    @Test
    fun aLabelOnlyComesInTheLanguageTheScreenIsWearing() {
        val ui = UiConfig.parse(
            """{"version":3,"data":{"quota_title_ar":"فاضل النهاردة","quota_title_en":"Left today","empty_title_en":"Start here"}}"""
        )!!
        assertEquals("فاضل النهاردة", ui.text("ar", "quota_title", "d"))
        assertEquals("Left today", ui.text("en", "quota_title", "d"))
        // A server label that exists only in English must not land inside an Arabic screen:
        // the app's own Arabic string is what shows instead.
        assertEquals("d", ui.text("ar", "empty_title", "d"))
        assertEquals("Start here", ui.text("en", "empty_title", "d"))
        assertEquals("d", ui.text("ar", "app_title", "d"))
    }

    @Test
    fun quotaLabelFillsLeftAndCapAndLeavesNoBraces() {
        val ui = UiConfig.parse("""{"version":1,"data":{"quota_label_ar":"فاضل {left} من {cap}"}}""")!!
        val out = ui.fill(ui.text("ar", "quota_label", "x"), mapOf("left" to "12", "cap" to "50"))
        assertEquals("فاضل 12 من 50", out)
        assertTrue(!out.contains("{"))
    }

    @Test
    fun suggestionListsFollowTheLanguage() {
        val ui = UiConfig.parse(
            """{"version":4,"data":{"empty_suggestions_ar":["أ","ب"],"empty_suggestions_en":["a"]}}"""
        )!!
        assertEquals(2, ui.textList("ar", "empty_suggestions", emptyList()).size)
        assertEquals(listOf("a"), ui.textList("en", "empty_suggestions", emptyList()))
        assertTrue(ui.textList("fr", "nothing", emptyList()).isEmpty())
    }
}
