plugins {
    id("com.android.application")
    id("dev.flutter.flutter-gradle-plugin")
}
val preview = providers.gradleProperty("ochaPreview").isPresent
val signingDir = System.getenv("OCHA_SIGNING_DIR")?.let { file(it) }
require(!preview || signingDir == null) { "Preview builds use a development signature" }

android {
    namespace = "dev.ocha"
    compileSdk = flutter.compileSdkVersion
    ndkVersion = "28.2.13676358"
    defaultConfig {
        applicationId = if (preview) "dev.ocha.preview" else "dev.ocha"
        manifestPlaceholders["ochaLabel"] = if (preview) "Ocha 预览" else "Ocha Chan"
        minSdk = 34
        targetSdk = 35
        versionCode = flutter.versionCode
        versionName = flutter.versionName
        if (preview) versionNameSuffix = "-preview"
        ndk { abiFilters.clear(); abiFilters.add("arm64-v8a") }
    }
    sourceSets["main"].apply {
        jniLibs.srcDir("../../build/host_libs")
        val builtinBundle = file("../../build/builtin_plugins")
        if (builtinBundle.resolve("builtin_plugins.zip").isFile) {
            assets.srcDir(builtinBundle)
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    signingConfigs.create("ochaRelease") {
        storeFile = signingDir?.resolve("android.p12") ?: file("../../build/debug.p12")
        storePassword = signingDir?.resolve("android.pass")?.readText()?.trim() ?: "android"
        keyAlias = if (signingDir != null) "ocha" else "debug"
        keyPassword = storePassword
    }
    buildTypes.getByName("release") {
        isMinifyEnabled = false
        isShrinkResources = false
        signingConfig = signingConfigs.getByName("ochaRelease")
    }
    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }
    androidResources {
        noCompress += "zip"
    }
}
dependencies {
    implementation("androidx.fragment:fragment:1.7.1")
}
flutter { source = "../.." }
