import com.android.build.api.dsl.ApplicationExtension
import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsEnvSpec
import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsPlugin
import java.util.Properties

// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.jvm) apply false
}

// The launcher and the apps for car data are signed with the same key. keystore.properties is written by the release
// workflow from the repository's secrets. Without it, a release build is signed with the debug key of this computer:
// good enough to install and measure it, not to give it to anyone.
val releaseKey = file("keystore.properties").takeIf { it.isFile }?.let { f -> Properties().apply { f.inputStream().use { load(it) } } }

subprojects {
    plugins.withId("com.android.application") {
        extensions.configure<ApplicationExtension> {
            if (releaseKey != null) signingConfigs.create("release") {
                storeFile = rootProject.file(releaseKey.getProperty("storeFile"))
                storePassword = releaseKey.getProperty("storePassword")
                keyAlias = releaseKey.getProperty("keyAlias")
                keyPassword = releaseKey.getProperty("keyPassword")
            }
            buildTypes.getByName("release").signingConfig = signingConfigs.getByName(if (releaseKey != null) "release" else "debug")
        }
    }
}

// Kotlin/JS: use the Node.js that is installed, not a downloaded copy.
allprojects {
    plugins.withType<NodeJsPlugin> {
        the<NodeJsEnvSpec>().download.set(false)
    }
}
