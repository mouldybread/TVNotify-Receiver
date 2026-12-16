// The Android Gradle Plugin pulls in Netty for build tooling only; it never ships in the APK.
// Pinned to the patched release for GHSA-c4c3-7fpv-j4q5 until the plugin ships a fixed version.
buildscript {
    repositories {
        google()
        mavenCentral()
    }
    dependencies {
        constraints {
            classpath("io.netty:netty-handler:4.1.137.Final") {
                because("GHSA-c4c3-7fpv-j4q5: SNI routing bypass fixed in 4.1.137")
            }
        }
    }
}

plugins {
    id("com.android.application") version "8.13.2" apply false
    id("org.jetbrains.kotlin.android") version "2.0.21" apply false
}
