# Linework

Linework runs a Compose Multiplatform UI in a Kotlin/Native shared library inside Android's `android.app.NativeActivity`. The default APK has no DEX payload. It uses the Android framework via the NDK and JNI. This sample requires Android 7.0 (API 24) or newer.

Choose Rosette, Ripple or Orbit, move the detail slider, tap Play, and drag a swatch onto the artwork. A quick tap also selects a color. Tap the info icon to edit the title. Try rotating the device and returning to the app from Recents.

## Build

The standalone sample expects a sibling `maven/` containing Compose and Skiko. In the source checkout, publish both libraries as described in `android-native/README.md` and use `./gradlew -p android-native/sample` at the checkout root in place of `./gradlew` below.

Use a Gradle-compatible JDK (tested with JDK 25), Android SDK platform 35 and NDK `29.0.14206865`. Set `ANDROID_HOME` to your SDK directory. If the NDK is elsewhere, set `ANDROID_NDK_HOME` to that NDK. The first build downloads Gradle, the Kotlin/Native toolchain, plugins and ordinary dependencies. The local repository supplies the port.

```sh
./gradlew --console=plain -Pabi=arm64-v8a :androidApp:assembleDebug
```

Find the APK in `androidApp/build/outputs/apk/debug/androidApp-debug.apk`. For all four ABIs, omit `-Pabi`. To switch ABI sets, run `:androidApp:clean` before assembling. `:androidApp:assembleRelease` produces an optimized, unsigned APK. Release linking is memory intensive. Use `--max-workers=1` on smaller build hosts.

| Property | Effect |
| --- | --- |
| `-Pabi=arm64-v8a` | Package just one of `arm64-v8a`, `armeabi-v7a`, `x86_64` or `x86`. |
| `-Psoftware=true` | Select the software entry point in the manifest. The default entry point uses OpenGL ES with a raster fallback. |
| `-PandroidServices=true` | Add the optional Android services JAR and enable Android's back dispatcher. This APK includes DEX. |
| `-Pcompose.repo=/path/to/maven` | Use this local Maven repository for the native Compose and AndroidX libraries. |
| `-Pskiko.repo=/path/to/maven` | Use this local Maven repository for Skiko. |
| `-PotherPlatforms=true` | Also compile the shared module against the ordinary Compose libraries for Android JVM, desktop JVM and iOS ARM64 when those tasks are requested. |

With the physical Mac's emulator attached to the UTM guest, run the following from the standalone sample. On a separate development machine with a single Android device, omit the `android-bridge run` prefix.

```sh
android-bridge run ./gradlew --console=plain -Pabi=arm64-v8a :androidApp:installDebug
android-bridge run adb shell am start -n org.jetbrains.compose.sample.androidnative/android.app.NativeActivity
```

The services build enables instrumentation through Android's virtual accessibility nodes. The tests install and remove the sample and its test APK on the selected device.

```sh
android-bridge run ./gradlew --console=plain -Pabi=arm64-v8a -PandroidServices=true :androidApp:connectedDebugAndroidTest
```

## Adapt the project

1. Put the UI in [shared/src/commonMain](shared/src/commonMain/kotlin/Linework.kt). The Compose resources plugin generates a `Res` class for the [strings and vector](shared/src/commonMain/composeResources). The launcher stages the resolved assets for the APK.
2. Call the root composable from [Main.kt](src/androidNativeMain/kotlin/Main.kt). Pass through the saved-state pointer and the ABI-sized `size_t`. Keep the native launcher small. Kotlin/Native 2.4.20 can fail to generate C adapters for public composables defined in the final shared library module. Public composables in the separate `:shared` KLIB work.
3. Keep the manifest library name in sync with `baseName` in [build.gradle.kts](build.gradle.kts). Keep `android:hasCode="false"` for a native-only package. For the services JAR, enable code and the back dispatcher together. See [the manifest](androidApp/src/main/AndroidManifest.xml) and [APK packaging](androidApp/build.gradle.kts).
4. For a module shared with other targets, see [the shared build](shared/build.gradle.kts) and [the selection rule](gradle/android-native-dependencies.gradle.kts). It selects the local versions on Android Native and shared metadata configurations, leaving Android JVM, desktop and iOS binary dependencies on their normal releases. Apply the rule to each mixed module that resolves those configurations. The local repository contains only the port and its supporting artifacts.

To exercise the mixed build on macOS, run

```sh
./gradlew --console=plain -PotherPlatforms=true -Pabi=arm64-v8a \
    :shared:compileCommonMainKotlinMetadata :shared:compileKotlinJvm :shared:compileAndroidMain \
    :shared:compileKotlinIosArm64 :shared:compileKotlinAndroidNativeArm64 \
    :androidApp:assembleDebug
```
