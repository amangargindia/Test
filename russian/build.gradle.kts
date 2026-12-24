// The Russian project: Rus Reader inside Focus. A module of its own that knows nothing about Focus;
// Focus reaches it through one file (app/.../addons/RussianAddOn.kt). See docs/RUSSIAN_PROJECT.md, "Taking it out".
plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "app.rusreader"
    compileSdk = 36
    resourcePrefix = "rr_"
    // The app's release build leaves out what it thinks nobody uses; these rules travel with the module.
    defaultConfig { minSdk = 26; consumerProguardFiles("consumer-rules.pro") }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
    testOptions {
        // As in the app; the default is the lowest supported version.
        targetSdk = 36
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.maxHeapSize = "3g"
            // The whole trace of a failure, so that one that happens only on GitHub can be understood from its log.
            it.testLogging.exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
            it.maxParallelForks = (project.findProperty("testForks") ?: "1").toString().toInt()
            // -PrussianShots=<folder> makes the screen tests save a picture of every page.
            it.systemProperty("russian.shots", (project.findProperty("russianShots") ?: "").toString())
            // -PrussianLive=<seed> plays LiveTest against the real server, website and Kindle code running on this computer.
            it.systemProperty("russian.steps", (project.findProperty("russianSteps") ?: "").toString())
            it.systemProperty("russian.live", (project.findProperty("russianLive") ?: "").toString())
            it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
        }
    }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.work:work-runtime-ktx:2.10.5")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16.1")
    testImplementation("androidx.test:core-ktx:1.7.0")
    testImplementation("androidx.test.ext:junit-ktx:1.3.0")
    testImplementation("androidx.work:work-testing:2.10.5")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
