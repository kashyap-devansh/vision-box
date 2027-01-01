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
        versionCode = 114
        versionName = "0.35.0"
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
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "rules.pro")
            signingConfig = signingConfigs.getByName(if (keyFile != null) "release" else "debug")
        }
    }

    androidResources { noCompress += "task" }
    buildFeatures { buildConfig = true }

    lint {
        warningsAsErrors = true
        // newer versions are taken on purpose, not because a build started failing one morning
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion")
        disable += "ChromeOsAbiSupport"   // for phones in a VR box, not for laptops
    }
}

/* Into the app as they are: CREDITS.md for the About page, and the website's hand model (kept in the repository once). */
abstract class CopyFiles : DefaultTask() {
    @get:InputFiles @get:PathSensitive(PathSensitivity.NAME_ONLY) abstract val from: ConfigurableFileCollection
    @get:OutputDirectory abstract val into: DirectoryProperty
    @TaskAction fun copy() { for (f in from) f.copyTo(into.get().file(f.name).asFile, overwrite = true) }
}
val copyFiles = tasks.register<CopyFiles>("copyFiles") { from.from(rootProject.file("CREDITS.md"), rootProject.file("../vendor/mediapipe/hand_landmarker.task")) }
androidComponents.onVariants { it.sources.assets?.addGeneratedSourceDirectory(copyFiles, CopyFiles::into) }

dependencies {
    compileOnly(libs.annotation)
    implementation(libs.mediapipe) {
        // For models that come later from the Play Store; ours is in the app. They'd start with the phone and add permissions
        exclude(group = "com.google.android.play"); exclude(group = "androidx.work")
    }
    implementation(libs.arcore)      // where you are in the room; does nothing where the phone can't
    implementation(libs.media3)      // plays the user's own videos
    testImplementation(libs.junit)
}
