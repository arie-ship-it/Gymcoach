plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.arie.gymcoach"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.arie.gymcoach"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "2.0"
    }

    // A fixed signing key keeps updates installable over the existing app (data is kept).
    // It comes from app/release.keystore, written by CI from a secret or kept in the repo.
    val releaseKeystore = file("release.keystore")
    signingConfigs {
        create("release") {
            if (releaseKeystore.exists()) {
                storeFile = releaseKeystore
                storePassword = "gymcoach"
                keyAlias = "gymcoach"
                keyPassword = "gymcoach"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (releaseKeystore.exists()) signingConfigs.getByName("release")
            else signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    // No runtime libraries: the app uses only the Android framework.
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
