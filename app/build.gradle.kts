plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// The signing key comes from the build machine. Without one, the app gets a throw-away debug key.
val keyFile = System.getenv("SIGNING_FILE")?.let(::file)?.takeIf { it.exists() }

android {
    namespace = "io.github.tahirmansuri.meetrecorder"
    compileSdk = 35
    defaultConfig {
        applicationId = "io.github.tahirmansuri.meetrecorder"
        minSdk = 33
        targetSdk = 35
        versionCode = 4
        versionName = "0.4"
    }
    signingConfigs {
        if (keyFile != null) create("own") {
            storeFile = keyFile
            storeType = "PKCS12"
            storePassword = System.getenv("SIGNING_PASSWORD")
            keyAlias = "meetrecorder"
            keyPassword = System.getenv("SIGNING_PASSWORD")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName(if (keyFile != null) "own" else "debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    packaging { resources.excludes += listOf("META-INF/versions/**", "META-INF/BC*", "META-INF/*.md", "META-INF/LICENSE*") }
    lint { abortOnError = false; checkReleaseBuilds = false }
}

dependencies {
    implementation("com.github.MuntashirAkon:libadb-android:3.1.1")     // talks to the phone's own debugging service
    implementation("org.conscrypt:conscrypt-android:2.5.3")
    implementation("org.bouncycastle:bcpkix-jdk15to18:1.87")
}
