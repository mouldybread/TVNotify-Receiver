// The Android Gradle Plugin pulls in Bouncy Castle for build tooling only; it never ships in the APK.
// Pinned to the patched release for GHSA-9pwp-9qqc-pr26 and GHSA-qp49-qgx5-5m26 until the plugin ships a fixed version.
// The jars must move together: a newer bcprov with an older bcutil fails with NoSuchFieldError.
buildscript {
    dependencies {
        constraints {
            listOf("bcprov", "bcpkix", "bcutil").forEach { artifact ->
                classpath("org.bouncycastle:$artifact-jdk18on:1.85") {
                    because("GHSA-9pwp-9qqc-pr26 and GHSA-qp49-qgx5-5m26: fixed in 1.85")
                }
            }
        }
    }
}

plugins {
    id("com.android.application") version "9.5.0" apply false
}
