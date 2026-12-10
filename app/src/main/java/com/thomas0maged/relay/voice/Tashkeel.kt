package com.thomas0maged.relay.voice

import android.content.Context
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.nio.FloatBuffer

/**
 * The vowels put back before a reply is read out.
 *
 * Arabic writes no short vowels, so a reader has to guess them, and it guesses the way it was
 * trained: with the diacritics missing the guess is often the wrong one. This runs Shakkala v3
 * (MIT, Ahmad Barqawi; ONNX export by TigreGotico) over the sentence first, so the engine is handed
 * the vowels instead of inventing them.
 *
 * The model is fixed length: 315 characters in, one diacritic class out per character. Longer text
 * is cut at spaces into pieces of at most that length, because a cut inside a word reads worse than
 * two short sentences.
 */
object Tashkeel {

    /** The model's fixed input length. */
    const val LEN = 315

    /** In this export 0 is <PAD> and 1 is <UNK>, from the model's own vocabulary file. */
    private const val UNK = 1

    /** Classes that mean "nothing to add here": the specials, and a tatweel that is not a vowel. */
    private val NOT_A_MARK = setOf("<PAD>", "<UNK>", "<GO>", "<EOS>", "ـ")

    private var env: OrtEnvironment? = null
    private var session: OrtSession? = null
    private var toInt: Map<Char, Int> = emptyMap()
    private var fromInt: Map<Int, String> = emptyMap()

    fun ready(ctx: Context): Boolean =
        Models.tashkeelSpecs.isNotEmpty() && Models.tashkeelSpecs.all { Models.have(ctx, it) }

    /**
     * The same text with diacritics added. Any failure returns the text untouched: a reply read
     * without vowels is a small loss, a reply that does not get read at all is not.
     */
    fun apply(ctx: Context, text: String): String {
        if (text.isBlank() || !ready(ctx)) return text
        return try {
            val s = open(ctx)
            val out = StringBuilder(text.length + text.length / 2)
            for (piece in chunks(text)) out.append(withMarks(s, piece))
            out.toString()
        } catch (e: Exception) {
            Timing.mark("tashkeel_error", 0)
            text
        }
    }

    private class Loaded(val env: OrtEnvironment, val session: OrtSession)

    private fun open(ctx: Context): Loaded {
        val e = env ?: OrtEnvironment.getEnvironment().also { env = it }
        val have = session
        if (have != null) return Loaded(e, have)
        toInt = readVocab(Models.file(ctx, Models.tashkeelSpecs[1]))
        fromInt = readClasses(Models.file(ctx, Models.tashkeelSpecs[2]))
        val model = Models.file(ctx, Models.tashkeelSpecs[0])
        val options = OrtSession.SessionOptions()
        options.setIntraOpNumThreads(2)
        val made = e.createSession(model.absolutePath, options)
        session = made
        Timing.mark("tashkeel_open", 0)
        return Loaded(e, made)
    }

    private fun withMarks(s: Loaded, text: String): String {
        val ids = encode(text, toInt)
        val buffer = FloatBuffer.allocate(ids.size)
        for (id in ids) buffer.put(id.toFloat())
        buffer.rewind()
        OnnxTensor.createTensor(s.env, buffer, longArrayOf(1, LEN.toLong())).use { input ->
            s.session.run(mapOf("input" to input)).use { result ->
                @Suppress("UNCHECKED_CAST")
                val logits = result[0].value as Array<Array<FloatArray>>
                val classes = IntArray(text.length)
                for (i in classes.indices) {
                    val row = logits[0][i]
                    var best = 0
                    var bestAt = Float.NEGATIVE_INFINITY
                    for (c in row.indices) {
                        if (row[c] > bestAt) {
                            bestAt = row[c]
                            best = c
                        }
                    }
                    classes[i] = best
                }
                return interleave(text, classes, fromInt)
            }
        }
    }

    private fun readVocab(f: java.io.File): Map<Char, Int> {
        val json = org.json.JSONObject(f.readText())
        val out = HashMap<Char, Int>(json.length() * 2)
        for (key in json.keys()) {
            if (key.length == 1) out[key[0]] = json.getInt(key)
        }
        return out
    }

    private fun readClasses(f: java.io.File): Map<Int, String> {
        val json = org.json.JSONObject(f.readText())
        val out = HashMap<Int, String>(json.length() * 2)
        for (key in json.keys()) {
            val id = key.toIntOrNull() ?: continue
            out[id] = json.getString(key)
        }
        return out
    }

    /**
     * Characters as the model wants them: one id per character, anything the model has never seen
     * mapped to its own unknown id, and the rest of the fixed window padded with zero.
     */
    fun encode(text: String, vocab: Map<Char, Int>): IntArray {
        val ids = IntArray(LEN)
        val n = minOf(text.length, LEN)
        for (i in 0 until n) ids[i] = vocab[text[i]] ?: UNK
        return ids
    }

    /**
     * The text with each character's diacritic after it. A class that means nothing is skipped, so
     * a word with no vowels stays a word instead of collecting stray marks.
     */
    fun interleave(text: String, classes: IntArray, fromInt: Map<Int, String>): String {
        val out = StringBuilder(text.length + classes.size / 2)
        for (i in text.indices) {
            out.append(text[i])
            val mark = fromInt[classes.getOrElse(i) { 0 }] ?: continue
            if (mark !in NOT_A_MARK) out.append(mark)
        }
        return out.toString()
    }

    /** Pieces of at most [LEN] characters, cut at spaces, never inside a word. */
    fun chunks(text: String, max: Int = LEN): List<String> {
        val out = ArrayList<String>()
        var rest = text.trim()
        while (rest.isNotEmpty()) {
            if (rest.length <= max) {
                out.add(rest)
                break
            }
            var cut = rest.lastIndexOf(' ', max)
            if (cut <= 0) cut = max
            out.add(rest.substring(0, cut).trim())
            rest = rest.substring(cut).trim()
        }
        return out.filter { it.isNotBlank() }
    }
}
