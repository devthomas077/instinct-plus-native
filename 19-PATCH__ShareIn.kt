package com.thomas0maged.relay.share

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import java.io.File

/**
 * What another app handed over: words, pictures, files, or a mix of them.
 *
 * The pictures and files are only URIs here. They are copied into the app's own cache before
 * they are drawn or sent ([copy]), because the permission that came with the share belongs to
 * the activity that received it and can be gone by the time he presses send.
 */
data class ShareIn(
    val text: String,
    val items: List<Uri>,
    /** True when the home-screen widget's ask dialog asked for an empty composer. */
    val compose: Boolean = false,
    /** Things that came in that this app cannot open, by name, so the sheet can say so. */
    val unsupported: List<String> = emptyList()
)

/** One shared thing, already on the phone, with the name and type it arrived under. */
data class SharedFile(
    val file: File,
    val name: String,
    val mime: String,
    val size: Long
) {
    val isImage: Boolean get() = mime.startsWith("image/")
}

object ShareInReader {

    /** The widget's ask dialog. Not a system action: only this app sends it. */
    const val ACTION_COMPOSE = "com.thomas0maged.relay.COMPOSE"

    /** The spec's ceiling: ten things in one share, each removable. */
    const val MAX_ITEMS = 10

    /** Null when the intent carries nothing to compose: the app then opens on the chat. */
    fun read(ctx: Context, intent: Intent?): ShareIn? {
        val i = intent ?: return null
        if (i.action == ACTION_COMPOSE) {
            val seed = i.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty()
            return ShareIn(seed, emptyList(), compose = true)
        }
        val sending = i.action == Intent.ACTION_SEND || i.action == Intent.ACTION_SEND_MULTIPLE
        if (!sending) return null

        val text = i.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val uris = ArrayList<Uri>()
        val unknown = ArrayList<String>()
        val incoming = if (i.action == Intent.ACTION_SEND) listOfNotNull(stream(i)) else streams(i)
        incoming.forEach {
            if (kindOf(ctx, i.type, it) != null) uris.add(it) else unknown.add(nameOf(ctx, it))
        }
        // A share of something this app cannot hold (a video, a contact card) still opens the
        // composer when it came with words, and says which thing it could not open. With nothing
        // at all, the chat is the right screen.
        if (text.isEmpty() && uris.isEmpty() && unknown.isEmpty()) return null
        return ShareIn(text, uris.take(MAX_ITEMS), unsupported = unknown.take(3))
    }

    /**
     * What this app knows how to carry: pictures and PDFs. Anything else is named, not opened,
     * so a share of a type it cannot read is answered in words instead of a dead screen.
     */
    fun kindOf(ctx: Context, type: String?, uri: Uri): String? {
        val t = (type?.takeIf { it.isNotBlank() && it != "*/*" } ?: mimeOf(ctx, uri)).lowercase()
        return when {
            t.startsWith("image/") -> "image"
            t == "application/pdf" || t.endsWith("+pdf") -> "file"
            else -> null
        }
    }

    @Suppress("DEPRECATION")
    private fun stream(i: Intent): Uri? =
        if (android.os.Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        else i.getParcelableExtra(Intent.EXTRA_STREAM)

    @Suppress("DEPRECATION")
    private fun streams(i: Intent): List<Uri> {
        val list = if (android.os.Build.VERSION.SDK_INT >= 33)
            i.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
        else i.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
        return list?.filterNotNull() ?: emptyList()
    }

    fun mimeOf(ctx: Context, uri: Uri): String {
        ctx.contentResolver.getType(uri)?.let { return it }
        val ext = uri.lastPathSegment?.substringAfterLast('.', "")?.lowercase().orEmpty()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    fun nameOf(ctx: Context, uri: Uri): String {
        if (uri.scheme == "content") {
            try {
                ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                    val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (i >= 0 && c.moveToFirst()) c.getString(i)?.takeIf { it.isNotBlank() }?.let { return it }
                }
            } catch (e: Exception) {
                // Falls through to the path guess below.
            }
        }
        val last = uri.lastPathSegment?.substringAfterLast('/').orEmpty()
        if (last.isNotBlank()) return last
        return "share-" + System.currentTimeMillis() + "." + (mimeOf(ctx, uri).substringAfter('/', "bin"))
    }

    /**
     * Copies one shared thing into the app's cache so it outlives the permission that came with
     * the share. Null when the bytes cannot be read at all.
     */
    fun copy(ctx: Context, uri: Uri): SharedFile? {
        val name = nameOf(ctx, uri)
        val mime = mimeOf(ctx, uri)
        val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
        // One file per share: a name from another app is not trusted as a path.
        val safe = name.replace(Regex("[^A-Za-z0-9._-]"), "_").takeLast(48)
        val out = File(dir, System.currentTimeMillis().toString() + "-" + safe)
        return try {
            val input = if (uri.scheme == "file") File(uri.path ?: "").inputStream()
            else ctx.contentResolver.openInputStream(uri)
            input?.use { src -> out.outputStream().use { dst -> src.copyTo(dst) } }
            if (!out.exists() || out.length() == 0L) null else SharedFile(out, name, mime, out.length())
        } catch (e: Exception) {
            out.delete()
            null
        }
    }

    /** Cache older than a day is a share he walked away from. */
    fun sweep(ctx: Context) {
        try {
            val cut = System.currentTimeMillis() - 24L * 60 * 60 * 1000
            File(ctx.cacheDir, "share").listFiles()?.forEach { if (it.lastModified() < cut) it.delete() }
        } catch (e: Exception) {
            // Housekeeping must never be the reason a share fails.
        }
    }
}
