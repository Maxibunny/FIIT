// Откуда Gradle берёт Android/Kotlin плагины.
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

// Все обычные зависимости (CameraX, AppCompat, OpenCV) разрешаются централизованно здесь.
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

// Имя проекта, которое видно в Android Studio.
rootProject.name = "ARImageGalleryHuawei"

// Единственный Android-модуль приложения.
include(":app")
