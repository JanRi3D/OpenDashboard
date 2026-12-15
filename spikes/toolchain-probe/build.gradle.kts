// Spike 0.1: does a Kotlin app with coroutines and JSON reading run on Android 4.1?
// Disposable. See docs/blueprint/06-phase-0-plan.md.

buildscript {
    dependencies {
        // The Android plugin brings Kotlin 2.2.10 by default; the probe uses a current release.
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.21")
    }
}

plugins {
    id("com.android.application") version "9.3.3"
    id("org.jetbrains.kotlin.plugin.serialization") version "2.4.21"
}

android {
    namespace = "org.opendashboard.spike.toolchain"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "org.opendashboard.spike.toolchain"
        minSdk = 16
        targetSdk = 36
        versionCode = 1
        versionName = "0.1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            optimization {
                enable = true
            }
            // Signed with the debug key so that the shrunk build can be installed for measuring.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")

    // Last test runner line that still declares a minimum below API 16; part of what the spike checks.
    androidTestImplementation("androidx.test:runner:1.4.0")
    androidTestImplementation("junit:junit:4.13.2")
}
