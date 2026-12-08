plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Nama file APK: alarmy-release.apk / alarmy-debug.apk
base {
    archivesName.set("alarmy")
}

android {
    namespace = "com.piizx.alarm"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.piizx.alarm"
        minSdk = 26
        targetSdk = 34
        versionCode = 191
        versionName = "1.9.1"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // APK rilis ditandatangani dengan kunci debug supaya langsung bisa di-install (sideload).
            // Untuk Play Store / distribusi resmi, ganti dengan keystore Anda sendiri (lihat README).
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

// Sengaja tanpa dependensi eksternal: seluruh UI memakai API bawaan Android.
