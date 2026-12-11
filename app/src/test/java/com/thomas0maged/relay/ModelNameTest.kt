package com.thomas0maged.relay

import com.thomas0maged.relay.ui.ModelNames
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * An internal model key is not a name. Frame 37-skin-lastchat carried "gem:flashlite" over every
 * reply, so the rule is written down here: the worker's own label wins, and a key with no label
 * behind it is dropped instead of drawn.
 */
class ModelNameTest {

    @Test
    fun theWorkersOwnLabelWins() {
        assertEquals("Gemini Flash Lite", ModelNames.of("gem:flashlite", "Gemini Flash Lite"))
    }

    @Test
    fun aKeyWithNoLabelBehindItIsDroppedRatherThanDrawn() {
        assertEquals("", ModelNames.of("gem:flashlite"))
        assertEquals("", ModelNames.of("groq:qwen38"))
    }

    @Test
    fun anIdThatIsAlreadyANameIsKept() {
        assertEquals("Instinct", ModelNames.of("Instinct"))
    }
}
