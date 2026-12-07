import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// ─── Release configuration that must not live in the source ──────────────────
//
// The production address and the signing key are supplied at build time; neither
// belongs in git. Without keystore.properties the release build is unsigned, which
// Google Play rejects, so the file has to exist before the first upload
// (see PLAY_RELEASE.md).

/** Where the release build points. The placeholder is caught before a bundle is built. */
val releaseApiUrl: String = (project.findProperty("gomoku.apiBaseUrl") as String?)
    ?: "https://api.gomoku.invalid"

val placeholderHost = "api.gomoku.invalid"

// What goes to the stores must actually be able to reach a server: refuse to
// build a bundle or a release APK while the address is still the placeholder.
// The guard covers both artifacts — an APK assembled without the flag used to
// ship silently and then fail on the phone with "the server did not answer in
// time", with empty server logs (the request never left the device).
val verifyReleaseApiUrl = tasks.register("verifyReleaseApiUrl") {
    doLast {
        if (releaseApiUrl.contains(placeholderHost) && !project.hasProperty("gomoku.allowPlaceholderApi")) {
            throw GradleException(
                "gomoku.apiBaseUrl is still the placeholder ($releaseApiUrl).\n" +
                    "Build with the real address, for example:\n" +
                    "  ./gradlew assembleRelease bundleRelease -Pgomoku.apiBaseUrl=https://api.example.com\n" +
                    "(add -Pgomoku.allowPlaceholderApi to build a test artifact anyway)"
            )
        }
    }
}

tasks.matching { it.name == "bundleRelease" || it.name == "assembleRelease" }.configureEach {
    dependsOn(verifyReleaseApiUrl)
}

/** Signing material, read from keystore.properties next to this repository. */
val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties().apply {
    if (keystorePropertiesFile.exists()) {
        keystorePropertiesFile.inputStream().use { load(it) }
    }
}
val hasReleaseKeystore = keystorePropertiesFile.exists()

android {
    namespace = "com.oldmermaidman.gomoku"
    // compileSdk 37 = installed platform (android-37.0); targetSdk 36 is what
    // Google Play requires for new apps and updates in 2026.
    compileSdk = 37

    defaultConfig {
        applicationId = "com.oldmermaidman.gomoku"
        minSdk = 26
        targetSdk = 36
        versionCode = 45
        versionName = "1.44"

        // Only the shipped languages. Without this the libraries drag in their own
        // translations, and a device in a language the app does not ship would mix
        // them with our English (see README.md, "Localization").
        resourceConfigurations += listOf(
            "en", "ru", "uk", "be", "kk", "es", "de", "fi", "hi", "zh", "ja"
        )

        // The native Rapfi engine is provided only for arm64-v8a (see TZ §7).
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    signingConfigs {
        if (hasReleaseKeystore) {
            create("release") {
                storeFile = rootProject.file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            // 10.0.2.2 is the host machine as seen from the Android emulator. A phone
            // on USB reaches the host through `adb reverse tcp:8080 tcp:8080` and then
            // needs 127.0.0.1; override without touching the source:
            //   ./gradlew assembleDebug -Pgomoku.apiBaseUrl=http://127.0.0.1:8080
            val debugApi = (project.findProperty("gomoku.apiBaseUrl") as String?)
                ?: "http://10.0.2.2:8080"
            buildConfigField("String", "API_BASE_URL", "\"$debugApi\"")
        }
        release {
            // The address comes from the command line (see the top of this file) and is
            // caught by verifyReleaseApiUrl before a bundle is produced. Release builds
            // only speak HTTPS: cleartext is allowed in src/debug/AndroidManifest.xml
            // and nowhere else.
            buildConfigField("String", "API_BASE_URL", "\"$releaseApiUrl\"")
            if (hasReleaseKeystore) {
                signingConfig = signingConfigs.getByName("release")
            }
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        viewBinding = true
        // Crash reports carry the version of the build they came from.
        buildConfig = true
    }

    testOptions {
        unitTests {
            // The network layer logs through android.util.Log. On the JVM that class is
            // a stub, so without this flag every logged failure would throw instead of
            // reaching the assertion the test is about.
            isReturnDefaultValues = true
        }
    }

    lint {
        // "A newer version is available" is not a defect: the pinned versions are the
        // ones this project was built and tested against (see README.md, §16).
        disable += "NewerVersionAvailable"
    }

    // Force native libs (incl. the shipped Rapfi binary, renamed to librapfi.so)
    // to be extracted to nativeLibraryDir, the only place Android 10+ allows exec().
    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }
}

// Kotlin compiler options. The old `android { kotlinOptions { … } }` DSL is
// deprecated and warns on every build, so the compilerOptions DSL is used.
kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.activity:activity-ktx:1.13.0")
    implementation("androidx.appcompat:appcompat:1.8.0")
    implementation("com.google.android.material:material:1.14.0")
    implementation("androidx.constraintlayout:constraintlayout:2.2.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.11.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.11.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")

    // Network layer (TZ §11.2): one OkHttp client for REST and the WebSocket, and
    // kotlinx.serialization for the DTOs — no reflection, so the DTOs stay testable.
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")

    // JVM unit tests for the built-in engine (it has no Android dependencies).
    testImplementation("junit:junit:4.13.2")
    // MockWebServer drives the REST client and the socket against a local server.
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
}
