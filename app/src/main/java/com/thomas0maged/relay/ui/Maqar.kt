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
import com.thomas0maged.relay.data.UiConfig

/**
 * Where the المقر door goes: the live `maqar_url` first, so the worker can move it without a new
 * build, then the phone's own `maqar.url`, then the fixed link. A blank address is said out loud
 * rather than opening a white screen that looks like the app is broken.
 */
/**
 * The المقر as he sent it: one fixed address, and the file behind it updates without the address
 * changing. It is the last resort, so a fresh install has a door that opens before the worker's
 * live config carries `maqar_url`. A link he set to empty himself still wins over it and says so.
 */
const val MAQAR_DEFAULT = "https://files.instinct.com/x8wn353fw9lb"

fun maqarUrl(ui: UiConfig, ctx: Context, lang: String): String {
    val live = runCatching { ui.text(lang, "maqar_url", "") }.getOrDefault("").trim()
    if (live.isNotEmpty()) return live
    if (Prefs.has(ctx, "maqar.url")) return Prefs.get(ctx, "maqar.url", "").trim()
    return MAQAR_DEFAULT
}

/**
 * Opens the المقر top-level in the phone's own browser, through a Chrome Custom Tab. An embedded
 * WebView cannot show this page: the link answers `x-frame-options: DENY` and
 * `frame-ancestors 'none'`, and the file is private so the page needs the session that only the
 * browser has. Returns null when it opened, or the reason it did not.
 */
fun openMaqar(ctx: Context, url: String): String? {
    if (url.isBlank()) return "مفيش لينك"
    return try {
        val tab = androidx.browser.customtabs.CustomTabsIntent.Builder()
            .setShowTitle(true)
            .setUrlBarHidingEnabled(true)
            .build()
        tab.intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        tab.launchUrl(ctx, android.net.Uri.parse(url))
        null
    } catch (e: android.content.ActivityNotFoundException) {
        "مفيش متصفح على الجهاز يفتح اللينك"
    } catch (e: Exception) {
        e.javaClass.simpleName + ": " + (e.message ?: "")
    }
}

@Composable
fun MaqarScreen(url: String, why: String = "", onRetry: () -> Unit = {}, onExit: () -> Unit) {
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
    // The page did not open: say which step failed, and retry the Custom Tab rather than sitting in
    // an embedded view that this page will never render in.
    Column(
        modifier = Modifier.fillMaxSize().background(Bg).padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text("المقر مفتحش", color = TextMain, fontSize = 17.sp)
        if (why.isNotBlank()) Text(why, color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        TextButton(onClick = onRetry) { Text("إعادة المحاولة", color = Accent) }
        TextButton(onClick = onExit) { Text("رجوع", color = Accent) }
    }
}
