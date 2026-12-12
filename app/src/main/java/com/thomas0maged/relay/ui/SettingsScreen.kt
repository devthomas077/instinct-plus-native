package com.thomas0maged.relay.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thomas0maged.relay.data.RelayLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.thomas0maged.relay.ai.BrainFactory
import com.thomas0maged.relay.ai.Turn
import com.thomas0maged.relay.data.Prefs
import kotlinx.coroutines.launch

private data class DialectChoice(val id: String, val ar: String, val en: String)

private val DIALECTS = listOf(
    DialectChoice("", "تلقائي", "Auto"),
    DialectChoice("msa", "فصحى", "Fusha"),
    DialectChoice("egyptian", "مصري", "Egyptian"),
    DialectChoice("gulf", "خليجي", "Gulf"),
    DialectChoice("levantine", "شامي", "Levantine"),
    DialectChoice("maghrebi", "مغاربي", "Maghrebi"),
    DialectChoice("algerian", "جزائري", "Algerian")
)

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SettingsScreen(lang: String, onBack: () -> Unit, onLock: () -> Unit = {}) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val results = remember { mutableStateMapOf<String, String>() }
    val vault = remember { com.thomas0maged.relay.security.KeyVault(ctx) }
    var dialect by remember { mutableStateOf(Prefs.dialect(ctx)) }
    var order by remember { mutableStateOf(BrainFactory.order(ctx)) }
    // Declared here because the confirm dialog sits above the row that opens it.
    var confirmErase by remember { mutableStateOf(false) }
    val labels = BrainFactory.labels()

    Column(
        modifier = Modifier
            // UiAutomator cannot see a Compose tag unless the screen asks for it to be a resource
            // id. The walk presses the tabs and the red row, and those must not be found by their
            // words: a translated label would take every walk down with it (see docs/BACKLOG.md).
            .semantics { testTagsAsResourceId = true }
            .fillMaxSize()
            .background(Bg)
            // The last row of settings sat under the system bar: the frame showed the bottom of
            // the screen clipped, and a phone with gesture navigation clips it the same way.
            .navigationBarsPadding()
    ) {
        // The way out stays put and the settings scroll under it. It used to sit inside the list,
        // and on a 480 x 800 screen scrolling down to «الحساب» took it out of the frame and out of
        // the accessibility tree: the first run of everyScreenOpens that ever reached a device
        // failed with «nothing on screen to tap: «رجوع»» (run 48471228314, the Nexus One job). A
        // person has the same problem the walk had: no way back except the system back button,
        // which leaves the app. SidebarScreen had this exact defect and this is the same fix.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp)
        ) {
            TextButton(onClick = onBack) { Text(Strings.t(lang, "back"), color = Accent) }
            Spacer(Modifier.width(8.dp))
            Text(Strings.t(lang, "settings"), color = TextMain, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        }

        // Three groups, each one named for what is inside it, and the screen opens on the first.
        // It used to be one long scroll of every setting in the app: the row he came for sat
        // somewhere in the middle of it and nothing said where. A tab is the name of a group, so
        // there is no «عام» and no «أخرى» to fall into.
        var tab by remember { mutableStateOf(0) }
        val tabs = listOf(
            if (lang == "ar") "المفاتيح والاتصال" else "Keys and connection",
            if (lang == "ar") "الشكل والصوت" else "Look and voice",
            if (lang == "ar") "التطبيق" else "App"
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 4.dp)
        ) {
            for ((i, label) in tabs.withIndex()) {
                val on = tab == i
                Text(
                    label,
                    color = if (on) Color(0xFF0A0A0A) else TextDim,
                    fontSize = 12.sp,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    modifier = Modifier
                        .testTag("settings.tab." + i)
                        .padding(end = 6.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (on) Accent else Surface2)
                        .clickable { tab = i }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
        when (tab) {
            0 -> {
            // Inside the group it is about: above the tabs this line sat over «Look» and over
            // «التاب الافتراضي» as well, telling a person reading the fonts that his keys stay on
            // the phone. It says «المفاتيح», so it lives with the keys.
            Text(
                Strings.t(lang, "settings.note"), color = TextDim, fontSize = 12.sp,
                modifier = Modifier.testTag("settings.body.0").padding(top = 6.dp)
            )

            // The relay link lives on the phone, never in the APK: a release asset is public. A save
            // only sticks when one real call answers, because a box that quietly does nothing is how
            // the app shipped unable to reach the worker in the first place.
            Text(
                if (lang == "ar") "اللينك" else "Relay link",
                color = TextMain, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 14.dp)
            )
            var linkText by remember { mutableStateOf("") }
            var linkNote by remember { mutableStateOf("") }
            var linkBusy by remember { mutableStateOf(false) }
            OutlinedTextField(
                value = linkText,
                onValueChange = { linkText = it; linkNote = "" },
                // A Latin sentence in an Arabic screen: without the isolate, the full stop at its
                // end is laid out at the LEFT of the line and reads as a typo (frame 16-settings-1,
                // 411dp). U+2068/U+2069 pin the run's own direction, the way the mixed preview line
                // does. The words are unchanged.
                // «متسجل» and not «مضبوط»: the field says whether a link is registered, which is
                // the thing it does, not how the link is doing.
                placeholder = {
                    Text(
                        if (lang == "ar") {
                            if (RelayLink.isSet(ctx)) "متسجل. الصق لينك جديد لتغييره" else "لسه مش متسجل"
                        } else {
                            if (RelayLink.isSet(ctx)) "\u2068Set. Paste a new one to change it.\u2069" else "Not set"
                        },
                        color = TextDim, fontSize = 12.sp
                    )
                },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.testTag("settings.relay.field").fillMaxWidth().padding(top = 4.dp)
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    enabled = !linkBusy,
                    modifier = Modifier.testTag("settings.relay.save"),
                    onClick = {
                        val base = RelayLink.normalise(linkText)
                        if (base.isEmpty()) {
                            linkNote = if (lang == "ar") "ده مش لينك." else "That is not a link."
                        } else {
                            linkBusy = true
                            linkNote = ""
                            scope.launch {
                                val r = withContext(Dispatchers.IO) { RelayLink.check(base) }
                                if (r == RelayLink.OK) {
                                    RelayLink.save(ctx, base)
                                    linkText = ""
                                }
                                // «No link set» is a sentence; an HTTP code is a code and stays
                                // one, and a technical reason is left as it came.
                                linkNote = if (r == "No link set" && lang == "ar") "مفيش لينك متسجل" else r
                                linkBusy = false
                            }
                        }
                    }
                ) {
                    Text(
                        if (linkBusy) (if (lang == "ar") "بيتحقق…" else "Checking...")
                        else (if (lang == "ar") "احفظ واختبر" else "Save and check"),
                        color = Accent, fontSize = 13.sp
                    )
                }
                if (linkNote.isNotBlank()) {
                    Text(
                        if (linkNote == RelayLink.OK && lang == "ar") "متصل" else linkNote,
                        color = if (linkNote == RelayLink.OK) Accent else Danger,
                        fontSize = 12.sp
                    )
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
                    .background(SurfaceCol, RoundedCornerShape(14.dp))
                    .padding(12.dp)
            ) {
                Text(
                    if (lang == "ar") "المحادثة نفسها بتستخدم مفاتيح السيرفر، مش المفاتيح اللي هنا."
                    else "The chat itself uses the server's keys, not the keys on this screen.",
                    color = TextMain, fontSize = 13.sp, fontWeight = FontWeight.SemiBold
                )
                Text(
                    if (lang == "ar") "المفاتيح اللي تحت دي لزرار «اختبر» بس، عشان تعرف مفتاحك شغال قبل ما تحطه على السيرفر."
                    else "The keys below are only for the Test button, so you can check your own key before putting it on the server.",
                    color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp)
                )
            }

            for (id in order) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 14.dp)
                        .background(SurfaceCol, RoundedCornerShape(14.dp))
                        .padding(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(labels[id] ?: id, color = TextMain, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = {
                            val next = order.filter { it != id } + id
                            order = next
                            Prefs.put(ctx, "provider.order", next.joinToString(","))
                        }) { Text(Strings.t(lang, "settings.moveLast"), color = Accent, fontSize = 12.sp) }
                    }

                    if (id == BrainFactory.CLOUDFLARE) {
                        var account by remember { mutableStateOf(Prefs.get(ctx, "cf.account", "")) }
                        OutlinedTextField(
                            value = account,
                            onValueChange = { account = it; Prefs.put(ctx, "cf.account", it) },
                            label = { Text(Strings.t(lang, "settings.account"), color = TextDim, fontSize = 12.sp) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                            colors = fieldColors()
                        )
                    }

                    var model by remember { mutableStateOf(BrainFactory.model(ctx, id)) }
                    // The name a person reads comes first; the exact id the provider needs is a
                    // small field under it, for the rare case he wants to change it.
                    val pretty = prettyModel(model)
                    if (pretty.isNotEmpty()) {
                        Text(
                            pretty,
                            color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                    OutlinedTextField(
                        value = model,
                        onValueChange = { model = it; Prefs.put(ctx, "model." + id, it) },
                        label = {
                            Text(
                                if (lang == "ar") "المعرّف التقني" else "Technical id",
                                color = TextDim, fontSize = 11.sp
                            )
                        },
                        // A model id is Latin; in an Arabic field the leading "@" jumps to the end.
                        textStyle = androidx.compose.ui.text.TextStyle(
                            textDirection = androidx.compose.ui.text.style.TextDirection.Ltr,
                            fontSize = 12.sp
                        ),
                        singleLine = false,
                        maxLines = 2,
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        colors = fieldColors()
                    )

                    var key by remember { mutableStateOf("") }
                    val hasKey = BrainFactory.hasKey(ctx, id)
                    OutlinedTextField(
                        value = key,
                        onValueChange = { key = it; vault.save(id, it) },
                        label = {
                            Text(
                                if (hasKey) Strings.t(lang, "settings.keySet") else Strings.t(lang, "settings.key"),
                                color = TextDim, fontSize = 12.sp
                            )
                        },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        colors = fieldColors()
                    )

                    Row(modifier = Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button(
                            onClick = {
                                if (!BrainFactory.hasKey(ctx, id)) {
                                    results[id] = Strings.t(lang, "settings.noKey")
                                } else {
                                    results[id] = Strings.t(lang, "settings.testing")
                                    scope.launch {
                                        results[id] = try {
                                            val reply = BrainFactory.brainFor(ctx, id).reply(
                                                listOf(Turn("user", "Reply with the single word: ok")),
                                                "You are a test."
                                            )
                                            Strings.t(lang, "settings.testOk") + " " + reply.provider + ": " + reply.text.take(80)
                                        } catch (e: Exception) {
                                            Strings.t(lang, "settings.testFail") + " " + (e.message ?: e.javaClass.simpleName)
                                        }
                                    }
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color(0xFF06251A))
                        ) { Text(Strings.t(lang, "settings.test"), fontSize = 13.sp) }
                        Spacer(Modifier.width(10.dp))
                        Text(results[id] ?: "", color = TextDim, fontSize = 12.sp)
                    }
                }
            }

            }
            1 -> {
            // The look. Same chat, same data, same send path: only the drawing changes.
            Text(
                if (lang == "ar") "الشكل" else "Look",
                color = TextMain, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.testTag("settings.body.1").padding(top = 14.dp)
            )
            var skinNow by remember { mutableStateOf(com.thomas0maged.relay.ui.skins.Skin.current(ctx)) }
            Row(modifier = Modifier.fillMaxWidth().padding(top = 2.dp)) {
                for ((id, label) in listOf(
                    com.thomas0maged.relay.ui.skins.Skin.CLASSIC to "Classic",
                    com.thomas0maged.relay.ui.skins.Skin.MUSE to "Muse",
                    com.thomas0maged.relay.ui.skins.Skin.LASTCHAT to "LastChat",
                    com.thomas0maged.relay.ui.skins.Skin.MINI to "MiniChat"
                )) {
                    TextButton(onClick = {
                        com.thomas0maged.relay.ui.skins.Skin.set(ctx, id)
                        skinNow = id
                    }) {
                        Text(
                            label,
                            color = if (skinNow == id) Accent else TextDim,
                            fontSize = 13.sp,
                            fontWeight = if (skinNow == id) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                }
            }

            // Arabic dialect: the prompt text comes from the server, the choice is kept on the phone.
            Text(
                if (lang == "ar") "اللهجة اللي أرد بيها" else "The Arabic I answer in",
                color = TextMain, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 14.dp)
            )
            Column(modifier = Modifier.fillMaxWidth().padding(top = 2.dp)) {
                for (row in DIALECTS.chunked(4)) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        for (d in row) {
                            TextButton(onClick = { Prefs.setDialect(ctx, d.id); dialect = d.id }) {
                                Text(
                                    if (lang == "ar") d.ar else d.en,
                                    color = if (dialect == d.id) Accent else TextDim,
                                    fontSize = 13.sp,
                                    fontWeight = if (dialect == d.id) FontWeight.SemiBold else FontWeight.Normal
                                )
                            }
                        }
                    }
                }
            }
            // ---- appearance stays inside التطبيق, so there are exactly three groups ----
            Text(
                if (lang == "ar") "المظهر" else "Appearance",
                color = TextMain, fontSize = 15.sp,
                modifier = Modifier.padding(top = 16.dp, bottom = 2.dp)
            )
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                for ((value, label) in listOf(
                    "light" to (if (lang == "ar") "فاتح" else "Light"),
                    "dark" to (if (lang == "ar") "داكن" else "Dark"),
                    "system" to (if (lang == "ar") "النظام" else "System")
                )) {
                    val on = Prefs.get(ctx, "theme.mode", "dark") == value
                    var tick by remember { mutableStateOf(0) }
                    Text(
                        label,
                        color = if (on) Accent else TextDim,
                        fontSize = 13.sp,
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier
                            .padding(end = 14.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                Prefs.put(ctx, "theme.mode", value)
                                tick++
                            }
                            .padding(horizontal = 8.dp, vertical = 5.dp)
                    )
                }
            }
            Text(
                if (lang == "ar") "الثيم نفسه وثيمات السيرفر في «المزيد» ← المظهر."
                else "The theme and the server themes are in More → Appearance.",
                color = TextDim, fontSize = 11.sp
            )

            // ---- الخطوط: كل عائلة جوه التطبيق، ومفيش حاجة بتتحمل وقت التشغيل ----
            Text(
                if (lang == "ar") "الخطوط" else "Fonts",
                color = TextMain, fontSize = 15.sp,
                modifier = Modifier.padding(top = 16.dp, bottom = 2.dp)
            )
            Text(if (lang == "ar") "الخط العربي" else "Arabic face", color = TextDim, fontSize = 12.sp)
            for (face in ArabicFaces) {
                val on = FontArabic == face.id
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            // The Latin partner follows the Arabic pick unless he has chosen otherwise,
                            // which is what keeps a fresh install looking deliberate.
                            applyFonts(face.id, partnerLatin(face.id), FontSizeStep)
                            Prefs.put(ctx, "font.arabic", face.id)
                            Prefs.put(ctx, "font.latin", partnerLatin(face.id))
                        }
                        .padding(horizontal = 6.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(if (on) "●" else "○", color = if (on) Accent else TextDim, fontSize = 12.sp)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        face.label, fontFamily = face.family,
                        color = if (on) Accent else TextMain, fontSize = 17.sp
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(face.hint, color = TextDim, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    Text("أبجد هوّز", fontFamily = face.family, color = TextDim, fontSize = 15.sp)
                }
            }
            Text(
                if (lang == "ar") "الخط الإنجليزي" else "Latin face",
                color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp)
            )
            for (face in LatinFaces) {
                val on = FontLatin == face.id
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            applyFonts(FontArabic, face.id, FontSizeStep)
                            Prefs.put(ctx, "font.latin", face.id)
                        }
                        .padding(horizontal = 6.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(if (on) "●" else "○", color = if (on) Accent else TextDim, fontSize = 12.sp)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        face.label, fontFamily = face.family,
                        color = if (on) Accent else TextMain, fontSize = 16.sp
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(face.hint, color = TextDim, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    Text("Instinct 1.67", fontFamily = face.family, color = TextDim, fontSize = 14.sp)
                }
            }
            Text(
                if (lang == "ar") "حجم الخط" else "Type size",
                color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp)
            )
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                for ((step, label) in listOf(
                    0 to (if (lang == "ar") "صغير" else "Small"),
                    1 to (if (lang == "ar") "عادي" else "Normal"),
                    2 to (if (lang == "ar") "كبير" else "Large")
                )) {
                    val on = FontSizeStep == step
                    Text(
                        label,
                        color = if (on) Accent else TextDim,
                        fontSize = 13.sp,
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier
                            .padding(end = 12.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                applyFonts(FontArabic, FontLatin, step)
                                Prefs.put(ctx, "font.size", step.toString())
                            }
                            .padding(horizontal = 8.dp, vertical = 5.dp)
                    )
                }
            }
            // The proof that the pair works: one sentence with English inside it, in the face he picked.
            //
            // It used to be drawn once per Arabic face, four copies of the same sentence. The list above
            // already draws every face in its own font, so the four copies compared nothing, and each
            // one was shaped by a different face: a frame of this screen (voice-03-picker, 432dp, 11
            // Dec) showed "GPT-4" in front of the name in one copy and the digits collapsed into
            // "4-1-11" in another. The Latin run is isolated so the sentence keeps its direction
            // whatever face draws it.
            Text(
                if (lang == "ar") "معاينة: سطر عربي فيه إنجليزي" else "Preview: one mixed line",
                color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp)
            )
            val preview = ArabicFaces.firstOrNull { it.latin == FontLatin } ?: ArabicFaces.first()
            Text(
                mixed("شغّلتُ \u2068GPT-4\u2069 على 3 أجهزة، 12 من 20", preview.latin),
                fontFamily = preview.family, color = TextMain, fontSize = 14.sp,
                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
            )

            // ---- الصوت: how his own answers sound, kept inside التطبيق so there are still three groups ----
            Text(
                if (lang == "ar") "الصوت" else "Voice",
                color = TextMain, fontSize = 15.sp,
                modifier = Modifier.padding(top = 16.dp, bottom = 2.dp)
            )
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (lang == "ar") "سرعة القراءة" else "Reading speed",
                    color = TextMain, fontSize = 15.sp, modifier = Modifier.weight(1f)
                )
                for ((value, label) in listOf(
                    "0.85" to (if (lang == "ar") "أبطأ" else "Slower"),
                    "0.98" to (if (lang == "ar") "عادي" else "Normal"),
                    "1.15" to (if (lang == "ar") "أسرع" else "Faster")
                )) {
                    val on = Prefs.get(ctx, "voice.rate", "0.98") == value
                    var tick by remember { mutableStateOf(0) }
                    Text(
                        label,
                        color = if (on) Color(0xFF0A0A0A) else TextDim,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .padding(start = 6.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (on) Accent else Surface2)
                            .clickable {
                                Prefs.put(ctx, "voice.rate", value)
                                com.thomas0maged.relay.voice.Voice.applyRate(ctx)
                                tick++
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
            // Whether every new answer is read out, not only the turn he spoke.
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (lang == "ar") "اسمع الردود" else "Read answers out",
                    color = TextMain, fontSize = 15.sp, modifier = Modifier.weight(1f)
                )
                for ((value, label) in listOf(
                    "1" to (if (lang == "ar") "شغال" else "On"),
                    "0" to (if (lang == "ar") "مقفول" else "Off")
                )) {
                    val on = Prefs.get(ctx, "voice.auto", "0") == value
                    var tick by remember { mutableStateOf(0) }
                    Text(
                        label,
                        color = if (on) Color(0xFF0A0A0A) else TextDim,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .padding(start = 6.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (on) Accent else Surface2)
                            .clickable {
                                Prefs.put(ctx, "voice.auto", value)
                                tick++
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
            // Whether a note ends by itself once the room has been quiet for a while.
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (lang == "ar") "التسجيل يقفل لوحده لما أسكت" else "Stop recording when I go quiet",
                    color = TextMain, fontSize = 15.sp, modifier = Modifier.weight(1f)
                )
                for ((value, label) in listOf(
                    "1" to (if (lang == "ar") "شغال" else "On"),
                    "0" to (if (lang == "ar") "مقفول" else "Off")
                )) {
                    val on = Prefs.get(ctx, "voice.autostop", "1") == value
                    var tick by remember { mutableStateOf(0) }
                    Text(
                        label,
                        color = if (on) Color(0xFF0A0A0A) else TextDim,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .padding(start = 6.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (on) Accent else Surface2)
                            .clickable {
                                Prefs.put(ctx, "voice.autostop", value)
                                tick++
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
            VoicePickerRow(ctx, lang)
            ArabicVoiceRow(ctx, lang)
            // Which ONNX Runtime the app actually loaded. The Java API comes from a jar and the
            // native library from sherpa's AAR (see app/build.gradle.kts), so a wrong merge shows
            // up here as a number instead of as silence at the call.
            val ortVersion = remember {
                try {
                    ai.onnxruntime.OrtEnvironment.getEnvironment().version
                } catch (t: Throwable) {
                    // The native message ("dlopen failed: library libonnxruntime4j_jni.so not found")
                    // was drawn on this screen, wrapped character by character beside the label: a
                    // frame of the settings list carried it for anyone to read. The log keeps the
                    // sentence; the screen says the state.
                    android.util.Log.w("I+", "ONNX Runtime did not load: " + (t.message ?: t.javaClass.simpleName))
                    null
                }
            }
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                Text("ONNX Runtime", color = TextDim, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Text(
                    ortVersion ?: (if (lang == "ar") "مش متحمّل" else "not loaded"),
                    color = TextDim, fontSize = 12.sp
                )
            }
            // The voice that actually speaks: its size, its download, and a way to free the space back.
            val voiceScope = rememberCoroutineScope()
            val ms by com.thomas0maged.relay.voice.Models.state.collectAsStateWithLifecycle()
            for (v in com.thomas0maged.relay.voice.Models.voices) {
                val spec = com.thomas0maged.relay.voice.Models.spec(v.id) ?: continue
                val mine = ms.id == v.id
                val here = com.thomas0maged.relay.voice.Models.unpacked(ctx, spec)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            v.label + " · " + v.mb + " ميجا",
                            color = TextMain, fontSize = 14.sp
                        )
                        val line = when {
                            mine && ms.error != null -> "فشل: " + ms.error
                            mine && !ms.ready -> "بينزل " + (ms.done / 1048576) + " من " +
                                (ms.total / 1048576) + " ميجا · " + ms.percent + "٪"
                            here -> "جاهز · " + v.licence
                            else -> v.note + " · " + v.licence
                        }
                        Text(line, color = TextDim, fontSize = 11.sp)
                        // A bar with no sentence under it is what makes a download feel like a bill.
                        if (mine && !ms.ready && ms.error == null) {
                            Text(
                                if (lang == "ar") "بينزل الصوت العربي — بعد كده الردود هتتقرا من غير نت."
                                else "Downloading the Arabic voice; after this, answers read with no network.",
                                color = TextDim, fontSize = 11.sp
                            )
                        }
                    }
                    when {
                        mine && !ms.ready && ms.error == null -> Text(
                            if (lang == "ar") "…" else "…", color = TextDim, fontSize = 12.sp
                        )
                        here -> Text(
                            if (lang == "ar") "امسح" else "Remove",
                            color = Color(0xFFE5484D), fontSize = 12.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { com.thomas0maged.relay.voice.Models.delete(ctx, spec) }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                        else -> Text(
                            if (lang == "ar") "نزّل" else "Download",
                            color = Color(0xFF0A0A0A), fontSize = 12.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(Accent)
                                .clickable {
                                    voiceScope.launch {
                                        com.thomas0maged.relay.voice.Models.fetch(ctx, spec)
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }
            // التشكيل: a small model that puts the vowels back before the reader sees the words.
            var tashkeelOn by remember { mutableStateOf(Prefs.get(ctx, "voice.tashkeel", "0") == "1") }
            val tSpecs = com.thomas0maged.relay.voice.Models.tashkeelSpecs
            val tReady = tSpecs.isNotEmpty() && tSpecs.all { com.thomas0maged.relay.voice.Models.have(ctx, it) }
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (lang == "ar") "شكّل الرد قبل القراءة" else "Add the vowels before reading",
                    color = TextMain, fontSize = 15.sp, modifier = Modifier.weight(1f)
                )
                for ((value, label) in listOf(
                    "1" to (if (lang == "ar") "شغال" else "On"),
                    "0" to (if (lang == "ar") "مقفول" else "Off")
                )) {
                    val on = tashkeelOn == (value == "1")
                    Text(
                        label,
                        color = if (on) Color(0xFF0A0A0A) else TextDim,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .padding(start = 6.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (on) Accent else Surface2)
                            .clickable {
                                tashkeelOn = value == "1"
                                Prefs.put(ctx, "voice.tashkeel", value)
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (lang == "ar") "موديل التشكيل · ١٠ ميجا" else "Diacritizer model · 10 MB",
                        color = TextMain, fontSize = 14.sp
                    )
                    val tState = if (tSpecs.any { it.id == ms.id }) ms else null
                    val tLine = when {
                        tState?.error != null -> (if (lang == "ar") "فشل: " else "Failed: ") + tState.error
                        tState != null && !tState.ready ->
                            (if (lang == "ar") "بينزل " else "downloading ") + (tState.done / 1048576) + " / " +
                                (tState.total / 1048576) + (if (lang == "ar") " ميجا" else " MB")
                        tReady -> if (lang == "ar") "جاهز · MIT" else "ready · MIT"
                        else -> if (lang == "ar") "بيحط الحركات قبل ما الرد يتقرا" else "puts the vowels back before the reader"
                    }
                    Text(tLine, color = TextDim, fontSize = 11.sp)
                }
                if (tReady) {
                    Text(
                        if (lang == "ar") "امسح" else "Remove",
                        color = Color(0xFFE5484D), fontSize = 12.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                for (spec in tSpecs) com.thomas0maged.relay.voice.Models.delete(ctx, spec)
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                } else {
                    Text(
                        if (lang == "ar") "نزّل" else "Download",
                        color = Color(0xFF0A0A0A), fontSize = 12.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(Accent)
                            .clickable {
                                voiceScope.launch {
                                    com.thomas0maged.relay.voice.Models.fetchAll(ctx, tSpecs)
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
            Text(
                if (lang == "ar") "السرعة والصوت بيسروا على الردود اللي بتتقرا. الصوت السحابي بيتخصم من حصة الشهر، واللي على الجهاز مجاني. لو مفيش صوت عربي على الجهاز، الصوت بييجي من السيرفر."
                else "Speed and voice apply to answers read out. A cloud voice spends the month's characters; the ones on the phone are free. With no Arabic voice on the device, the audio comes from the server.",
                color = TextDim, fontSize = 11.sp
            )

            }
            2 -> {
            Row(
                modifier = Modifier.testTag("settings.body.2").fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (lang == "ar") "التاب الافتراضي" else "Default tab",
                    color = TextMain, fontSize = 15.sp, modifier = Modifier.weight(1f)
                )
                for ((value, label) in listOf(
                    "chat" to (if (lang == "ar") "محادثة" else "Chat"),
                    "task" to (if (lang == "ar") "مهمة" else "Task")
                )) {
                    val on = Prefs.get(ctx, "mode", "chat") == value
                    var tick by remember { mutableStateOf(0) }
                    Text(
                        label,
                        color = if (on) Color(0xFF0A0A0A) else TextDim,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .padding(start = 6.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (on) Accent else Surface2)
                            .clickable {
                                Prefs.put(ctx, "mode", value)
                                tick++
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
            Text(
                if (lang == "ar") "التطبيق بيفتح على التاب ده في المرة الجاية."
                else "The app opens on this tab next time.",
                color = TextDim, fontSize = 11.sp, modifier = Modifier.padding(bottom = 6.dp)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { openNotifSettings(ctx) }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (lang == "ar") "الإشعارات" else "Notifications",
                    color = TextMain, fontSize = 15.sp, modifier = Modifier.weight(1f)
                )
                Text(if (lang == "ar") "إعدادات النظام" else "System settings", color = Accent, fontSize = 12.sp)
            }
            // Whether this phone is actually registered for push, read from the last attempt.
            var pushOk by remember { mutableStateOf(com.thomas0maged.relay.push.Fcm.isRegistered(ctx)) }
            var pushWhy by remember { mutableStateOf(com.thomas0maged.relay.push.Fcm.lastError(ctx)) }
            LaunchedEffect(Unit) {
                kotlinx.coroutines.delay(2500)
                pushOk = com.thomas0maged.relay.push.Fcm.isRegistered(ctx)
                pushWhy = com.thomas0maged.relay.push.Fcm.lastError(ctx)
            }
            Text(
                if (pushOk) (if (lang == "ar") "الإشعارات على التليفون ده: متسجلة ✓" else "Push on this phone: registered")
                else (if (lang == "ar") "الإشعارات على التليفون ده: لسه مش متسجلة" else "Push on this phone: not registered yet"),
                color = if (pushOk) Accent else Color(0xFFE5484D),
                fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp)
            )
            if (!pushOk && pushWhy.isNotBlank()) {
                Text(pushWhy, color = TextDim, fontSize = 11.sp)
            }
            Text(
                if (lang == "ar") "المحادثة محفوظة على التليفون وبتتقرا من غير نت."
                else "The conversation is kept on the phone and reads with no network.",
                color = TextDim, fontSize = 11.sp
            )
            Text(
                if (lang == "ar") "النسخة الاحتياطية في «المزيد» ← نسخة احتياطية ← صدّر كل حاجة."
                else "Backup is in More → Backup → Export everything.",
                color = TextDim, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp)
            )

            if (confirmErase) {
                val names = order.joinToString("، ") { labels[it] ?: it }
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { confirmErase = false },
                    title = {
                        Text(
                            if (lang == "ar") "امسح المفاتيح من الجهاز" else "Erase the keys from this phone",
                            color = Color(0xFFE5484D), fontSize = 16.sp, fontWeight = FontWeight.SemiBold
                        )
                    },
                    text = {
                        Text(
                            text = if (lang == "ar")
                                "هيتمسح: مفاتيح المزوّدين المحفوظة على التليفون (" + names + ").\n\n" +
                                    "مش هيتمسح: المحادثة، المهام، الملفات، ولا أي حاجة على السيرفر. بعد المسح التطبيق مش هيقدر يبعت لمزوّد من دول لحد ما تحط المفتاح تاني."
                            else
                                "Deleted: the provider keys saved on this phone (" + names + ").\n\n" +
                                    "Not deleted: the conversation, tasks, files, or anything on the server. After this the app cannot reach those providers until you put the key back.",
                            color = TextDim, fontSize = 13.sp
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            for (id in order) { vault.delete(id); Prefs.put(ctx, "key." + id, "") }
                            confirmErase = false
                        }) { Text(if (lang == "ar") "امسح" else "Erase", color = Color(0xFFE5484D), fontSize = 13.sp) }
                    },
                    dismissButton = {
                        TextButton(onClick = { confirmErase = false }) {
                            Text(if (lang == "ar") "سيبها" else "Keep them", color = TextDim, fontSize = 13.sp)
                        }
                    },
                    containerColor = SurfaceCol
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 22.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { confirmErase = true }
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (lang == "ar") "امسح المفاتيح من الجهاز" else "Erase the keys from this phone",
                    color = Color(0xFFE5484D), fontSize = 15.sp, fontWeight = FontWeight.SemiBold
                )
            }

            }
        }
        }

        // The one row that ends everything, alone at the bottom of the screen and outside the
        // list: nothing scrolls past it, no setting sits beside it, and it is in every tab. It used
        // to be the last row inside the scroll, 6dp under «امسح المفاتيح من الجهاز»: two red rows
        // stacked in the middle of a list, which is exactly what a danger row must not be.
        Spacer(Modifier.fillMaxWidth().height(1.dp).background(Surface2))
        // Not «تسجيل خروج»: the relay token lives in the APK, so there is nothing to sign out of.
        // This locks the app and keeps every message. Named for what it does.
        Row(
            modifier = Modifier
                .testTag("settings.lock")
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .clip(RoundedCornerShape(14.dp))
                .clickable { onLock() }
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    if (lang == "ar") "قفل التطبيق" else "Lock the app",
                    color = Color(0xFFE5484D), fontSize = 15.sp, fontWeight = FontWeight.SemiBold
                )
                Text(
                    if (lang == "ar") "بيمسح الـPIN ويفتح على شاشة القفل. رسايلك وإعداداتك زي ما هي."
                    else "Clears the PIN and opens on the lock screen. Your messages and settings stay.",
                    color = TextDim, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
    }
}


@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = TextMain,
    unfocusedTextColor = TextMain,
    focusedBorderColor = Accent,
    unfocusedBorderColor = BubbleIn,
    focusedContainerColor = SurfaceCol,
    unfocusedContainerColor = SurfaceCol,
    cursorColor = Accent
)

/** "@cf/meta/llama-3.1-8b-instruct" -> "Llama 3.1 8b Instruct": the same model, in words. */
private fun prettyModel(id: String): String {
    val s = id.trim().removePrefix("@cf/meta/")
    if (s.isEmpty()) return ""
    return s.split('-', '_', '/').filter { it.isNotBlank() }
        .joinToString(" ") { w -> if (w.length <= 2) w.uppercase() else w.replaceFirstChar { it.uppercase() } }
}

/**
 * The Arabic voices the phone itself offers. The row only appears when there is a real choice,
 * because on a phone with one Arabic voice the engine's own pick is already the right answer.
 */
@Composable
private fun ArabicVoiceRow(ctx: android.content.Context, lang: String) {
    var names by remember { mutableStateOf(listOf<String>()) }
    var picked by remember { mutableStateOf(Prefs.get(ctx, "voice.name", "")) }
    androidx.compose.runtime.DisposableEffect(Unit) {
        var engine: android.speech.tts.TextToSpeech? = null
        engine = android.speech.tts.TextToSpeech(ctx.applicationContext) { status ->
            if (status == android.speech.tts.TextToSpeech.SUCCESS) {
                val e = engine ?: return@TextToSpeech
                names = try {
                    (e.voices ?: emptySet())
                        .filter { it.locale.language == "ar" }
                        .map { it.name }
                        .sorted()
                } catch (ex: Exception) {
                    emptyList()
                }
            }
        }
        onDispose {
            try {
                engine?.shutdown()
            } catch (ex: Exception) {
            }
        }
    }
    if (names.size < 2) return
    Text(
        if (lang == "ar") "الصوت العربي" else "Arabic voice",
        color = TextMain, fontSize = 15.sp, modifier = Modifier.padding(top = 10.dp)
    )
    Column(modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
        for ((value, label) in listOf("" to (if (lang == "ar") "تلقائي" else "Automatic")) + names.map { it to it }) {
            val on = picked == value
            Text(
                label,
                color = if (on) Accent else TextDim,
                fontSize = 12.sp,
                fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (on) Surface2 else Color.Transparent)
                    .clickable {
                        picked = value
                        Prefs.put(ctx, "voice.name", value)
                        com.thomas0maged.relay.voice.Voice.applyVoice(ctx)
                    }
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            )
        }
    }
}

/**
 * Which voice reads the answer, and what each one costs. The cloud count is this phone's own
 * count, not the plan's, so the line says "estimate": it is what left here this month.
 */
@Composable
private fun VoicePickerRow(ctx: android.content.Context, lang: String) {
    var picked by remember {
        mutableStateOf(Prefs.get(ctx, "voice.pick", com.thomas0maged.relay.voice.Choices.DEFAULT_ID))
    }
    var tick by remember { mutableStateOf(0) }
    val leftChars = remember(tick) { com.thomas0maged.relay.voice.CloudCount.left(ctx) }
    Column(modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Text(
            if (lang == "ar") "الصوت اللي بيقرا" else "The voice that reads",
            color = TextMain, fontSize = 15.sp, modifier = Modifier.padding(bottom = 2.dp)
        )
        for (c in com.thomas0maged.relay.voice.Choices.all) {
            val on = c.id == picked
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (on) Surface2 else Color.Transparent)
                    .clickable {
                        Prefs.put(ctx, "voice.pick", c.id)
                        picked = c.id
                        tick++
                    }
                    .padding(horizontal = 10.dp, vertical = 7.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (on) "●" else "○", color = if (on) Accent else TextDim, fontSize = 13.sp)
                    Text(
                        c.label,
                        color = if (on) Accent else TextMain,
                        fontSize = 14.sp,
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.padding(start = 8.dp).weight(1f)
                    )
                }
                Text(c.note, color = TextDim, fontSize = 11.sp, modifier = Modifier.padding(start = 22.dp))
                Text(
                    com.thomas0maged.relay.voice.Choices.costLine(c.kind, leftChars, lang),
                    color = TextDim, fontSize = 11.sp, modifier = Modifier.padding(start = 22.dp)
                )
            }
        }
        val why = Prefs.get(ctx, "voice.cloud.why", "")
        if (why.isNotBlank()) Text(
            (if (lang == "ar") "آخر مرة السحابة مردّتش: " else "Last cloud failure: ") + why,
            color = TextDim, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp)
        )
    }
}
