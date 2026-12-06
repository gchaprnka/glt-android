import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Play upload key, shared with the watch app. keystore.properties (git-ignored) holds storeFile,
// storePassword, keyAlias, keyPassword; without it release builds are left unsigned.
val uploadKeystore = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

android {
    namespace = "com.greglocaltime.glt"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.greglocaltime.glt"
        minSdk = 26
        targetSdk = 37
        // Odd numbers only: the watch app (same applicationId on Play) takes the even ones.
        // See wear/build.gradle.kts. Never reuse or lower one.
        versionCode = 11
        versionName = "1.3"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Two distributions from one codebase:
    // - play: what's on Google Play, including watch sync (Wear OS Data Layer, Google Play services).
    // - fdroid: no proprietary libraries, so no watch sync; its own package name, so it installs alongside
    //   the Play app instead of clashing with it (F-Droid signs with its own key).
    flavorDimensions += "distribution"
    productFlavors {
        create("play") {
            dimension = "distribution"
        }
        create("fdroid") {
            dimension = "distribution"
            applicationIdSuffix = ".fdroid"
        }
    }

    // The dependency report is encrypted with a Google key; F-Droid and IzzyOnDroid reject APKs that
    // contain it. Play reads it from the bundle, so it stays there.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = true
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
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.datastore.preferences)
    // Wearable Data Layer: sends the sunset target and clock format to the watch app. Play build only.
    "playImplementation"(libs.play.services.wearable)
    "playImplementation"(libs.kotlinx.coroutines.play.services)
    // Built-in public map: OpenFreeMap vector tiles (no API key or account), labels in the phone's language.
    implementation(libs.maplibre.android)
    testImplementation(libs.junit)
    // Real org.json for unit tests (Android's copy is a stub on the JVM).
    testImplementation(libs.org.json)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}