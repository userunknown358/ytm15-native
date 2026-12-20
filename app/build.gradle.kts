plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.ytm15.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.ytm15.app"
        minSdk = 21
        targetSdk = 34
        versionCode = 1
        versionName = "1.0-native"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Signed with the debug key so the release APK is directly installable.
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
}

dependencies {
    // Native video playback (progressive MP4 streams). No WebView anywhere in this app.
    implementation("androidx.media3:media3-exoplayer:1.5.1")
}
