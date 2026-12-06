# Instinct+ native (com.thomas0maged.relay) - build and verify

Source: ~/relay-native (Kotlin + Jetpack Compose, no WebView). Route token is one
BuildConfig constant in app/build.gradle.kts (RELAY_BASE). Never print it or put it in logs.

## Toolchain (this sandbox, already installed)
- JDK 17:      ~/tools/jdk17
- Android SDK: ~/tools/android-sdk  (platform 35, build-tools 35.0.0, platform-tools)
- Gradle:      ~/tools/gradle/gradle-8.11.1/bin/gradle
- AGP 8.9.1, Kotlin 2.0.21, Compose BOM 2024.10.01, minSdk 24, targetSdk/compileSdk 35.

## Signing key (vault, one-time restore per sandbox)
1. tools vault write-file --name 'Relay Android signing keystore (base64 of relay.keystore)' --key password --return-channel whatsapp --json
   tools vault write-file --name 'Relay Android signing key password (store+key password, alias relay)' --key password --return-channel whatsapp --json
   (a sandbox_not_allowed error returns an approval_url; the user taps it, then retry)
2. The files land in the workspace box under ~/.vault/<item>/password.
   base64 -d "$(ls -d ~/.vault/relay-android-signing-keystore-*/password)" > ~/relay.keystore
3. printf 'relayStoreFile=%s\nrelayStorePassword=%s\n' "$HOME/relay.keystore" "$(cat "$(ls -d ~/.vault/relay-android-signing-key-password-*/password)")" > ~/.gradle/gradle.properties
4. Must print: SHA256 FF:17:2F:73:57:C5:AD:1A:83:7B:76:57:4D:61:8E:3E:74:21:8E:D6:54:18:48:78:93:C2:B9:65:AD:C8:F7:BC
   ~/tools/jdk17/bin/keytool -list -v -keystore ~/relay.keystore -storepass "$(...)" -alias relay

## Build
    export JAVA_HOME=$HOME/tools/jdk17 ANDROID_HOME=$HOME/tools/android-sdk ANDROID_SDK_ROOT=$HOME/tools/android-sdk
    cd ~/relay-native && ~/tools/gradle/gradle-8.11.1/bin/gradle assembleRelease --console=plain
    # APK: app/build/outputs/apk/release/app-release.apk  (versionCode 2, must be >= 2 to upgrade in place)

## Static verification that is already known to pass (v1.1.0)
apksigner verify --print-certs (v2+v3, cert SHA-256 above) | zipalign -c 4 |
aapt2 dump badging (package, versionCode 2, label Instinct+, launchable MainActivity) |
apkanalyzer dex packages (MainActivity, ChatViewModel, Repo, RelayApi, MessageStore, ChatScreenKt present) |
strings on classes*.dex contains exactly one relay URL with the lowercase-d token.

## What static checks cannot prove
Launch, Compose render, SQLite open, network from the app process, RTL, API-level crashes.
Only a device or emulator shows those.

## Firebase Test Lab - state and blocker
- Cloud browser: console.firebase.google.com is signed in as Thomas (devthomas077).
- BLOCKER: that account is at its Google project limit ("You've reached the project limit for
  your account"), so Create project refuses. No Firebase project exists yet. Do not delete
  projects (destructive, the user's call) and do not create one under another of his accounts
  without his word.
- Robo script draft for the send step is at docs/robo-send.json; confirm the schema against
  https://firebase.google.com/docs/test-lab/robo-ux-test#robo_script_json before use.

## App design notes (why it is shaped this way)
- Store first: SQLiteOpenHelper "relay.db", messages table; the list renders from the store, then
  refreshes api/messages every 4s while open. Offline = stored list plus "Offline" line.
- Outbox: row inserted state=queued, claimed (state=sending) before the HTTP call, deleted when the
  server returns an id. A queue pass runs only on app start, on the connectivity callback, or on a
  tap - never on a timer. attempts capped at 5. Rows left claimed by a killed process are requeued
  once at start; a queued row whose body+time already exists on the server is dropped.
- Language: Prefs.lang() follows the phone locale until the user taps the header switch; RTL is a
  LocalLayoutDirection override. Message text is never translated.

## State at 2026-12-06 00:48 (Cairo)
- APK vc3 / 1.2.0 built, signed (CN=Relay, sha256 ff:17:2f:...:bc), 15 unit tests pass.
  /downloads/InstinctPlus-1.2.0-vc3.apk  sha256 7e8582b56f0afe17e5ccbcbf1c272711b2bcfd10e20f8ac5910b8d16883ae0b7
  /downloads/InstinctPlus-1.2.0-vc3.zip  (same file zipped, for WhatsApp)
- Google/Firebase route closed: Google refused signup at phone verification ("device used too many times").
  No Google account, no Firebase project, no FCM. Push = WebSocket only.
- Pending work, in order:
  1. MainActivity must read the "message_id" extra that Notify already puts on the tap intent
     (and onNewIntent for SINGLE_TOP), pass it to ChatScreen, and scroll the list to that message.
     Today the notification opens the conversation but does not jump to the message.
  2. Rebuild, re-hash, re-zip, re-report after that change.
  3. Worker WebSocket endpoint still must be deployed by the sprint agent:
     wss://relay.thomas0maged.workers.dev/r/<token>/ws, frame {"type":"message","message":<api/messages row>}.
  4. Real-screen proof still missing: no emulator/device here.
