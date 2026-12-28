plugins {
    id("com.android.application")
    kotlin("android")
}

android {
    namespace = "com.afluffywaffle.adbwifi"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.afluffywaffle.adbwifi"
        minSdk = 30 // Nomad/Manta are Android 11.
        targetSdk = 36
        versionCode = 3
        versionName = "1.2"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}
