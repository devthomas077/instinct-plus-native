package com.thomas0maged.relay.voice

/**
 * Makes the voice audible.
 *
 * The Arabic model comes out at about 0.10 peak, near -20 dBFS: the words are right and much too
 * quiet to hear across a room. Piper normalises its own output to full scale; sherpa-onnx hands
 * the samples over as the model produced them. This raises the samples and stops at a ceiling instead of letting a
 * loud one wrap around, which is what a plain multiply does at full scale.
 */
object Loudness {

    /** What this model needs, measured: peak 0.096 becomes 0.96 with nothing clipped. */
    const val GAIN = 10f

    /** Just under full scale, so the loudest sample flattens instead of wrapping. */
    const val CEILING = 0.98f

    /**
     * True when a buffer holds real sound. A wrong phoneme list does not throw: the engine hands
     * back a nearly silent buffer, so this is how that gets noticed.
     */
    fun audible(samples: FloatArray): Boolean {
        for (s in samples) if (s > 0.01f || s < -0.01f) return true
        return false
    }

    fun amplify(samples: FloatArray, gain: Float = GAIN, ceiling: Float = CEILING): FloatArray {
        val out = FloatArray(samples.size)
        for (i in samples.indices) {
            val v = samples[i] * gain
            out[i] = when {
                v > ceiling -> ceiling
                v < -ceiling -> -ceiling
                else -> v
            }
        }
        return out
    }
}
