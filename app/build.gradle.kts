import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins { id("com.android.application") }

// Versioning: versionName is the single source of truth and versionCode is derived from it
// as major*1000000 + minor*10000 + patch*100 + build (minor and patch must be <= 99).
//   CI/tag build : -PCI_VERSION_NAME=0.1.0  (passed by build-release.yml from the git tag)
//   CI/dispatch  : -PCI_VERSION_NAME=0.1.0-1-ga07866c (git describe; never published)
//   Local build  : derived from `git describe --tags --match v[0-9]*`, so it matches CI
//   No git/tags  : 0.0.0-dev (versionCode 1)
// build is the number of commits since the tag, read from a git describe name such as
// 0.1.0-12-gabc1234 and capped at 99. It is 0 for a tag build and for any other suffix. A release
// is therefore the lowest code of its patch level, every untagged build on top of it has a higher
// code and installs over it, and the next patch release (+100) is higher than all of them.
// Tag builds can never carry a suffix: build-release.yml (added in a later checkpoint) rejects them.
// scripts/ci/test-version-rules.sh tests these rules through the printVersion task below.
val semverRegex = Regex("^v?([0-9]+)[.]([0-9]+)(?:[.]([0-9]+))?")
val strictVersionRegex = Regex("^[0-9]+[.][0-9]+([.][0-9]+)?(-[0-9A-Za-z.-]+)?$")
val describeBuildRegex = Regex("^[0-9]+[.][0-9]+(?:[.][0-9]+)?-([0-9]+)-g[0-9a-f]+$")

fun gitDescribe(): String? = try {
    providers.exec {
        commandLine("git", "describe", "--tags", "--match", "v[0-9]*")
        isIgnoreExitValue = true
    }.standardOutput.asText.get().trim().ifEmpty { null }
} catch (e: Exception) {
    null
}

val ciVersionName: String? = (project.findProperty("CI_VERSION_NAME") as? String)
    ?.trim()
    ?.takeIf { it.isNotEmpty() }
if (ciVersionName != null && !strictVersionRegex.matches(ciVersionName)) {
    throw GradleException("CI_VERSION_NAME '" + ciVersionName + "' must look like MAJOR.MINOR[.PATCH][-suffix]")
}

val resolvedVersionName: String = ciVersionName
    ?: gitDescribe()?.removePrefix("v")
    ?: "0.0.0-dev"

val resolvedVersionCode: Int = run {
    val m = semverRegex.find(resolvedVersionName) ?: return@run 1
    val major = m.groupValues[1].toInt()
    val minor = m.groupValues[2].toInt()
    val patch = m.groupValues[3].ifEmpty { "0" }.toInt()
    if (minor > 99 || patch > 99) {
        throw GradleException("minor and patch must be <= 99 for versionCode scheme: " + resolvedVersionName)
    }
    val build = describeBuildRegex.find(resolvedVersionName)
        ?.groupValues?.get(1)?.toIntOrNull()?.coerceAtMost(99) ?: 0
    (major * 1000000 + minor * 10000 + patch * 100 + build).coerceAtLeast(1)
}

// Prints the resolved version for scripts/ci/test-version-rules.sh.
tasks.register("printVersion") {
    group = "help"
    description = "Prints the resolved versionName and versionCode."
    val printedName = resolvedVersionName
    val printedCode = resolvedVersionCode
    doLast {
        println("versionName=" + printedName)
        println("versionCode=" + printedCode)
    }
}

android {
    namespace = "com.tpn.tvnotify"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.tpn.tvnotify"
        // 26 is Android 8.0.
        minSdk = 26
        targetSdk = 35
        versionCode = resolvedVersionCode
        versionName = resolvedVersionName
        manifestPlaceholders["appLabel"] = "TVNotify Receiver"
    }

    signingConfigs {
        create("release") {
            storeFile = file(System.getenv("KEYSTORE_FILE") ?: "../keystore.jks")
            storePassword = System.getenv("KEYSTORE_PASSWORD")
            keyAlias = System.getenv("KEY_ALIAS")
            keyPassword = System.getenv("KEY_PASSWORD")
        }
    }

    buildTypes {
        // A debug build is a different app (com.tpn.tvnotify.debug) with its own label, so it
        // installs next to a release install and never hits a signature clash. Both builds listen
        // on port 7676, so only one of them can run at a time. The classes keep the namespace
        // above, so an activity is started as
        // com.tpn.tvnotify.debug/com.tpn.tvnotify.MainActivity.
        getByName("debug") {
            applicationIdSuffix = ".debug"
            manifestPlaceholders["appLabel"] = "TVNotify Receiver (debug)"
        }
        getByName("release") {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("release")
        }
    }

    testOptions {
        // android.util.Log and similar stubs return defaults in JVM unit tests.
        unitTests.isReturnDefaultValues = true
    }

    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}

kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

dependencies {
    implementation("org.nanohttpd:nanohttpd:2.3.1")
    testImplementation("junit:junit:4.13.2")
}
