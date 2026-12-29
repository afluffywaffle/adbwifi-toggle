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
        // Android lets only apps that target 28 or lower turn Wi-Fi off and on (WifiRest.kt).
        //noinspection ExpiredTargetSdkVersion
        targetSdk = 28
        versionCode = 8
        versionName = "1.3"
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

dependencies {
    testImplementation("junit:junit:4.13.2") // tests only; the app itself has no dependencies
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}
