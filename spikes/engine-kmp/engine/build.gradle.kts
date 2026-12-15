import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsEnvSpec
import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsPlugin

plugins {
    kotlin("multiplatform")
}

// -PwithKotlinx=true adds kotlinx.serialization's JSON reader, to measure what it costs in the bundle.
val withKotlinx = providers.gradleProperty("withKotlinx").orNull == "true"

kotlin {
    jvm {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_11) }
    }
    js {
        nodejs()
        binaries.library()
        generateTypeScriptDefinitions()
        useEsModules()
        compilerOptions { target.set("es2015") }
    }
    sourceSets {
        commonMain {
            if (withKotlinx) {
                kotlin.srcDir("src/kotlinxVariant/kotlin")
                dependencies { implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0") }
            }
        }
        commonTest.dependencies { implementation(kotlin("test")) }
    }
}

// Use the Node.js that is installed, not a downloaded copy.
plugins.withType<NodeJsPlugin> {
    the<NodeJsEnvSpec>().download.set(false)
}

tasks.register<JavaExec>("bench") {
    group = "spike"
    description = "Conformance hashes and timings on the desktop JVM."
    val main = kotlin.jvm().compilations.getByName("main")
    classpath(main.output.allOutputs, main.runtimeDependencyFiles)
    mainClass.set("org.opendashboard.spike.engine.MainKt")
    args(rootProject.layout.projectDirectory.dir("fixtures").asFile.absolutePath, providers.gradleProperty("benchMode").orElse("all").get())
}
