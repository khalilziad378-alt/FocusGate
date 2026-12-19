// Pin the Kotlin compiler used by AGP 9 built-in Kotlin instead of relying
// on AGP's default KGP version.
buildscript {
    // Keep buildscript dependencies visible to the dependency lockfile and SCA scan.
    configurations.classpath {
        resolutionStrategy {
            activateDependencyLocking()
            // Patch vulnerable transitive build-tool dependencies reported by OSV.
            force(
                "com.google.guava:guava:33.7.2-jre",
                "org.apache.commons:commons-lang3:3.18.0",
                "org.apache.httpcomponents:httpclient:4.5.14",
                "org.bitbucket.b_c:jose4j:0.9.6",
                "org.bouncycastle:bcpkix-jdk18on:1.85",
                "org.bouncycastle:bcprov-jdk18on:1.85",
                "org.bouncycastle:bcutil-jdk18on:1.85",
                "org.jdom:jdom2:2.0.6.1"
            )
        }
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
