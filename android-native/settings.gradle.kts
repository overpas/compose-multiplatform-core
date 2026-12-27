pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositories {
        maven {
            name = "androidNativeSkiko"
            val compact = "../../compose-android-native/compact/maven"
            val defaultRepo = if (file(compact).isDirectory) compact else "../../skiko-android-native/maven"
            url = uri(providers.gradleProperty("skiko.repo").getOrElse(defaultRepo))
            content { includeGroup("org.jetbrains.skiko") }
        }
        // Test sources are not shipped in AndroidX's Maven sources archives.
        ivy {
            name = "androidxReleaseTests"
            url = uri("https://android.googlesource.com/platform/frameworks/support/+archive/")
            patternLayout { artifact("[revision]/[organisation]/[module]/src.[ext]") }
            metadataSources { artifact() }
            content {
                includeGroup("collection")
                includeGroup("savedstate")
                includeGroup("navigationevent")
            }
        }
        google {
            content {
                includeGroup("androidx.annotation")
                includeGroup("androidx.collection")
                includeGroup("androidx.savedstate")
                includeGroup("androidx.navigationevent")
            }
        }
        mavenCentral()
    }
}

rootProject.name = "compose-android-native"

// Use the fork's source trees directly, without configuring JVM/Android, Apple or web builds.
fun modules(directory: String, vararg names: String) {
    for (name in names) {
        include(":$name")
        project(":$name").apply {
            projectDir = file("../$directory/$name")
            buildFileName = "build-android-native.gradle.kts"
        }
    }
}

modules("kruth", "kruth")
modules("collection", "collection")
modules("graphics", "graphics-shapes")
modules("window", "window-core")
modules("lifecycle", "lifecycle-runtime-testing", "lifecycle-common", "lifecycle-runtime", "lifecycle-runtime-compose",
    "lifecycle-viewmodel", "lifecycle-viewmodel-savedstate", "lifecycle-viewmodel-compose")
modules("savedstate", "savedstate", "savedstate-compose")
modules("navigationevent", "navigationevent", "navigationevent-compose", "navigationevent-testing")
modules("navigation", "navigation-common", "navigation-runtime", "navigation-compose", "navigation-testing")
modules("navigation3", "navigation3-runtime", "navigation3-ui")
modules("testutils", "testutils-navigation")
modules("compose/runtime", "runtime-annotation", "runtime", "runtime-retain", "runtime-saveable", "runtime-test-utils")
modules("compose/ui", "ui-util", "ui-geometry", "ui-unit", "ui-graphics", "ui-text", "ui-skiko",
    "ui-backhandler", "ui", "ui-test", "ui-tooling-preview")
modules("compose/animation", "animation-core", "animation", "animation-graphics")
modules("compose/foundation", "foundation-layout", "foundation")
modules("compose/material", "material-ripple", "material", "material-navigation")
modules("compose/material3", "material3-ripple", "material3", "material3-window-size-class",
    "material3-adaptive-navigation-suite")
modules("compose/material3/adaptive", "adaptive", "adaptive-layout", "adaptive-navigation", "adaptive-navigation3")

include(":components-resources", ":verification")
