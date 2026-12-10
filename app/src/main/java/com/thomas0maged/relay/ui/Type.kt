package com.thomas0maged.relay.ui

import androidx.compose.material3.Typography
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.thomas0maged.relay.R

/**
 * The app's type: four Arabic voices and four Latin ones, all bundled.
 *
 * Every face is a file in res/font, never fetched at runtime. A font downloaded on first launch is
 * a screen of boxes on a plane, and he would see that before anyone could fix it.
 *
 * The four Arabic faces are chosen to be different from each other on purpose: a neutral sans for
 * reading, a geometric one that is tighter on the line, a naskh with real calligraphic contrast,
 * and a ruqaa for display. A picker where every option looks the same is a picker that does
 * nothing. Each has a Latin partner that sits at a similar weight, and the Latin face is what draws
 * the English words inside an Arabic sentence, not only the English screens.
 */
data class ArabicFace(val id: String, val label: String, val hint: String, val family: FontFamily, val latin: String)

data class LatinFace(val id: String, val label: String, val hint: String, val family: FontFamily)

/** IBM Plex Sans Arabic: the neutral reading face, and the one the app shipped with. */
val PlexArabic = FontFamily(
    Font(R.font.plex_arabic_regular, FontWeight.Normal),
    Font(R.font.plex_arabic_medium, FontWeight.Medium),
    Font(R.font.plex_arabic_semibold, FontWeight.SemiBold)
)

/** Tajawal: geometric and tight, so more words fit on one line. */
val TajawalArabic = FontFamily(
    Font(R.font.tajawal_regular, FontWeight.Normal),
    Font(R.font.tajawal_medium, FontWeight.Medium),
    Font(R.font.tajawal_bold, FontWeight.Bold)
)

/** Amiri: a naskh with calligraphic contrast, the one that reads like a printed book. */
val AmiriArabic = FontFamily(
    Font(R.font.amiri_regular, FontWeight.Normal),
    Font(R.font.amiri_bold, FontWeight.Bold)
)

/** Aref Ruqaa: hand-written ruqaa, for a title rather than a paragraph. */
val ArefRuqaaArabic = FontFamily(
    Font(R.font.arefruqaa_regular, FontWeight.Normal),
    Font(R.font.arefruqaa_bold, FontWeight.Bold)
)

/** Lato: humanist Latin, the partner of Plex. */
val LatoLatin = FontFamily(
    Font(R.font.lato_regular, FontWeight.Normal),
    Font(R.font.lato_medium, FontWeight.Medium),
    Font(R.font.lato_bold, FontWeight.Bold)
)

/** Barlow: grotesque, slightly condensed, pairs with the geometric Arabic faces. */
val BarlowLatin = FontFamily(
    Font(R.font.barlow_regular, FontWeight.Normal),
    Font(R.font.barlow_medium, FontWeight.Medium),
    Font(R.font.barlow_semibold, FontWeight.SemiBold)
)

/** PT Serif: a serif for the naskh, so a mixed line has one voice instead of two. */
val PtserifLatin = FontFamily(
    Font(R.font.ptserif_regular, FontWeight.Normal),
    Font(R.font.ptserif_bold, FontWeight.Bold)
)

/** Space Mono: for anyone who wants the English to read as code. */
val SpaceMonoLatin = FontFamily(
    Font(R.font.spacemono_regular, FontWeight.Normal),
    Font(R.font.spacemono_bold, FontWeight.Bold)
)

val ArabicFaces: List<ArabicFace> = listOf(
    ArabicFace("plex", "IBM Plex", "قراءة", PlexArabic, "lato"),
    ArabicFace("tajawal", "Tajawal", "هندسي", TajawalArabic, "barlow"),
    ArabicFace("amiri", "Amiri", "نسخ", AmiriArabic, "ptserif"),
    ArabicFace("arefruqaa", "Aref Ruqaa", "زخرفي", ArefRuqaaArabic, "ptserif")
)

val LatinFaces: List<LatinFace> = listOf(
    LatinFace("lato", "Lato", "إنساني", LatoLatin),
    LatinFace("barlow", "Barlow", "هندسي", BarlowLatin),
    LatinFace("ptserif", "PT Serif", "مطبوع", PtserifLatin),
    LatinFace("spacemono", "Space Mono", "كود", SpaceMonoLatin)
)

/** Three steps, because a face he likes at the wrong size is still the wrong face. */
val FontSizes: List<Float> = listOf(0.9f, 1.0f, 1.12f)

/**
 * The live choice. It sits in mutable state, like the colour tokens, so a pick in settings
 * redraws the whole app on the spot instead of waiting for a restart.
 */
// Tajawal opens the app. Main compared the two frames himself: Plex is tighter and more
// geometric, Tajawal is rounder with more open counters and reads easier at phone size, and the
// width it costs means nothing in a short chat message. The picker still reaches both.
var FontArabic by mutableStateOf("tajawal"); private set
var FontLatin by mutableStateOf("barlow"); private set
var FontSizeStep by mutableStateOf(1); private set

fun applyFonts(arabic: String, latin: String, sizeStep: Int) {
    FontArabic = if (ArabicFaces.any { it.id == arabic }) arabic else "tajawal"
    FontLatin = if (LatinFaces.any { it.id == latin }) latin else "barlow"
    FontSizeStep = sizeStep.coerceIn(0, FontSizes.lastIndex)
}

fun arabicFamilyOf(id: String): FontFamily =
    ArabicFaces.firstOrNull { it.id == id }?.family ?: TajawalArabic

fun latinFamilyOf(id: String): FontFamily =
    LatinFaces.firstOrNull { it.id == id }?.family ?: BarlowLatin

/** The Latin face that ships with an Arabic one, used when he never opens the picker. */
fun partnerLatin(arabicId: String): String =
    ArabicFaces.firstOrNull { it.id == arabicId }?.latin ?: "lato"

private fun style(family: FontFamily, size: Int, weight: FontWeight, lineHeight: Int) = TextStyle(
    fontFamily = family,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = lineHeight.sp
)

/**
 * One scale, used everywhere. The sizes are the ones the screens already draw at, so this changes
 * the face and the breathing room rather than the layout.
 *
 * Arabic is taller than Latin at the same size and its dots and marks need air above and below, so
 * every style carries a line height near 1.6x its size. Latin-tuned defaults (1.2-1.3x) are what
 * make Arabic read as cramped, and that is the single most visible thing in a screen full of text.
 */
fun appTypography(arabicId: String = FontArabic): Typography {
    val f = arabicFamilyOf(arabicId)
    return Typography(
        displaySmall = style(f, 30, FontWeight.SemiBold, 44),
        headlineMedium = style(f, 24, FontWeight.SemiBold, 36),
        headlineSmall = style(f, 20, FontWeight.SemiBold, 32),
        titleLarge = style(f, 18, FontWeight.SemiBold, 30),
        titleMedium = style(f, 16, FontWeight.Medium, 26),
        titleSmall = style(f, 14, FontWeight.Medium, 24),
        bodyLarge = style(f, 16, FontWeight.Normal, 26),
        bodyMedium = style(f, 14, FontWeight.Normal, 24),
        bodySmall = style(f, 12, FontWeight.Normal, 20),
        labelLarge = style(f, 14, FontWeight.Medium, 22),
        labelMedium = style(f, 12, FontWeight.Medium, 20),
        labelSmall = style(f, 11, FontWeight.Medium, 18)
    )
}

/**
 * The English words inside an Arabic line get the chosen Latin face.
 *
 * Compose has no per-glyph fallback between two of the app's own families: a TextStyle carries one
 * family and everything else goes to the system font. So the split is done on the string. Anything
 * below U+0250 (ASCII, Latin-1, Latin Extended) is a Latin zone and gets the Latin family; the
 * Arabic block, its marks and the bidi controls are left alone. A space can land in a Latin zone
 * and it draws nothing, so the shaping of the Arabic around it does not change.
 */
fun latinise(text: AnnotatedString, latinId: String = FontLatin): AnnotatedString {
    val family = latinFamilyOf(latinId)
    // The spans go on while the builder is still a builder: an AnnotatedString is read-only, and
    // the first push of this file called addStyle on the finished one.
    return buildAnnotatedString {
        append(text)
        var i = 0
        while (i < text.length) {
            if (!isLatinZone(text[i])) { i++; continue }
            val start = i
            while (i < text.length && isLatinZone(text[i])) i++
            var end = i
            while (end > start && text[end - 1].isWhitespace()) end--
            if (end > start) addStyle(SpanStyle(fontFamily = family), start, end)
        }
    }
}

private fun isLatinZone(c: Char): Boolean = c.code in 0x20..0x024F

/** A plain string drawn with the Arabic face, with its Latin words in the chosen Latin face. */
fun mixed(text: String, latinId: String = FontLatin): AnnotatedString =
    latinise(AnnotatedString(text), latinId)

/**
 * The style every text field in the app uses. A field's style is not merged with the theme's, so a
 * field that names only a size draws in the system face: this is the one line that stops that.
 */
fun fieldStyle(size: Int, color: Color, lineHeight: Int? = null) = TextStyle(
    fontFamily = arabicFamilyOf(FontArabic),
    fontSize = size.sp,
    color = color,
    lineHeight = if (lineHeight == null) TextUnit.Unspecified else lineHeight.sp
)

/**
 * The composer's own text, with the English words in the chosen Latin face.
 *
 * A field takes one family and no spans, so the spans arrive as a transformation. The mapping is
 * the identity: nothing is inserted or removed, so the cursor lands where the finger says.
 */
object LatinSpans : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText =
        TransformedText(latinise(text), OffsetMapping.Identity)
}
