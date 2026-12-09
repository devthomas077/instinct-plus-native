package com.thomas0maged.relay.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
@Composable
fun LinkScreen(onReady: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxSize().background(Bg).padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text("Instinct+", color = Accent, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text(
            "Paste your link once. It stays on this phone.",
            color = TextDim, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp)
        )
        OutlinedTextField(
            value = text,
            onValueChange = { text = it; note = "" },
            label = { Text("Link") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth().padding(top = 14.dp)
        )
        Button(
            onClick = {
                val base = RelayLink.normalise(text)
                if (base.isEmpty()) {
                    note = "That is not a link."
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
                        note = r
                    }
                    busy = false
                }
            },
            enabled = !busy,
            colors = ButtonDefaults.buttonColors(containerColor = Accent),
            modifier = Modifier.padding(top = 14.dp).width(200.dp)
        ) {
            Text(if (busy) "Checking..." else "Save and check", color = Bg)
        }
        if (note.isNotBlank()) {
            Text(note, color = Danger, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
        }
    }
}
