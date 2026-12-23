plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
}

android {
    namespace = "app.focusproject"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.focusproject"
        minSdk = 26
        targetSdk = 36
        // The same code as 1.31.0 on purpose, so either can be put over the other: they share a database. The other build called
        // 1.31.0 (pull request #6) has a newer one, which this app cannot open; with an equal code that build can be put back.
        versionCode = 39
        versionName = "1.33.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk {
            // Phones (64-bit ARM) and the 64-bit emulator.
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
        externalNativeBuild {
            cmake {
                arguments += listOf("-DANDROID_STL=c++_static")
            }
        }
    }
    ndkVersion = "27.0.12077973"
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    // One fixed key for every build, so a new APK always installs over the old one
    // and the on-device database is kept. Not a secret: it only identifies this app.
    signingConfigs {
        create("fixed") {
            storeFile = file("signing/focusproject.jks")
            storePassword = "focusproject"
            keyAlias = "focusproject"
            keyPassword = "focusproject"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("fixed")
        }
        release {
            // See proguard-rules.pro. Check a release build on a phone or emulator after adding a library.
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("fixed")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.maxHeapSize = "3g"
            // -PtestForks=3 runs the test classes in that many processes at once; each has its own data.
            it.maxParallelForks = (project.findProperty("testForks") ?: "1").toString().toInt()
            // Optional: -PlifeShots=<folder> makes LifeFlowTest save a picture of every Life screen.
            it.systemProperty("life.shots", (project.findProperty("lifeShots") ?: "").toString())
            // -PfocusShots=<folder>: pictures of the project switcher and the Russian project (V132Test).
            it.systemProperty("focus.shots", (project.findProperty("focusShots") ?: "").toString())
            // The Life screen walk-through shares the on-disk app data with AppFlowTest, so the two cannot run in one JVM.
            // Run it on its own: ./gradlew testDebugUnitTest -PlifeFlow -PtestForks=3 --tests "app.focusproject.LifeFlow*"
            // Each walk starts a fresh app, so each has a process of its own.
            if (project.hasProperty("lifeFlow")) it.setForkEvery(1) else it.exclude("**/LifeFlow*")
            // -PspeedTest fills a database with three years of made-up data and prints how long the heavy readers take (SpeedTest).
            if (project.hasProperty("speedTest")) it.systemProperty("speedTest", "1")
            if (project.hasProperty("seedTo")) it.systemProperty("seedTo", project.property("seedTo").toString())
            if (project.hasProperty("speedPages")) it.systemProperty("speedPages", project.property("speedPages").toString())
            // Robolectric downloads Android jars; use Google's Maven Central mirror.
            it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
            // Optional real Whisper check: -PwhisperDir=<folder with a host libfocuswhisper.so, models and jfk.wav>
            it.systemProperty("whisper.dir", (project.findProperty("whisperDir") ?: "").toString())
        }
    }
    // Room schema history, readable by the migration tests (debug only; release is unaffected).
    sourceSets.getByName("debug").assets.srcDir("$projectDir/schemas")
    packaging {
        jniLibs {
            // sherpa-onnx's C and C++ APIs are not used; the app talks to it through its JNI library.
            excludes += listOf("**/libsherpa-onnx-c-api.so", "**/libsherpa-onnx-cxx-api.so")
            // Natural voices are for phones (64-bit ARM); the x86_64 emulator falls back to the phone voice.
            excludes += listOf("lib/x86_64/libonnxruntime.so", "lib/x86_64/libsherpa-onnx-jni.so")
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.10.01")
    // The project "Russian"; see docs/RUSSIAN_PROJECT.md for taking it out.
    implementation(project(":russian"))
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.animation:animation")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-service:2.9.4")
    implementation("androidx.navigation:navigation-compose:2.9.5")
    implementation("androidx.documentfile:documentfile:1.1.0")
    implementation("androidx.webkit:webkit:1.14.0")
    // Makes attached videos smaller (notes/Shrink.kt).
    implementation("androidx.media3:media3-transformer:1.8.0")
    implementation("androidx.media3:media3-effect:1.8.0")
    implementation("ru.noties:jlatexmath-android:0.2.0")
    implementation("ru.noties:jlatexmath-android-font-greek:0.2.0")
    implementation("ru.noties:jlatexmath-android-font-cyrillic:0.2.0")
    // Builds a full Material 3 colour scheme from the project's colour.
    implementation("com.materialkolor:material-kolor:4.0.5")
    // Home-screen widgets.
    implementation("androidx.glance:glance-appwidget:1.1.1")
    implementation("androidx.glance:glance-material3:1.1.1")
    implementation("androidx.work:work-runtime-ktx:2.10.5")
    // On-phone natural voices (Kokoro, Piper) through ONNX Runtime.
    implementation("com.github.k2-fsa:sherpa-onnx:1.13.4")
    // Google sign-in consent for the Drive backup (drive.file scope only).
    implementation("com.google.android.gms:play-services-auth:21.6.0")

    implementation("androidx.room:room-runtime:2.8.3")
    implementation("androidx.room:room-ktx:2.8.3")
    ksp("androidx.room:room-compiler:2.8.3")

    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16.1")
    testImplementation("androidx.test:core-ktx:1.7.0")
    testImplementation("androidx.test.ext:junit-ktx:1.3.0")
    testImplementation("androidx.work:work-testing:2.10.5")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("androidx.room:room-testing:2.8.3")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    // DeviceTest: what only a real Android can do (codecs, the WebView's PDF writer). Not part of the app.
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test:core-ktx:1.7.0")
    androidTestImplementation("androidx.test.ext:junit-ktx:1.3.0")
}
