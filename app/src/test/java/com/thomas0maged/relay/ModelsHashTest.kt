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
    fun everyListedModelIsPinnedAndTheDefaultIsOneOfThem() {
        // The old check was "nothing is listed yet". A model is listed now, so the check that
        // still protects him is that nothing can be downloaded unless it is pinned and named:
        // a spec without a size or a full hash would be handed to the engine unchecked.
        assertTrue("no model is listed, so nothing can ever be downloaded", Models.specs.isNotEmpty())
        for (spec in Models.specs) {
            assertTrue(spec.id + " pins no size", spec.bytes > 0)
            assertEquals(spec.id + " does not pin a full sha256", 64, spec.sha256.length)
            assertTrue(
                spec.id + " pins something that is not lowercase hex",
                spec.sha256.all { it in '0'..'9' || it in 'a'..'f' }
            )
            assertTrue(spec.id + " is not one of the listed voices", Models.voices.any { it.id == spec.id })
        }
        assertEquals(
            "two specs share an id",
            Models.specs.size,
            Models.specs.map { it.id }.toSet().size
        )
        assertTrue(
            "the default voice has no spec, so the app would speak with nothing",
            Models.specs.any { it.id == Models.defaultVoiceId }
        )
        assertNull(Models.spec("anything"))
    }

    @Test
    fun progressIsAPercentageAndNeverDividesByZero() {
        assertEquals(0, Models.State(total = 0, done = 0).percent)
        assertEquals(50, Models.State(total = 200, done = 100).percent)
        assertEquals(100, Models.State(total = 200, done = 200).percent)
    }

    @Test
    fun theModelUrlIsAtTheWorkerRoot() {
        // The chat and tool routes live under /r/<token>/; the model does not. Pointing at the
        // token path answered 404 {"error":"model_not_found"} while the root served the file.
        val url = Models.modelUrl("ar_msa_miro_v2")
        assertTrue("the model URL still carries the page token: " + url, !url.contains("/r/"))
        assertTrue("the model URL does not end at the model route: " + url, url.endsWith("/api/model/ar_msa_miro_v2"))
        assertTrue("the model URL is not absolute: " + url, url.startsWith("https://"))
    }
}
