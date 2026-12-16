import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.targets.js.testing.KotlinJsTest

// The shared engine: everything that decides what a theme looks like, for the launcher (JVM) and the Studio (JS).
// No platform APIs, no I/O, no threads, and no dependencies beyond the Kotlin standard library.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

kotlin {
    jvm {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_11) }
    }
    js {
        nodejs {
            // Some tests try a thousand themes. The usual two seconds are not enough for them on GitHub's machines.
            testTask { useMocha { timeout = "60s" } }
        }
        useEsModules()
        // The Studio takes the engine as an npm package with type definitions, from build/dist/js/productionLibrary.
        outputModuleName.set("opendashboard-engine")
        binaries.library()
        generateTypeScriptDefinitions()
        compilerOptions { target.set("es2015") }
    }
    sourceSets {
        commonTest.dependencies { implementation(kotlin("test")) }
    }
}

// Tests on both targets read the same fixture files (fonts, themes) from spec/fixtures.
val fixtures = rootProject.layout.projectDirectory.dir("spec/fixtures").asFile.absolutePath
tasks.withType<Test>().configureEach {
    systemProperty("od.fixtures", fixtures)
    // Writes the reference frames anew instead of only comparing with them.
    if (providers.gradleProperty("od.update").isPresent) systemProperty("od.update", "true")
}
tasks.withType<KotlinJsTest>().configureEach { environment("OD_FIXTURES", fixtures) }
