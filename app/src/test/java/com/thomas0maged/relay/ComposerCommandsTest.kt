package com.thomas0maged.relay

import com.thomas0maged.relay.ui.ComposerAction
import com.thomas0maged.relay.ui.ComposerCommands
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Typing "/" must offer the + sheet's actions and nothing else. */
class ComposerCommandsTest {

    @Test
    fun aBareSlashOffersEverything() {
        assertEquals(5, ComposerCommands.matches("/").size)
    }

    @Test
    fun aPrefixNarrowsToTheCommand() {
        assertEquals(listOf("image"), ComposerCommands.matches("/im").map { it.name })
        assertEquals(listOf("file"), ComposerCommands.matches("/f").map { it.name })
    }

    @Test
    fun aliasesAndCaseDoNotMatter() {
        assertEquals(listOf("image"), ComposerCommands.matches("/IMG").map { it.name })
        assertEquals(listOf("image"), ComposerCommands.matches("/صوره").map { it.name })
        assertEquals(listOf("text"), ComposerCommands.matches("/ocr").map { it.name })
    }

    @Test
    fun aSpaceClosesTheMenu() {
        assertTrue(ComposerCommands.matches("/image please").isEmpty())
        assertNull(ComposerCommands.query("/a b"))
    }

    @Test
    fun ordinaryTextIsNotACommand() {
        assertTrue(ComposerCommands.matches("hello").isEmpty())
        assertTrue(ComposerCommands.matches("").isEmpty())
        assertTrue(ComposerCommands.matches("/zzz").isEmpty())
        assertNull(ComposerCommands.query("hello"))
    }

    @Test
    fun skillsDropOutWhenTheFlagIsOff() {
        assertEquals(4, ComposerCommands.matches("/", includeSkills = false).size)
        assertTrue(ComposerCommands.matches("/skill", includeSkills = false).isEmpty())
        assertEquals(listOf("skill"), ComposerCommands.matches("/skill").map { it.name })
    }

    @Test
    fun onlyAFullNameIsExact() {
        assertEquals(ComposerAction.FILE, ComposerCommands.exact("/file")?.action)
        assertNull(ComposerCommands.exact("/fi"))
    }

    @Test
    fun pickingClearsTheCommandAndLeavesRealText() {
        assertEquals("", ComposerCommands.draftAfterPick("/ima"))
        assertEquals("hello", ComposerCommands.draftAfterPick("hello"))
    }
}
