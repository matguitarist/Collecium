import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "io.github.matguitarist.collecium"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.matguitarist.collecium"
        minSdk = 31
        targetSdk = 36
        versionCode = 5
        versionName = "0.2.1"
        // The release's name; debug and test copies set their own below.
        manifestPlaceholders["appLabel"] = "@string/app_name"
        // Sync with Google Drive needs Collecium's Google Cloud project, with an Android client for each package and key.
        buildConfigField("boolean", "GOOGLE_DRIVE", "true")
    }

    // The release key: android/keystore.properties, git-ignored.
    val keystoreFile = rootProject.file("keystore.properties")
    val props = Properties().apply { if (keystoreFile.exists()) keystoreFile.inputStream().use { load(it) } }
    val releaseKey = props.getProperty("storeFile")
    signingConfigs {
        if (releaseKey != null) create("release") {
            storeFile = file(releaseKey)
            storeType = "PKCS12"
            storePassword = props.getProperty("storePassword")
            keyAlias = props.getProperty("keyAlias")
            keyPassword = props.getProperty("keyPassword")
        }
    }

    buildTypes {
        release {
            if (releaseKey != null) signingConfig = signingConfigs.getByName("release")
        }
        debug {
            // -PlikeRelease measures: a debuggable app checks every native call, and is slower.
            isDebuggable = !project.hasProperty("likeRelease")
            applicationIdSuffix = if (project.hasProperty("testCopy")) ".test" else ".debug"
            // Never mistaken for the release: its own name, and amber stripes behind the icon (src/debug/res).
            manifestPlaceholders["appLabel"] = if (project.hasProperty("testCopy")) "Collecium Test" else "Collecium Debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true
        // The cases both sides of the app are held to.
        unitTests.all { it.systemProperty("shared", rootProject.file("../shared").path) }
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.compose.icons)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime)
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.coroutines)
    implementation(libs.serialization)
    implementation(libs.work)
    implementation(libs.androidlib.download)
    implementation(libs.androidlib.image)
    implementation(libs.androidlib.barcode)
    implementation(libs.androidlib.shell)
    implementation(libs.androidlib.store)
    implementation(libs.androidlib.sync)
    testImplementation(libs.junit)
    // Android's own SQLite, for the library's tests.
    testImplementation(libs.robolectric)
}
