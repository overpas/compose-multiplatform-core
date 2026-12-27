# Compose Multiplatform for Kotlin/Native on Android

This experimental target runs Compose Runtime, UI, Foundation, Material and Material 3 as native code in an Android `NativeActivity`. Skiko supplies Skia and the native window layer. The four Kotlin/Native targets are `androidNativeArm64`, `androidNativeArm32`, `androidNativeX64` and `androidNativeX86`. The window host requires API 24 or newer.

[Linework](sample/README.md) is a complete application. Its default APK contains no app DEX. It can also include a small [optional Java adapter](services) for Android APIs that require managed callbacks. Both variants use the same KLIBs and the same Compose UI.

## Build from the checkout

Use the repository's Gradle 9.5 wrapper. This build pins Kotlin Multiplatform and the Compose compiler to 2.4.20, matching the Android Native Skiko port. The application also uses the Compose resources plugin 1.13.0 and AGP 9.0.0. The tested environment was Apple Silicon macOS with JDK 25, Android SDK platform 35, build tools 36.0.0 and NDK 29.0.14206865.

Set `ANDROID_HOME` to the SDK directory. Set `ANDROID_NDK_HOME` if the NDK is outside `$ANDROID_HOME/ndk/29.0.14206865`. A working Kotlin/Native toolchain, Maven Central, Google Maven and the Gradle plugin repositories are needed on a fresh machine.

Run these commands at the **checkout root**. The checkout looks for `../compose-android-native/compact/maven` first, then `../skiko-android-native/maven`. Use the matching Skiko build with AndroidFrameClock and threaded SkiaLayer support. Pass an absolute `-Pskiko.repo=/path/to/maven` to both the framework and sample builds to use another directory. A combined repository works as well.

```sh
./gradlew -p android-native --console=plain publishAllPublicationsToAndroidNativeRepository
./gradlew -p android-native/services --console=plain publishAllPublicationsToAndroidNativeRepository
./gradlew -p android-native/sample --console=plain -Pabi=arm64-v8a :androidApp:assembleDebug
```

The first command writes the KMP publications to `android-native/build/repo`. The second adds `org.jetbrains.compose.ui:ui-android-native-services`. The last produces `android-native/sample/androidApp/build/outputs/apk/debug/androidApp-debug.apk`. Omit the ABI filter for a universal APK. Pass `-PandroidServices=true` to include the adapters. The local version is `0.0.0-android-native`. The framework accepts `-Pcompose.version` and `-Pskiko.version` overrides. Keep the versions consistent across producing and consuming builds.

For a faster iteration on one library, use `:ui:compileKotlinAndroidNativeArm64` or `:foundation:compileTestKotlinAndroidNativeArm64` in the `android-native` build. Re-publish affected artifacts before testing a consuming project.

To copy the standalone sample with its own wrapper and a combined Maven repository, run

```sh
./android-native/export.sh /path/to/new-directory /path/to/compose-android-native/compact/maven
```

Use a fresh destination. The script copies the previously published libraries, assets, build files and licenses. It excludes build caches, signing keys and `local.properties`.

## Host a composition

Use the [sample's linker configuration](sample/build.gradle.kts) and [APK packaging](sample/androidApp/build.gradle.kts). Kotlin/Native and the Compose plugin compile the shared UI to a KLIB. The small launcher links it with Skiko into an ABI-specific shared library. This avoids a Kotlin/Native 2.4.20 C adapter generation failure for public `@Composable` methods in the final shared library module.

The [sample entry point](sample/src/androidNativeMain/kotlin/Main.kt) calls a shared composable. A minimal launcher with a direct dependency on Material 3 can use the following entry point.

```kotlin
@file:OptIn(
    kotlin.experimental.ExperimentalNativeApi::class,
    kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlinx.cinterop.UnsafeNumber::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
)

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.ComposeNativeActivity
import kotlin.native.CName
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.CPointer
import platform.android.ANativeActivity
import platform.posix.size_t

@CName("ANativeActivity_onCreate")
fun onCreate(activity: CPointer<ANativeActivity>, saved: COpaquePointer?, size: size_t) {
    ComposeNativeActivity(activity, saved, size.toLong()) {
        MaterialTheme {
            Surface(Modifier.fillMaxSize()) {
                Box(Modifier.safeDrawingPadding(), contentAlignment = Alignment.Center) {
                    Text("Hello from Kotlin/Native")
                }
            }
        }
    }
}
```

Call `ComposeNativeActivity` once on the main looper. It owns `activity.instance`, the lifecycle, native window and input queue callbacks until destruction. It creates a Skiko-backed scene, connects a frame recomposer to Android's [Choreographer](https://developer.android.com/ndk/reference/group/choreographer), and keeps the composition alive across surface replacement. OpenGL ES is the default. Pass `renderApi = GraphicsApi.SOFTWARE_FAST` for raster rendering. `LocalAndroidNativeActivity.current` is nullable for offscreen scenes. The pointer is borrowed for the current activity's lifetime and must stay on the main looper.

### Startup and renderer selection

The activity starts EGL display and context creation on the render worker while the looper builds the scene. The worker waits for a retained native window before connecting its surface. Destroying an activity before window creation releases that preparation. A synchronous Android redraw still waits for presentation submission. An invalidation during recording can schedule another frame.

On the first activity in a process, a background task starts the same system font manager used by Skia's text shaper. Window creation, focus and size changes request a single refresh of insets and touch exploration before the next scene draw. Enable app tracing to inspect `ComposeNative:fonts`, `ComposeNative:window`, `Skiko:initEGL` and `Skiko:attachEGL`.

To opt into the experimental Ganesh Vulkan path, call the Android-specific factory in the activity entry point. The default remains OpenGL ES.

```kotlin
@OptIn(org.jetbrains.skiko.ExperimentalSkikoApi::class)
val api = org.jetbrains.skiko.androidVulkanApi()
ComposeNativeActivity(activity, saved, size.toLong(), renderApi = api) {
    App()
}
```

The Vulkan renderer needs a Vulkan 1.1 driver, a graphics queue that can present to the Android window and a supported RGBA or BGRA swapchain format. It dynamically opens the Android Vulkan loader. A missing or unusable driver triggers an OpenGL retry with the same recorded frame. Software rendering remains the final fallback. Inspect the `Skiko` log tag and the `Skiko:presentVulkan` trace section to confirm driver selection. Explicit registration lets the linker remove Vulkan from GL-only builds.

Skiko ships ICU text data for all scripts in the pinned Android package. It retains the complete break-iterator subtree, normalization tables, Unicode properties and locale metadata used by the bindings. The library omits unrelated ICU formatters' data. For a full data package, republish Skiko with `-Pskiko.android.fullIcu=true`. An unknown ICU payload is left intact.

### Android frame delivery

The NativeActivity host keeps input, recomposition, measurement and recording on the Android looper. On a press it requests an input poll at the next vsync. A move renews the poll for one more refresh. An input poll by itself never requires a draw. A bounded pass reads up to eight pending events just before the scene advances. The normal input queue listener still handles events between frames.

The scene and lazy prefetch scheduler share Android's monotonic timebase. On API 33 and newer the preferred Choreographer timeline provides the deadline. Prefetch uses the earlier of the deadline and the next refresh, with a tenth of a period reserved for other callbacks. On older systems the scheduler uses the refresh interval. A queued frame takes priority over speculative prefetch work.

For OpenGL, SkiaLayer hands immutable pictures to a dedicated worker that owns EGL. At most one picture waits behind the current frame. The latest one replaces an older pending recording. Explicit window redraws wait for presentation submission, and window destruction waits for EGL teardown. An EGL initialization failure selects software rendering. A failed swap lets the host replay a recording in software without advancing Compose twice. A direct Skiko layer retains synchronous rendering unless its host opts in.

On systems with the Android performance hint service and frame timelines, the worker reports elapsed frame work for the looper and render thread as a group. Its CPU target is three quarters of the timeline budget. Android decides where to run the threads. The host works without the service. These hints may change clock rates and power use.

Autofill focus changes, edits and modal transitions are processed on the next frame. Geometry-only updates share a 100 ms window to avoid rebuilding the visibility tree on every scroll tick. Accessibility queries and explicit autofill requests still read the latest tree on demand.

For a diagnostic Perfetto capture, include the application's package in `atrace_apps`. Inspect `ComposeNative:motion`, `ComposeNative:frameMotion`, `ComposeNative:scene`, `ComposeNative:prefetch`, `Skiko:record`, `Skiko:replay` and `Skiko:submit`. The `Skiko:workTarget` and `Skiko:workDuration` counters appear when Android accepts performance reports. Use SurfaceFlinger presentation timestamps for visible frame spacing.


The host installs `Dispatchers.Main` and `Main.immediate`, including cancellation and delays. A custom host can call `androidx.compose.ui.platform.installAndroidNativeMainDispatcher()` on the main looper before creating a scene. The looper must stay alive for the process lifetime. This uses the internal `Dispatchers.injectMain` hook in kotlinx-coroutines 1.10.2. Recheck it when changing coroutines or Kotlin versions.

For `rememberSaveable`, use primitives, strings, primitive arrays, lists, sets, maps and custom savers built from those types. Saved state uses a versioned encoding with a 512 KiB total limit and a depth limit. Unsupported entries are skipped. Invalid or oversized input falls back to fresh state. Save identifiers for large data.

## Platform behavior

| Function | Native-only APK | With `ui-android-native-services` |
| --- | --- | --- |
| Rendering, layout, input | Skia, density and insets, touch history, mouse, keyboard, focus, haptics, lifecycle, state restoration | Same native implementation |
| Text | Android IME through a transparent framework editor, polled only during an edit. Compose draws the field, handles and touch menu. Both builds use the [Android magnifier](https://developer.android.com/reference/android/widget/Magnifier) on API 28+. | Event-driven editor, composing ranges and IME actions |
| Back | Back key and Compose navigation | Android back callback on API 33+, [predictive progress and cancellation](https://developer.android.com/guide/navigation/custom-back/predictive-back-gesture) on API 34+ |
| Drag and drop | Within the Compose scene | [Android drag events](https://developer.android.com/develop/ui/views/touch-and-input/drag-drop/view) and optional cross-app clips |
| Accessibility | Compose semantics and testing API | Virtual Android nodes, bounds, text and actions |
| Autofill | Compose typed values | [Virtual fields](https://developer.android.com/identity/autofill/autofill-optimize#virtual) on API 26+, typed fill actions, [requests and session notifications](https://developer.android.com/reference/android/view/autofill/AutofillManager) |

On the app side, enable `android:hasCode` and `android:enableOnBackInvokedCallback` with the services dependency. The JAR contains shrinker rules for JNI registration. `DragAndDropTransferData(clipEntry, allowExternalDrop = false, localState = ...)` keeps the Kotlin object local. Only text, HTML and URL clips can leave the app when explicitly enabled. No URI permissions are granted.

The port covers Compose-rendered UI. Android JVM `AndroidView` embedding and physical fold/hinge sensing are outside this implementation. The adapter implements a subset of Android accessibility and input services. Test with your own accessibility tools, keyboards and autofill provider before relying on them in production.

## How the build works

[settings.gradle.kts](settings.gradle.kts) maps real module source trees into a separate KMP build. [build.gradle.kts](build.gradle.kts) composes the fork's common, Skiko and native source sets with `androidNativeMain`. The native compiler records source paths relative to the checkout. Ordinary fork, AOSP and Android JVM builds keep their existing targets. A private metadata host enables optional-expectation annotations during common compilation. Its JVM compile and publication are disabled. For mixed projects use [the selection rule](sample/gradle/android-native-dependencies.gradle.kts) and the sample's `-PotherPlatforms=true` check.

The port adds Compose resources from the JetBrains `components-resources:1.13.0` source archive. Its Android implementation uses the NDK asset manager for full and ranged reads, including compressed resources, and Android's XML parser for vector drawables. The sample packages assets resolved transitively from `:shared`.

The checkout's AndroidX copies predate APIs consumed by this fork. The build uses pinned source artifacts for [Collection 1.7.0](https://developer.android.com/jetpack/androidx/releases/collection#1.7.0), [SavedState 1.6.0-rc01](https://developer.android.com/jetpack/androidx/releases/savedstate#1.6.0-rc01) and [Navigation Event 1.2.0](https://developer.android.com/jetpack/androidx/releases/navigationevent#1.2.0). Their matching test trees come from pinned Android Gitiles revisions. Navigation transitions reuse the Kotlin motion definitions from Android with JVM-only file annotations omitted.

## Verify on Android

Build the debug sample once to generate the standard Android debug keystore. With the physical Mac's emulator available to the UTM guest, run the following jobs one at a time. On a separate machine with one selected device, omit the bridge prefix.

```sh
android-bridge run ./android-native/test-on-device.sh
android-bridge run ./android-native/test-on-device.sh --no-build ui foundation verification
android-bridge run ./gradlew -p android-native/sample --console=plain \
    -PandroidServices=true -Pabi=arm64-v8a :androidApp:connectedDebugAndroidTest
```

The test script selects the device ABI and runs native executables under `/data/local/tmp`, plus a NativeActivity fixture for the Material 3 calendar tests. It writes logs under `android-native/build/device-tests/<abi>/`. Specify module names to build and run a subset. Only use `--no-build` with current executables. The [verification suite](verification/src/androidNativeTest/kotlin/ComposeNativeTest.kt) exercises dispatch, recomposition, animation, input, text, Material, navigation, adaptive layout, clipboard and locale behavior. Add `-Psoftware=true` to the instrumentation command to exercise raster rendering.
