import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

// Written by the release workflow from the repository's secrets. Without it, a release build is signed with the
// debug key of this computer: good enough to install and measure it, not to give it to anyone.
val releaseKey = rootProject.file("keystore.properties").takeIf { it.isFile }?.let { f -> Properties().apply { f.inputStream().use { load(it) } } }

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

    signingConfigs {
        if (releaseKey != null) {
            create("release") {
                storeFile = rootProject.file(releaseKey.getProperty("storeFile"))
                storePassword = releaseKey.getProperty("storePassword")
                keyAlias = releaseKey.getProperty("keyAlias")
                keyPassword = releaseKey.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            optimization {
                enable = true
            }
            signingConfig = signingConfigs.getByName(if (releaseKey != null) "release" else "debug")
        }
    }
    buildFeatures { buildConfig = true }
    // The check asks for AndroidX's annotation; this app has no AndroidX, the platform's own says the same.
    lint { disable += "UseRequiresApi" }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    // Themes are opened as one piece; compressing a package a second time gains nothing.
    androidResources { noCompress += "odtheme" }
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
        pack(defaultTheme.get().asFile, "default.odtheme")
        pack(systemScreens.get().asFile, "system.odtheme")
    }

    private fun pack(from: File, name: String) {
        exec.javaexec {
            classpath = tool
            mainClass.set("org.opendashboard.cli.MainKt")
            args("pack", from.path, output.get().file(name).asFile.path)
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
    "themeTool"(project(":tools:odtheme-cli"))
    testImplementation(libs.junit)
    // Android's own JSON classes are empty shells in tests that run on the computer.
    testImplementation(libs.json)
}
