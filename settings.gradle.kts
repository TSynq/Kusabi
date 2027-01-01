rootProject.name = "Kusabi"

pluginManagement {
    repositories {
        gradlePluginPortal()
        google()
    }
}

plugins {
    // Includes :patches, adds the repositories, and brings the Android and Kotlin Gradle plugins.
    id("software.morphe.patches") version "2.3.1"
}

include(":app")
