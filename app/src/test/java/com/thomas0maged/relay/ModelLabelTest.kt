package com.thomas0maged.relay

import com.thomas0maged.relay.ui.prettyModelLabel
import org.junit.Assert.assertEquals
import org.junit.Test

/** The model sheet must not show a database row in the middle of an Arabic list. */
class ModelLabelTest {

    @Test
    fun rawIdBecomesReadable() {
        assertEquals("Command R 08-2024 (Cohere)", prettyModelLabel("Cohere · command-r-08-2024"))
    }

    @Test
    fun aNameTheServerChoseIsLeftAlone() {
        assertEquals("Instinct", prettyModelLabel("Instinct"))
        assertEquals("Qwen3.8 27B (Groq)", prettyModelLabel("Qwen3.8 27B (Groq)"))
        assertEquals("Command A (Cohere)", prettyModelLabel("Command A (Cohere)"))
    }

    @Test
    fun aShortWordStaysCapitalised() {
        assertEquals("Command R (Cohere)", prettyModelLabel("Cohere · command-r"))
    }
}
