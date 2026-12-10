import java.net.URI

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val sherpaOnnxVersion = "2.0.4"
val sherpaOnnxAarUrl =
    "https://github.com/k2-fsa/sherpa-onnx/releases/download/v$sherpaOnnxVersion/sherpa-onnx-$sherpaOnnxVersion.aar"
val sherpaOnnxAarFile = layout.projectDirectory.file("libs/sherpa-onnx-$sherpaOnnxVersion.aar").asFile

val downloadSherpaOnnxAar by tasks.registering {
    outputs.file(sherpaOnnxAarFile)
    doLast {
        if (!sherpaOnnxAarFile.exists()) {
            sherpaOnnxAarFile.parentFile.mkdirs()
            println("Downloading sherpa-onnx-$sherpaOnnxVersion.aar...")
            URI(sherpaOnnxAarUrl).toURL().openStream().use { input ->
                sherpaOnnxAarFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
            println("Downloaded ${sherpaOnnxAarFile.absolutePath} (${sherpaOnnxAarFile.length()} bytes)")
        }
    }
}

tasks.named("preBuild").configure {
    dependsOn(downloadSherpaOnnxAar)
}

android {
    namespace = "com.voicetranslate.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.voicetranslate.app"
        minSdk = 29
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"

        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            applicationIdSuffix = ".debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    // Sherpa-ONNX native AAR (auto-downloaded into app/libs before build)
    implementation(files("libs/sherpa-onnx-$sherpaOnnxVersion.aar"))

    // On-device translation engines
    implementation("com.google.mlkit:translate:17.0.3")
    implementation("com.google.mediapipe:tasks-genai:0.10.22")

    // Archive extraction (.tar.bz2) & streaming downloads
    implementation("org.apache.commons:commons-compress:1.27.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    // AndroidX & Compose
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-service:2.8.7")
    implementation("androidx.savedstate:savedstate-ktx:1.2.1")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("com.google.android.material:material:1.12.0")

    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    // Coroutines
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
