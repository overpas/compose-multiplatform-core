// Apply in a KMP module that also targets other platforms. Keep the project's usual
// Compose versions on JVM, Android JVM, Apple, web and other platform classpaths.
// Limit the rule to modules actually present in the Android Native repository.
val ported = mapOf(
    "org.jetbrains.androidx.collection" to setOf("collection"),
    "org.jetbrains.androidx.graphics" to setOf("graphics-shapes"),
    "org.jetbrains.androidx.lifecycle" to setOf(
        "lifecycle-common",
        "lifecycle-runtime",
        "lifecycle-runtime-compose",
        "lifecycle-runtime-testing",
        "lifecycle-viewmodel",
        "lifecycle-viewmodel-compose",
        "lifecycle-viewmodel-savedstate",
    ),
    "org.jetbrains.androidx.navigation" to setOf(
        "navigation-common",
        "navigation-compose",
        "navigation-runtime",
        "navigation-testing",
    ),
    "org.jetbrains.androidx.navigation3" to setOf("navigation3-runtime", "navigation3-ui"),
    "org.jetbrains.androidx.navigationevent" to setOf(
        "navigationevent",
        "navigationevent-compose",
        "navigationevent-testing",
    ),
    "org.jetbrains.androidx.savedstate" to setOf("savedstate", "savedstate-compose"),
    "org.jetbrains.androidx.window" to setOf("window-core"),
    "org.jetbrains.compose.animation" to setOf("animation", "animation-core", "animation-graphics"),
    "org.jetbrains.compose.components" to setOf("components-resources"),
    "org.jetbrains.compose.foundation" to setOf("foundation", "foundation-layout"),
    "org.jetbrains.compose.material" to setOf("material", "material-navigation", "material-ripple"),
    "org.jetbrains.compose.material3" to setOf(
        "material3",
        "material3-adaptive-navigation-suite",
        "material3-ripple",
        "material3-window-size-class",
    ),
    "org.jetbrains.compose.material3.adaptive" to setOf(
        "adaptive",
        "adaptive-layout",
        "adaptive-navigation",
        "adaptive-navigation3",
    ),
    "org.jetbrains.compose.runtime" to setOf(
        "runtime",
        "runtime-annotation",
        "runtime-retain",
        "runtime-saveable",
    ),
    "org.jetbrains.compose.ui" to setOf(
        "ui",
        "ui-backhandler",
        "ui-geometry",
        "ui-graphics",
        "ui-skiko",
        "ui-test",
        "ui-text",
        "ui-tooling-preview",
        "ui-unit",
        "ui-util",
    ),
    "org.jetbrains.skiko" to setOf(
        "skiko",
        "skiko-ganesh",
        "skiko-ganesh-gpu-provider",
        "skiko-gpu",
        "skiko-graphite",
        "skiko-platform",
        "skiko-skottie",
    ),
)

val composePort = providers.gradleProperty("compose.androidNative.version")
    .getOrElse("0.0.0-android-native")
val skikoPort = providers.gradleProperty("skiko.androidNative.version")
    .getOrElse("0.0.0-android-native")
val nativeTarget = Attribute.of("org.jetbrains.kotlin.native.target", String::class.java)

configurations.configureEach {
    val classpath = this
    resolutionStrategy.eachDependency {
        if (requested.name !in ported[requested.group].orEmpty()) return@eachDependency

        // KGP resolves the shared metadata separately. The upstream runtime forwards to
        // AndroidX, whose metadata has no androidNative variants. For shared source sets
        // select the port's common fragments. Keep target-specific metadata on its own ABI.
        val target = classpath.attributes.getAttribute(nativeTarget)
        val sharedMetadata = target == null && classpath.name.endsWith("DependenciesMetadata")
        if (sharedMetadata || target?.startsWith("android_") == true) {
            useVersion(if (requested.group == "org.jetbrains.skiko") skikoPort else composePort)
            because("Use the Kotlin/Native Android variants of Compose and Skiko")
        }
    }
}
