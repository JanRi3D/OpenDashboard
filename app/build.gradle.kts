import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

// Written by the release workflow, or by hand on the computer that signs. Without it, release stays unsigned.
val signing = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

android {
    namespace = "me.ri3d.dashboard"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "me.ri3d.dashboard"
        minSdk = 16
        targetSdk = 36
        versionCode = 20000
        versionName = "2.0.0"

        // Shows the boards of the design one by one, see tools/boards.py.
        testInstrumentationRunner = "me.ri3d.dashboard.Boards"
    }

    buildFeatures {
        buildConfig = true
    }

    androidResources {
        localeFilters += listOf("en", "de")
    }

    signingConfigs {
        if (!signing.isEmpty) {
            create("release") {
                storeFile = rootProject.file(signing.getProperty("storeFile"))
                storePassword = signing.getProperty("storePassword")
                keyAlias = signing.getProperty("keyAlias")
                keyPassword = signing.getProperty("keyPassword")
                // Android 4 to 6 only knows the first scheme.
                enableV1Signing = true
                enableV2Signing = true
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            optimization {
                enable = true
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    packaging {
        resources.excludes += setOf("/META-INF/**", "/kotlin/**", "/DebugProbesKt.bin", "/kotlin-tooling-metadata.json")
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    lint {
        warningsAsErrors = false
        // The launcher runs on radios with Android 4.1, so old calls are there on purpose.
        disable += setOf("ObsoleteSdkInt", "OldTargetApi")
        // Views are only made in code, androidx is not on board, and there is one APK instead of a bundle.
        disable += setOf("ViewConstructor", "UseRequiresApi", "AppBundleLocaleChanges")
    }
}

kotlin {
    compilerOptions {
        // Android calls most of this code. Asking each time whether it kept its promises costs time on a slow radio.
        freeCompilerArgs.addAll("-Xno-param-assertions", "-Xno-call-assertions", "-Xno-receiver-assertions")
    }
}

dependencies {
    testImplementation(libs.junit)
    testImplementation(libs.json)
}
