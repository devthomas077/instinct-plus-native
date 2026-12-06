package com.thomas0maged.relay

import com.thomas0maged.relay.data.EFFORT_BALANCED
import com.thomas0maged.relay.data.EFFORT_DEEP
import com.thomas0maged.relay.data.EFFORT_NORMAL
import com.thomas0maged.relay.data.effortTag
import com.thomas0maged.relay.data.effortWarning
import com.thomas0maged.relay.data.stripOptions
import com.thomas0maged.relay.data.withEffort
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EffortTest {
    @Test
    fun normalSendsNothingExtra() {
        assertEquals("hello", withEffort("hello", EFFORT_NORMAL))
        assertEquals("", effortTag(EFFORT_NORMAL))
    }

    @Test
    fun balancedSendsTheMidTag() {
        assertEquals("hello\n\n[Relay options: effort=mid]", withEffort("hello", EFFORT_BALANCED))
    }

    @Test
    fun deepSendsTheHighTagWithThinkLonger() {
        val t = withEffort("hello", EFFORT_DEEP)
        assertTrue(t.contains("effort=high"))
        assertTrue(t.contains("think longer"))
    }

    @Test
    fun theTagIsHiddenInBubbles() {
        assertEquals("hello", stripOptions("hello\n\n[Relay options: effort=mid]"))
        assertEquals("hello", stripOptions("hello"))
        assertEquals("text with [brackets] inside", stripOptions("text with [brackets] inside"))
    }

    @Test
    fun onlyCostlyLevelsWarn() {
        assertEquals("", effortWarning(EFFORT_NORMAL, "ar", "instinct"))
        assertTrue(effortWarning(EFFORT_BALANCED, "ar", "instinct").isNotEmpty())
        assertTrue(effortWarning(EFFORT_DEEP, "ar", "instinct").contains("كوتة أكتر"))
        assertTrue(effortWarning(EFFORT_DEEP, "en", "gpt").contains("quota"))
    }
}
