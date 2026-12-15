import java.io.FileInputStream
import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.androidx.baselineprofile)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "com.notebelle.app"
    compileSdk = 36

    defaultConfig {
        val appIdSuffix = (project.findProperty("appIdSuffix") as? String)?.trim().orEmpty()
        val appLabel = (project.findProperty("appLabel") as? String)?.trim()
            ?.takeIf { it.isNotEmpty() } ?: "VGnotes"
        applicationId = "com.vgnotes.app$appIdSuffix"
        manifestPlaceholders["appLabel"] = appLabel
        minSdk = 33
        targetSdk = 36
        versionCode = 8
        versionName = "1.0.0-beta.3"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    val keystorePropsFile = rootProject.file("keystore.properties")
    val keystoreProps = Properties().apply {
        if (keystorePropsFile.isFile) {
            FileInputStream(keystorePropsFile).use { load(it) }
        }
    }
    val releaseStoreFilePath = keystoreProps.getProperty("storeFile")
        ?: System.getenv("VGNOTES_KEYSTORE_PATH")
    val releaseStorePassword = keystoreProps.getProperty("storePassword")
        ?: System.getenv("VGNOTES_KEYSTORE_PASSWORD")
    val releaseKeyAlias = keystoreProps.getProperty("keyAlias")
        ?: System.getenv("VGNOTES_KEY_ALIAS")
    val releaseKeyPassword = keystoreProps.getProperty("keyPassword")
        ?: System.getenv("VGNOTES_KEY_PASSWORD")
    val hasReleaseSigning = !releaseStoreFilePath.isNullOrBlank() &&
        !releaseStorePassword.isNullOrBlank() &&
        !releaseKeyAlias.isNullOrBlank() &&
        !releaseKeyPassword.isNullOrBlank() &&
        file(releaseStoreFilePath).isFile

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(releaseStoreFilePath!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            val allowDebugReleaseSigning = (project.findProperty("allowDebugReleaseSigning") as? String)
                ?.equals("true", ignoreCase = true) == true
            signingConfig = when {
                hasReleaseSigning -> signingConfigs.getByName("release")
                allowDebugReleaseSigning -> {
                    logger.warn("VGnotes: signing release APK with debug key (allowDebugReleaseSigning=true). Do NOT publish this APK.")
                    signingConfigs.getByName("debug")
                }
                else -> null
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    androidResources {
        localeFilters += listOf("it", "en")
    }
    packaging {
        resources {
            excludes += listOf(
                "org/bouncycastle/pqc/**",
                "org/bouncycastle/x509/CertPathReviewerMessages*.properties",
                "META-INF/*.version",
                "META-INF/DEPENDENCIES",
                "DebugProbesKt.bin",
                "kotlin-tooling-metadata.json",
            )
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

baselineProfile {
    automaticGenerationDuringBuild = false
    dexLayoutOptimization = true
}

dependencies {
    baselineProfile(project(":benchmark"))
    implementation(libs.androidx.profileinstaller)
    debugImplementation(libs.leakcanary.android)

    implementation(project(":core:common"))
    implementation(project(":core:model"))
    implementation(project(":core:data"))
    implementation(project(":core:designsystem"))
    implementation(project(":engine:document"))
    implementation(project(":engine:audio"))
    implementation(project(":engine:pdf"))
    implementation(files("${rootProject.projectDir}/third_party_libs/sherpa-onnx-static-link-onnxruntime-2.0.3.aar"))
    implementation(project(":export"))
    implementation(project(":recognition:ocr"))
    implementation(project(":sync"))
    implementation(project(":import:starnote"))
    implementation(project(":import:pptx"))
    implementation(project(":feature:home"))
    implementation(project(":feature:editor"))
    implementation(project(":feature:search"))
    implementation(project(":feature:settings"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.core)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    androidTestImplementation(project(":core:data"))
    androidTestImplementation(project(":engine:ink"))
    androidTestImplementation(project(":engine:pdf"))
    androidTestImplementation(project(":export"))
    androidTestImplementation(project(":feature:library"))
    androidTestImplementation(project(":import:starnote"))
    androidTestImplementation(project(":import:pptx"))
    androidTestImplementation(project(":recognition:ocr"))
    androidTestImplementation(libs.pdfbox.android)
    androidTestImplementation(libs.androidx.room.runtime)
    androidTestImplementation(libs.androidx.sqlite.bundled)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(libs.leakcanary.android.instrumentation)
    debugImplementation(libs.compose.ui.test.manifest)
}
