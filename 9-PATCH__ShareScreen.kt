package com.thomas0maged.relay.ui

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thomas0maged.relay.data.Repo
import com.thomas0maged.relay.share.ShareIn
import com.thomas0maged.relay.share.ShareInReader
import com.thomas0maged.relay.share.ShareSend
import com.thomas0maged.relay.share.SharedFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The sheet a share lands in, and the composer the widget's ask dialog opens.
 *
 * Nothing here sends on its own: what he shared sits where he can change it, the conversation he
 * last used is already picked and named, and the send button is his tap. Sharing from another app
 * is a detour through this sheet, never a message that leaves before he has seen it.
 */
@Composable
fun ShareScreen(
    repo: Repo,
    share: ShareIn,
    lang: String,
    onClose: () -> Unit,
    onSent: () -> Unit
) {
    val ar = lang == "ar"
    val ctx = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }

    var text by remember { mutableStateOf(share.text) }
    var branch by remember { mutableStateOf(repo.activeBranch()) }
    var branches by remember { mutableStateOf(listOf("main")) }
    var files by remember { mutableStateOf<List<SharedFile>>(emptyList()) }
    var reading by remember { mutableStateOf(share.items.isNotEmpty()) }
    var progress by remember { mutableStateOf<ShareSend.Progress?>(null) }
    var note by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var shrunk by remember { mutableStateOf(false) }

    // The pictures are copied out of the other app's permission the moment this sheet opens, so
    // a slow reader, a revoked grant or a rotation cannot lose the share.
    LaunchedEffect(Unit) {
        branches = repo.branches()
        if (share.items.isNotEmpty()) {
            val copied = withContext(Dispatchers.IO) {
                ShareInReader.sweep(ctx)
                share.items.mapNotNull { ShareInReader.copy(ctx, it) }
            }
            files = copied
            shrunk = copied.any { ShareSend.wasShrunk(it) }
            if (copied.isEmpty()) {
                note = if (ar) "الصورة مش مقروءة" else "The picture could not be read"
            }
            reading = false
        }
        if (share.compose || share.text.isBlank()) {
            focus.requestFocus()
            keyboard?.show()
        }
    }

    // Adding more from the gallery: the same ten-item ceiling the share sheet has.
    val addMore = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(ShareInReader.MAX_ITEMS)
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            val room = ShareInReader.MAX_ITEMS - files.size
            val added = uris.take(room).mapNotNull { ShareInReader.copy(ctx, it) }
            files = files + added
            if (added.any { ShareSend.wasShrunk(it) }) shrunk = true
        }
    }

    // A fork lives only on this phone and cannot carry a picture, so the sheet says which
    // conversations can take what is in the box instead of failing after the tap.
    val canTakeFiles = files.isEmpty() || branch == "main"
    val busy = progress != null

    fun send() {
        if (busy) return
        val words = text.trim()
        if (words.isEmpty() && files.isEmpty()) {
            note = if (ar) "مفيش حاجة تتبعت" else "Nothing to send"
            return
        }
        error = null
        note = ""
        if (files.isEmpty()) {
            ShareSend.words(repo, words, branch)
            onSent()
            return
        }
        progress = ShareSend.Progress(0, files.size, 0)
        ShareSend.files(repo, words, files, onProgress = { p -> progress = p }) { err ->
            progress = null
            if (err == null) onSent() else error = err
        }
    }

    CompositionLocalProvider(
        LocalLayoutDirection provides if (ar) LayoutDirection.Rtl else LayoutDirection.Ltr
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Bg)
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    (if (ar) "بعت لـ " else "Send to ") + chatLabel(branch, ar),
                    color = TextMain,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "✕",
                    color = TextDim,
                    fontSize = 18.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onClose() }
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }

            Text(
                if (ar) "المحادثة" else "Chat",
                color = TextDim,
                fontSize = 11.sp,
                modifier = Modifier.padding(top = 10.dp, bottom = 6.dp)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                branches.forEach { id ->
                    val picked = id == branch
                    val blocked = files.isNotEmpty() && id != "main"
                    Text(
                        chatLabel(id, ar),
                        color = when {
                            blocked -> TextDim
                            picked -> OnAccent
                            else -> TextMain
                        },
                        fontSize = 12.sp,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (picked) Accent else Surface2)
                            .clickable(enabled = !blocked) { branch = id }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }

            if (files.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    files.forEach { f ->
                        Box {
                            Thumb(f)
                            Text(
                                "✕",
                                color = TextMain,
                                fontSize = 11.sp,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(3.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(SurfaceCol)
                                    .clickable { files = files - f }
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                    if (files.size < ShareInReader.MAX_ITEMS) {
                        Box(
                            modifier = Modifier
                                .size(88.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(SurfaceCol)
                                .clickable {
                                    addMore.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("+", color = Accent, fontSize = 22.sp)
                        }
                    }
                }
                if (branch != "main") {
                    Text(
                        if (ar) "الفرع مش بياخد صور — اختار «المحادثة»" else "A fork cannot take a picture — pick the main chat",
                        color = Danger,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
                if (shrunk) {
                    Text(
                        if (ar) "اتصغرت عشان تتبعت" else "Shrunk so it can be sent",
                        color = TextDim,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }

            if (share.unsupported.isNotEmpty()) {
                Text(
                    if (ar) "مش بعرف أفتح النوع ده: " + share.unsupported.joinToString("، ")
                    else "Cannot open this kind: " + share.unsupported.joinToString(", "),
                    color = Danger,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 8.dp)
                )
                Text(
                    if (ar) "ابعت الاسم بس" else "Send the name only",
                    color = Accent,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            text = listOf(text, share.unsupported.joinToString("، ")).filter { it.isNotBlank() }.joinToString("\n")
                        }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 96.dp, max = 220.dp)
                    .padding(top = 10.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(SurfaceCol)
                    .padding(12.dp)
            ) {
                if (text.isEmpty()) {
                    Text(
                        if (ar) "اكتب سطر…" else "Write a line…",
                        color = TextDim,
                        fontSize = 14.sp
                    )
                }
                BasicTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .focusRequester(focus),
                    textStyle = TextStyle(
                        color = TextMain,
                        fontSize = 15.sp,
                        textDirection = if (ar) TextDirection.Rtl else TextDirection.Ltr
                    ),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Default
                    )
                )
            }

            if (reading) {
                Text(
                    if (ar) "بقرا الملف…" else "Reading the file…",
                    color = TextDim,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
            if (note.isNotBlank()) {
                Text(note, color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
            }
            error?.let { e ->
                Text(
                    (if (ar) "متبعتتش — " else "Not sent — ") + e,
                    color = Danger,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (error != null) {
                    Text(
                        if (ar) "جرّب تاني" else "Try again",
                        color = TextMain,
                        fontSize = 13.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(Surface2)
                            .clickable { send() }
                            .padding(horizontal = 16.dp, vertical = 9.dp)
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    when {
                        busy -> {
                            val p = progress!!
                            if (ar) "بيرفع " + (p.index + 1) + " من " + p.count
                            else "Uploading " + (p.index + 1) + " of " + p.count
                        }
                        files.isNotEmpty() -> if (ar) "ابعت" else "Send"
                        else -> if (ar) "ابعت" else "Send"
                    },
                    color = if (busy || !canTakeFiles) TextDim else OnAccent,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .clip(RoundedCornerShape(22.dp))
                        .background(if (busy || !canTakeFiles) Surface2 else Accent)
                        .clickable(enabled = !busy && canTakeFiles) { send() }
                        .padding(horizontal = 26.dp, vertical = 11.dp)
                )
            }
        }
    }
}

/** «المحادثة» for the main thread, and a dated fork for each what-if beside it. */
fun chatLabel(id: String, ar: Boolean): String {
    if (id == "main") return if (ar) "المحادثة" else "Main chat"
    val stamp = id.removePrefix("fork-").toLongOrNull(36)
    val time = stamp?.let {
        java.text.SimpleDateFormat("d MMM HH:mm", java.util.Locale.US).format(java.util.Date(it))
    } ?: ""
    return (if (ar) "فرع " else "Fork ") + time
}

/** A picture from the share, drawn small: the sheet is a composer, not a gallery. */
@Composable
private fun Thumb(f: SharedFile) {
    var bmp by remember(f.file.path) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(f.file.path) {
        bmp = withContext(Dispatchers.IO) {
            try {
                BitmapFactory.decodeFile(f.file.path, BitmapFactory.Options().apply { inSampleSize = 4 })
            } catch (e: Exception) {
                null
            }
        }
    }
    val image = bmp
    Box(
        modifier = Modifier
            .size(88.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Surface2)
    ) {
        if (image != null) {
            Image(
                bitmap = image.asImageBitmap(),
                contentDescription = f.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                f.name.substringAfterLast('.', "").uppercase().ifBlank { "FILE" },
                color = TextDim,
                fontSize = 11.sp,
                modifier = Modifier.align(Alignment.Center)
            )
        }
    }
}
