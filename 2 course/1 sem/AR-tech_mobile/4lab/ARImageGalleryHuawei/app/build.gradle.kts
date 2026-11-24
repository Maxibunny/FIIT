plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.example.arimagegallery"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.example.arimagegallery"
        minSdk = 23
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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
        viewBinding = true
    }
}

dependencies {
    // Базовые AndroidX-компоненты. Они не требуют Google Play Services на телефоне.
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-ktx:1.10.1")

    // CameraX работает поверх стандартного Camera2 API Android и не использует ARCore/GMS.
    // Ветка 1.4.2 намеренно зафиксирована: она совместима с compileSdk 35 / AGP 8.7.3
    // и не вынуждает проект переходить на API 36, что для этой лабораторной не нужно.
    val cameraXVersion = "1.4.2"
    implementation("androidx.camera:camera-core:$cameraXVersion")
    implementation("androidx.camera:camera-camera2:$cameraXVersion")
    implementation("androidx.camera:camera-lifecycle:$cameraXVersion")
    implementation("androidx.camera:camera-view:$cameraXVersion")

    // Официальный Android AAR OpenCV из Maven Central.
    implementation("org.opencv:opencv:4.14.0")
}
