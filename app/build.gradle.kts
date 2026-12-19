plugins {
    id("com.android.application")
}

// Lock direct and transitive application/test dependencies for reproducible builds
// and OSV-Scanner inventory.
dependencyLocking {
    lockAllConfigurations()
}

// Patch vulnerable transitive Android lint and test-platform dependencies.
// These configurations are build/test tooling and are not packaged in the app.
configurations.configureEach {
    resolutionStrategy {
        eachDependency {
            when (requested.group) {
                "io.netty" -> useVersion("4.1.137.Final")
                "org.bouncycastle" -> useVersion("1.85")
            }
        }
        force(
            "com.google.guava:guava:33.7.2-jre",
            "org.apache.commons:commons-lang3:3.18.0",
            "org.apache.httpcomponents:httpclient:4.5.14"
        )
    }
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
            // A distributable release must be signed with the private release key.
            // Never fall back to the per-run debug key.
            signingConfig = if (hasFocusGateReleaseSigning) {
                signingConfigs.getByName("focusGateRelease")
            } else {
                null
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
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

// Fail closed if a release APK/AAB packaging task is requested without the
// private release signing material. Debug builds remain available for testing.
tasks.configureEach {
    // lintRelease also creates intermediate resource-package tasks; those are
    // not distributable APK/AAB outputs and must remain runnable without a key.
    // Guard only the final APK/AAB packaging tasks.
    if (name == "packageRelease" ||
        name == "packageReleaseBundle" ||
        name == "bundleRelease"
    ) {
        doFirst {
            if (!hasFocusGateReleaseSigning) {
                throw GradleException(
                    "Refusing to package a Release APK/AAB without the private FocusGate signing key. " +
                        "Configure all FOCUSGATE_KEYSTORE_PATH/STORE_PASSWORD/KEY_ALIAS/KEY_PASSWORD values."
                )
            }
        }
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
}
