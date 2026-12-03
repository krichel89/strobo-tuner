plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// CI build number; local builds count as 1.
val buildNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1

android {
    namespace = "de.krichel.strobotuner"
    compileSdk = 36

    defaultConfig {
        applicationId = "de.krichel.strobotuner"
        minSdk = 26
        targetSdk = 36
        versionCode = buildNumber
        versionName = "1.0.$buildNumber"
    }
    // Fixed, deliberately public test key so that builds install over each other.
    // Never use it for distribution.
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
