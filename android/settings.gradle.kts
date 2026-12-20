pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositories {
        google(); mavenCentral()
        // Kadb's SPAKE2 (wireless ADB pairing) is published only on JitPack.
        maven("https://jitpack.io") { content { includeGroup("com.github.Flyfish233") } }
    }
}
rootProject.name = "CoffeeCalculator"
include(":app")
include(":wear")
