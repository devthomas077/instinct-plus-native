plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.gms.google-services")
    id("com.google.firebase.crashlytics")
    id("com.google.firebase.firebase-perf")
}

val ksPath: String = (project.findProperty("relayStoreFile") as String?) ?: System.getenv("RELAY_STORE_FILE") ?: ""
val ksPass: String = (project.findProperty("relayStorePassword") as String?) ?: System.getenv("RELAY_STORE_PASSWORD") ?: ""

android {
    namespace = "com.thomas0maged.relay"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.thomas0maged.relay"
        minSdk = 24
        targetSdk = 35
        versionCode = 60
        versionName = "1.59.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "GEMINI_KEY", "\"" + ((project.findProperty("geminiKey") as String?) ?: "") + "\"")
        buildConfigField("String", "GROQ_KEY", "\"" + ((project.findProperty("groqKey") as String?) ?: "") + "\"")
        buildConfigField("String", "CF_ACCOUNT", "\"" + ((project.findProperty("cfAccount") as String?) ?: "") + "\"")
        buildConfigField("String", "CF_TOKEN", "\"" + ((project.findProperty("cfToken") as String?) ?: "") + "\"")
        buildConfigField("String", "RELAY_BASE", "\"https://relay.thomas0maged.workers.dev/r/REDACTED_RELAY_TOKEN/\"")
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
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-messaging")
    // Crashes and slow screens reach main without Thomas having to report them.
    implementation("com.google.firebase:firebase-crashlytics")
    implementation("com.google.firebase:firebase-perf")
    // Leaks are caught in debug, before they become a slow app.
    debugImplementation("com.squareup.leakcanary:leakcanary-android:2.14")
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


