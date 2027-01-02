import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.detekt)
    alias(libs.plugins.kover)
}

// The signing key never lives in the repository: the release workflow passes it in from the secrets of
// GitHub Actions. Without it (a developer's machine, a pull request) a release build stays unsigned.
val keystoreFile: String? = System.getenv("KEYSTORE_FILE")

// The language model's key comes the same way, when the owner of a private copy put it there, and ends up inside the
// app file: whoever has that file has the key.
val modelKey = System.getenv("LLM_API_KEY").orEmpty().trim()
require(modelKey.all { it in '!'..'~' && it !in "\"\\" }) { "LLM_API_KEY has a character that no key has" }

android {
    namespace = "com.dchernykh.healthyalice.mobile"
    compileSdk = 37

    defaultConfig {
        applicationId = providers.gradleProperty("applicationId").get()
        // Android 12: the first to choose a Bluetooth microphone by setCommunicationDevice and to let an
        // app update itself without asking each time.
        minSdk = 31
        targetSdk = 36

        versionCode = rootProject.extra["versionNumber"] as Int
        versionName = versionCode.toString()

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Where the app looks for its next version. GitHub Actions names the repository it builds, so the
        // app of a copy follows that copy; one built on a developer's machine follows nobody.
        buildConfigField("String", "REPOSITORY", "\"${System.getenv("GITHUB_REPOSITORY").orEmpty()}\"")
        buildConfigField("String", "LLM_API_KEY", "\"$modelKey\"")

        // What phones run. The speech library carries 10 MB for each.
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    // The harness travels inside the app exactly as the owner wrote it.
    sourceSets {
        getByName("main") {
            assets.directories.add(rootProject.file("harness").path)
        }
    }

    signingConfigs {
        if (keystoreFile != null) {
            create("release") {
                storeFile = file(keystoreFile)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = "healthy-alice"
                keyPassword = System.getenv("KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            // The emulators of CI.
            ndk {
                abiFilters += "x86_64"
            }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    lint {
        abortOnError = true
        // lintDebug in CI covers analysis; skip the duplicate release lint pass.
        checkReleaseBuilds = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
    }
}

ktlint {
    android.set(true)
}

detekt {
    buildUponDefaultConfig = true
    config.setFrom(rootProject.file("config/detekt/detekt.yml"))
}

// What is shipped and unit-tested is pinned. Regenerate with the "Update lockfiles" workflow or
// `./gradlew :mobile:dependencies --write-locks`.
listOf(
    "debugRuntimeClasspath",
    "releaseRuntimeClasspath",
    "debugUnitTestRuntimeClasspath",
    "releaseUnitTestRuntimeClasspath",
).forEach { configurationName ->
    configurations.matching { it.name == configurationName }.configureEach {
        resolutionStrategy.activateDependencyLocking()
    }
}

dependencies {
    implementation(project(":core"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.work.runtime)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.play.services.wearable)
    implementation(libs.vosk)

    testImplementation(libs.junit)

    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
}
