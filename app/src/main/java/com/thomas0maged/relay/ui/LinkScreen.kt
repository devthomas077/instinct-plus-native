package com.thomas0maged.relay.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thomas0maged.relay.data.Prefs
import com.thomas0maged.relay.data.RelayLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The first thing the app asks for when it has no relay link: the address it talks to. Without it
 * every screen opens onto a chat that cannot load, which is worse than one honest question.
 *
 * The field is masked like a password, and the only thing that ever comes back out is the result of
 * one real call: "Connected", an HTTP code, or a short reason with the token redacted.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun LinkScreen(onReady: () -> Unit) {
    val ctx = LocalContext.current
    // The language is read here, not handed in by the caller: this is the first frame the app
    // draws, and a value that arrives from above can arrive after it, which would put the wrong
    // language on the very first screen. One place decides, and it decides before anything is drawn.
    val ar = Prefs.lang(ctx) == "ar"
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .semantics { testTagsAsResourceId = true }
            .fillMaxSize()
            .background(Bg)
            .padding(24.dp),
        // Top, not centred: centring left the whole block 40% down the screen with one field and
        // nothing above it, and a first-run screen with dead space reads as a screen that failed to
        // finish loading. The block starts in the upper third and the space under it is the room a
        // keyboard will take.
        verticalArrangement = Arrangement.Top
    ) {
        Spacer(Modifier.height(120.dp))
        Text("Instinct+", color = Accent, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text(
            if (ar) "الصق اللينك مرة واحدة. بيفضل على التليفون ده."
            else "Paste your link once. It stays on this phone.",
            color = TextDim, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp)
        )
        OutlinedTextField(
            value = text,
            onValueChange = { text = it; note = "" },
            label = { Text(if (ar) "اللينك" else "Link") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.testTag("link.field").fillMaxWidth().padding(top = 14.dp)
        )
        Button(
            onClick = {
                val base = RelayLink.normalise(text)
                if (base.isEmpty()) {
                    note = if (ar) "ده مش لينك." else "That is not a link."
                    return@Button
                }
                busy = true
                note = ""
                scope.launch {
                    val r = withContext(Dispatchers.IO) { RelayLink.check(base) }
                    if (r == RelayLink.OK) {
                        RelayLink.save(ctx, base)
                        onReady()
                    } else {
                        // «No link set» is a sentence and it is translated. «HTTP 404» is a code
                        // and stays one, and a technical reason is left as it came.
                        note = if (r == "No link set" && ar) "مفيش لينك متسجل" else r
                    }
                    busy = false
                }
            },
            enabled = !busy,
            colors = ButtonDefaults.buttonColors(containerColor = Accent),
            modifier = Modifier.testTag("link.save").padding(top = 14.dp).width(200.dp)
        ) {
            // «احفظ واختبر»: the keys tab already carries a «اختبار» button that does the same
            // thing, and two words for one action on one screen reads as two different actions.
            Text(
                if (busy) (if (ar) "بيتحقق…" else "Checking...")
                else (if (ar) "احفظ واختبر" else "Save and check"),
                color = Bg
            )
        }
        if (note.isNotBlank()) {
            Text(note, color = Danger, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
        }
    }
}
