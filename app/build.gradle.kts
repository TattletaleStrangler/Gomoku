import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// ─── Release configuration that must not live in the source ──────────────────
//
// The signing key is supplied at build time and belongs nowhere in git: without
// keystore.properties the release build is unsigned, which Google Play rejects,
// so the file has to exist before the first upload (see PLAY_RELEASE.md).
//
// The server address is no longer a build-time secret: the «prod» flavor states
// the production URL in the open, the «dev» flavor states the emulator's view of
// the host (10.0.2.2). -Pgomoku.apiBaseUrl still overrides whichever flavor is
// built — that is how a phone on USB gets http://127.0.0.1:8080 with adb reverse.

/** The production address: what stores and phones must reach. */
val prodApiUrl: String = (project.findProperty("gomoku.apiBaseUrl") as String?)
    ?: "https://mermaidman.duckdns.org"

/** The development address: the host machine as the emulator sees it. */
val devApiUrl: String = (project.findProperty("gomoku.apiBaseUrl") as String?)
    ?: "http://10.0.2.2:8080"

val placeholderHost = "api.gomoku.invalid"

// A release must reach a real server: refuse to build a bundle or a release APK
// while the address is still the placeholder. The guard covers both artifacts —
// an APK assembled without the flag used to ship silently and then fail on the
// phone with "the server did not answer in time", with empty server logs (the
// request never left the device). With the prod flavor it passes on its own; it
// fires again only if someone points -Pgomoku.apiBaseUrl at the placeholder.
val verifyReleaseApiUrl = tasks.register("verifyReleaseApiUrl") {
    doLast {
        if (prodApiUrl.contains(placeholderHost) && !project.hasProperty("gomoku.allowPlaceholderApi")) {
            throw GradleException(
                "gomoku.apiBaseUrl was overridden with the placeholder ($prodApiUrl).\n" +
                    "Build the prod flavor without that override, for example:\n" +
                    "  ./gradlew assembleProdRelease bundleProdRelease\n" +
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
        versionCode = 49
        versionName = "1.48"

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

    // Where the app looks for its server. Emulator work and phone work are
    // separate variants, so one build never surprises the other:
    //   devDebug    — «Run» onto the emulator, talks to the host's Backend;
    //   prodDebug   — debuggable build for a phone, talks to the real server;
    //   prodRelease — the store artifact (devRelease is disabled below).
    // -Pgomoku.apiBaseUrl overrides whichever flavor is built (a phone on USB
    // reaches the host through `adb reverse tcp:8080 tcp:8080` and then wants
    // http://127.0.0.1:8080).
    flavorDimensions += "server"
    productFlavors {
        create("dev") {
            dimension = "server"
            buildConfigField("String", "API_BASE_URL", "\"$devApiUrl\"")
        }
        create("prod") {
            dimension = "server"
            // Release builds only speak HTTPS: cleartext is allowed in
            // src/debug/AndroidManifest.xml and nowhere else.
            buildConfigField("String", "API_BASE_URL", "\"$prodApiUrl\"")
        }
    }

    buildTypes {
        debug {
        }
        release {
            // The address comes from the flavor (see above); the guard at the top
            // of this file keeps a placeholder out of any store artifact.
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

// A dev release would be a signed APK aimed at the emulator's host: nobody
// should be able to build it. Excluding the variant leaves assembleRelease
// and bundleRelease with the single store artifact, prodRelease.
androidComponents {
    beforeVariants(selector().withFlavor("server" to "dev")) { variant ->
        variant.enable = variant.buildType == "debug"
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
