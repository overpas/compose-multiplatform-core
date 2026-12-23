pluginManagement {
    repositories {
        gradlePluginPortal()
        google()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositories {
        // The checkout uses separate repositories. A portable distribution has a combined maven/.
        val packaged = file("../maven").isDirectory
        maven {
            url = uri(providers.gradleProperty("compose.repo")
                .getOrElse(if (packaged) "../maven" else "../build/repo"))
            content { includeGroupByRegex("org.jetbrains.(compose|androidx)(\\..*)?") }
        }
        maven {
            url = uri(providers.gradleProperty("skiko.repo")
                .getOrElse(if (packaged) "../maven" else "../../../skiko-android-native/maven"))
            content { includeGroup("org.jetbrains.skiko") }
        }
        google()
        mavenCentral()
    }
}

rootProject.name = "ComposeAndroidNativeSample"
include(":androidApp", ":shared")
