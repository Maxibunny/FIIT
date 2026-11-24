plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.example.arlocationanchors"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.example.arlocationanchors"
        minSdk = 24
        targetSdk = 35
        versionCode = 16
        versionName = "16.0-instant-bunny"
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
    // AndroidX не требует Google Play Services на устройстве.
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-ktx:1.10.1")

    // Та же зафиксированная CameraX-ветка, что уже использовалась на Huawei P Smart 2021.
    val cameraXVersion = "1.4.2"
    implementation("androidx.camera:camera-core:$cameraXVersion")
    implementation("androidx.camera:camera-camera2:$cameraXVersion")
    implementation("androidx.camera:camera-lifecycle:$cameraXVersion")
    implementation("androidx.camera:camera-view:$cameraXVersion")

    // ORB/RANSAC/solvePnP из лабораторной №3 (только ДОПОЛНИТЕЛЬНЫЙ планарный режим).
    // OpenCV — fallback для устройств без сертифицированного ARCore Plane Detection.
    implementation("org.opencv:opencv:4.12.0")
    // Native Plane Detection на сертифицированных ARCore-устройствах.
    // optional: приложение по-прежнему устанавливается без Google Play Services for AR.
    implementation("com.google.ar:core:1.56.0")
}
