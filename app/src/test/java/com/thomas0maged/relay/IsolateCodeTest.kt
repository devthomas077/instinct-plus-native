package com.thomas0maged.relay

import com.thomas0maged.relay.ui.isolateCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rule is "no Arabic letters means left-to-right", with no keyword list, so the cases below
 * are the ones a keyword list would miss.
 */
class IsolateCodeTest {
    private val lri = "\u2066"
    private val pdi = "\u2069"

    private fun isolated(line: String) = lri + line + pdi

    @Test
    fun bareArithmeticIsIsolated() {
        assertEquals(isolated("1 + 2"), isolateCode("1 + 2"))
    }

    @Test
    fun sqlIsIsolated() {
        assertEquals(isolated("select sqlite_version() as v"), isolateCode("select sqlite_version() as v"))
    }

    @Test
    fun jsonIsIsolated() {
        val json = "{\"a\": 1, \"b\": [2, 3]}"
        assertEquals(isolated(json), isolateCode(json))
    }

    @Test
    fun urlIsIsolated() {
        val u = "https://relay.thomas0maged.workers.dev/r/token/api/image?prompt=cat&size=1024"
        assertEquals(isolated(u), isolateCode(u))
    }

    @Test
    fun shaIsIsolated() {
        val sha = "ba01e0e7b6ee0a4a0db3562ad1ceab33c58c3833d37ee5b069442e0e922727b8"
        assertEquals(isolated(sha), isolateCode(sha))
    }

    @Test
    fun filenameIsIsolated() {
        assertEquals(isolated("iplus-vc101.apk"), isolateCode("iplus-vc101.apk"))
    }

    @Test
    fun anArabicLineIsLeftAlone() {
        val line = "القراءة مفيدة جدا"
        assertEquals(line, isolateCode(line))
    }

    @Test
    fun inlineCodeInsideAnArabicSentenceIsIsolated() {
        val out = isolateCode("النتيجة هي `1 + 2` في الجافاسكريبت")
        assertTrue(out.contains("`" + lri + "1 + 2" + pdi + "`"))
        assertTrue(out.contains("النتيجة"))
    }

    @Test
    fun arabicSentenceWithoutCodeIsUntouched() {
        val line = "اكتبلي مثال كود فيه 1 + 2"
        assertFalse(isolateCode(line).contains(lri))
    }

    @Test
    fun blankLinesStayBlank() {
        assertEquals("a\n\nb", isolateCode("a\n\nb").replace(lri, "").replace(pdi, ""))
    }
}
