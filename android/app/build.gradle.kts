plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val preview = providers.gradleProperty("ochaPreview").isPresent
val signingDir = System.getenv("OCHA_SIGNING_DIR")?.let { file(it) }
require(!preview || signingDir == null) { "Preview builds use a development signature" }

android {
    namespace = "dev.ocha"
    compileSdk = 36
    ndkVersion = "28.2.13676358"

    defaultConfig {
        applicationId = if (preview) "dev.ocha.preview" else "dev.ocha"
        manifestPlaceholders["ochaLabel"] = if (preview) "Ocha 预览" else "Ocha Chan"
        minSdk = 34
        targetSdk = 35
        versionCode = 10010
        versionName = "2.0.0"
        if (preview) versionNameSuffix = "-preview"
        buildConfigField("boolean", "IS_PREVIEW", preview.toString())
        ndk {
            abiFilters.clear()
            abiFilters.add("arm64-v8a")
        }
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

    buildFeatures {
        compose = true
        buildConfig = true
    }

    signingConfigs.create("ochaRelease") {
        storeFile = signingDir?.resolve("android.p12") ?: file("../../build/debug.p12")
        storePassword = signingDir?.resolve("android.pass")?.readText()?.trim() ?: "android"
        keyAlias = if (signingDir != null) "ocha" else "debug"
        keyPassword = storePassword
    }

    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("ochaRelease")
        }
        getByName("release") {
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfig = signingConfigs.getByName("ochaRelease")
        }
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }

    androidResources {
        noCompress += listOf("zip", "wav")
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.02.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation("androidx.fragment:fragment:1.7.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("io.github.feice11:mochi-compose:0.7.0")
    implementation("io.github.feice11:mochi-ios:0.7.0")
    implementation("io.github.feice11:mochi-icons:0.7.0")
}
