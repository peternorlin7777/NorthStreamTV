plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "com.northstream.tv"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.northstream.tv"
        // Android TV 7.0+. Kept low so cheap TV boxes and phones can install the APK.
        minSdk = 24
        targetSdk = 34
        // 2.3.0: den strommande filmkatalogen med CRC-verifierad cache, stor text och de nya
        // fokusvagarna. Samma applicationId och signeringsnyckel som tidigare, sa APK:n
        // installeras som en uppdatering av 2.2.3 och appdata bevaras.
        versionCode = 11
        versionName = "2.3.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // One signing key for every build, committed on purpose: CI used to sign with a debug key that
    // each runner generated fresh, so every APK had a different signature. Android then refuses the
    // APK as an update and the app has to be uninstalled first, which throws away the login and the
    // saved channel list. The key below is a debug key, not a release secret, and it is the same
    // one the local machine uses (password "northstream", alias "northstream").
    val sharedKeystore = rootProject.file("keystore/northstream-debug.jks")
    signingConfigs {
        if (sharedKeystore.exists()) {
            create("shared") {
                storeFile = sharedKeystore
                storePassword = "northstream"
                keyAlias = "northstream"
                keyPassword = "northstream"
            }
        }
    }

    buildTypes {
        debug {
            signingConfigs.findByName("shared")?.let { signingConfig = it }
        }
        release {
            // Signed with the same shared key as debug (and as every published APK since 2.0.0), so
            // the release APK installs over the previous version and keeps the app data. Never
            // leave this unsigned: an unsigned release APK cannot be installed at all.
            signingConfigs.findByName("shared")?.let { signingConfig = it }
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
        // Robolectric needs the merged resources/assets (demo playlist) and the debug manifest.
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.00")
    implementation(composeBom)
    testImplementation(composeBom)
    androidTestImplementation(composeBom)

    // Compose for TV
    implementation("androidx.tv:tv-material:1.0.0")
    // Material 3 for the phone layout that shares this codebase.
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.runtime:runtime")

    // Android core / lifecycle / activity
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.5")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.5")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.5")

    // Media3 / ExoPlayer
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.4.1")
    implementation("androidx.media3:media3-exoplayer-dash:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")
    // A MediaSession couples the existing player to the system's media controls. No
    // MediaSessionService is used (and must not be added): playback stays inside the activity.
    implementation("androidx.media3:media3-session:1.4.1")

    // Networking + JSON
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    // Channel logos
    implementation("io.coil-kt:coil-compose:2.7.0")

    // Unit tests (JVM, no device required)
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")

    // Compose UI tests on the JVM (Robolectric): taps, D-pad key presses and navigation.
    testImplementation("org.robolectric:robolectric:4.13")
    testImplementation("androidx.test:core-ktx:1.6.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")

    // Instrumented tests on a phone or emulator: the real player, system Back and storage.
    androidTestImplementation("androidx.test:core-ktx:1.6.1")
    androidTestImplementation("androidx.test:runner:1.5.0")
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.5.0")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")

    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
