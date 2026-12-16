// Car data from an OBD-II adapter (ELM327 over Bluetooth or Wi-Fi) and speed from the position. Reads only. A part of
// the launcher's APK, but not of the launcher: it runs in a process of its own and speaks through provider-sdk.
plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "me.ri3d.opendashboard.obd"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }
    defaultConfig { minSdk = 16 }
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
