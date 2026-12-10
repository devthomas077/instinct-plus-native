package com.thomas0maged.relay

import com.thomas0maged.relay.voice.Vad
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The quiet-room half of the silence gate, on the readings the recorder actually produces: one
 * level every 100 ms, speech somewhere near the middle of the bar and a still room near the floor.
 */
class VadTest {

    /** Feeds a run of readings and returns true if any of them asked to close the note. */
    private fun feed(gate: Vad.LevelGate, level: Float, readings: Int): Boolean {
        var closed = false
        repeat(readings) { if (gate.feed(level)) closed = true }
        return closed
    }

    @Test
    fun aQuietRoomNeverClosesANoteThatWasNeverOpened() {
        val gate = Vad.LevelGate()
        assertFalse(feed(gate, 0.01f, 100))
    }

    @Test
    fun speechThenAShortPauseKeepsTheNoteOpen() {
        val gate = Vad.LevelGate()
        assertFalse(feed(gate, 0.45f, 10))
        assertFalse(feed(gate, 0.02f, 10)) // one second of quiet: not yet
    }

    @Test
    fun speechThenARealPauseClosesTheNote() {
        val gate = Vad.LevelGate()
        assertFalse(feed(gate, 0.45f, 10))
        assertFalse(feed(gate, 0.02f, 15))
        assertTrue(feed(gate, 0.02f, 2)) // 1.7 s of quiet is past the 1.6 s
    }

    @Test
    fun aBlipShorterThanHalfASecondIsNotSpeech() {
        val gate = Vad.LevelGate()
        feed(gate, 0.45f, 3) // 300 ms: a cough, not a sentence
        assertFalse(feed(gate, 0.02f, 100))
    }

    @Test
    fun aSteadyHumNeitherCountsAsSpeechNorEndsIt() {
        val gate = Vad.LevelGate()
        feed(gate, 0.45f, 10)
        // Between the two thresholds: the quiet timer stands still instead of running.
        assertFalse(feed(gate, 0.14f, 100))
        assertTrue(feed(gate, 0.02f, 17))
    }

    @Test
    fun talkingAgainResetsTheQuietTimer() {
        val gate = Vad.LevelGate()
        feed(gate, 0.45f, 10)
        assertFalse(feed(gate, 0.02f, 10))
        feed(gate, 0.45f, 2)
        assertFalse(feed(gate, 0.02f, 10))
    }
}
