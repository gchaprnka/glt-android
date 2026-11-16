/**
 * Wear OS app: GLT over the sky, plus a watch-face complication.
 * Same applicationId as the phone app so Play pairs them and the Data Layer can sync settings later.
 */
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Play upload key, shared with the phone app. keystore.properties (git-ignored) holds storeFile,
// storePassword, keyAlias, keyPassword; without it release builds are left unsigned.
val uploadKeystore = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

android {
    namespace = "com.greglocaltime.glt.wear"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.greglocaltime.glt"
        minSdk = 30 // Wear OS 3+
        targetSdk = 37
        // Must be unique across the phone and watch APKs (same applicationId on Play). Scheme from
        // the Wear packaging guide: [targetSdk 2][version 3][release 2][watch build 2], so 1.0 is
        // 37 100 00 01. The phone app counts up from 1 and can never reach this range.
        versionCode = 371_000_001
        versionName = "1.0"
    }

    signingConfigs {
        if (!uploadKeystore.isEmpty) {
            create("upload") {
                storeFile = rootProject.file(uploadKeystore.getProperty("storeFile"))
                storePassword = uploadKeystore.getProperty("storePassword")
                keyAlias = uploadKeystore.getProperty("keyAlias")
                keyPassword = uploadKeystore.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            signingConfigs.findByName("upload")?.let { signingConfig = it }
            // Full R8. (The template's experimental packageScope produced a release build that
            // crashed at launch with IllegalAccessError in kotlin.sequences.)
            optimization {
                enable = true
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(project(":core"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.wear.compose.material3)
    implementation(libs.androidx.wear.compose.foundation)
    implementation(libs.androidx.wear.tooling.preview)
    implementation(libs.androidx.wear.complications.data.source.ktx)
    // Wearable Data Layer: receives the phone's sunset target and clock format.
    implementation(libs.play.services.wearable)
    implementation(libs.kotlinx.coroutines.play.services)
    // Wear widget: Glance Wear + Remote Compose (alpha).
    implementation(libs.androidx.glance.wear)
    implementation(libs.androidx.glance.wear.core)
    implementation(libs.androidx.glance.wear.tooling.preview)
    implementation(libs.androidx.compose.remote.creation.compose)
    implementation(libs.androidx.compose.remote.creation)
    implementation(libs.androidx.compose.remote.core)
    implementation(libs.androidx.compose.remote.tooling.preview)
    implementation(libs.androidx.wear.compose.remote.material3)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.wear.compose.ui.tooling)
}
