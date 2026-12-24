import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

// Release-Signatur (0.10.0): Schlüssel liegt NICHT im Repository. Angaben aus keystore.properties im Projektordner
// (storeFile, storePassword, keyAlias, keyPassword; Datei ist in .gitignore) oder aus den Umgebungsvariablen
// FP_KEYSTORE, FP_KEYSTORE_PASSWORD, FP_KEY_ALIAS, FP_KEY_PASSWORD. Ohne Angaben wird die Release-APK nicht signiert.
val signingProps = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.isFile }?.inputStream()?.use { load(it) }
}
fun signingValue(key: String, env: String): String? = signingProps.getProperty(key) ?: System.getenv(env)

android {
    namespace = "de.reuschlerit.familyplaner"
    compileSdk = 35

    defaultConfig {
        applicationId = "de.reuschlerit.familyplaner"
        minSdk = 26
        targetSdk = 35
        versionCode = 75
        versionName = "0.19.11"
        // Nur echte Handy-Prozessoren (hält die APK trotz WebRTC/MapLibre kleiner)
        // (-Pfp.allAbis baut zusätzlich x86_64, z. B. für den Emulator)
        ndk { abiFilters += if (project.hasProperty("fp.allAbis")) listOf("arm64-v8a", "armeabi-v7a", "x86_64") else listOf("arm64-v8a", "armeabi-v7a") }
    }

    val releaseStore = signingValue("storeFile", "FP_KEYSTORE")?.let { rootProject.file(it) }?.takeIf { it.isFile }
    signingConfigs {
        if (releaseStore != null) create("release") {
            storeFile = releaseStore
            storePassword = signingValue("storePassword", "FP_KEYSTORE_PASSWORD")
            keyAlias = signingValue("keyAlias", "FP_KEY_ALIAS") ?: "familyplaner"
            keyPassword = signingValue("keyPassword", "FP_KEY_PASSWORD") ?: signingValue("storePassword", "FP_KEYSTORE_PASSWORD")
        }
    }

    buildTypes {
        release {
            if (releaseStore != null) signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        debug {
            applicationIdSuffix = ".debug"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
        // 0.16.4: FlowRow (Knopfreihen umbrechen statt seitlich scrollen)
        freeCompilerArgs += "-opt-in=androidx.compose.foundation.layout.ExperimentalLayoutApi"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "/META-INF/INDEX.LIST", "/META-INF/io.netty.versions.properties")
    }
}

dependencies {
    implementation(project(":shared"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.navigation.compose)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.hilt.navigation.compose)
    implementation(libs.hilt.work)
    ksp(libs.hilt.androidx.compiler)

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    implementation(libs.work.runtime)
    implementation(libs.biometric)
    implementation(libs.glance.appwidget)
    implementation(libs.glance.material3)
    implementation(libs.security.crypto)

    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.ktor.client.websockets)
    implementation(libs.ktor.serialization.json)

    implementation(libs.coil.compose)
    implementation(libs.media3.transformer)
    implementation(libs.media3.effect)
    implementation(libs.media3.common)
    implementation(libs.coil.gif)
    implementation(libs.emoji.picker)
    implementation(libs.maplibre)
    implementation(libs.webrtc)

    implementation(libs.zxing.core)
    implementation(libs.zxing.embedded)
    implementation(libs.mlkit.text)
    // Barcode-Scanner der Play-Dienste (0.10.0): eigene Kameraansicht, keine Kamera-Berechtigung nötig
    implementation(libs.code.scanner)

    testImplementation(libs.junit)
}
