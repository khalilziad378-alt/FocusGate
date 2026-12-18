// Pin the Kotlin compiler used by AGP 9 built-in Kotlin instead of relying
// on AGP's default KGP version.
buildscript {
    repositories {
        google()
        mavenCentral()
    }
    dependencies {
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.20")
    }
}

plugins {
    id("com.android.application") version "9.3.2" apply false
}
