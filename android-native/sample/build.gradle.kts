import org.jetbrains.kotlin.gradle.plugin.mpp.NativeBuildType
import org.jetbrains.kotlin.konan.target.HostManager

plugins {
    kotlin("multiplatform") version "2.4.20"
    kotlin("plugin.compose") version "2.4.20"
    id("org.jetbrains.compose") version "1.13.0"
    id("com.android.application") version "9.0.0" apply false
}

compose {
    dependencyCompatibility {
        // This local port uses its own version for the Compose libraries.
        listOf("animation", "components", "foundation", "material", "material3", "runtime", "ui")
            .forEach { exclude("org.jetbrains.compose.$it") }
    }
}

if (providers.gradleProperty("otherPlatforms").orNull == "true") {
    apply(from = file("gradle/android-native-dependencies.gradle.kts"))
}

val composeVersion = providers.gradleProperty("compose.version").getOrElse("0.0.0-android-native")
val abiFilter = providers.gradleProperty("abi").orNull
val sdk = providers.environmentVariable("ANDROID_HOME").orElse(providers.environmentVariable("ANDROID_SDK_ROOT"))
val ndk = providers.environmentVariable("ANDROID_NDK_HOME").orElse(sdk.map { "$it/ndk/29.0.14206865" })
val toolchain = file(ndk).resolve("toolchains/llvm/prebuilt").listFiles().orEmpty()
    .singleOrNull { it.resolve("sysroot").isDirectory }?.invariantSeparatorsPath
    ?: error("Set ANDROID_NDK_HOME to an Android NDK installation")

val stageLibraries = NativeBuildType.entries.associateWith { type ->
    val variant = type.name.lowercase()
    tasks.register<Sync>("stage${variant.replaceFirstChar(Char::uppercase)}JniLibs")
}

kotlin {
    val androidNativeMain = sourceSets.create("androidNativeMain") {
        dependsOn(sourceSets.getByName("commonMain"))
    }
    val targetsByAbi = mapOf(
        "arm64-v8a" to { androidNativeArm64() to "aarch64-linux-android" },
        "armeabi-v7a" to { androidNativeArm32() to "armv7a-linux-androideabi" },
        "x86_64" to { androidNativeX64() to "x86_64-linux-android" },
        "x86" to { androidNativeX86() to "i686-linux-android" }
    )
    require(abiFilter == null || abiFilter in targetsByAbi) { "Unknown ABI: $abiFilter" }
    val assetsAbi = abiFilter ?: targetsByAbi.keys.first()
    for ((abi, createTarget) in targetsByAbi) {
        if (abiFilter != null && abi != abiFilter) continue
        val (target, triple) = createTarget()
        val main = target.compilations.getByName("main").defaultSourceSet
        main.dependsOn(androidNativeMain)
        if (abi == assetsAbi) {
            // Resources are identical across ABIs. Include the plugin's resolved resources,
            // which also contain assets from other KMP modules in the dependency graph.
            tasks.register<Sync>("stageComposeAssets") { from(main.resources) }
        }
        val name = target.konanTarget.name
        target.binaries.sharedLib {
            baseName = "compose_sample"
            // Use the installed NDK, including on Apple Silicon hosts.
            freeCompilerArgs += "-Xoverride-konan-properties=" +
                "targetToolchain.${HostManager.host.name}-$name=$toolchain;targetSysRoot.$name=$toolchain/sysroot"
            // Match the API level of Kotlin/Native's Android runtime.
            linkerOpts("--target=${triple}21", "--sysroot=$toolchain/sysroot", "-Wl,--no-undefined",
                "-Wl,-z,max-page-size=16384")
            val link = linkTaskProvider
            stageLibraries.getValue(buildType).configure {
                dependsOn(link)
                from(link.flatMap { it.outputFile }) { into(abi) }
            }
        }
    }
    sourceSets.commonMain.dependencies {
        implementation(project(":shared"))
        implementation("org.jetbrains.compose.ui:ui:$composeVersion")
    }
}
