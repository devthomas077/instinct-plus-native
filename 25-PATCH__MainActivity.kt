package com.thomas0maged.relay

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thomas0maged.relay.ui.Accent
import com.thomas0maged.relay.ui.Bg
import com.thomas0maged.relay.ui.Danger
import com.thomas0maged.relay.ui.TextDim
import com.thomas0maged.relay.data.Graph
import com.thomas0maged.relay.data.Pin
import com.thomas0maged.relay.data.Prefs
import com.thomas0maged.relay.ui.ChatScreen
import com.thomas0maged.relay.ui.PinScreen
import com.thomas0maged.relay.ui.RelayTheme
import com.thomas0maged.relay.ui.WebShell
import com.thomas0maged.relay.ui.THEME_OLED
import com.thomas0maged.relay.ui.applyTheme

class MainActivity : ComponentActivity() {
    private var deviceUnlocked by mutableStateOf(false)
    private var lockNote by mutableStateOf("")
    /**
     * What another app shared, while the share sheet is open. Null is the normal state: the app
     * shows the chat. Set by [readIntent] and cleared when the sheet sends or is closed.
     */
    private var shareOpen by mutableStateOf<com.thomas0maged.relay.share.ShareIn?>(null)
    /** The last payload handed in, so a share delivered twice does not open two sheets. */
    private var lastShareKey = ""
    private var lastShareAt = 0L

    private val credLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == RESULT_OK) {
            deviceUnlocked = true
            lockNote = ""
        } else {
            lockNote = "القفل مفتحش"
        }
    }

    /** Real system lock: fingerprint or pattern, whichever the phone has. */
    private fun askDeviceLock() {
        val km = getSystemService(android.app.KeyguardManager::class.java)
        val i = km?.createConfirmDeviceCredentialIntent("Instinct+", "افتح بقفل الجهاز")
        if (i == null) {
            lockNote = "التليفون مفيهوش قفل شاشة — فعّل بصمة أو نمط من إعدادات أندرويد"
        } else {
            lockNote = ""
            credLauncher.launch(i)
        }
    }
    private var wantVoice by mutableStateOf(false)

    /** The row a tapped notification is about; the chat scrolls to it once and clears it. */
    private var pendingMessage by mutableStateOf<String?>(null)

    /**
     * Anything shared from another app opens the share sheet, with what was shared already in it
     * and nothing sent. The voice shortcut starts recording, and a tapped notification opens the
     * message it was about.
     */
    private fun readIntent(intent: Intent?) {
        if (intent == null) return
        val shared = com.thomas0maged.relay.share.ShareInReader.read(this, intent)
        if (shared != null) {
            val key = shared.text + "|" + shared.items.joinToString(",") { it.toString() }
            val now = System.currentTimeMillis()
            // The app is already open when a share arrives, so the same payload can be delivered
            // twice. One sheet, not two.
            if (key != lastShareKey || now - lastShareAt > 5000) {
                lastShareKey = key
                lastShareAt = now
                shareOpen = shared
            }
        }
        if (intent.action == "com.thomas0maged.relay.VOICE") wantVoice = true
        // Tapping the push opens the chat on the message it was about.
        val openedMessage = intent.getStringExtra("message_id")
        if (!openedMessage.isNullOrBlank()) pendingMessage = openedMessage
        // A topic handed in with the launch (a shortcut, a link) waits for the court to open.
        val courtTopic = intent.getStringExtra("court_topic")
        if (!courtTopic.isNullOrBlank()) {
            com.thomas0maged.relay.data.Prefs.put(this, "court.topic", courtTopic)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readIntent(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val repo = Graph.repo(this)
        readIntent(intent)
        applyTheme(Prefs.get(this, "theme", THEME_OLED))
        // The notification permission is asked from the chat, behind an explanation
        // sheet that says what it is for. No silent system dialog on first open.
        com.thomas0maged.relay.push.Fcm.start(this)
        setContent {
            RelayTheme {
                // After «قفل التطبيق» the PIN is gone on purpose: the flag is what keeps the
                // app on the lock screen until he makes a new one.
                var unlocked by remember {
                    mutableStateOf(!Pin.has(this) && Prefs.get(this, "signedOut", "0") != "1")
                }
                // WebView shell is kept in the code but unreachable: Thomas asked for everything native.
                var shellMode by remember { mutableStateOf(false) }
                // With no link every screen would open onto a chat that cannot load, so the app asks
                // for it once, before anything else, and only the save that passes a real call lets go.
                var linkSet by remember { mutableStateOf(com.thomas0maged.relay.data.RelayLink.isSet(this)) }
                if (!unlocked) {
                    PinScreen(lang = Prefs.lang(this), onDone = {
                        unlocked = true
                        // The unlock is this app's sign-in: the token is registered again here,
                        // not only once at cold start, so a failed first try heals without a restart.
                        com.thomas0maged.relay.push.Fcm.start(this)
                    })
                } else if (Prefs.get(this, "lock.device", "0") == "1" && !deviceUnlocked) {
                    Column(
                        modifier = Modifier.fillMaxSize().background(Bg).padding(28.dp),
                        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
                    ) {
                        Text("Instinct+", color = Accent, fontSize = 24.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                        Text("مقفول بقفل الجهاز", color = TextDim, fontSize = 13.sp)
                        if (lockNote.isNotBlank()) {
                            Text(lockNote, color = Danger, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                        }
                        TextButton(onClick = { askDeviceLock() }) { Text("افتح", color = Accent) }
                    }
                } else if (!linkSet) {
                    com.thomas0maged.relay.ui.LinkScreen(onReady = { linkSet = true })
                } else if (shareOpen != null) {
                    // A share is a detour, not a send: the sheet holds it until he taps send.
                    com.thomas0maged.relay.ui.ShareScreen(
                        repo = repo,
                        share = shareOpen!!,
                        lang = Prefs.lang(this),
                        onClose = { shareOpen = null },
                        onSent = { shareOpen = null }
                    )
                } else if (shellMode) {
                    WebShell(url = BuildConfig.RELAY_BASE, onExit = { shellMode = false })
                } else {
                    val vm: ChatViewModel = viewModel(factory = ChatViewModel.factory(repo, this))
                    // The skin is read here, not inside the chat: a look that breaks can be left
                    // behind from settings without touching the messages underneath it.
                    var skin by remember { mutableStateOf(com.thomas0maged.relay.ui.skins.Skin.current(this)) }
                    var museSettings by remember { mutableStateOf(false) }
                    if (skin != com.thomas0maged.relay.ui.skins.Skin.CLASSIC) {
                        if (museSettings) {
                            com.thomas0maged.relay.ui.SettingsScreen(
                                lang = Prefs.lang(this),
                                onBack = {
                                    museSettings = false
                                    skin = com.thomas0maged.relay.ui.skins.Skin.current(this)
                                }
                            )
                        } else {
                            when (skin) {
                                com.thomas0maged.relay.ui.skins.Skin.LASTCHAT ->
                                    com.thomas0maged.relay.ui.skins.LastChatSkinScreen(
                                        vm = vm,
                                        onSettings = { museSettings = true }
                                    )
                                com.thomas0maged.relay.ui.skins.Skin.MINI ->
                                    com.thomas0maged.relay.ui.skins.MiniChatSkinScreen(
                                        vm = vm,
                                        onSettings = { museSettings = true }
                                    )
                                else ->
                                    com.thomas0maged.relay.ui.skins.MuseChatScreen(
                                        vm = vm,
                                        onSettings = { museSettings = true }
                                    )
                            }
                        }
                        return@RelayTheme
                    }
                    ChatScreen(
                        vm = vm,
                        autoVoice = wantVoice,
                        onVoiceConsumed = { wantVoice = false },
                        focusMessageId = pendingMessage,
                        onFocusConsumed = { pendingMessage = null }
                    )
                }
            }
        }
    }

}
