import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.notebelle.engine.ink"
    compileSdk = 36

    defaultConfig {
        minSdk = 33
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    api(project(":core:model"))
    api(libs.ink.authoring)
    api(libs.ink.authoring.compose)
    api(libs.ink.brush)
    api(libs.ink.strokes)
    api(libs.ink.rendering)
    api(libs.ink.nativeloader)
    api(libs.androidx.input.motionprediction)
    implementation(libs.androidx.core.ktx)
    testImplementation(libs.junit)
}
