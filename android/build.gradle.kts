// The Android plugin brings Kotlin with it; this line sets which version.
buildscript {
    dependencies { classpath(libs.kotlin.gradle) }
}
plugins {
    alias(libs.plugins.android.application) apply false
}
