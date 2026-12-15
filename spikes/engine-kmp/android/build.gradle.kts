// Spike 0.2, Android side: runs the engine's measurement on the device and paints one fixture.
plugins {
    id("com.android.application")
}

android {
    namespace = "org.opendashboard.spike.enginebench"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "org.opendashboard.spike.enginebench"
        minSdk = 16
        targetSdk = 36
        versionCode = 1
        versionName = "0.2-1"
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
            // The same fixture files every other platform reads.
            assets.directories.add("../fixtures")
        }
    }
}

dependencies {
    implementation(project(":engine"))
}
