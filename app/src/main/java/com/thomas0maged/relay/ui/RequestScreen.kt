package com.thomas0maged.relay.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thomas0maged.relay.data.RelayApi
import kotlinx.coroutines.launch

/**
 * A change request goes to the assistant that builds the app, not to the model in the chat.
 * The screen says that in one plain line, and shows the status of what was already asked.
 */
@Composable
fun RequestScreen(
    lang: String,
    onBack: () -> Unit,
    loadRequests: suspend () -> List<RelayApi.ChangeRequest> = { emptyList() },
    sendRequest: suspend (String) -> String? = { null }
) {
    val ar = lang == "ar"
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var rows by remember { mutableStateOf<List<RelayApi.ChangeRequest>>(emptyList()) }

    fun load() {
        scope.launch {
            rows = loadRequests()
        }
    }
    LaunchedEffect(Unit) { load() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Bg)
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text(Strings.t(lang, "back"), color = Accent) }
            Spacer(Modifier.width(8.dp))
            Text(if (ar) "طلب تغيير" else "Request a change", color = TextMain, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp)
                .background(SurfaceCol, RoundedCornerShape(14.dp))
                .padding(12.dp)
        ) {
            Text(
                if (ar) "بيروح للمساعد اللي بيطوّر التطبيق، مش للموديل."
                else "It goes to the assistant that builds the app, not to the model.",
                color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.SemiBold
            )
            Text(
                if (ar) "اكتب اللي عايز يتغير في I+. الرد بيوصلك في المحادثة زي أي رسالة، وحالة الطلب بتظهر تحت."
                else "Write what you want changed in I+. The answer arrives in the chat like any message, and the status shows below.",
                color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp)
            )
        }

        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            placeholder = { Text(if (ar) "عايز أغير إيه؟" else "What do you want to change?", color = TextDim, fontSize = 13.sp) },
            minLines = 4,
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Accent,
                unfocusedBorderColor = Line,
                focusedTextColor = TextMain,
                unfocusedTextColor = TextMain,
                cursorColor = Accent
            )
        )

        Button(
            onClick = {
                val v = text.trim()
                if (v.isEmpty()) {
                    note = if (ar) "اكتب الطلب الأول" else "Write the request first"
                    return@Button
                }
                busy = true
                note = if (ar) "بيبعت…" else "Sending…"
                scope.launch {
                    val err = sendRequest(v)
                    busy = false
                    if (err == null) {
                        text = ""
                        note = if (ar) "اتبعته. هتلاقي الرد في المحادثة." else "Sent. The answer arrives in the chat."
                        rows = loadRequests()
                    } else {
                        note = (if (ar) "الطلب ماتبعتش: " else "The request was not sent: ") + err.take(120)
                    }
                }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Accent)
        ) { Text(if (ar) "ابعت الطلب" else "Send the request", color = OnAccent, fontSize = 14.sp) }

        if (note.isNotBlank()) Text(note, color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))

        if (rows.isNotEmpty()) {
            Text(
                if (ar) "طلباتك اللي فاتت" else "Your earlier requests",
                color = TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 18.dp, bottom = 6.dp)
            )
            for (r in rows) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .background(SurfaceCol, RoundedCornerShape(12.dp))
                        .padding(10.dp)
                ) {
                    Text(r.body, color = TextMain, fontSize = 13.sp, maxLines = 4)
                    Text(
                        text = statusLabel(r.status, ar) + (if (whenLabel(r.createdAt).isNotBlank()) " · " + whenLabel(r.createdAt) else ""),
                        color = Accent, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        }
    }
}

/** "2026-12-07T06:24:14+00:00" -> "7 ديسمبر · 08:24" in his own clock, not a raw ISO slice. */
private fun whenLabel(iso: String): String {
    if (iso.length < 19) return ""
    return try {
        val f = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US)
        f.timeZone = java.util.TimeZone.getTimeZone("UTC")
        val d = f.parse(iso.substring(0, 19)) ?: return ""
        val out = java.text.SimpleDateFormat("d MMMM · HH:mm", java.util.Locale("ar", "EG"))
        out.timeZone = java.util.TimeZone.getDefault()
        out.format(d)
    } catch (e: Exception) {
        ""
    }
}

private fun statusLabel(status: String, ar: Boolean): String = when (status) {
    "received" -> if (ar) "مستلم" else "Received"
    "working" -> if (ar) "شغال" else "In progress"
    "done" -> if (ar) "اتعمل" else "Done"
    else -> status
}
