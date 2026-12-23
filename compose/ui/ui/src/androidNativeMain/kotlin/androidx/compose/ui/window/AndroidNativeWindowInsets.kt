/*
 * Copyright 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package androidx.compose.ui.window

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.internal.AndroidJni
import androidx.compose.ui.platform.PlatformInsets
import androidx.compose.ui.platform.PlatformWindowInsets
import androidx.compose.ui.platform.union
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.pointed
import platform.android.ANativeActivity
import platform.android.jobject

internal fun AndroidJni.decorView(activity: CPointer<ANativeActivity>): jobject? {
    val window = call(activity.pointed.clazz, "getWindow", "()Landroid/view/Window;")
    return call(window, "getDecorView", "()Landroid/view/View;")
}

/**
 * Snapshot of the insets for the Surface owned by NativeActivity. Geometry changes are delivered
 * through the native window, content rect and focus callbacks. On Android 11+ query each inset type
 * separately, including when the window is edge-to-edge.
 */
internal class AndroidNativeWindowInsets : PlatformWindowInsets {
    override var statusBars by mutableStateOf(PlatformInsets.Zero)
        private set

    override var navigationBars by mutableStateOf(PlatformInsets.Zero)
        private set

    override var captionBar by mutableStateOf(PlatformInsets.Zero)
        private set

    override var displayCutout by mutableStateOf(PlatformInsets.Zero)
        private set

    override var ime by mutableStateOf(PlatformInsets.Zero)
        private set

    override var systemGestures by mutableStateOf(PlatformInsets.Zero)
        private set

    override var mandatorySystemGestures by mutableStateOf(PlatformInsets.Zero)
        private set

    override var tappableElement by mutableStateOf(PlatformInsets.Zero)
        private set

    override var waterfall by mutableStateOf(PlatformInsets.Zero)
        private set

    override val systemBars
        get() = statusBars.union(navigationBars).union(captionBar)

    fun update(activity: CPointer<ANativeActivity>) {
        AndroidJni.withEnv {
            val root =
                call(decorView(activity), "getRootWindowInsets", "()Landroid/view/WindowInsets;")
                    ?: return@withEnv
            fun edges(insets: jobject?) =
                PlatformInsets(
                    intField(insets, "left"),
                    intField(insets, "top"),
                    intField(insets, "right"),
                    intField(insets, "bottom"),
                )
            if (AndroidJni.sdkVersion >= 30) {
                fun inset(type: String): PlatformInsets {
                    val mask = staticInt("android/view/WindowInsets\$Type", type, "()I")
                    return edges(call(root, "getInsets", "(I)Landroid/graphics/Insets;", mask))
                }
                statusBars = inset("statusBars")
                navigationBars = inset("navigationBars")
                captionBar = inset("captionBar")
                displayCutout = inset("displayCutout")
                ime = inset("ime")
                systemGestures = inset("systemGestures")
                mandatorySystemGestures = inset("mandatorySystemGestures")
                tappableElement = inset("tappableElement")
                val cutout = call(root, "getDisplayCutout", "()Landroid/view/DisplayCutout;")
                waterfall =
                    if (cutout == null) PlatformInsets.Zero
                    else edges(call(cutout, "getWaterfallInsets", "()Landroid/graphics/Insets;"))
            } else {
                val left = int(root, "getSystemWindowInsetLeft")
                val right = int(root, "getSystemWindowInsetRight")
                val bottom = int(root, "getSystemWindowInsetBottom")
                val stable = int(root, "getStableInsetBottom")
                statusBars = PlatformInsets(top = int(root, "getSystemWindowInsetTop"))
                navigationBars =
                    PlatformInsets(left = left, right = right, bottom = minOf(stable, bottom))
                ime = PlatformInsets(bottom = if (bottom > stable) bottom else 0)
                if (AndroidJni.sdkVersion >= 28) {
                    val cutout = call(root, "getDisplayCutout", "()Landroid/view/DisplayCutout;")
                    displayCutout =
                        if (cutout == null) PlatformInsets.Zero
                        else
                            PlatformInsets(
                                int(cutout, "getSafeInsetLeft"),
                                int(cutout, "getSafeInsetTop"),
                                int(cutout, "getSafeInsetRight"),
                                int(cutout, "getSafeInsetBottom"),
                            )
                }
                if (AndroidJni.sdkVersion >= 29) {
                    systemGestures =
                        edges(call(root, "getSystemGestureInsets", "()Landroid/graphics/Insets;"))
                    mandatorySystemGestures =
                        edges(
                            call(
                                root,
                                "getMandatorySystemGestureInsets",
                                "()Landroid/graphics/Insets;",
                            )
                        )
                    tappableElement =
                        edges(call(root, "getTappableElementInsets", "()Landroid/graphics/Insets;"))
                }
            }
        }
    }

    override fun excluding(safeInsets: Boolean, ime: Boolean): PlatformWindowInsets {
        val source = this
        return object : PlatformWindowInsets {
            override val statusBars
                get() = if (safeInsets) PlatformInsets.Zero else source.statusBars

            override val navigationBars
                get() = if (safeInsets) PlatformInsets.Zero else source.navigationBars

            override val captionBar
                get() = if (safeInsets) PlatformInsets.Zero else source.captionBar

            override val systemBars
                get() = if (safeInsets) PlatformInsets.Zero else source.systemBars

            override val displayCutout
                get() = if (safeInsets) PlatformInsets.Zero else source.displayCutout

            override val ime
                get() = if (ime) PlatformInsets.Zero else source.ime

            override val mandatorySystemGestures
                get() = source.mandatorySystemGestures

            override val systemGestures
                get() = source.systemGestures

            override val tappableElement
                get() = source.tappableElement

            override val waterfall
                get() = source.waterfall
        }
    }
}
