import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.room)
}

android {
    namespace = "com.gregmking.refrain"
    // Android 17 QPR2 (37.2): current Compose libraries require at least 37.1.
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "com.gregmking.refrain"
        minSdk = 33
        targetSdk = 37
        // Bump versionName for each release; versionCode follows it (1.2.3 -> 10203), so an
        // update always installs over the previous one.
        versionName = "1.5.0"
        // A suffix ("1.0.1-beta") is ignored; each part must stay under 100 so codes never collide.
        versionCode = versionName!!.substringBefore('-').split(".").map(String::toInt).let { (a, b, c) ->
            require(b < 100 && c < 100) { "versionName parts after the first must be under 100: $versionName" }
            a * 10000 + b * 100 + c
        }
    }

    // Release signing. The key and its passwords live outside the repo: keystore.properties
    // (git-ignored) in the project root names them. See CONTRIBUTING.md › Release builds.
    val signingProps = rootProject.file("keystore.properties").takeIf { it.exists() }?.let { file ->
        Properties().apply { file.inputStream().use(::load) }
    }
    signingConfigs {
        if (signingProps != null) create("release") {
            storeFile = file(signingProps.getProperty("storeFile"))
            storePassword = signingProps.getProperty("storePassword")
            keyAlias = signingProps.getProperty("keyAlias")
            keyPassword = signingProps.getProperty("keyPassword")
        }
    }

    buildTypes {
        debug {
            // Debug builds install beside the release build as "Refrain Debug", with their own data.
            // ./gradlew installDebug -PfirstRunTest installs another separate copy, for testing
            // the first-run flow without resetting either.
            applicationIdSuffix = if (project.hasProperty("firstRunTest")) ".firstrun" else ".debug"
            // English (XA) and Arabic (XB) in Developer options: accented, longer text and a
            // mirrored layout, to catch clipped or hard-coded text before any translation exists.
            isPseudoLocalesEnabled = true
        }
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // Lists Refrain's languages for Android's per-app language setting (Settings › Apps ›
    // Refrain › Language), from the values-xx folders. The default language is in
    // res/resources.properties.
    androidResources {
        generateLocaleConfig = true
    }

    lint {
        // A language ships only when it's complete: a missing or stray translation fails the build.
        error += listOf("MissingTranslation", "ExtraTranslation")
    }

    packaging {
        resources {
            // Read only by kotlin-reflect and the coroutines debug agent, neither of which the app uses.
            excludes += listOf("/kotlin/**", "/DebugProbesKt.bin")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true // version name for Settings › About
    }
}

room {
    schemaDirectory("$projectDir/schemas")
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.material3)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.kotlinx.serialization.core)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.coil.compose)
    implementation(libs.reorderable) // drag to reorder the queue
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.media3.ui.compose)
    implementation(libs.androidx.media3.inspector) // reads lyrics embedded in song files
    implementation(libs.kotlinx.coroutines.guava)
    implementation(libs.material.color.utilities)

    implementation(libs.androidx.profileinstaller)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    // Database migration tests run on the JVM under Robolectric, from the exported schemas.
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.media3.test.utils) // fake clock and media for player tests
    testImplementation(libs.androidx.media3.test.utils.robolectric)
    testImplementation(libs.androidx.test.core)
}
