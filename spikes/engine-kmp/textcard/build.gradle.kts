// Spike 0.3, Android side: draws the text test card three ways, to files and on screen.
plugins {
    id("com.android.application")
}

android {
    namespace = "org.opendashboard.spike.textcard"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "org.opendashboard.spike.textcard"
        minSdk = 16
        targetSdk = 36
        versionCode = 1
        versionName = "0.3-1"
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
    sourceSets {
        getByName("main") {
            // The card the engine wrote, and the font files: the same bytes the browser page loads.
            assets.directories.add("../fixtures")
            assets.directories.add("../fonts")
        }
    }
    androidResources {
        // Fonts are read as whole byte arrays; keep them uncompressed so any API level can open them.
        noCompress += listOf("ttf", "otf")
    }
}

dependencies {
    implementation(project(":engine"))
}
