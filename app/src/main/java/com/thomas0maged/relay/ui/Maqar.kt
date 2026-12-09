package com.thomas0maged.relay.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thomas0maged.relay.data.Prefs

/**
 * The 3D المقر, opened inside I+ instead of sending him to a browser.
 *
 * The address is not baked in: the live UI config carries `maqar_url`, so the link can change
 * without a new build, and the phone's own `maqar.url` pref is the fallback. A blank address is
 * said out loud rather than opening a white screen that looks like the app is broken.
 */
fun maqarUrl(ui: UiConfig, ctx: Context, lang: String): String {
    val live = runCatching { ui.text(lang, "maqar_url", "") }.getOrDefault("").trim()
    if (live.isNotEmpty()) return live
    return Prefs.get(ctx, "maqar.url", "").trim()
}

@Composable
fun MaqarScreen(url: String, onExit: () -> Unit) {
    if (url.isBlank()) {
        Column(
            modifier = Modifier.fillMaxSize().background(Bg).padding(24.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text("المقر لسه ملهوش لينك", color = TextMain, fontSize = 17.sp)
            Text(
                "اللينك بيتظبط من إعدادات التطبيق على السيرفر. مفيش صفحة بتتفتح على البياض.",
                color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp)
            )
            TextButton(onClick = onExit) { Text("رجوع", color = Accent) }
        }
        return
    }
    WebShell(url = url, onExit = onExit)
}
