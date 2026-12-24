import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.jk.worldclimbingtv"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.jk.worldclimbingtv"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        // Info screen shows the CI build number (local builds say so). versionCode stays 1 so a
        // local test build still installs over a release.
        versionName = System.getenv("GITHUB_RUN_NUMBER")?.let { "1.0 (build $it)" } ?: "1.0 (local build)"
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a")
            isUniversalApk = false
        }
    }

    signingConfigs {
        // The release key never lives in the repo: GitHub Actions passes it in from repository
        // secrets (SIGNING_* environment variables); local builds read signing/keystore.properties
        // (git-ignored). Without either, the release APK is built unsigned.
        val signingDir = rootProject.file("../signing")
        val props = Properties().apply {
            val f = signingDir.resolve("keystore.properties")
            if (f.exists()) f.inputStream().use { load(it) }
        }
        fun value(env: String, prop: String): String? =
            System.getenv(env)?.takeIf { it.isNotBlank() } ?: props.getProperty(prop)?.takeIf { it.isNotBlank() }
        val storePath = value("SIGNING_STORE_FILE", "storeFile")
        val keystore = storePath?.let { if (File(it).isAbsolute) File(it) else signingDir.resolve(it) }
        if (keystore != null && keystore.exists()) {
            create("release") {
                storeFile = keystore
                storePassword = value("SIGNING_STORE_PASSWORD", "storePassword")
                keyAlias = value("SIGNING_KEY_ALIAS", "keyAlias")
                keyPassword = value("SIGNING_KEY_PASSWORD", "keyPassword")
            }
        }
    }
    buildTypes {
        release {
            // R8 optimises the app, Compose and the other AndroidX/Kotlin code (much faster UI);
            // the SmartTube engine and its libraries are kept whole (reflection, JNI): see
            // proguard-rules.pro. No renaming, so crash reports stay readable.
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
        debug {
            // Same key as releases when available (debug builds install over them), else the
            // standard debug key.
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
        // BringIntoViewSpec (TV pivot scrolling for the lazy lists) is still marked experimental.
        // and FocusProperties.enter (row focus memory) is still experimental in compose-ui 1.7.
        freeCompilerArgs += listOf(
            "-opt-in=androidx.compose.foundation.ExperimentalFoundationApi",
            "-opt-in=androidx.compose.ui.ExperimentalComposeUiApi",
            // Strong skipping: composables skip when their arguments are the same instances (the
            // data classes hold lists, so they were never "stable" and re-rendered every time).
            "-P",
            "plugin:androidx.compose.compiler.plugins.kotlin:experimentalStrongSkipping=true",
        )
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.10"
    }
    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
        resources {
            excludes += setOf(
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*",
                "META-INF/*.kotlin_module",
                "META-INF/versions/9/previous-compilation-data.bin"
            )
        }
    }
}

dependencies {
    // SmartTube engine (sources from the ../SmartTube submodule, see settings.gradle.kts).
    implementation(project(":engine:sharedutils"))
    implementation(project(":engine:mediaserviceinterfaces"))
    implementation(project(":engine:youtubeapi"))
    implementation(project(":engine:exo-core"))
    implementation(project(":engine:exo-dash"))
    implementation(project(":engine:exo-hls"))
    implementation(project(":engine:exo-sabr"))
    implementation(project(":engine:exo-ui"))
    implementation(project(":engine:exo-okhttp"))
    implementation("com.squareup.okhttp3:okhttp:${rootProject.extra["okhttpVersion"]}")
    // Only to compile against the engine's YouTube API calls (HighBitrateLookup); it ships with it.
    compileOnly("com.squareup.retrofit2:retrofit:2.5.0")
    // The engine's sign-in hands back an RxJava Observable (same version the engine pins).
    implementation("io.reactivex.rxjava2:rxjava:${rootProject.extra["rxJavaVersion"]}")

    // UI: Compose for TV (tv-material, as Beam). Lists are the standard Compose 1.7 lazy layouts:
    // tv-foundation's alpha TvLazy* lists crash in D-pad focus search on Compose 1.6.
    implementation("androidx.tv:tv-material:1.0.0")
    implementation("androidx.activity:activity-compose:1.8.2")
    // Installs the baseline profile (src/main/baseline-prof.txt) on sideloaded installs.
    implementation("androidx.profileinstaller:profileinstaller:1.3.1")
    // QR codes on the Info screen (MIT).
    implementation("io.nayuki:qrcodegen:1.8.0")
    implementation("androidx.compose.ui:ui:1.7.8")
    implementation("androidx.compose.ui:ui-graphics:1.7.8")
    implementation("androidx.compose.foundation:foundation:1.7.8")
    implementation("androidx.compose.animation:animation:1.7.8")
    implementation("androidx.navigation:navigation-compose:2.7.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")
}
