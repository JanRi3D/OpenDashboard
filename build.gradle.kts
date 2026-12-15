import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsEnvSpec
import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsPlugin

// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.jvm) apply false
}

// Kotlin/JS: use the Node.js that is installed, not a downloaded copy.
allprojects {
    plugins.withType<NodeJsPlugin> {
        the<NodeJsEnvSpec>().download.set(false)
    }
}
