// Pin the Kotlin compiler used by AGP 9 built-in Kotlin instead of relying
// on AGP's default KGP version.
buildscript {
    // Keep buildscript dependencies visible to the dependency lockfile and SCA scan.
    configurations.classpath {
        resolutionStrategy.activateDependencyLocking()
    }
    repositories {
        google()
        mavenCentral()
    }
    dependencies {
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.21")
    }
}

plugins {
    id("com.android.application") version "9.3.2" apply false
}

// Lock resolved dependencies for reproducible builds and complete SCA inventory.
dependencyLocking {
    lockAllConfigurations()
}
