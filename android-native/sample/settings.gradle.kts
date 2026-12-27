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
            val compact = "../../../compose-android-native/compact/maven"
            val defaultRepo = when {
                packaged -> "../maven"
                file(compact).isDirectory -> compact
                else -> "../../../skiko-android-native/maven"
            }
            url = uri(providers.gradleProperty("skiko.repo").getOrElse(defaultRepo))
            content { includeGroup("org.jetbrains.skiko") }
        }
        google()
        mavenCentral()
    }
}

rootProject.name = "ComposeAndroidNativeSample"
include(":androidApp", ":shared")
