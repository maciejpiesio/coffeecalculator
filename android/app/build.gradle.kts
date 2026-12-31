import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "app.coffeecalc"
    compileSdk { version = release(37) { minorApiLevel = 1 } }

    defaultConfig {
        // Public id; never change it after the first release, or installs cannot update.
        applicationId = "app.dial.coffee"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Each test runs in its own process with cleared app data (AppState and TimerState are process singletons).
        testInstrumentationRunnerArguments["clearPackageData"] = "true"
        minSdk = 36
        targetSdk = 36
        // Shared with :wear, see gradle.properties.
        versionCode = providers.gradleProperty("dialVersionCode").get().toInt()
        versionName = providers.gradleProperty("dialVersionName").get()
    }

    // Release signing reads android/keystore.properties (gitignored). Without it, release builds stay unsigned.
    val keys = rootProject.file("keystore.properties").takeIf { it.exists() }?.let { f -> Properties().apply { f.inputStream().use(::load) } }
    signingConfigs {
        if (keys != null) create("release") {
            storeFile = file(keys.getProperty("storeFile"))
            storePassword = keys.getProperty("storePassword")
            keyAlias = keys.getProperty("keyAlias")
            keyPassword = keys.getProperty("keyPassword")
        }
    }

    // Shared recipe/water data is served straight from the monorepo, no copy in git.
    sourceSets["main"].assets.srcDir("../../shared/data")

    androidResources { generateLocaleConfig = true }

    // github: GitHub Releases / Obtainium, carries the watch APK and installs it itself.
    // play: Google Play, which installs and updates the watch app; no ADB client, no bundled APK.
    flavorDimensions += "store"
    productFlavors {
        create("github") { dimension = "store"; buildConfigField("boolean", "SIDELOAD", "true") }
        create("play") { dimension = "store"; buildConfigField("boolean", "SIDELOAD", "false") }
    }

    buildTypes {
        debug {
            // Debug installs next to the release build.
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
    buildFeatures { compose = true; buildConfig = true }
    testOptions { execution = "ANDROIDX_TEST_ORCHESTRATOR"; animationsDisabled = true }
    // Kadb's BouncyCastle and coroutines jars each carry the same licence files.
    packaging { resources { excludes += setOf("META-INF/LICENSE.md", "META-INF/LICENSE-notice.md", "META-INF/versions/9/OSGI-INF/MANIFEST.MF") } }
}

kotlin { jvmToolchain(17) }

/** Copies the :wear APK of the same build type into generated assets as wear/dial-wear.apk. */
abstract class EmbedWearApk : DefaultTask() {
    @get:InputFiles abstract val apks: ConfigurableFileCollection
    @get:OutputDirectory abstract val out: DirectoryProperty
    @TaskAction fun copy() {
        val dir = out.get().asFile.resolve("wear").apply { deleteRecursively(); mkdirs() }
        val apk = apks.asFileTree.matching { include("*.apk") }.singleFile
        apk.copyTo(dir.resolve("dial-wear.apk"))
    }
}

/** Copies the shared feedback samples (shared/feedback/audio, the one source) into generated res/raw, bytes unchanged. */
abstract class CopyFeedbackAudio : DefaultTask() {
    @get:InputFiles abstract val wavs: ConfigurableFileCollection
    @get:OutputDirectory abstract val out: DirectoryProperty
    @TaskAction fun copy() {
        val dir = out.get().asFile.resolve("raw").apply { deleteRecursively(); mkdirs() }
        wavs.asFileTree.matching { include("dial_*.wav") }.forEach { it.copyTo(dir.resolve(it.name)) }
    }
}
val copyFeedbackAudio = tasks.register<CopyFeedbackAudio>("copyFeedbackAudio") { wavs.from("../../shared/feedback/audio") }

// The flavors made testDebugUnitTest ambiguous; keep the short name for both stores.
tasks.register("testDebugUnitTest") { dependsOn("testGithubDebugUnitTest", "testPlayDebugUnitTest") }

androidComponents {
    onVariants { variant ->
        variant.sources.res?.addGeneratedSourceDirectory(copyFeedbackAudio, CopyFeedbackAudio::out)
        val type = variant.buildType ?: return@onVariants
        if (variant.flavorName != "github") return@onVariants
        val cap = type.replaceFirstChar(Char::uppercase)
        val task = tasks.register<EmbedWearApk>("embedWearApk$cap") {
            dependsOn(":wear:assembleGithub$cap")
            apks.from(project(":wear").layout.buildDirectory.dir("outputs/apk/github/$type"))
        }
        variant.sources.assets?.addGeneratedSourceDirectory(task, EmbedWearApk::out)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(composeBom)
    implementation("androidx.compose.material3:material3:1.5.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.glance:glance-appwidget:1.1.1")
    implementation("androidx.glance:glance-material3:1.1.1")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    implementation("com.google.android.gms:play-services-wearable:20.0.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.11.0")
    "githubImplementation"("com.flyfishxu:kadb:2.1.5")
    debugImplementation("androidx.compose.ui:ui-tooling")
    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test:rules:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestUtil("androidx.test:orchestrator:1.6.1")
    androidTestUtil("androidx.test.services:test-services:1.6.0")
    testImplementation("junit:junit:4.13.2")
}

// AUDIT_SHOW=1 runs known audit bugs plainly (AuditTest). It must be a task input, or Gradle reuses a green result.
tasks.withType<Test>().configureEach {
    inputs.property("auditShow", providers.environmentVariable("AUDIT_SHOW").orElse(""))
}
