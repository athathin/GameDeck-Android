import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "com.athathin.gamedeck"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.athathin.gamedeck"
        minSdk = 26          // Android 8.0: almost every phone in use
        targetSdk = 35
        // (-PtestVersionCode / -PtestVersionName: only to build a "newer" copy when testing the self-update)
        versionCode = (findProperty("testVersionCode") as String?)?.toInt() ?: 7
        versionName = (findProperty("testVersionName") as String?) ?: "0.5.0"

        // where the self-update looks for a newer GameDeck (-PupdateApi: a local test server instead)
        val updateApi = (findProperty("updateApi") as String?) ?: "https://api.github.com/repos/athathin/GameDeck-Android/releases/latest"
        buildConfigField("String", "UPDATE_API", "\"$updateApi\"")
    }

    // Two editions, like on the PC: "GameDeck Beta" (its own app id, name and the PC Beta's icon) installs next to "GameDeck"
    flavorDimensions += "edition"
    productFlavors {
        create("beta") {
            dimension = "edition"
            applicationIdSuffix = ".beta"
            versionNameSuffix = "-beta"
            resValue("string", "app_name", "GameDeck Beta")
            buildConfigField("boolean", "SELF_UPDATE", "false")   // (like the PC's Beta: it never updates itself)
        }
        create("official") {
            dimension = "edition"
            resValue("string", "app_name", "GameDeck")
            buildConfigField("boolean", "SELF_UPDATE", "true")
        }
    }

    // The release key lives outside the repo: the gradle property "gamedeck.signing" (in ~/.gradle/gradle.properties) names a
    // file with storeFile, storePassword, keyAlias and keyPassword. Without it, a release build is signed with the debug key
    // (fine for trying it; it can't update a published GameDeck).
    val releaseKey = (findProperty("gamedeck.signing") as String?)?.let(::file)?.takeIf { it.exists() }?.let { f ->
        Properties().apply { f.inputStream().use { load(it) } }
    }
    signingConfigs {
        if (releaseKey != null) create("release") {
            storeFile = file(releaseKey.getProperty("storeFile"))
            storePassword = releaseKey.getProperty("storePassword")
            keyAlias = releaseKey.getProperty("keyAlias")
            keyPassword = releaseKey.getProperty("keyPassword")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("androidx.work:work-runtime-ktx:2.10.0")         // break reminder, weekly recap, battery, daily backup
    implementation("androidx.documentfile:documentfile:1.0.1")      // the daily backup's folder

    // the QR code scanner of Google Play services: no camera permission, the scanner runs in Play services
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
    // (the scanner brings an old Fragment library; with it, Android's file pickers (registerForActivityResult) can misfire)
    implementation("androidx.fragment:fragment-ktx:1.8.5")

    testImplementation("junit:junit:4.13.2")
}
