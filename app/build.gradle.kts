plugins {
    alias(libs.plugins.android.application)
}

android {
    // ADR 0015: the fallback value. Changing it is one line here plus the package statements.
    namespace = "me.ri3d.opendashboard"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "me.ri3d.opendashboard"
        minSdk = 16
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "me.ri3d.opendashboard.DeviceChecks"
        buildConfigField("String", "DEFAULT_THEME", "\"me.ri3d.opendashboard.minimal-black\"")
    }

    buildTypes {
        release {
            optimization {
                enable = true
            }
        }
    }
    buildFeatures { buildConfig = true }
    // A list of the libraries in the app that only Google Play can read.
    dependenciesInfo { includeInApk = false }
    // Descriptions of Kotlin's own types, for compilers and reflection. Nothing here reads them.
    packaging { resources { excludes += listOf("**/*.kotlin_builtins", "**/*.kotlin_module", "META-INF/*.version", "META-INF/**/LICENSE*", "DebugProbesKt.bin") } }
    // The check asks for AndroidX's annotation; this app has no AndroidX, the platform's own says the same.
    lint { disable += "UseRequiresApi" }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

// The theme the launcher ships and its own screens are ordinary themes. They are checked and packed by the same
// tool their authors use; a fault in one of them fails the build.
val themeTool = configurations.create("themeTool") {
    isCanBeConsumed = false
    isCanBeResolved = true
}

abstract class PackThemes @Inject constructor(private val exec: ExecOperations) : DefaultTask() {
    @get:Classpath
    abstract val tool: ConfigurableFileCollection

    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val defaultTheme: DirectoryProperty

    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val systemScreens: DirectoryProperty

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @TaskAction
    fun run() {
        // Gradle leaves in the folder what an earlier build wrote there, and everything in it goes into the APK.
        output.get().asFile.deleteRecursively()
        exec.javaexec {
            classpath = tool
            mainClass.set("org.opendashboard.cli.MainKt")
            args("bundle", output.get().dir("themes").asFile.path, "default=" + defaultTheme.get().asFile.path, "system=" + systemScreens.get().asFile.path)
        }
    }
}

val packThemes = tasks.register<PackThemes>("packThemes") {
    tool.from(themeTool)
    defaultTheme.set(rootProject.layout.projectDirectory.dir("themes/minimal-black"))
    systemScreens.set(layout.projectDirectory.dir("src/main/system"))
}

androidComponents {
    onVariants { variant -> variant.sources.assets?.addGeneratedSourceDirectory(packThemes, PackThemes::output) }
}

dependencies {
    implementation(project(":engine"))
    implementation(project(":provider-sdk"))
    // Found through the manifest, like any other app with car data: nothing in the launcher's code refers to it.
    runtimeOnly(project(":integrations:obd"))
    "themeTool"(project(":tools:odtheme-cli"))
    testImplementation(libs.junit)
    // Android's own JSON classes are empty shells in tests that run on the computer.
    testImplementation(libs.json)
}
