import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.psyberition.arcessa"
    compileSdk = 37
    compileSdkMinor = 1

    defaultConfig {
        applicationId = "com.psyberition.arcessa"
        minSdk = 26
        targetSdk = 36
        versionCode = 70
        versionName = "1.6.0"
    }

    // Release signing for the GitHub build (and, through release.sh, the F-Droid build). The Arcessa release
    // keystore lives outside the repo; its path and passwords come from local.properties (sideload.keystore=...)
    // or the ARCESSA_SIDELOAD_KEYSTORE / _STORE_PASSWORD / _KEY_ALIAS / _KEY_PASSWORD environment variables,
    // which release.sh sets. Without a keystore the build falls back to debug signing (CI, local test builds).
    signingConfigs {
        create("githubRelease") {
            val local = Properties().apply {
                rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
            }
            fun setting(key: String, env: String): String? =
                local.getProperty(key) ?: System.getenv(env)
            val path = setting("sideload.keystore", "ARCESSA_SIDELOAD_KEYSTORE")
            if (path != null && file(path).exists()) {
                storeFile = file(path)
                storePassword = setting("sideload.storePassword", "ARCESSA_SIDELOAD_STORE_PASSWORD") ?: "android"
                keyAlias = setting("sideload.keyAlias", "ARCESSA_SIDELOAD_KEY_ALIAS") ?: "androiddebugkey"
                keyPassword = setting("sideload.keyPassword", "ARCESSA_SIDELOAD_KEY_PASSWORD") ?: "android"
            } else {
                initWith(signingConfigs.getByName("debug"))
            }
        }
    }

    // Upload key for the Play bundle (Play App Signing re-signs what Play delivers). Same pattern as the
    // sideload key: path and passwords come from local.properties (play.keystore=...) or the
    // ARCESSA_PLAY_KEYSTORE / _STORE_PASSWORD / _KEY_ALIAS / _KEY_PASSWORD environment variables.
    // Without a keystore the play build falls back to debug signing.
    signingConfigs {
        create("playUpload") {
            val local = Properties().apply {
                rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
            }
            fun setting(key: String, env: String): String? =
                local.getProperty(key) ?: System.getenv(env)
            val path = setting("play.keystore", "ARCESSA_PLAY_KEYSTORE")
            if (path != null && file(path).exists()) {
                storeFile = file(path)
                storePassword = setting("play.storePassword", "ARCESSA_PLAY_STORE_PASSWORD")
                keyAlias = setting("play.keyAlias", "ARCESSA_PLAY_KEY_ALIAS") ?: "arcessa-play-upload"
                keyPassword = setting("play.keyPassword", "ARCESSA_PLAY_KEY_PASSWORD")
            } else {
                initWith(signingConfigs.getByName("debug"))
            }
        }
    }

    // The GitHub build checks GitHub Releases and links to the download; the Play and F-Droid builds have no update code.
    flavorDimensions += "distribution"
    productFlavors {
        create("github") {
            dimension = "distribution"
            signingConfig = signingConfigs.getByName("githubRelease")
        }
        // Play build. No INTERNET permission, no update code. Signed with the Play upload key when
        // one is configured (see playUpload above).
        create("play") {
            dimension = "distribution"
            signingConfig = signingConfigs.getByName("playUpload")
        }
        // F-Droid build: no update code, no INTERNET permission, no signingConfig (F-Droid signs it, or
        // you sign the unsigned release APK yourself with apksigner for a reproducible-build reference).
        create("fdroid") {
            dimension = "distribution"
        }
        // Screenshot build. Its own application id, so it installs beside the real launcher and
        // does not share its settings. No signingConfig: debug uses the debug keystore. Release
        // signing of the github flavor is unchanged, and this flavor has no release variant.
        create("demo") {
            dimension = "distribution"
            applicationIdSuffix = ".demo"
        }
    }

    // Pass-through demo hooks for the real flavors. Kotlin compiles kotlin.directories;
    // the demo flavor has its own DemoMode and does not see this directory.
    sourceSets {
        getByName("github") {
            kotlin.directories.add("src/standard/java")
        }
        getByName("play") {
            kotlin.directories.add("src/standard/java")
        }
        getByName("fdroid") {
            kotlin.directories.add("src/standard/java")
        }
    }

    buildTypes {
        release {
            // R8: shrink, optimize and obfuscate the code, and drop unused resources. Keep rules are in
            // proguard-rules.pro. F-Droid builds this too, and the output is reproducible (same toolchain,
            // no paths or VCS data in the APK).
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Keep the git commit and repository URL out of the APK, so builds from different
            // checkouts (yours, F-Droid's) come out byte for byte the same.
            vcsInfo.include = false
            // Include native debug symbols in the Play bundle, so Play Console can symbolicate native
            // crashes and stops warning that the bundle has native code without debug symbols.
            ndk {
                debugSymbolLevel = "SYMBOL_TABLE"
            }
        }
    }

    buildFeatures {
        compose = true
    }

    // No Google "dependency info" block in APKs or bundles: F-Droid rejects it, and it keeps APK builds reproducible.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
}

// Keep assembleRelease and the release script on github, play and fdroid. The demo APK is debug-signed.
androidComponents {
    beforeVariants { builder ->
        if (builder.name == "demoRelease") builder.enable = false
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.palette)
    // Screen-lock prompt for hidden apps (Apache-2.0). Brings androidx.fragment, for FragmentActivity.
    implementation(libs.androidx.biometric)

    testImplementation(libs.junit)
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    // Real org.json for the updater's release-parsing tests (the Android stubs throw on the JVM).
    "testGithubImplementation"("org.json:json:20240303")
}
