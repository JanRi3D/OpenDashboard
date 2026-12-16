// Car data from an OBD-II adapter (ELM327 over Bluetooth or Wi-Fi) and speed from the position. Reads only.
plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "me.ri3d.opendashboard.obd"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }
    defaultConfig {
        applicationId = "me.ri3d.opendashboard.obd"
        minSdk = 16
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }
    buildTypes {
        release {
            optimization {
                enable = true
            }
        }
    }
    // The check asks for AndroidX's annotation; there is no AndroidX here, the platform's own says the same.
    lint { disable += "UseRequiresApi" }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(project(":provider-sdk"))
    testImplementation(libs.junit)
}
