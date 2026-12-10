plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// The Google Services plugin needs a client for THIS applicationId in google-services.json, and it
// fails the build when there is none. -PnoFirebase=1 builds the app without push instead of failing,
// for a package that has no Firebase client yet.
if ((project.findProperty("noFirebase") as String?) != "1") {
    apply(plugin = "com.google.gms.google-services")
}

val ksPath: String = (project.findProperty("relayStoreFile") as String?) ?: System.getenv("RELAY_STORE_FILE") ?: ""
val ksPass: String = (project.findProperty("relayStorePassword") as String?) ?: System.getenv("RELAY_STORE_PASSWORD") ?: ""

android {
    namespace = "com.thomas0maged.relay"
    compileSdk = 35

    defaultConfig {
        // A parallel build ships beside the installed app under the preview package.
        applicationId = (project.findProperty("appId") as String?) ?: "com.thomas0maged.relay"
        minSdk = 24
        // sherpa-onnx ships every ABI. The walk needs x86_64 for the emulator; his phone is a
        // Galaxy A23 and runs arm64-v8a. Without a filter the APK carried ~130 MB of unused
        // native code, so the delivery build passes -PabiFilter=arm64-v8a and ships one ABI.
        ndk {
            val one = (project.findProperty("abiFilter") as String?)?.trim().orEmpty()
            abiFilters += if (one.isEmpty()) listOf("arm64-v8a", "x86_64") else listOf(one)
        }
        targetSdk = 35
        versionCode = 112
        versionName = "1.67.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "GEMINI_KEY", "\"" + ((project.findProperty("geminiKey") as String?) ?: "") + "\"")
        buildConfigField("String", "GROQ_KEY", "\"" + ((project.findProperty("groqKey") as String?) ?: "") + "\"")
        buildConfigField("String", "CF_ACCOUNT", "\"" + ((project.findProperty("cfAccount") as String?) ?: "") + "\"")
        buildConfigField("String", "CF_TOKEN", "\"" + ((project.findProperty("cfToken") as String?) ?: "") + "\"")
        // No page token is stored in this repository, in any branch or any commit. The build
        // passes -PrelayBase (a bare token or a full URL) or sets RELAY_BASE in the environment;
        // the value comes from wherever the build runs, an Actions secret or the vault for a
        // hand-built delivery APK. Without it the app has no relay to talk to, and it says so.
        val relayProp = (project.findProperty("relayBase") as String?) ?: System.getenv("RELAY_BASE")
        val relayBase = when {
            relayProp.isNullOrBlank() -> ""
            // A bare token is what the walk build passes; a full URL is taken as it comes.
            relayProp.startsWith("http") -> relayProp
            else -> "https://relay.thomas0maged.workers.dev/r/" + relayProp + "/"
        }
        buildConfigField("String", "RELAY_BASE", "\"$relayBase\"")
        // The worker's origin is not a secret: it is in every link he has ever been sent. Only the
        // page token under /r/ and the bridge token under /b/ are, and neither is stored here.
        buildConfigField("String", "RELAY_ORIGIN", "\"https://relay.thomas0maged.workers.dev\"")
        // The bridge route /b/<token>/ is the one the archive and the device token live under.
        // It comes from -PbridgeToken or BRIDGE_TOKEN in the environment, like the page token.
        val bridgeToken = ((project.findProperty("bridgeToken") as String?)
            ?: System.getenv("BRIDGE_TOKEN")).orEmpty()
        buildConfigField("String", "BRIDGE_TOKEN", "\"" + bridgeToken + "\"")
    }

    signingConfigs {
        create("relay") {
            if (ksPath.isNotEmpty()) {
                storeFile = file(ksPath)
                storePassword = ksPass
                keyAlias = "relay"
                keyPassword = ksPass
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (ksPath.isNotEmpty()) signingConfigs.getByName("relay") else null
        }
    }

    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    testOptions { unitTests { isIncludeAndroidResources = true } }
    // CI runs the walk against the release build; locally it stays debug.
    testBuildType = (project.findProperty("ciTestBuild") as String?) ?: "debug"
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    // The المقر has to open top-level in a browser that has his session: its link answers
    // x-frame-options: DENY and frame-ancestors 'none', so an embedded WebView cannot show it.
    implementation("androidx.browser:browser:1.8.0")
    // The native المقر: Filament through SceneView. 2.3.0 is the newest release built against this
    // project's Kotlin (2.0.21) and Compose (1.7.x); 2.3.1 and later need Kotlin 2.2+ metadata and
    // 3.x/4.x need Compose 2026.x, which would mean moving the whole toolchain to draw boxes.
    implementation("io.github.sceneview:sceneview:2.3.0")
    // Lint refuses the ActivityResult APIs on an old fragment; this pins a current one.
    implementation("androidx.fragment:fragment:1.8.5")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.duktape:duktape-android:1.4.0")
    // --- wave one of the vendored open source (audit copies in third_party/, see docs/THIRD-PARTY.md) ---
    implementation("com.aallam.openai:openai-client:4.2.0")
    implementation("com.mikepenz:multiplatform-markdown-renderer:0.34.0")
    implementation("com.mikepenz:multiplatform-markdown-renderer-m3:0.34.0")
    implementation("app.cash.sqldelight:runtime:2.1.0")
    implementation("app.cash.sqldelight:android-driver:2.1.0")
    implementation("com.halilibo.compose-richtext:richtext-commonmark:1.0.0-alpha02")
    // On-device speech, 2.0.3, the version the voice engine was written against. 2.0.x dropped
    // espeak-ng, which is why piper-phonemize below carries its own copy: the Arabic front end
    // is the phonemizer, not the engine. implementation, not compileOnly, now that the voice
    // calls it: compileOnly left the natives out of the APK, which would have been a
    // NoClassDefFoundError the first time he pressed play. The AAR carries every ABI;
    // abiFilters above keeps only arm64-v8a and x86_64.
    implementation(files("libs/sherpa-onnx-2.0.3.aar"))
    // The Arabic front end the voice needs to turn text into phonemes. Not on Maven Central.
    implementation("com.github.csukuangfj.piper-phonemize:piper-phonemize:v1.6.1")
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-messaging")
    // The diacritizer and the silence gate run ONNX models on the phone; Tashkeel.kt and
    // Vad.kt import ai.onnxruntime. The classes come from this jar alone, not from the
    // onnxruntime-android AAR: that AAR also carries lib/arm64-v8a/libonnxruntime.so, and
    // sherpa-onnx-2.0.3.aar (below) already ships the same path with its own 1.28.2, which
    // is the build sherpa was compiled against. Two copies of one .so cannot be merged, and
    // picking either one silently is how a runtime ends up wrong at the call instead of at
    // the build. So: Java API 1.28.0 from this jar, native 1.28.2 from sherpa.
    implementation(files("libs/onnxruntime-java-1.28.0.jar"))
    // Crashlytics and Performance are held back: they broke the provider unit tests on the
    // release classpath. They come back once the APK is out and the cause is fixed.
    // Leaks are caught in debug, before they become a slow app.
    // LeakCanary is debug-only and was the one dependency that failed a build from a registry rate
    // limit (Maven Central 429), not from our code. The app is delivered as a debug-type build, so a
    // dependency that can stop the build and cannot ship is not worth carrying.
    // debugImplementation("com.squareup.leakcanary:leakcanary-android:2.14")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.13")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("org.json:json:20240303")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:core:1.6.1")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
}


