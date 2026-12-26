import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "app.coffeecalc.wear"
    compileSdk { version = release(37) { minorApiLevel = 1 } }

    defaultConfig {
        // Same id and key as the phone app, or the Wearable Data Layer will not connect them.
        applicationId = "app.dial.coffee"
        minSdk = 33
        targetSdk = 36
        versionCode = providers.gradleProperty("dialVersionCode").get().toInt()
        versionName = providers.gradleProperty("dialVersionName").get()
    }

    val keys = rootProject.file("keystore.properties").takeIf { it.exists() }?.let { f -> Properties().apply { f.inputStream().use(::load) } }
    signingConfigs {
        if (keys != null) create("release") {
            storeFile = file(keys.getProperty("storeFile"))
            storePassword = keys.getProperty("storePassword")
            keyAlias = keys.getProperty("keyAlias")
            keyPassword = keys.getProperty("keyPassword")
        }
    }

    // Same flavors as :app. play leaves out the installer (Google Play updates the watch app).
    flavorDimensions += "store"
    productFlavors {
        create("github") { dimension = "store" }
        // Play needs a distinct versionCode per bundle of one package: the watch bundle is dialVersionCode + 1000000.
        // github keeps dialVersionCode, because the phone's watch auto-update compares the two codes.
        create("play") {
            dimension = "store"
            versionCode = providers.gradleProperty("dialVersionCode").get().toInt() + 1_000_000
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            if (keys != null) signingConfig = signingConfigs.getByName("release")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
}

kotlin { jvmToolchain(17) }

dependencies {
    testImplementation("junit:junit:4.13.2")
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.wear.compose:compose-material3:1.7.2")
    implementation("androidx.wear.compose:compose-foundation:1.7.2")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("com.google.android.gms:play-services-wearable:20.0.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.11.0")
}
