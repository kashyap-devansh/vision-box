plugins { alias(libs.plugins.android.application) }

// The commit is shown in the app, so a report says which build it was. "+" = built with changes not committed.
fun git(vararg args: String) = providers.exec {
    commandLine("git", *args)
    workingDir = rootDir
    isIgnoreExitValue = true
}.standardOutput.asText.map { it.trim() }
val commit = git("rev-parse", "--short", "HEAD").zip(git("status", "--porcelain")) { hash, changes ->
    hash.ifEmpty { "unknown" } + if (changes.isEmpty()) "" else "+"
}

// The real signing key comes from outside (never from the repository). Without it: this computer's debug key.
val keyFile = providers.environmentVariable("SWAPNAUT_KEYSTORE").orNull?.takeIf { it.isNotEmpty() }

android {
    namespace = "io.github.kashyapdevansh.swapnaut"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.kashyapdevansh.swapnaut"
        minSdk = 28
        targetSdk = 37
        versionCode = 3
        versionName = "0.2.1"
        ndk { abiFilters += "arm64-v8a" }
        buildConfigField("String", "COMMIT", "\"${commit.get()}\"")
    }

    signingConfigs {
        if (keyFile != null) create("release") {
            storeFile = file(keyFile)
            storePassword = System.getenv("SWAPNAUT_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("SWAPNAUT_KEY_ALIAS")
            keyPassword = System.getenv("SWAPNAUT_KEY_PASSWORD")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.getByName(if (keyFile != null) "release" else "debug")
        }
    }

    buildFeatures { buildConfig = true }

    lint {
        warningsAsErrors = true
        // newer versions are taken on purpose, not because a build started failing one morning
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion")
        disable += "ChromeOsAbiSupport"   // for phones in a VR box, not for laptops
    }
}

/* CREDITS.md goes into the app as it is, for the About page. */
abstract class CopyCredits : DefaultTask() {
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) abstract val from: RegularFileProperty
    @get:OutputDirectory abstract val into: DirectoryProperty
    @TaskAction fun copy() {
        from.get().asFile.copyTo(into.get().file("CREDITS.md").asFile, overwrite = true)
    }
}
val copyCredits = tasks.register<CopyCredits>("copyCredits") { from = rootProject.layout.projectDirectory.file("CREDITS.md") }
androidComponents.onVariants { it.sources.assets?.addGeneratedSourceDirectory(copyCredits, CopyCredits::into) }

dependencies {
    compileOnly(libs.annotation)
    testImplementation(libs.junit)
}
