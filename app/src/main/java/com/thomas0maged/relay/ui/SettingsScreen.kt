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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thomas0maged.relay.ai.BrainFactory
import com.thomas0maged.relay.ai.Turn
import com.thomas0maged.relay.data.Prefs
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(lang: String, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val results = remember { mutableStateMapOf<String, String>() }
    var order by remember { mutableStateOf(BrainFactory.order(ctx)) }
    val labels = BrainFactory.labels()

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
            Text(Strings.t(lang, "settings"), color = TextMain, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        }
        Text(Strings.t(lang, "settings.note"), color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))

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
                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it; Prefs.put(ctx, "model." + id, it) },
                    label = { Text(Strings.t(lang, "settings.model"), color = TextDim, fontSize = 12.sp) },
                    singleLine = false,
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    colors = fieldColors()
                )

                var key by remember { mutableStateOf("") }
                val hasKey = BrainFactory.hasKey(ctx, id)
                OutlinedTextField(
                    value = key,
                    onValueChange = { key = it; Prefs.put(ctx, "key." + id, it) },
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
