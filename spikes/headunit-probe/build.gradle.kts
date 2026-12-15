// Spike 0.5: what does the launcher have to live with on the head unit?
// Disposable. No libraries: the probe must be small and must not fail for reasons of its own.
// See docs/blueprint/06-phase-0-plan.md.

buildscript {
    dependencies {
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.21")
    }
}

plugins {
    id("com.android.application") version "9.3.3"
}

android {
    namespace = "org.opendashboard.spike.headunit"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "org.opendashboard.spike.headunit"
        minSdk = 16
        targetSdk = 36
        versionCode = 1
        versionName = "0.5-1"
    }

    buildTypes {
        release {
            optimization {
                enable = false
            }
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}
