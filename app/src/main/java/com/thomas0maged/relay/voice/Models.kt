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
        val sha256: String
    )

    /** Empty on purpose: a spec is added here only with its real size and hash. */
    val specs: List<Spec> = emptyList()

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

    /** True when the file is on disk and the size matches. The hash is only read when asked. */
    fun have(ctx: Context, spec: Spec, verifyHash: Boolean = false): Boolean {
        val f = file(ctx, spec)
        if (!f.exists()) return false
        if (spec.bytes > 0 && f.length() != spec.bytes) return false
        if (!verifyHash || spec.sha256.isBlank()) return true
        return sha256(f) == spec.sha256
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
            val req = Request.Builder().url(BuildConfig.RELAY_BASE + "api/model/" + spec.id).build()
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
