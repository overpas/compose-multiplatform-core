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
import androidx.compose.ui.SystemTheme
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.pointer.AndroidPointerIcon
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.internal.AndroidJni
import androidx.compose.ui.platform.AccessibilityManager
import androidx.compose.ui.platform.DefaultArchitectureComponentsOwner
import androidx.compose.ui.platform.DefaultInputModeManager
import androidx.compose.ui.platform.PlatformContext
import androidx.compose.ui.platform.PlatformScreenReader
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.platform.SoundEffect
import androidx.compose.ui.platform.TaskDispatchers
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.platform.WindowInfoImpl
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.pointed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import platform.android.*

internal class AndroidNativePlatformContext(
    private val activity: CPointer<ANativeActivity>,
    override val architectureComponentsOwner: DefaultArchitectureComponentsOwner,
    requestFrame: () -> Unit,
) : PlatformContext.Empty() {
    override val windowInfo = WindowInfoImpl()
    override val prefetchScheduler = AndroidNativePrefetchScheduler()
    override val dragAndDropManager = AndroidNativeDragAndDrop(requestFrame)
    override val semanticsOwnerListener = AndroidNativeAccessibility.attach(activity)
    override val autofillManager
        get() = semanticsOwnerListener?.autofill

    override val inputModeManager = DefaultInputModeManager(InputMode.Touch)
    override val taskDispatchers =
        object : TaskDispatchers {
            override val Default = Dispatchers.Default
            override val IO = Dispatchers.IO
        }
    override val windowInsets = AndroidNativeWindowInsets()
    override val textInputService =
        AndroidNativeTextInput(activity) {
            windowInsets.update(activity)
            windowInsets.ime.bottom > 0
        }

    override suspend fun startInputMethod(request: PlatformTextInputMethodRequest): Nothing =
        textInputService.startInputMethod(request)

    override var localeList by mutableStateOf(LocaleList.current)
        private set

    override var viewConfiguration by
        mutableStateOf<ViewConfiguration>(PlatformContext.DefaultViewConfiguration)
        private set

    var systemTheme by mutableStateOf(SystemTheme.Unknown)
        private set

    var density: Density = Density(1f)
        private set

    var layoutDirection: LayoutDirection = LayoutDirection.Ltr
        private set

    fun updateConfiguration() {
        val config = checkNotNull(AConfiguration_new())
        try {
            AConfiguration_fromAssetManager(config, activity.pointed.assetManager)
            val dpi = AConfiguration_getDensity(config).takeIf { it in 1..65533 } ?: 160
            val fontScale =
                AndroidJni.withEnv {
                    val resources =
                        call(
                            activity.pointed.clazz,
                            "getResources",
                            "()Landroid/content/res/Resources;",
                        )
                    val configuration =
                        call(resources, "getConfiguration", "()Landroid/content/res/Configuration;")
                    floatField(configuration, "fontScale")
                } ?: 1f
            density = Density(dpi / 160f, fontScale)
            layoutDirection =
                when (AConfiguration_getLayoutDirection(config).toUInt()) {
                    ACONFIGURATION_LAYOUTDIR_RTL -> LayoutDirection.Rtl
                    else -> LayoutDirection.Ltr
                }
            systemTheme =
                when (AConfiguration_getUiModeNight(config).toUInt()) {
                    ACONFIGURATION_UI_MODE_NIGHT_YES -> SystemTheme.Dark
                    ACONFIGURATION_UI_MODE_NIGHT_NO -> SystemTheme.Light
                    else -> SystemTheme.Unknown
                }
            localeList = LocaleList.current
            viewConfiguration = AndroidViewConfiguration.read(activity, density)
            val refreshRate =
                AndroidJni.withEnv {
                    val wm =
                        call(
                            activity.pointed.clazz,
                            "getWindowManager",
                            "()Landroid/view/WindowManager;",
                        )
                    val display = call(wm, "getDefaultDisplay", "()Landroid/view/Display;")
                    float(display, "getRefreshRate")
                } ?: 60f
            prefetchScheduler.setRefreshRate(refreshRate)
        } finally {
            AConfiguration_delete(config)
        }
        updateWindow()
    }

    private var touchExploration by mutableStateOf(false)
    override val screenReader: PlatformScreenReader =
        object : PlatformScreenReader {
            override val isActive
                get() = touchExploration
        }

    fun updateWindow() {
        windowInsets.update(activity)
        touchExploration =
            AndroidJni.withEnv { boolean(accessibility(), "isTouchExplorationEnabled") } ?: false
    }

    override val accessibilityManager: AccessibilityManager =
        object : AccessibilityManager {
            override fun calculateRecommendedTimeoutMillis(
                originalTimeoutMillis: Long,
                containsIcons: Boolean,
                containsText: Boolean,
                containsControls: Boolean,
            ): Long {
                if (originalTimeoutMillis >= Int.MAX_VALUE) return originalTimeoutMillis
                if (AndroidJni.sdkVersion >= 29) {
                    val flags =
                        (if (containsIcons) 1 else 0) or
                            (if (containsText) 2 else 0) or
                            (if (containsControls) 4 else 0)
                    val timeout =
                        AndroidJni.withEnv {
                            int(
                                accessibility(),
                                "getRecommendedTimeoutMillis",
                                "(II)I",
                                originalTimeoutMillis.toInt(),
                                flags,
                            )
                        }
                    if (timeout != null)
                        return if (timeout == Int.MAX_VALUE) Long.MAX_VALUE else timeout.toLong()
                }
                return if (containsControls && touchExploration) Long.MAX_VALUE
                else originalTimeoutMillis
            }
        }

    override var isKeepScreenOnEnabled: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            val flag = AWINDOW_FLAG_KEEP_SCREEN_ON
            ANativeActivity_setWindowFlags(
                activity,
                if (value) flag else 0u,
                if (value) 0u else flag,
            )
        }

    override fun setPointerIcon(pointerIcon: PointerIcon) {
        AndroidJni.withEnv {
            val icon =
                static(
                    "android/view/PointerIcon",
                    "getSystemIcon",
                    "(Landroid/content/Context;I)Landroid/view/PointerIcon;",
                    application,
                    ((pointerIcon as? AndroidPointerIcon) ?: AndroidPointerIcon.Arrow).type,
                )
            void(decorView(activity), "setPointerIcon", "(Landroid/view/PointerIcon;)V", icon)
        }
    }

    override val soundEffect =
        object : SoundEffect {
            override fun playClickSound() {
                AndroidJni.withEnv { void(decorView(activity), "playSoundEffect", "(I)V", 0) }
            }
        }

    override val hapticFeedback =
        object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                // Android HapticFeedbackConstants. Older devices ignore unsupported effects.
                val effect =
                    when (hapticFeedbackType) {
                        HapticFeedbackType.LongPress -> 0
                        HapticFeedbackType.VirtualKey -> 1
                        HapticFeedbackType.KeyboardTap -> 3
                        HapticFeedbackType.ContextClick -> 6
                        HapticFeedbackType.TextHandleMove -> 9
                        HapticFeedbackType.GestureEnd -> 13
                        HapticFeedbackType.Confirm -> 16
                        HapticFeedbackType.Reject -> 17
                        HapticFeedbackType.ToggleOn -> 21
                        HapticFeedbackType.ToggleOff -> 22
                        HapticFeedbackType.GestureThresholdActivate -> 23
                        HapticFeedbackType.SegmentTick -> 26
                        HapticFeedbackType.SegmentFrequentTick -> 27
                        else -> return
                    }
                AndroidJni.withEnv {
                    boolean(decorView(activity), "performHapticFeedback", "(I)Z", effect)
                }
            }
        }
}

private fun AndroidJni.accessibility() =
    call(application, "getSystemService", "(Ljava/lang/String;)Ljava/lang/Object;", "accessibility")

private data class AndroidViewConfiguration(
    override val touchSlop: Float,
    override val minimumFlingVelocity: Float,
    override val maximumFlingVelocity: Float,
    override val longPressTimeoutMillis: Long,
    override val doubleTapTimeoutMillis: Long,
    override val doubleTapMinTimeMillis: Long = 40L,
) : ViewConfiguration {
    companion object {
        fun read(activity: CPointer<ANativeActivity>, density: Density): ViewConfiguration =
            AndroidJni.withEnv {
                val type = "android/view/ViewConfiguration"
                val config =
                    static(
                        type,
                        "get",
                        "(Landroid/content/Context;)L$type;",
                        activity.pointed.clazz,
                    )
                AndroidViewConfiguration(
                    int(config, "getScaledTouchSlop").toFloat(),
                    int(config, "getScaledMinimumFlingVelocity").toFloat(),
                    int(config, "getScaledMaximumFlingVelocity").toFloat(),
                    staticInt(type, "getLongPressTimeout", "()I").toLong(),
                    staticInt(type, "getDoubleTapTimeout", "()I").toLong(),
                )
            }
                ?: AndroidViewConfiguration(
                    8 * density.density,
                    50 * density.density,
                    8000 * density.density,
                    500,
                    300,
                )
    }
}
