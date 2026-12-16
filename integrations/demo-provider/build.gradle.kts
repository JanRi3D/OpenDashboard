// An example of a car data app, with invented values. Whoever writes one for a real car can start from a copy.
plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "me.ri3d.opendashboard.demo"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }
    defaultConfig {
        applicationId = "me.ri3d.opendashboard.demo"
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
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies { implementation(project(":provider-sdk")) }
