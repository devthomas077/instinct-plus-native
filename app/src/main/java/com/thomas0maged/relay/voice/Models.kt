package com.thomas0maged.relay.voice

import android.content.Context
import com.thomas0maged.relay.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * A speech model that does not travel inside the APK: fetched once from the worker, checked against
 * the size and hash that were pinned when it was built, and kept on the phone after that.
 *
 * Nothing downloads while [specs] is empty, so this sits inert until the model choice is made. A
 * file that does not match its hash is deleted instead of being handed to an engine, because a
 * half-written model sounds like a broken voice rather than an error.
 */
object Models {

    data class Spec(
        /** Route name on the worker: api/model/{id}. */
        val id: String,
        /** What it is called on the phone, under files/models. */
        val fileName: String,
        /** Expected size in bytes, 0 when it is not pinned. */
        val bytes: Long,
        /** Lowercase hex SHA-256, empty when it is not pinned. */
        val sha256: String,
        /** False for a file that is used as it arrives; true when it is an archive to unpack. */
        val zip: Boolean = true
    )

    /** A voice he can pick, with the licence that was read before it was listed here. */
    data class Voice(
        val id: String,
        val label: String,
        val lang: String,
        /** Download size in whole megabytes, for the line that explains the wait. */
        val mb: Int,
        val licence: String,
        /** What it actually sounds like, so the picker does not promise an accent it lacks. */
        val note: String
    )

    /**
     * What is in the batch and why it is or is not here. The rule is Thomas's own: a model with no
     * clear licence is not shipped, and a model that cannot run on the phone is not listed as if it
     * could.
     *
     *  - piper ar_JO-kareem (low/medium): the model card says only "License: See URL", so no.
     *  - kokoro upstream: Apache 2.0 but it carries no Arabic voice at all.
     *  - hf-tts-arabic-onnx: the licence column says "غير محدد (ThirdPartyLicenses)", so no.
     *  - tts-arabic (nipponjo): ONNX files exist, but inference is a Python package with its own
     *    front-end; nothing here can drive them from Kotlin.
     *  - KemeTone (Rabe3/kemetone): Apache 2.0 and the only voice that really sounds Cairene, but
     *    it is a 327 MB PyTorch checkpoint plus a Python G2P with lexicon files. Running it needs
     *    an ONNX export and a Kotlin port of that front-end: its own job, not a download entry.
     *  - miro V2 (ar_JO-SA, CC BY-NC-SA 4.0): the one Arabic voice in the batch that both runs on
     *    the phone through sherpa-onnx and has a licence that allows his personal use. It reads
     *    clean Modern Standard Arabic; it is not Egyptian.
     */
    val voices: List<Voice> = listOf(
        Voice(
            id = "ar_msa_miro_v2",
            label = "عربي فصحى · ميرو ٢",
            lang = "ar",
            mb = 64,
            licence = "CC BY-NC-SA 4.0",
            note = "فصحى واضحة. مش مصري."
        )
    )

    /**
     * The diacritizer: one ONNX model and the two vocabulary files it was exported with. Plain
     * files rather than an archive, so each carries its own size and hash.
     *
     * Shakkala v3 by Ahmad Barqawi, MIT; the ONNX export is TigreGotico's and is output-identical
     * to the original Keras model (~5.65% DER on their Arabic test split). The input is a fixed
     * window of 315 character ids; the output is one diacritic class per character.
     */
    val tashkeelSpecs: List<Spec> = listOf(
        Spec(
            id = "shakkala_onnx",
            fileName = "shakkala_v3.onnx",
            bytes = 10_171_485L,
            sha256 = "c9200aeebd2b4a31033f00dddd0feaca00c987a37130317ed5c52904cc3bec4c",
            zip = false
        ),
        Spec(
            id = "shakkala_vocab_in",
            fileName = "input_vocab_to_int.json",
            bytes = 1_261L,
            sha256 = "002cbc004dacdf781595027dc34d32c0cbfd973a3da6ce33e5c81aa7871cfbb7",
            zip = false
        ),
        Spec(
            id = "shakkala_vocab_out",
            fileName = "output_int_to_vocab.json",
            bytes = 365L,
            sha256 = "285de78b7fb33ed71b201b556d740fc5a0cf8c4d90bc7ab7e61eeb90d6ecda47",
            zip = false
        )
    )

    /** Downloads files that only work together; true when every one of them is in place. */
    suspend fun fetchAll(ctx: Context, specs: List<Spec>): Boolean {
        for (s in specs) if (!fetch(ctx, s)) return false
        return true
    }

    /** What speaks when he has not picked anything: the only licensed Arabic voice in the batch. */
    val defaultVoiceId: String = "ar_msa_miro_v2"

    /**
     * The archive the worker serves at api/model/{id}, pinned to the bytes that were built here:
     * 63,081,581 bytes of ONNX, tokens.txt, and espeak-ng-data (355 files), zipped deterministically.
     */
    val specs: List<Spec> = listOf(
        Spec(
            id = "ar_msa_miro_v2",
            fileName = "ar_msa_miro_v2.zip",
            bytes = 67_179_546L,
            sha256 = "4798cdb1bf735ba46626bd243023757b2d14609b4c356b653bc25f5b53e673dd"
        )
    )

    data class State(
        val id: String = "",
        val done: Long = 0,
        val total: Long = 0,
        val ready: Boolean = false,
        val error: String? = null
    ) {
        /** 0..100 for a progress bar, 0 while the size is still unknown. */
        val percent: Int
            get() = if (total <= 0) 0 else ((done * 100) / total).toInt().coerceIn(0, 100)
    }

    val state = MutableStateFlow(State())

    fun spec(id: String): Spec? = specs.firstOrNull { it.id == id }

    fun modelsDir(ctx: Context): File = File(ctx.filesDir, "models").apply { mkdirs() }

    fun file(ctx: Context, spec: Spec): File = File(modelsDir(ctx), spec.fileName)

    /** Where the archive is unpacked: models/<id>/ holds the .onnx, tokens.txt and espeak-ng-data. */
    fun dir(ctx: Context, spec: Spec): File = File(modelsDir(ctx), spec.id)

    /** True when the archive is already unpacked and the engine can be pointed at it. */
    fun unpacked(ctx: Context, spec: Spec): Boolean =
        if (!spec.zip) {
            file(ctx, spec).exists()
        } else {
            File(dir(ctx, spec), "tokens.txt").exists()
        }

    /**
     * Unpacks the archive that already passed its size and hash check. The archive stays on disk so
     * the hash can be checked again later; a failed unpack leaves nothing half-written behind.
     */
    fun unpack(ctx: Context, spec: Spec): Boolean {
        val zip = file(ctx, spec)
        if (!zip.exists()) return false
        if (unpacked(ctx, spec)) return true
        val out = dir(ctx, spec)
        out.mkdirs()
        try {
            java.util.zip.ZipInputStream(zip.inputStream().buffered()).use { zin ->
                while (true) {
                    val e = zin.nextEntry ?: break
                    val name = e.name.removePrefix(spec.id + "/")
                    if (name.isBlank()) continue
                    val target = File(out, name)
                    if (!target.canonicalPath.startsWith(out.canonicalPath + File.separator)) continue
                    if (e.isDirectory) {
                        target.mkdirs()
                        continue
                    }
                    target.parentFile?.mkdirs()
                    target.outputStream().use { o -> zin.copyTo(o) }
                }
            }
            return unpacked(ctx, spec)
        } catch (e: Exception) {
            out.deleteRecursively()
            state.value = state.value.copy(error = e.message ?: "فك الضغط فشل")
            return false
        }
    }

    /** True when the file is on disk and the size matches. The hash is only read when asked. */
    fun have(ctx: Context, spec: Spec, verifyHash: Boolean = false): Boolean {
        val f = file(ctx, spec)
        if (!f.exists()) return false
        if (spec.bytes > 0 && f.length() != spec.bytes) return false
        if (!verifyHash || spec.sha256.isBlank()) return true
        return sha256(f) == spec.sha256
    }

    /**
     * The model route sits at the worker root, not under the /r/<token>/ prefix the chat and tool
     * routes use: /r/<token>/api/model/<id> answers 404 {"error":"model_not_found"}, while
     * /api/model/<id> serves the pinned bytes. RELAY_BASE carries that prefix, so it is cut here.
     */
    fun modelUrl(id: String): String {
        // A build with no page token has an empty RELAY_BASE; the model route still lives at
        // the worker origin, which is a constant and not a secret.
        val root = BuildConfig.RELAY_BASE.substringBefore("/r/").trimEnd('/')
            .ifBlank { BuildConfig.RELAY_ORIGIN }
        return root + "/api/model/" + id
    }

    /** Downloads into a .part file and only renames it once size and hash both match. */
    suspend fun fetch(ctx: Context, spec: Spec): Boolean = withContext(Dispatchers.IO) {
        val out = file(ctx, spec)
        if (have(ctx, spec, true)) {
            state.value = State(id = spec.id, done = out.length(), total = out.length(), ready = true)
            return@withContext true
        }
        val part = File(out.absolutePath + ".part")
        part.delete()
        state.value = State(id = spec.id, total = spec.bytes)
        try {
            val req = Request.Builder().url(modelUrl(spec.id)).build()
            client.newCall(req).execute().use { r ->
                if (!r.isSuccessful) throw IllegalStateException("HTTP " + r.code)
                val body = r.body ?: throw IllegalStateException("مفيش ملف")
                val total = body.contentLength().let { if (it > 0) it else spec.bytes }
                state.value = State(id = spec.id, total = total)
                body.byteStream().use { input ->
                    part.outputStream().use { output ->
                        val buf = ByteArray(64 * 1024)
                        var done = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            output.write(buf, 0, n)
                            done += n
                            state.value = State(id = spec.id, done = done, total = total)
                        }
                    }
                }
            }
            if (spec.bytes > 0 && part.length() != spec.bytes) throw IllegalStateException("الحجم مش مطابق")
            if (spec.sha256.isNotBlank() && sha256(part) != spec.sha256) throw IllegalStateException("البصمة مش مطابقة")
            if (!part.renameTo(out)) throw IllegalStateException("الملف مش راضي يتسجل")
            // The archive is unpacked before it is called ready: a model he can see but the engine
            // cannot open is worse than one that is still downloading.
            if (spec.zip && !unpack(ctx, spec)) throw IllegalStateException("فك الضغط فشل")
            state.value = State(id = spec.id, done = out.length(), total = out.length(), ready = true)
            true
        } catch (e: Exception) {
            part.delete()
            state.value = State(id = spec.id, error = e.message ?: "التحميل فشل")
            false
        }
    }

    /** Frees the space a model takes, for a phone that needs it back. */
    fun delete(ctx: Context, spec: Spec): Boolean {
        dir(ctx, spec).deleteRecursively()
        val gone = file(ctx, spec).delete()
        if (state.value.id == spec.id) state.value = State()
        return gone
    }

    fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return hex(md.digest())
    }

    fun sha256Hex(bytes: ByteArray): String =
        hex(MessageDigest.getInstance("SHA-256").digest(bytes))

    private fun hex(b: ByteArray): String {
        val digits = "0123456789abcdef"
        val sb = StringBuilder(b.size * 2)
        for (x in b) {
            val v = x.toInt() and 0xFF
            sb.append(digits[v shr 4]).append(digits[v and 0x0F])
        }
        return sb.toString()
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .build()
}
