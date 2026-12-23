import com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryTarget

plugins {
    kotlin("multiplatform")
    kotlin("plugin.compose")
    id("org.jetbrains.compose")
}

compose {
    resources {
        packageOfResClass = "org.jetbrains.compose.sample.resources"
        generateResClass = always // Automatic detection compares the runtime and plugin versions.
    }
    dependencyCompatibility {
        // This local port uses its own version for the Compose libraries.
        listOf("animation", "components", "foundation", "material", "material3", "runtime", "ui")
            .forEach { exclude("org.jetbrains.compose.$it") }
    }
}

// Exercise the same sources with the regular Android JVM, desktop and Apple distributions on demand.
// A project targeting only Android Native can simply depend on the local version directly.
val otherPlatforms = providers.gradleProperty("otherPlatforms").map(String::toBooleanStrict).getOrElse(false)
if (otherPlatforms) {
    apply(plugin = "com.android.kotlin.multiplatform.library")
    apply(from = rootProject.file("gradle/android-native-dependencies.gradle.kts"))
}
val composeVersion = if (otherPlatforms) "1.13.0" else providers.gradleProperty("compose.version").get()

kotlin {
    if (otherPlatforms) {
        targets.withType<KotlinMultiplatformAndroidLibraryTarget>().configureEach {
            namespace = "org.jetbrains.compose.sample.androidnative.shared"
            minSdk = 24
            compileSdk = 35
        }
        jvm()
        iosArm64()
    }
    androidNativeArm64()
    androidNativeArm32()
    androidNativeX64()
    androidNativeX86()
    sourceSets.commonMain.dependencies {
        implementation("org.jetbrains.compose.material3:material3:$composeVersion")
        implementation("org.jetbrains.compose.components:components-resources:$composeVersion")
    }
}
