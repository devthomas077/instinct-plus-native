package com.thomas0maged.relay.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thomas0maged.relay.ui.maqar.MaqarRenderer
import com.thomas0maged.relay.ui.maqar.MaqarSpec

/**
 * The المقر, drawn by the phone.
 *
 * This is only the chrome: a title, a way back to the chat, and the browser version one tap away
 * for as long as the web build shows more than this screen does. The drawing itself is behind
 * [MaqarRenderer] and knows nothing about this file.
 */
@Composable
fun MaqarRoom(lang: String, onExit: () -> Unit, onBrowser: () -> Unit) {
    val scene = remember { MaqarSpec.scene() }
    Box(Modifier.fillMaxSize().background(Bg)) {
        MaqarRenderer(scene = scene, modifier = Modifier.fillMaxSize())
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                if (lang == "ar") "المقر" else "The office",
                color = TextMain, fontSize = 17.sp, fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onExit) { Text(if (lang == "ar") "رجوع" else "Back", color = Accent) }
        }
        Column(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                if (lang == "ar") "اسحب بإصبعك تلف حوالين المكتب، وقرّب بإصبعين."
                else "Drag to walk around the office, pinch to zoom.",
                color = TextDim, fontSize = 11.sp
            )
            TextButton(onClick = onBrowser) {
                Text(if (lang == "ar") "نسخة المتصفح" else "Browser version", color = Accent)
            }
        }
    }
}
