package com.thomas0maged.relay.share

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.thomas0maged.relay.data.Repo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * The one place a share becomes a message.
 *
 * It lives outside the screen on purpose: a send has to finish even when the sheet closes or
 * the phone rotates, and a coroutine tied to a composable would be cancelled halfway through
 * the second of three uploads.
 */
object ShareSend {

    /** The long edge a picture is shrunk to before it goes over mobile data. */
    private const val LONG_EDGE = 2000

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** What the sheet says on the send button while it works: "بيرفع ٢ من ٣". */
    data class Progress(val index: Int, val count: Int, val percent: Int)

    /**
     * Words go through the same path the chat uses, so a phone with no network keeps them in the
     * outbox and sends them when the network comes back instead of losing them.
     */
    fun words(repo: Repo, text: String, branch: String) {
        val body = text.trim()
        if (body.isEmpty()) return
        scope.launch {
            repo.switchBranch(branch)
            repo.send(body)
        }
    }

    /**
     * Pictures and files are uploaded in order and the caption rides on the first one. One
     * failure stops the run and comes back as words he can act on; nothing is silently dropped.
     */
    fun files(
        repo: Repo,
        caption: String,
        files: List<SharedFile>,
        onProgress: (Progress) -> Unit,
        onDone: (String?) -> Unit
    ) {
        if (files.isEmpty()) {
            onDone(null)
            return
        }
        scope.launch {
            repo.switchBranch("main")
            var error: String? = null
            for ((i, f) in files.withIndex()) {
                onProgress(Progress(i, files.size, 0))
                val prepared = withContext(Dispatchers.IO) { shrink(f) }
                error = repo.upload(
                    kind = if (f.isImage) "image" else "file",
                    name = prepared.name,
                    mime = prepared.mime,
                    bytes = prepared.bytes,
                    caption = if (i == 0) caption.trim() else ""
                ) { p -> onProgress(Progress(i, files.size, p)) }
                if (error != null) break
            }
            onDone(error)
        }
    }

    private class Prepared(val bytes: ByteArray, val name: String, val mime: String)

    /**
     * A phone screenshot is often 20+ MB and times out on mobile data, so a picture is shrunk to
     * a 2000px long edge before it is uploaded. The original stays in the cache: what he shared
     * is still on the phone, and a re-send does not lose detail it never had.
     */
    private fun shrink(f: SharedFile): Prepared {
        if (!f.isImage) return Prepared(f.file.readBytes(), f.name, f.mime)
        val bytes = try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.file.path, bounds)
            val long = maxOf(bounds.outWidth, bounds.outHeight)
            if (long <= LONG_EDGE) return Prepared(f.file.readBytes(), f.name, f.mime)
            val opts = BitmapFactory.Options().apply { inSampleSize = sampleFor(long) }
            val decoded = BitmapFactory.decodeFile(f.file.path, opts) ?: return Prepared(f.file.readBytes(), f.name, f.mime)
            val scale = LONG_EDGE.toFloat() / maxOf(decoded.width, decoded.height)
            val out = if (scale < 1f) Bitmap.createScaledBitmap(
                decoded,
                (decoded.width * scale).toInt().coerceAtLeast(1),
                (decoded.height * scale).toInt().coerceAtLeast(1),
                true
            ) else decoded
            val bos = ByteArrayOutputStream()
            out.compress(Bitmap.CompressFormat.JPEG, 85, bos)
            if (out !== decoded) out.recycle()
            decoded.recycle()
            bos.toByteArray()
        } catch (e: Throwable) {
            // A picture that will not decode goes as it came rather than not at all.
            return Prepared(f.file.readBytes(), f.name, f.mime)
        }
        val base = f.name.substringBeforeLast('.', f.name).take(60)
        return Prepared(bytes, base + ".jpg", "image/jpeg")
    }

    private fun sampleFor(long: Int): Int {
        var sample = 1
        while (long / (sample * 2) >= LONG_EDGE) sample *= 2
        return sample
    }

    /** True when the picture was actually made smaller, so the sheet can say so. */
    fun wasShrunk(f: SharedFile): Boolean {
        if (!f.isImage) return false
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.file.path, bounds)
        return maxOf(bounds.outWidth, bounds.outHeight) > LONG_EDGE
    }

    /** Kept for the tests: the same file, read as bytes. */
    fun bytesOf(f: File): ByteArray = f.readBytes()
}
