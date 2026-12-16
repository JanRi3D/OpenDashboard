// What a car data app is built on: the interface to the launcher, a base class that takes care of it, and the
// question to the user. The launcher uses the interface, too. No dependencies beyond the Kotlin standard library.
plugins {
    alias(libs.plugins.android.library)
}

android {
    // ADR 0015: follows the launcher's application id.
    namespace = "me.ri3d.opendashboard.provider"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }
    defaultConfig { minSdk = 16 }
    buildFeatures { aidl = true }
    // The check asks for AndroidX's annotation; there is no AndroidX here, the platform's own says the same.
    lint { disable += "UseRequiresApi" }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies { testImplementation(libs.junit) }
