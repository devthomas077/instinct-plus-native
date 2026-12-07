package com.thomas0maged.relay

import com.thomas0maged.relay.ui.allEmoji
import com.thomas0maged.relay.ui.searchEmoji
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The picker is only as good as its table: it has to be the whole set, and the search has to hit. */
class EmojiSearchTest {

    @Test
    fun theTableIsTheWholeSet() {
        assertTrue(allEmoji.size > 1500)
        assertTrue(allEmoji.all { it.glyph.isNotBlank() && it.name.isNotBlank() })
    }

    @Test
    fun aWordFindsItsEmoji() {
        val fire = searchEmoji("fire")
        assertTrue(fire.isNotEmpty())
        assertTrue(fire.all { it.name.contains("fire") })
    }

    @Test
    fun anEmptyQueryIsTheFirstScreenful() {
        assertEquals(120, searchEmoji("").size)
    }

    @Test
    fun aWordThatMatchesNothingIsEmpty() {
        assertTrue(searchEmoji("zzzznotanemoji").isEmpty())
    }

    @Test
    fun theCaseDoesNotMatter() {
        assertEquals(searchEmoji("Heart").size, searchEmoji("heart").size)
    }
}
