package com.thomas0maged.relay.ui

import android.app.ActivityManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thomas0maged.relay.ui.maqar.MAQAR_FILAMENT
import com.thomas0maged.relay.ui.maqar.MaqarGles
import com.thomas0maged.relay.ui.maqar.MaqarRenderer
import com.thomas0maged.relay.ui.maqar.MaqarSpec

/**
 * The المقر, drawn by the phone.
 *
 * This is only the chrome: a title, a way back to the chat, and the browser version one tap away
 * for as long as the web build shows more than this screen does. The drawing itself is behind
 * [MaqarRenderer] and knows nothing about this file.
 *
 * A renderer that draws nothing is said out loud. An engine can start and still never put a frame
 * on the surface, and a white rectangle where an office should be reads as a loading state, which
 * is the worst thing to show: it looks like the app is working on it.
 */
@Composable
fun MaqarRoom(lang: String, onExit: () -> Unit, onBrowser: () -> Unit) {
    val ctx = LocalContext.current
    val scene = remember { MaqarSpec.scene() }
    var drawn by remember { mutableStateOf(false) }
    // Filament needs OpenGL ES 3. The phone's own declaration is checked before the surface is even
    // created, so a device that cannot draw says so instead of showing an empty rectangle.
    val glesVersion = remember {
        runCatching {
            val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            am.deviceConfigurationInfo.reqGlEsVersion
        }.getOrDefault(0)
    }
    // Each try is a fresh engine and a fresh set of nodes: a surface that failed to attach is not
    // repaired by waiting, and «جرب تاني» has to mean a real second attempt.
    var attempt by remember { mutableStateOf(0) }
    var cannotDraw by remember(attempt) { mutableStateOf(glesVersion in 1 until 0x30000) }
    LaunchedEffect(attempt) {
        kotlinx.coroutines.delay(8000)
        if (!drawn) cannotDraw = true
    }
    Box(Modifier.fillMaxSize().background(Bg)) {
        if (glesVersion == 0 || glesVersion >= 0x30000) {
            key(attempt) {
                if (MAQAR_FILAMENT) MaqarRenderer(
                    scene = scene,
                    modifier = Modifier.fillMaxSize(),
                    onDrawn = {
                        drawn = true
                        cannotDraw = false
                    },
                    // The engine's own pixels were read back and were one flat colour. That is a
                    // frame that reached the surface and had nothing in it, and it has to be said.
                    onBlank = { cannotDraw = true }
                ) else MaqarGles(
                    scene = scene,
                    modifier = Modifier.fillMaxSize(),
                    onDrawn = {
                        drawn = true
                        cannotDraw = false
                    },
                    onBlank = { cannotDraw = true }
                )
            }
        }
        if (cannotDraw) {
            Column(
                modifier = Modifier.fillMaxSize().background(Bg).padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    if (lang == "ar") "المقر مش قادر يرسم على الجهاز ده" else "The office cannot draw on this device",
                    color = TextMain, fontSize = 17.sp
                )
                Text(
                    if (lang == "ar") "مفيش رسمة ظهرت على الشاشة. جرّب تاني، أو استخدم نسخة المتصفح تحت."
                    else "No drawing reached the screen. Try again, or use the browser version below.",
                    color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp)
                )
                TextButton(onClick = {
                    drawn = false
                    cannotDraw = false
                    attempt++
                }) {
                    Text(if (lang == "ar") "جرب تاني" else "Try again", color = Accent, fontSize = 13.sp)
                }
            }
        }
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
