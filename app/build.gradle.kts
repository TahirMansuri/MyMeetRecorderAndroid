plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "io.github.tahirmansuri.meetrecorder"
    compileSdk = 35
    defaultConfig {
        applicationId = "io.github.tahirmansuri.meetrecorder.test"
        minSdk = 33
        targetSdk = 35
        versionCode = 1
        versionName = "0.1-test"
    }
    buildFeatures { aidl = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    lint { abortOnError = false }
}

dependencies {
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
}
