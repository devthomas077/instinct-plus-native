package com.thomas0maged.relay

import com.thomas0maged.relay.voice.Models
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The hash is the whole safety check on a model that comes over the network, so it is pinned
 * against vectors that are published, not against whatever the code happens to produce.
 */
class ModelsHashTest {

    @Test
    fun theKnownVectorsMatch() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            Models.sha256Hex("abc".toByteArray())
        )
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            Models.sha256Hex(ByteArray(0))
        )
    }

    @Test
    fun nothingIsListedUntilAModelIsChosen() {
        assertTrue(Models.specs.isEmpty())
        assertNull(Models.spec("anything"))
    }

    @Test
    fun progressIsAPercentageAndNeverDividesByZero() {
        assertEquals(0, Models.State(total = 0, done = 0).percent)
        assertEquals(50, Models.State(total = 200, done = 100).percent)
        assertEquals(100, Models.State(total = 200, done = 200).percent)
    }
}
