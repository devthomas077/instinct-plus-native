package com.thomas0maged.relay.widget

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thomas0maged.relay.MainActivity
import com.thomas0maged.relay.data.Graph
import com.thomas0maged.relay.data.Prefs
import com.thomas0maged.relay.data.Repo
import com.thomas0maged.relay.share.ShareInReader
import com.thomas0maged.relay.ui.Accent
import com.thomas0maged.relay.ui.Bg
import com.thomas0maged.relay.ui.Danger
import com.thomas0maged.relay.ui.OnAccent
import com.thomas0maged.relay.ui.RelayTheme
import com.thomas0maged.relay.ui.Surface2
import com.thomas0maged.relay.ui.SurfaceCol
import com.thomas0maged.relay.ui.TextDim
import com.thomas0maged.relay.ui.TextMain
import com.thomas0maged.relay.ui.THEME_OLED
import com.thomas0maged.relay.ui.applyTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The widget's question, asked on top of the home screen.
 *
 * Opening the whole app to type one line is the thing that makes a widget pointless, so this is
 * a small dialog with the field already active. It says what it is doing while it waits, and
 * when there is no answer in thirty seconds it says why instead of spinning forever, keeping
 * what he typed so a retry costs one tap and not the sentence again.
 */
class WidgetAsk : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyTheme(Prefs.get(this, "theme", THEME_OLED))
        val mode = intent?.getStringExtra(EXTRA_MODE) ?: MODE_TEXT
        val seed = intent?.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty()
        val repo = Graph.repo(this)
        val lang = Prefs.lang(this)
        // The scrim has to reach the very top and bottom of the screen, so the window is laid out
        // behind the system bars and the card, not the window, moves for the keyboard.
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        setContent {
            RelayTheme {
                AskCard(
                    repo = repo,
                    mode = mode,
                    seed = seed,
                    lang = lang,
                    onClose = { finish() },
                    onOpenChat = { q -> openChat(q) }
                )
            }
        }
    }

    /** «افتح المحادثة»: the chat, with the question already in the box, so nothing is retyped. */
    private fun openChat(question: String) {
        startActivity(
            Intent(this, MainActivity::class.java).apply {
                action = ShareInReader.ACTION_COMPOSE
                putExtra(Intent.EXTRA_TEXT, question)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
        finish()
    }

    override fun onDestroy() {
        com.thomas0maged.relay.voice.Voice.onFinal = null
        com.thomas0maged.relay.voice.Voice.stopListening()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_MODE = "mode"
        const val MODE_TEXT = "text"
        const val MODE_VOICE = "voice"
        /** The spec's number: half a minute, then say why instead of spinning. */
        const val WAIT_MS = 30_000L
    }
}

@Composable
private fun AskCard(
    repo: Repo,
    mode: String,
    seed: String,
    lang: String,
    onClose: () -> Unit,
    onOpenChat: (String) -> Unit
) {
    val ar = lang == "ar"
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var question by remember { mutableStateOf(seed) }
    var partial by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }
    var thinking by remember { mutableStateOf(false) }
    var listening by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }

    fun waitFor(j: Job) {
        scope.launch {
            val done = withTimeoutOrNull(WidgetAsk.WAIT_MS) { j.join(); true } ?: false
            if (done) return@launch
            // Still running: the question is saved and the answer can land later, so say what is
            // actually true rather than calling it a failure.
            reason = when {
                !online(ctx) -> if (ar) "الشبكة واقفة" else "No network"
                else -> if (ar) "مفيش رد في ٣٠ ثانية" else "No answer in 30 seconds"
            }
            thinking = false
        }
    }

    fun ask() {
        val text = question.trim()
        if (text.isEmpty() || thinking) return
        thinking = true
        reason = ""
        answer = ""
        partial = ""
        val acc = StringBuilder()
        var err = ""
        var id = ""
        val j = scope.launch {
            repo.streamText(
                text = text,
                model = Prefs.get(ctx, "model.current", "instinct"),
                onDelta = { d ->
                    acc.append(d)
                    partial = acc.toString()
                },
                onDone = { mid -> id = mid },
                onError = { e -> err = e }
            )
        }
        job = j
        scope.launch {
            val finished = withTimeoutOrNull(WidgetAsk.WAIT_MS) { j.join(); true } ?: false
            if (!finished) {
                reason = when {
                    !online(ctx) -> if (ar) "الشبكة واقفة" else "No network"
                    else -> if (ar) "مفيش رد في ٣٠ ثانية" else "No answer in 30 seconds"
                }
                thinking = false
                // If it lands while the dialog is still open, the widget gets it too.
                j.invokeOnCompletion {
                    val body = acc.toString().trim()
                    if (body.isNotEmpty()) InstinctWidget.remember(ctx, body, System.currentTimeMillis(), id)
                }
                return@launch
            }
            thinking = false
            val body = acc.toString().trim()
            when {
                err.isNotBlank() -> reason = err
                body.isNotEmpty() -> {
                    answer = body
                    partial = ""
                    InstinctWidget.remember(ctx, body, System.currentTimeMillis(), id)
                }
                else -> reason = if (ar) "مفيش رد" else "No answer"
            }
        }
    }

    // Voice: the same microphone the chat uses, with the words landing in the field so a wrong
    // transcription is fixable before it is sent.
    fun listen() {
        if (listening) {
            com.thomas0maged.relay.voice.Voice.stopListening()
            listening = false
            return
        }
        com.thomas0maged.relay.voice.Voice.onFinal = { said ->
            question = said
            listening = false
            ask()
        }
        com.thomas0maged.relay.voice.Voice.listen(ctx)
        listening = true
    }

    LaunchedEffect(listening) {
        while (listening) {
            val p = com.thomas0maged.relay.voice.Voice.state.value.partial
            if (p.isNotBlank()) partial = p
            delay(200)
        }
    }
    LaunchedEffect(mode) {
        if (mode == WidgetAsk.MODE_VOICE) listen()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Bg.copy(alpha = 0.55f))
            .padding(18.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .clip(RoundedCornerShape(20.dp))
                .background(SurfaceCol)
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (ar) "اسأل Instinct" else "Ask Instinct",
                    color = TextMain,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "✕",
                    color = TextDim,
                    fontSize = 17.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onClose() }
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Surface2)
                    .padding(12.dp)
            ) {
                if (question.isEmpty()) {
                    Text(
                        if (ar) "اكتب سؤالك…" else "Type your question…",
                        color = TextDim,
                        fontSize = 14.sp
                    )
                }
                BasicTextField(
                    value = question,
                    onValueChange = { question = it },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !thinking,
                    textStyle = TextStyle(
                        color = TextMain,
                        fontSize = 15.sp,
                        textDirection = if (ar) TextDirection.Rtl else TextDirection.Ltr
                    )
                )
            }

            if (thinking || partial.isNotBlank() || answer.isNotBlank() || reason.isNotBlank()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp)
                        .padding(top = 12.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    when {
                        answer.isNotBlank() -> Text(
                            answer,
                            color = TextMain,
                            fontSize = 14.sp,
                            style = TextStyle(textDirection = if (ar) TextDirection.Rtl else TextDirection.Ltr)
                        )
                        partial.isNotBlank() -> Text(
                            partial,
                            color = TextDim,
                            fontSize = 14.sp,
                            style = TextStyle(textDirection = if (ar) TextDirection.Rtl else TextDirection.Ltr)
                        )
                        thinking -> Text(
                            if (ar) "بيفكر…" else "Thinking…",
                            color = Accent,
                            fontSize = 13.sp
                        )
                    }
                    if (reason.isNotBlank()) {
                        Text(
                            reason,
                            color = if (reason.contains("٣٠") || reason.contains("30")) TextDim else Danger,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (reason.isNotBlank()) {
                    Text(
                        if (ar) "استنى شوية كمان" else "Wait a bit more",
                        color = TextMain,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(Surface2)
                            .clickable {
                                val j = job
                                reason = ""
                                thinking = j != null && j.isActive
                                if (j != null && j.isActive) waitFor(j)
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                    Text(
                        if (ar) "افتح المحادثة" else "Open the chat",
                        color = TextMain,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(Surface2)
                            .clickable { onOpenChat(question) }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    if (listening) (if (ar) "بيسمع…" else "Listening…") else (if (ar) "بصوتك" else "Voice"),
                    color = if (listening) OnAccent else TextDim,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (listening) Accent else Surface2)
                        .clickable(enabled = !thinking) { listen() }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                )
                Text(
                    if (thinking) (if (ar) "بيتبعت…" else "Sending…") else (if (ar) "ابعت" else "Send"),
                    color = if (thinking) TextDim else OnAccent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (thinking) Surface2 else Accent)
                        .clickable(enabled = !thinking) { ask() }
                        .padding(horizontal = 20.dp, vertical = 9.dp)
                )
            }
        }
    }
}

/** A phone with no network says so, instead of blaming the server. */
private fun online(ctx: Context): Boolean = try {
    val cm = ctx.getSystemService(ConnectivityManager::class.java)
    val n = cm?.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(n) ?: return false
    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
} catch (e: Exception) {
    false
}
