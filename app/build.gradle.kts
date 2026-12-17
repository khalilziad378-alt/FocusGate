plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val focusGateReleaseStorePath = System.getenv("FOCUSGATE_KEYSTORE_PATH")
val focusGateReleaseStorePassword = System.getenv("FOCUSGATE_STORE_PASSWORD")
val focusGateReleaseKeyAlias = System.getenv("FOCUSGATE_KEY_ALIAS")
val focusGateReleaseKeyPassword = System.getenv("FOCUSGATE_KEY_PASSWORD")
val hasFocusGateReleaseSigning = listOf(
    focusGateReleaseStorePath,
    focusGateReleaseStorePassword,
    focusGateReleaseKeyAlias,
    focusGateReleaseKeyPassword
).all { !it.isNullOrBlank() }

android {
    signingConfigs {
        create("focusGateRelease") {
            if (hasFocusGateReleaseSigning) {
                storeFile = file(focusGateReleaseStorePath!!)
                storePassword = focusGateReleaseStorePassword
                keyAlias = focusGateReleaseKeyAlias
                keyPassword = focusGateReleaseKeyPassword
            }
        }
    }
    namespace = "com.focusgate.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.focusgate.app"
        minSdk = 29
        targetSdk = 35
        versionCode = 3
        versionName = "0.3.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            // Use a private keystore supplied through environment variables when configured.
            // The debug key remains a temporary fallback for CI validation only.
            signingConfig = if (hasFocusGateReleaseSigning) {
                signingConfigs.getByName("focusGateRelease")
            } else {
                signingConfigs.getByName("debug")
            }
            isMinifyEnabled = true
            isShrinkResources = true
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
}


dependencies {
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
}
