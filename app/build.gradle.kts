plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "io.github.himanshujain112.skytaps"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "io.github.himanshujain112.skytaps"
        minSdk = 30
        targetSdk = 37
        versionCode = providers.gradleProperty("versionCode").orNull?.toInt() ?: 1
        versionName = providers.gradleProperty("versionName").orNull ?: "0.1.0"
    }

    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging {
        jniLibs {
            // Phonon needs only MediaPipe's arm64 audio library; other phones use the system voice.
            excludes += setOf(
                "**/libmediapipe_tasks_jni.so",
                "**/armeabi-v7a/libmediapipe_tasks_audio_jni.so",
                "**/x86/libmediapipe_tasks_audio_jni.so",
                "**/x86_64/libmediapipe_tasks_audio_jni.so",
            )
        }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.11.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.alphacephei:vosk-android:0.3.75")
    implementation("io.github.webrtc-sdk:android:137.7151.05")
    implementation("com.google.mediapipe:tasks-audio:1.5.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20261213")
}
