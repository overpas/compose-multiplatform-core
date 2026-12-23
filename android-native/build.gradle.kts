import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.InternalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinVariant
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.NativeBuildType
import org.jetbrains.kotlin.gradle.plugin.mpp.TestExecutable
import org.jetbrains.kotlin.gradle.tasks.KotlinNativeCompile
import org.jetbrains.kotlin.konan.target.HostManager

plugins {
    kotlin("multiplatform") version "2.4.20" apply false
    kotlin("plugin.compose") version "2.4.20" apply false
    kotlin("plugin.serialization") version "2.4.20" apply false
}

val skikoVersion = providers.gradleProperty("skiko.version").getOrElse("0.0.0-android-native")
val portVersion = providers.gradleProperty("compose.version").getOrElse("0.0.0-android-native")
val coroutines = "org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2"
val atomicfu = "org.jetbrains.kotlinx:atomicfu:0.33.0"
val serialization = "org.jetbrains.kotlinx:kotlinx-serialization-core:1.11.0"

val sdk = providers.environmentVariable("ANDROID_HOME").orElse(providers.environmentVariable("ANDROID_SDK_ROOT"))
val ndk = providers.environmentVariable("ANDROID_NDK_HOME").orElse(sdk.map { "$it/ndk/29.0.14206865" })
val toolchain = ndk.map { home ->
    file("$home/toolchains/llvm/prebuilt").listFiles().orEmpty()
        .single { it.resolve("sysroot").isDirectory }.invariantSeparatorsPath
}

// Use the same modern NDK as Skiko for device test executables. KLIB compilation
// and publication alone do not require an external toolchain.
subprojects {
    pluginManager.withPlugin("org.jetbrains.kotlin.multiplatform") {
        extensions.configure<KotlinMultiplatformExtension> {
            targets.withType<KotlinNativeTarget>().configureEach {
                val target = konanTarget.name
                val host = HostManager.host.name
                val triple = when (target) {
                    "android_arm64" -> "aarch64-linux-android"
                    "android_arm32" -> "armv7a-linux-androideabi"
                    "android_x64" -> "x86_64-linux-android"
                    "android_x86" -> "i686-linux-android"
                    else -> error("Unexpected Kotlin/Native target $target")
                }
                binaries.configureEach {
                    if (this !is TestExecutable && !name.startsWith("activityTests")) return@configureEach
                    linkTaskProvider.configure {
                        toolOptions.freeCompilerArgs.addAll(toolchain.map { dir ->
                            listOf(
                                "-Xoverride-konan-properties=targetToolchain.$host-$target=$dir;targetSysRoot.$target=$dir/sysroot",
                                "-linker-option", "--target=${triple}21",
                                "-linker-option", "--sysroot=$dir/sysroot",
                                "-linker-option", "-Wl,--no-undefined,-z,max-page-size=16384"
                            )
                        })
                    }
                }
            }
        }
    }
}

configure(subprojects.filter { it.name != "verification" }) {
    val family = projectDir.parentFile.relativeTo(rootDir.parentFile).invariantSeparatorsPath.replace('/', '.')
    val composeModule = family.startsWith("compose.") || name == "components-resources"
    group = when {
        name == "components-resources" -> "org.jetbrains.compose.components"
        composeModule -> "org.jetbrains.$family"
        else -> "org.jetbrains.androidx.$family"
    }
    version = portVersion
    layout.buildDirectory.set(rootProject.layout.buildDirectory.dir(name))

    apply(plugin = "org.jetbrains.kotlin.multiplatform")
    if ((composeModule && name != "runtime-annotation") || name.endsWith("-compose") || family == "navigation3") {
        apply(plugin = "org.jetbrains.kotlin.plugin.compose")
    }
    if (name == "savedstate" || family == "navigation" || family == "navigation3") {
        apply(plugin = "org.jetbrains.kotlin.plugin.serialization")
    }

    // KGP can otherwise reuse stale dependency lists when this shared script adds or
    // removes a source-set dependency without changing the source-set hierarchy.
    tasks.matching { it.name == "generateProjectStructureMetadata" }.configureEach {
        inputs.file(rootProject.buildFile).withPathSensitivity(PathSensitivity.NONE)
    }

    // The common metadata compiler does not have the Native interop annotations.
    tasks.withType<KotlinNativeCompile>().configureEach {
        compilerOptions.optIn.add("kotlinx.cinterop.ExperimentalForeignApi")
        // Keep compiler source locations portable across checkouts and Gradle caches.
        compilerOptions.freeCompilerArgs.add("-Xklib-relative-path-base=${rootProject.rootDir.parentFile.canonicalPath}")
    }

    val module = name
    extensions.configure<KotlinMultiplatformExtension> {
        val abis = listOf(androidNativeArm64(), androidNativeArm32(), androidNativeX64(), androidNativeX86())
        // Keep expect and actual declarations in separate fragments. The existing nonAndroidMain
        // means "without the Android JVM SDK", which applies to Android Native as well.
        // The checkout predates MutableObjectList.sortWith, SavedStateContainer, and navigation
        // title/URL metadata. Use the corresponding AndroidX releases and JetBrains' sources
        // for the resources library, which is distributed separately from this repository.
        val external = when (module) {
            "components-resources" -> "org.jetbrains.compose.components:components-resources:1.13.0" to
                listOf("commonMain", "skikoMain", "blockingMain", "nativeMain")
            "collection" -> "androidx.collection:collection:1.7.0" to
                listOf("commonMain", "nonJvmMain", "nativeMain")
            "navigationevent" -> "androidx.navigationevent:navigationevent:1.2.0" to
                listOf("commonMain", "nativeMain")
            "navigationevent-compose" -> "androidx.navigationevent:navigationevent-compose:1.2.0" to
                listOf("commonMain", "nonAndroidMain")
            "navigationevent-testing" -> "androidx.navigationevent:navigationevent-testing:1.2.0" to
                listOf("commonMain")
            "savedstate" -> "androidx.savedstate:savedstate:1.6.0-rc01" to
                listOf("commonMain", "nonAndroidMain", "nativeMain")
            else -> null
        }
        val extracted = external?.let { (coordinates, fragments) ->
            val archive = configurations.detachedConfiguration(
                dependencies.create("$coordinates:sources@jar")
            ).apply { isTransitive = false }
            val replacements = when (module) {
                "collection" -> listOf("nativeMain/**/Lock.native.kt") // Use the Bionic-compatible jbMain lock.
                "components-resources" -> listOf( // Replace the Foundation-dependent Apple XML parser.
                    "nativeMain/**/DomXmlParser.kt", "nativeMain/**/ImageResources.native.kt"
                )
                else -> emptyList()
            }
            tasks.register<Sync>("extractPublishedSources") {
                inputs.property("fragments", fragments)
                inputs.property("replacements", replacements)
                from(archive.elements.map { zipTree(it.single().asFile) })
                include(fragments.map { "$it/**/*.kt" })
                exclude(replacements)
                into(layout.buildDirectory.dir("upstream"))
            }
        }
        val fragments = external?.second ?: listOf("commonMain", "jbMain", "nonAndroidMain",
            "skikoMain", "nonAndroidExcludingWebMain", "nonJvmMain", "nativeMain")
            .filter { it == "commonMain" || file("src/$it/kotlin").isDirectory }
        var parent = sourceSets.getByName("commonMain")
        for (fragment in fragments + "androidNativeMain") {
            val current = sourceSets.maybeCreate(fragment)
            if (extracted != null && fragment != "androidNativeMain") {
                current.kotlin.setSrcDirs(listOf(extracted.map { it.destinationDir.resolve(fragment) }))
            }
            if (current != parent) current.dependsOn(parent)
            parent = current
        }
        // KGP uses the Native metadata compiler if a fragment has only native consumers.
        // JVM optional annotations in the upstream sources require the common metadata compiler.
        // Give it a second backend for the shared fragments only, with no JVM publication.
        val shared = sourceSets.getByName(fragments.last {
            it in setOf("commonMain", "nonAndroidMain", "skikoMain", "nonAndroidExcludingWebMain")
        })
        @OptIn(InternalKotlinGradlePluginApi::class)
        jvm("metadataHost") {
            kotlinComponents.filterIsInstance<KotlinVariant>().forEach { it.publishable = false }
            compilations.getByName("main").defaultSourceSet.dependsOn(shared)
            compilations.configureEach { compileTaskProvider.configure { enabled = false } }
            testRuns.configureEach { executionTask.configure { enabled = false } }
        }
        if (module == "runtime-test-utils") {
            sourceSets.getByName("nativeMain").kotlin.exclude("**/SynchronizedObject.native.kt")
        }
        if (module == "ui") {
            // Android Native implements all four autofill value types.
            sourceSets.getByName("skikoMain").kotlin.exclude("**/FillableData.skiko.kt")
        }
        if (module == "ui-test") {
            // The standalone test runner must bootstrap the Android looper before creating a scene.
            sourceSets.getByName("nativeMain").kotlin.exclude("**/SkikoRuntime.nativeMain.kt")
        }
        if (module == "foundation") {
            // Android supplies cursor/key behavior and a touch toolbar for text selection.
            sourceSets.getByName("skikoMain").kotlin.exclude(
                "**/ComposeFoundationFlags.skiko.kt", "**/DragAndDropSource.skiko.kt"
            )
            sourceSets.getByName("nativeMain").kotlin.exclude(
                "**/NativeCursorHandle.native.kt", "**/KeyEventHelpers.native.kt",
                "**/ProvideDefaultPlatformTextContextMenuProviders.native.kt"
            )
        }
        if (module == "material3") {
            sourceSets.getByName("nonJvmMain").kotlin.exclude("**/CalendarLocale.nonJvm.kt")
        }
        if (module == "collection") parent.kotlin.srcDir("src/jbMain/kotlin")
        if (module == "navigation-common") {
            sourceSets.getByName("nativeMain").kotlin.exclude("**/SynchronizedObject.native.kt")
        }
        // Reuse the Android motion specifications without the implicit JVM file annotations.
        val transitionFile = when (module) {
            "navigation-compose" -> "androidx/navigation/compose/DefaultNavTransitions.android.kt"
            "navigation3-ui" -> "androidx/navigation3/ui/NavDisplay.android.kt"
            else -> null
        }
        if (transitionFile != null) {
            parent.kotlin.srcDir(tasks.register<Sync>("prepareAndroidTransitions") {
                from("src/androidMain/kotlin") { include(transitionFile) }
                filter { line: String -> line.takeUnless { it.startsWith("@file:Jvm") } }
                into(layout.buildDirectory.dir("androidTransitions"))
            })
        }
        // Run the unmodified upstream suites on Android Native. Keep their expected test
        // declarations above androidNativeTest so the platform can supply its own fixtures.
        var testParent = sourceSets.getByName("commonTest")
        // Use the exact upstream release revisions for libraries compiled from published
        // sources. Tests in this checkout predate changes to the collection and state APIs.
        val release = when (module) {
            "collection" -> "09f123f77374f7916696455015ba0ccc6a9034df" to listOf("nonJsTest")
            "navigationevent" -> "64e18c3822f0ccd7460956afd6ae6f9848877ea7" to emptyList()
            "savedstate" -> "e99287c531cd7db8d5dc38dddf44993bcd466e43" to listOf("nonAndroidTest", "nativeTest")
            else -> null
        }
        val releasedTests = release?.let { (revision, fragments) ->
            val archive = configurations.detachedConfiguration(
                dependencies.create("$family:$module:$revision@tar.gz")
            ).apply { isTransitive = false }
            tasks.register<Sync>("extractReleaseTests") {
                from(archive.elements.map { tarTree(project.resources.gzip(it.single().asFile)) })
                include((fragments + "commonTest").map { "$it/kotlin/**/*.kt" })
                into(layout.buildDirectory.dir("releaseTests"))
            }
        }
        if (releasedTests != null) {
            testParent.kotlin.setSrcDirs(listOf(releasedTests.map { it.destinationDir.resolve("commonTest/kotlin") }))
        }
        // Use the fork's test fixtures without publishing the testing modules.
        val fixtures = when (module) {
            "lifecycle-runtime" -> "testutils/testutils-lifecycle"
            else -> null
        }
        if (fixtures != null) {
            testParent.kotlin.srcDir(rootProject.file("../$fixtures/src/commonMain/kotlin"))
        }
        testParent.dependencies {
            implementation(kotlin("test"))
            fun use(vararg modules: String) = modules.forEach { implementation(project(":$it")) }
            if (module in setOf("runtime", "runtime-retain", "animation-core", "ui", "ui-skiko",
                    "ui-test", "foundation", "material3", "lifecycle-runtime", "lifecycle-runtime-testing",
                    "lifecycle-viewmodel-savedstate", "navigationevent", "navigation-compose",
                    "navigation-testing", "testutils-navigation", "navigation3-runtime", "navigation3-ui")) {
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
            }
            if (module in setOf("ui-util", "ui-unit", "animation-core", "ui-skiko", "ui-test",
                    "material3", "graphics-shapes", "lifecycle-runtime", "lifecycle-viewmodel",
                    "lifecycle-viewmodel-savedstate", "navigationevent", "savedstate", "adaptive-layout",
                    "material3-window-size-class", "material3-adaptive-navigation-suite",
                    "navigation-common", "navigation-compose", "navigation-testing", "navigation3-runtime",
                    "navigation3-ui", "lifecycle-runtime-testing", "testutils-navigation")) {
                use("kruth")
            }
            when (module) {
                "collection" -> implementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
                "lifecycle-runtime" -> implementation(atomicfu)
                "lifecycle-viewmodel-savedstate" -> use("lifecycle-runtime-testing")
                "navigationevent" -> use("navigationevent-testing")
                "navigation-common" -> use("navigation-testing", "testutils-navigation")
                "navigation-compose" -> use("material", "ui-test", "navigation-testing",
                    "navigationevent-testing", "testutils-navigation")
                "adaptive-layout" -> use("ui-test", "material3")
                "savedstate" -> implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.11.0")
                "ui-graphics", "ui-text" -> use("ui-skiko")
                "runtime", "runtime-retain", "navigation3-runtime" -> use("runtime-test-utils")
                "animation-core" -> use("ui-util", "ui-geometry", "ui-unit")
                "ui-skiko" -> use("ui-test", "ui")
                "ui" -> use("ui-test", "foundation", "material", "lifecycle-viewmodel-compose")
                "ui-test" -> use("material", "foundation", "lifecycle-viewmodel-compose")
                "foundation", "material3" -> use("ui-test")
            }
        }
        val testFragments = release?.second ?:
            listOf("nonEmulatorCommonTest", "nonAndroidTest", "skikoTest", "nonJvmTest", "nativeTest")
                .filter { file("src/$it/kotlin").isDirectory }
        for (fragment in testFragments) {
            val current = sourceSets.maybeCreate(fragment)
            if (releasedTests != null) {
                current.kotlin.setSrcDirs(listOf(releasedTests.map { it.destinationDir.resolve("$fragment/kotlin") }))
            }
            current.dependsOn(testParent)
            testParent = current
        }
        val tests = sourceSets.maybeCreate("androidNativeTest")
        tests.dependsOn(testParent)
        if (module == "navigation-testing") {
            // Like the other non-Linux targets, enable the dispatcher tests.
            tests.kotlin.srcDir("src/jvmAndAndroidTest/kotlin")
            tests.kotlin.include("**/IgnoreLinuxTest.jvmAndAndroid.kt")
        }
        if (fixtures != null) tests.kotlin.srcDir(rootProject.file("../$fixtures/src/nativeMain/kotlin"))
        // Run Material 3's calendar tests in an app, where Android's date and locale services
        // are available. Keep the composable UI tests in the standalone executable because
        // Kotlin/Native 2.4 cannot generate C adapters for their public @Composable methods.
        val activityTests = if (module == "material3") {
            val calendarFiles = listOf("**/PlatformDateFormatTest.kt", "**/internal/*Calendar*.kt")
            sourceSets.getByName("skikoTest").kotlin.exclude(calendarFiles)
            val calendarTest = sourceSets.create("calendarTest") {
                dependencies { implementation(kotlin("test")) }
                kotlin.srcDir("src/skikoTest/kotlin")
                kotlin.include(calendarFiles + "**/Assert.kt")
            }
            sourceSets.create("androidNativeActivityTest") {
                dependsOn(calendarTest)
                kotlin.srcDir(rootProject.file("activity-tests/src"))
            }
        } else null
        abis.forEach {
            it.compilations.getByName("main").defaultSourceSet.dependsOn(parent)
            val test = it.compilations.getByName("test")
            test.defaultSourceSet.dependsOn(tests)
            if (activityTests != null) {
                val main = it.compilations.getByName("main")
                val services = it.compilations.create("activityTest") {
                    associateWith(main)
                    defaultSourceSet.dependsOn(activityTests)
                }
                it.binaries.sharedLib("activityTests", listOf(NativeBuildType.DEBUG)) {
                    compilation = services
                    baseName = "compose_tests"
                    freeCompilerArgs += "-generate-no-exit-test-runner"
                }
            }
            if (module == "ui" || module == "foundation") {
                // The fork's tests use Kotlin 2.5's unnamed locals. Limit this opt-in to tests.
                test.compileTaskProvider.configure {
                    compilerOptions.freeCompilerArgs.add("-XXLanguage:+UnnamedLocalVariables")
                }
            }
        }
        compilerOptions {
            freeCompilerArgs.add("-Xexpect-actual-classes")
            optIn.addAll("kotlin.experimental.ExperimentalNativeApi", "kotlin.contracts.ExperimentalContracts")
            when (module) {
                "components-resources" -> optIn.addAll("org.jetbrains.compose.resources.ExperimentalResourceApi",
                    "org.jetbrains.compose.resources.InternalResourceApi", "androidx.compose.ui.InternalComposeUiApi",
                    "androidx.compose.ui.ExperimentalComposeUiApi", "androidx.compose.ui.text.ExperimentalTextApi")
                "ui-text" -> optIn.add("androidx.compose.ui.text.ExperimentalTextApi")
                "ui", "ui-test" -> optIn.addAll("androidx.compose.ui.ExperimentalComposeUiApi",
                    "androidx.compose.ui.platform.ExperimentalComposeUiHostApi", "androidx.compose.ui.InternalComposeUiApi")
                "foundation" -> optIn.add("androidx.compose.foundation.ExperimentalFoundationApi")
                "material" -> optIn.add("androidx.compose.material.ExperimentalMaterialApi")
                "material3" -> optIn.add("androidx.compose.material3.ExperimentalMaterial3Api")
            }
        }
        sourceSets.getByName("commonMain").dependencies {
            fun expose(vararg names: String) = names.forEach { api(project(":$it")) }
            fun use(vararg names: String) = names.forEach { implementation(project(":$it")) }

            if (module != "runtime-annotation") implementation("androidx.annotation:annotation:1.10.0")
            when (module) {
                "collection" -> implementation(atomicfu)
                "graphics-shapes" -> use("collection")
                "window-core" -> implementation(coroutines)
                "ui-tooling-preview" -> expose("runtime")
                "lifecycle-runtime-testing" -> expose("lifecycle-runtime")
                "navigationevent-testing" -> expose("navigationevent")
                "navigation-common" -> {
                    expose("lifecycle-common", "lifecycle-runtime", "lifecycle-viewmodel",
                        "lifecycle-viewmodel-savedstate", "savedstate")
                    use("collection")
                    implementation(atomicfu)
                    api(serialization)
                }
                "navigation-runtime" -> {
                    expose("navigation-common", "lifecycle-common", "lifecycle-runtime", "lifecycle-viewmodel")
                    use("collection")
                    implementation(atomicfu)
                }
                "navigation-testing" -> expose("navigation-runtime", "lifecycle-runtime-testing")
                "testutils-navigation" -> expose("navigation-testing")
                "navigation-compose" -> {
                    expose("navigation-runtime", "navigation-common", "runtime", "ui", "animation", "runtime-saveable")
                    use("animation-core", "foundation-layout", "collection", "lifecycle-runtime-compose",
                        "lifecycle-viewmodel-compose", "savedstate-compose", "navigationevent-compose")
                }
                "navigation3-runtime" -> {
                    expose("runtime", "runtime-saveable", "savedstate-compose")
                    use("collection")
                    implementation(atomicfu)
                    api(serialization)
                }
                "navigation3-ui" -> {
                    expose("navigation3-runtime", "animation", "navigationevent-compose", "ui",
                        "lifecycle-runtime-compose")
                    use("collection", "foundation")
                }
                "material-navigation" -> {
                    expose("material", "navigation-compose")
                    use("ui-backhandler")
                }
                "material3-window-size-class" -> expose("runtime", "ui", "ui-unit")
                "material3-adaptive-navigation-suite" -> expose("material3", "adaptive", "window-core")
                "adaptive" -> expose("foundation", "ui", "window-core")
                "adaptive-layout" -> {
                    expose("adaptive", "animation-core", "ui", "collection")
                    use("animation", "foundation", "foundation-layout", "ui-geometry", "window-core")
                }
                "adaptive-navigation" -> expose("adaptive-layout", "foundation", "ui-util")
                "adaptive-navigation3" -> expose("adaptive-navigation", "navigation3-ui", "navigationevent-compose")
                "lifecycle-common" -> {
                    api(coroutines)
                    implementation(atomicfu)
                }
                "lifecycle-runtime", "lifecycle-viewmodel" -> {
                    expose("lifecycle-common")
                    use("collection")
                }
                "lifecycle-runtime-compose" -> expose("lifecycle-runtime", "runtime")
                "lifecycle-viewmodel-savedstate" -> {
                    expose("lifecycle-viewmodel", "savedstate")
                    use("collection")
                }
                "lifecycle-viewmodel-compose" -> expose("lifecycle-viewmodel-savedstate",
                    "lifecycle-runtime-compose", "runtime-saveable")
                "savedstate" -> {
                    expose("lifecycle-runtime")
                    use("collection")
                    implementation(atomicfu)
                    api(serialization)
                }
                "savedstate-compose" -> expose("savedstate", "runtime")
                "navigationevent" -> {
                    expose("runtime-annotation")
                    use("collection")
                    api(coroutines)
                }
                "navigationevent-compose" -> expose("navigationevent", "runtime")
                "kruth" -> {
                    api(kotlin("test"))
                    api("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
                }
                "runtime-test-utils" -> {
                    use("runtime")
                    implementation(kotlin("test"))
                    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
                    implementation(atomicfu)
                }
                "runtime-annotation" -> Unit
                "runtime" -> {
                    expose("runtime-annotation")
                    api(coroutines)
                    use("collection")
                    implementation(atomicfu)
                }
                "runtime-retain" -> {
                    expose("runtime")
                    use("collection")
                }
                "runtime-saveable" -> {
                    expose("runtime", "savedstate-compose")
                    use("collection", "lifecycle-runtime-compose")
                }
                "ui-util" -> use("runtime", "collection")
                "ui-geometry" -> use("runtime", "ui-util")
                "ui-unit" -> {
                    expose("ui-geometry")
                    use("runtime", "ui-util", "collection")
                }
                "ui-graphics" -> {
                    expose("ui-unit")
                    use("runtime", "ui-util", "collection")
                    implementation(atomicfu)
                    api("org.jetbrains.skiko:skiko:$skikoVersion")
                    api("org.jetbrains.skiko:skiko-platform:$skikoVersion")
                    api("org.jetbrains.skiko:skiko-ganesh:$skikoVersion")
                }
                "ui-text" -> {
                    expose("ui-graphics", "ui-unit")
                    use("runtime-saveable", "ui-util", "collection")
                    implementation(atomicfu)
                }
                "ui-skiko" -> {
                    expose("ui-graphics", "ui-text")
                    use("runtime", "ui-util")
                    api("org.jetbrains.skiko:skiko:$skikoVersion")
                }
                "components-resources" -> {
                    expose("runtime", "foundation")
                    use("ui", "ui-skiko", "ui-graphics", "ui-text", "ui-util")
                    implementation(coroutines)
                    implementation(atomicfu)
                }
                "ui-test" -> {
                    expose("ui", "ui-text", "ui-unit", "runtime")
                    api(coroutines)
                    api("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
                    use("ui-util", "ui-skiko", "collection", "lifecycle-runtime-compose",
                        "lifecycle-viewmodel", "lifecycle-viewmodel-savedstate", "navigationevent")
                    implementation(atomicfu)
                }
                "ui-backhandler" -> use("navigationevent-compose", "ui-util")
                "ui" -> {
                    expose("runtime-retain", "runtime-saveable", "ui-geometry", "ui-graphics", "ui-text",
                        "ui-unit", "ui-util", "ui-skiko", "lifecycle-runtime-compose")
                    use("collection", "ui-backhandler", "navigationevent-compose", "lifecycle-viewmodel-compose")
                    implementation(atomicfu)
                }
                "animation-core" -> {
                    use("collection", "ui")
                    api(coroutines)
                    implementation(atomicfu)
                }
                "animation" -> {
                    expose("animation-core", "foundation-layout", "runtime", "ui-geometry")
                    use("collection", "ui")
                }
                "animation-graphics" -> {
                    expose("animation", "ui")
                    use("collection")
                }
                "foundation-layout" -> {
                    expose("ui")
                    use("collection")
                }
                "foundation" -> {
                    expose("collection", "animation", "ui", "runtime")
                    use("graphics-shapes", "navigationevent-compose")
                    implementation(atomicfu)
                }
                "material-ripple", "material3-ripple" -> expose("foundation", "runtime")
                "material" -> {
                    expose("animation-core", "foundation", "material-ripple", "runtime", "ui", "ui-text")
                    use("navigationevent-compose")
                    implementation(atomicfu)
                }
                "material3" -> {
                    expose("animation", "foundation", "foundation-layout", "material-ripple", "runtime",
                        "ui", "ui-text", "graphics-shapes", "navigationevent")
                    use("material3-ripple", "ui-backhandler")
                    implementation(atomicfu)
                    implementation("org.jetbrains.kotlinx:kotlinx-datetime:0.7.1")
                }
                else -> error("No Android Native dependencies declared for $module")
            }
        }
    }
    if (module in setOf("kruth", "runtime-test-utils", "testutils-navigation")) return@configure // Test helpers only.
    apply(plugin = "maven-publish")
    extensions.configure<PublishingExtension> {
        repositories.maven {
            name = "androidNative"
            url = rootProject.layout.buildDirectory.dir("repo").get().asFile.toURI()
        }
    }
}
