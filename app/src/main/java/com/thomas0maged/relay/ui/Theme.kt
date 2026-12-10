package com.thomas0maged.relay.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import com.thomas0maged.relay.data.Palette
import com.thomas0maged.relay.data.ThemeSpec
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

// Tokens copied from the real web app, not invented.
//   oled  (html[data-th=d-oled]): --bg #000000 --bg2 #0a0a0a --sf #161616
//         --sf2 #262626 --tx #f0f0f0 --mu #8f8f8f --ln #2a2a2a
//   site default:                 --bg #212121 --bg2 #171717 --sf #2f2f2f
//         --sf2 #3a3a3a --tx #ececec --mu #9b9b9b --ln #383838
// --ac #19c37d and --onac #0a0a0a are the same in both.
var Bg by mutableStateOf(Color(0xFF000000)); private set
var Bg2 by mutableStateOf(Color(0xFF0A0A0A)); private set
var SurfaceCol by mutableStateOf(Color(0xFF161616)); private set
var Surface2 by mutableStateOf(Color(0xFF262626)); private set
var TextMain by mutableStateOf(Color(0xFFF0F0F0)); private set
var TextDim by mutableStateOf(Color(0xFF8F8F8F)); private set
var Line by mutableStateOf(Color(0xFF2A2A2A)); private set
var Accent by mutableStateOf(Color(0xFF19C37D)); private set
var OnAccent by mutableStateOf(Color(0xFF0A0A0A)); private set
var Danger by mutableStateOf(Color(0xFFE5534B)); private set
var OkGreen by mutableStateOf(Color(0xFF2ECC71)); private set
var LinkBlue by mutableStateOf(Color(0xFF6CB6FF)); private set
var BubbleIn by mutableStateOf(Color(0xFF000000)); private set
var BubbleOut by mutableStateOf(Color(0xFF161616)); private set

/** True while a dark palette is drawn; the Material scheme follows it. */
var IsDark by mutableStateOf(true); private set

/** Applies one resolved palette from the live document. Light and dark are separate palettes. */
fun applyPalette(p: Palette, dark: Boolean) {
    IsDark = dark
    Bg = Color(p.bg); Bg2 = Color(p.bg)
    SurfaceCol = Color(p.surface); Surface2 = Color(p.border)
    TextMain = Color(p.text); TextDim = Color(p.textDim)
    Line = Color(p.border)
    Accent = Color(p.accent)
    OnAccent = if (ThemeSpec.luminance(p.accent) > 0.4) Color(0xFF0A0A0A) else Color(0xFFFFFFFF)
    BubbleIn = Color(p.bubbleAi); BubbleOut = Color(p.bubbleUser)
}

/** Theme names match the site's own data-th values. */
const val THEME_OLED = "d-oled"
const val THEME_SITE = "site"

fun applyTheme(name: String) {
    IsDark = true
    if (name == THEME_SITE) {
        Bg = Color(0xFF212121); Bg2 = Color(0xFF171717)
        SurfaceCol = Color(0xFF2F2F2F); Surface2 = Color(0xFF3A3A3A)
        TextMain = Color(0xFFECECEC); TextDim = Color(0xFF9B9B9B)
        Line = Color(0xFF383838)
        BubbleIn = Color(0xFF212121); BubbleOut = Color(0xFF2F2F2F)
    } else {
        Bg = Color(0xFF000000); Bg2 = Color(0xFF0A0A0A)
        SurfaceCol = Color(0xFF161616); Surface2 = Color(0xFF262626)
        TextMain = Color(0xFFF0F0F0); TextDim = Color(0xFF8F8F8F)
        Line = Color(0xFF2A2A2A)
        BubbleIn = Color(0xFF000000); BubbleOut = Color(0xFF161616)
    }
    Accent = Color(0xFF19C37D); OnAccent = Color(0xFF0A0A0A)
    Danger = Color(0xFFE5534B); OkGreen = Color(0xFF2ECC71); LinkBlue = Color(0xFF6CB6FF)
}

@Composable
fun RelayTheme(content: @Composable () -> Unit) {
    val colors = if (IsDark) darkColorScheme(
        primary = Accent,
        onPrimary = OnAccent,
        background = Bg,
        onBackground = TextMain,
        surface = SurfaceCol,
        onSurface = TextMain,
        surfaceVariant = Surface2,
        onSurfaceVariant = TextDim,
        error = Danger
    ) else lightColorScheme(
        primary = Accent,
        onPrimary = OnAccent,
        background = Bg,
        onBackground = TextMain,
        surface = SurfaceCol,
        onSurface = TextMain,
        surfaceVariant = Surface2,
        onSurfaceVariant = TextDim,
        error = Danger
    )
    // Text reads from the start of the line everywhere; a centred paragraph is not a screen.
    // The face is state, so a pick in settings redraws every screen at once. The size step rides
    // on the density's font scale, which is the only way to reach the few hundred Text calls that
    // carry their own fontSize: their dp layout stays put, their type grows.
    val typography = remember(FontArabic) { appTypography() }
    val d = LocalDensity.current
    val step = FontSizes[FontSizeStep.coerceIn(0, FontSizes.lastIndex)]
    MaterialTheme(colorScheme = colors, typography = typography, content = {
        CompositionLocalProvider(
            LocalTextStyle provides LocalTextStyle.current.copy(textAlign = TextAlign.Start),
            LocalDensity provides Density(d.density, d.fontScale * step),
            content = content
        )
    })
}
