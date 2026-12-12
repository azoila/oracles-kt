rootProject.name = "oracles-kt"

pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
    }
}

include(":oracles")
include(":samples")
include(":gradle-plugin")
