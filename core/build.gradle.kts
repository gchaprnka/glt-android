import org.jetbrains.kotlin.gradle.dsl.JvmTarget

/**
 * Plain Kotlin shared by the phone app and the watch app: the GLT algorithm (a port of the
 * website's JS), the sky colours and time formatting. No Android APIs, so it's fast to unit-test.
 */
plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_11)
    }
}

dependencies {
    testImplementation(libs.junit)
}
