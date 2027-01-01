import com.github.triplet.gradle.androidpublisher.ReleaseStatus
import com.github.triplet.gradle.androidpublisher.ResolutionStrategy

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.koin.compiler)
    // Generates R.raw.aboutlibraries from the dependencies of each build variant.
    alias(libs.plugins.aboutlibraries.android)
    alias(libs.plugins.kover)
    alias(libs.plugins.playUpload)
}

// Written by the GitHub workflow and ignored by git. Without it, release builds are unsigned.
val releaseKeystore = file("release.keystore")

// Key of the Google Play service account. Set "comicreader.playKeyFile" to its path in
// ~/.gradle/gradle.properties. On GitHub the plugin reads ANDROID_PUBLISHER_CREDENTIALS instead.
val playKeyFile = providers.gradleProperty("comicreader.playKeyFile").orNull?.let(::file)

android {
    namespace = "eu.kutscheid.comicreader"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "eu.kutscheid.comicreader"
        minSdk = 28
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (releaseKeystore.exists()) {
            create("release") {
                keyAlias = "release-key"
                keyPassword = System.getenv("KEY_STORE_KEY_PASSWORD")
                storeFile = releaseKeystore
                storePassword = System.getenv("KEY_STORE_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            // Installs next to the version from the store.
            applicationIdSuffix = ".debug"
        }
        release {
            signingConfig = signingConfigs.findByName("release")
            optimization {
                enable = true
                packageScope = setOf(
                    "androidx.**", "kotlin.**", "kotlinx.**", "org.apache.commons.**",
                )
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
}

play {
    enabled = playKeyFile != null || System.getenv("CI") == "true"
    playKeyFile?.let(serviceAccountCredentials::set)
    // Uses the version code after the highest one on Play.
    resolutionStrategy = ResolutionStrategy.AUTO
    defaultToAppBundles = true
    track = "internal"
    releaseStatus = ReleaseStatus.COMPLETED
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.aboutlibraries.compose.m3)
    implementation(libs.aboutlibraries.core)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.commons.compress)
    implementation(platform(libs.koin.bom))
    implementation(libs.koin.androidx.compose)
    implementation(libs.koin.annotations)
    implementation(libs.kermit)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.core)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}