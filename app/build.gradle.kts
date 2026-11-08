plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
val testBuildNumber = providers.gradleProperty("testBuildNumber").orNull
val testVersionCode = testBuildNumber?.toIntOrNull() ?: 1
require(testBuildNumber == null || (testBuildNumber.toIntOrNull() != null && testVersionCode in 1..2100000000)) { "testBuildNumber must be an integer between 1 and 2100000000" }
android {
    namespace = "io.github.mouldybread.tvnotify"
    compileSdk = 35
    defaultConfig {
        applicationId = "io.github.mouldybread.tvnotify"
        minSdk = 26
        targetSdk = 34
        versionCode = testVersionCode
        versionName = if (testBuildNumber != null) "0.1.0-dev.$testBuildNumber" else "0.1.0-dev"
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies { implementation("org.nanohttpd:nanohttpd:2.3.1") }
