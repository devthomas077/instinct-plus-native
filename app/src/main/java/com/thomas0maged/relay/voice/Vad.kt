package com.thomas0maged.relay.voice

import android.content.Context
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.nio.FloatBuffer
import java.nio.LongBuffer

/**
 * Telling speech from silence, so a note ends when he stops talking instead of when he reaches for
 * the phone.
 *
 * Two pieces, because they answer different questions. [LevelGate] works on the reading the
 * recorder already takes ten times a second, which is all a MediaRecorder will give: it decides
 * when a note has gone quiet long enough to close. [Model] is silero-vad proper, a 2.2 MB ONNX
 * model that looks at 32 ms of 16 kHz audio at a time and says how likely it is to be speech; it
 * needs raw samples, so it runs the moment the recorder feeds frames instead of a level.
 *
 * Silence is not trimmed out of the file: MediaRecorder writes a finished m4a and gives no samples
 * back, so cutting it would mean decoding the note again. The recorder stops early instead, which
 * is the part that saves the wait and the upload.
 */
object Vad {

    /** What silero-vad was trained on: 16 kHz, 512 samples per look (32 ms). */
    const val SR = 16000
    const val FRAME = 512

    /**
     * silero-vad v5, MIT (Silero Team). The smallest build of it: 2,243,022 bytes, and the hash is
     * pinned so a half-written download is deleted rather than handed to the session.
     */
    val SPEC = Models.Spec(
        id = "silero_vad",
        fileName = "silero_vad.onnx",
        bytes = 2_243_022L,
        sha256 = "a4a068cd6cf1ea8355b84327595838ca748ec29a25bc91fc82e6c299ccdc5808",
        zip = false
    )

    fun ready(ctx: Context): Boolean = Models.have(ctx, SPEC)

    /**
     * Decides from the recorder's level meter whether the note has ended.
     *
     * Two thresholds rather than one, because a room hovers: above [speechAt] is speech, below
     * [quietAt] is silence, and the band between them is neither, so a steady hum neither keeps the
     * note open forever nor closes it while he is still talking.
     */
    class LevelGate(
        private val speechAt: Float = 0.18f,
        private val quietAt: Float = 0.10f,
        private val silenceMs: Long = 1600,
        private val minSpeechMs: Long = 400,
        private val stepMs: Long = 100
    ) {
        private var heard = false
        private var spokeMs = 0L
        private var quietMs = 0L

        /** One reading; true on the reading that should close the note. */
        fun feed(level: Float): Boolean {
            if (level >= speechAt) {
                heard = true
                spokeMs += stepMs
                quietMs = 0
            } else if (level < quietAt) {
                quietMs += stepMs
            }
            if (!heard || spokeMs < minSpeechMs) return false
            return quietMs >= silenceMs
        }
    }

    /**
     * silero-vad over raw frames: 512 samples in, a probability out, and a state tensor carried
     * between frames so the model hears the sentence rather than 32 ms of it.
     */
    class Model(ctx: Context) : AutoCloseable {

        private val env: OrtEnvironment = OrtEnvironment.getEnvironment()
        private val session: OrtSession =
            env.createSession(Models.file(ctx, SPEC).absolutePath, OrtSession.SessionOptions())

        /** The model's memory: 2 layers of 128 numbers, zeroed at the start of a sentence. */
        private val state = FloatArray(2 * 128)

        /** How likely the last 32 ms were speech, 0 to 1. */
        fun prob(frame: FloatArray): Float {
            require(frame.size == FRAME) { "a frame is $FRAME samples" }
            OnnxTensor.createTensor(env, FloatBuffer.wrap(frame), longArrayOf(1, FRAME.toLong())).use { input ->
                OnnxTensor.createTensor(env, FloatBuffer.wrap(state), longArrayOf(2, 1, 128)).use { memory ->
                    OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(SR.toLong())), longArrayOf()).use { rate ->
                        session.run(mapOf("input" to input, "state" to memory, "sr" to rate)).use { out ->
                            @Suppress("UNCHECKED_CAST")
                            val p = (out[0].value as Array<FloatArray>)[0][0]
                            @Suppress("UNCHECKED_CAST")
                            val next = out[1].value as Array<Array<FloatArray>>
                            var k = 0
                            for (i in 0 until 2) for (j in 0 until 128) state[k++] = next[i][0][j]
                            return p
                        }
                    }
                }
            }
        }

        override fun close() {
            try {
                session.close()
            } catch (e: Exception) {
            }
        }
    }
}
