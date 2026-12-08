pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.PREFER_SETTINGS)
    // piper-phonemize is not on Maven Central: sherpa-onnx's Arabic interface pulls it from
    // JitPack, built from the piper-phonemize tag itself.
    repositories { google(); mavenCentral(); maven("https://jitpack.io") }
}
rootProject.name = "InstinctPlus"
include(":app")
