package com.thomas0maged.relay

import com.thomas0maged.relay.data.Model
import com.thomas0maged.relay.data.modelDescription
import org.junit.Assert.assertEquals
import org.junit.Test

class ModelTest {
    private val both = Model("instinct", "Instinct", "بيرد بسرعة", "Answers fast")
    private val arOnly = Model("x", "X", "وصف عربي", "")
    private val none = Model("y", "Y", "  ", "")

    @Test
    fun arabicAppGetsArabic() = assertEquals("بيرد بسرعة", modelDescription(both, "ar"))

    @Test
    fun englishAppGetsEnglish() = assertEquals("Answers fast", modelDescription(both, "en"))

    @Test
    fun fallsBackToTheOtherLanguage() {
        assertEquals("وصف عربي", modelDescription(arOnly, "en"))
        assertEquals("وصف عربي", modelDescription(arOnly, "ar"))
    }

    @Test
    fun emptyStaysEmpty() = assertEquals("", modelDescription(none, "ar"))
}
