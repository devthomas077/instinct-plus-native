package com.thomas0maged.relay

import com.thomas0maged.relay.ui.emojiFor
import com.thomas0maged.relay.ui.expandShortcodes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * What he types between colons, and what it becomes. The table's names are Unicode's, so the tests
 * are written against names that are in it (fire, red heart) and against ones that are not.
 */
class EmojiShortcodeTest {

    @Test
    fun aKnownNameBecomesItsGlyph() {
        assertEquals("\uD83D\uDD25", expandShortcodes(":fire:"))
    }

    @Test
    fun theUnderscoreFormFindsTheNameWithASpaceInIt() {
        val heart = emojiFor("red heart")
        assertNotNull(heart)
        assertEquals(heart, expandShortcodes(":red_heart:"))
    }

    @Test
    fun aNameWeDoNotKnowIsLeftExactlyAsTyped() {
        assertEquals(":nope:", expandShortcodes(":nope:"))
        assertEquals("شوف :nope: ده", expandShortcodes("شوف :nope: ده"))
    }

    @Test
    fun aLinkIsNotAnEmojiAndTheOneAfterItStillIs() {
        assertEquals("https://x.com/a:b \uD83D\uDD25", expandShortcodes("https://x.com/a:b :fire:"))
    }

    @Test
    fun twoSideBySideBothBecomeGlyphs() {
        assertEquals("\uD83D\uDD25\uD83D\uDD25", expandShortcodes(":fire::fire:"))
    }

    @Test
    fun aLoneColonOrAnEmptyPairIsLeftAlone() {
        assertEquals("wait:", expandShortcodes("wait:"))
        assertEquals("::", expandShortcodes("::"))
        assertEquals(":", expandShortcodes(":"))
    }

    @Test
    fun textWithoutAColonComesBackTheSame() {
        val s = "الجو حلو النهاردة"
        assertEquals(s, expandShortcodes(s))
    }

    @Test
    fun theSentenceAroundTheNameSurvives() {
        assertEquals("الجو \uD83D\uDD25 النهاردة", expandShortcodes("الجو :fire: النهاردة"))
    }

    @Test
    fun spacesInsideTheColonsAreTolerated() {
        assertEquals("\uD83D\uDD25", expandShortcodes(": fire :"))
    }

    @Test
    fun aLongRunBetweenColonsIsNotAName() {
        val s = ":" + "x".repeat(50) + ":"
        assertEquals(s, expandShortcodes(s))
        assertNull(emojiFor("x".repeat(50)))
    }

    @Test
    fun theNameLookupIgnoresCase() {
        assertEquals(emojiFor("fire"), emojiFor("FIRE"))
    }
}
