package com.thomas0maged.relay

import com.thomas0maged.relay.ui.Md
import com.thomas0maged.relay.ui.MdBlock
import com.thomas0maged.relay.ui.MdInline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The markdown the worker sends back has to survive the trip into the bubble.
 * These run on the JVM: MarkdownParse.kt has no Compose import.
 */
class MarkdownParseTest {

    @Test
    fun softWrapsJoinIntoOneParagraph() {
        val blocks = Md.parse("one line\nand the rest")
        assertEquals(1, blocks.size)
        assertEquals("one line and the rest", (blocks[0] as MdBlock.Paragraph).text)
    }

    @Test
    fun headingsCarryTheirLevel() {
        val blocks = Md.parse("# Title\n\n### Third")
        assertEquals(1, (blocks[0] as MdBlock.Heading).level)
        assertEquals(3, (blocks[1] as MdBlock.Heading).level)
    }

    @Test
    fun fencedCodeIsOneBlockWithItsLanguage() {
        val blocks = Md.parse("Before\n\n```kotlin\nval x = 1\nprintln(x)\n```\n\nAfter")
        val code = blocks.filterIsInstance<MdBlock.Code>()
        assertEquals(1, code.size)
        assertEquals("kotlin", code[0].lang)
        assertEquals("val x = 1\nprintln(x)\n", code[0].code)
        assertEquals(2, blocks.count { it is MdBlock.Paragraph })
    }

    @Test
    fun unclosedFenceStillRendersWhileTheReplyStreams() {
        val blocks = Md.parse("here:\n\n```python\nfor i in range(3):\n    print(i)")
        val code = blocks.filterIsInstance<MdBlock.Code>()
        assertEquals(1, code.size)
        assertTrue(code[0].code.contains("print(i)"))
    }

    @Test
    fun bulletsAndNumbersKeepTheirMarkersAndIndent() {
        val items = Md.parse("- one\n- two\n  - nested\n1. first\n2) second").filterIsInstance<MdBlock.Item>()
        assertEquals(5, items.size)
        assertEquals("•", items[0].marker)
        assertEquals("one", items[0].text)
        assertEquals(1, items[2].indent)
        assertEquals("1.", items[3].marker)
        assertEquals("2.", items[4].marker)
    }

    @Test
    fun tablesBecomeHeaderAndRows() {
        val table = Md.parse("| Name | Size |\n|---|---|\n| a | 1 |\n| b | 22 |").filterIsInstance<MdBlock.Table>().firstOrNull()
        assertNotNull(table)
        assertEquals(listOf("Name", "Size"), table!!.header)
        assertEquals(listOf("b", "22"), table.rows[1])
    }

    @Test
    fun quoteAndRule() {
        assertEquals("first second", (Md.parse("> first\n> second")[0] as MdBlock.Quote).text)
        assertEquals(MdBlock.Rule, Md.parse("---")[0])
    }

    @Test
    fun emptyInputHasNoBlocks() {
        assertTrue(Md.parse("").isEmpty())
        assertTrue(Md.parse("  \n\n ").isEmpty())
    }

    @Test
    fun inlineStylesAreFound() {
        val spans = MdInline.spans("a **bold** and *it* and `code` and [site](https://x.dev) and ~~gone~~")
        assertTrue(spans.any { it.text == "bold" && it.bold })
        assertTrue(spans.any { it.text == "it" && it.italic })
        assertTrue(spans.any { it.text == "code" && it.code })
        assertTrue(spans.any { it.text == "site" && it.link == "https://x.dev" })
        assertTrue(spans.any { it.text == "gone" && it.strike })
        assertTrue(spans.first().text.startsWith("a "))
    }

    @Test
    fun snakeCaseIsNotItalic() {
        val spans = MdInline.spans("call max_tokens_now please")
        assertEquals(1, spans.size)
        assertEquals("call max_tokens_now please", spans[0].text)
    }

    @Test
    fun arabicBoldSurvives() {
        assertTrue(MdInline.spans("خلصت **الشغل** خلاص").any { it.text == "الشغل" && it.bold })
    }

    @Test
    fun unbalancedMarksAreShownAsTyped() {
        assertEquals("2 * 3 = 6 and a lone ` tick", MdInline.spans("2 * 3 = 6 and a lone ` tick").joinToString("") { it.text })
    }

    @Test
    fun aRealAnswerParsesIntoAllItsParts() {
        val blocks = Md.parse(
            """
            ## الخلاصة

            الملف بيقرا **٤٢٣,٥٤١** سطر في ٩٩ مللي.

            - أول نقطة
            - تاني نقطة

            ```js
            const a = 1;
            ```

            | القياس | القيمة |
            |---|---|
            | الصفحة | ٤٢٣,٥٤١ |
            """.trimIndent()
        )
        assertTrue(blocks[0] is MdBlock.Heading)
        assertTrue(blocks.any { it is MdBlock.Code })
        assertTrue(blocks.any { it is MdBlock.Table })
        assertEquals(2, blocks.filterIsInstance<MdBlock.Item>().size)
    }
}
