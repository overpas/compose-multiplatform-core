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

@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)

package androidx.compose.material3.internal

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.internal.AndroidJni
import androidx.compose.ui.platform.LocalPlatformScreenReader
import androidx.compose.ui.platform.LocalWindowInfo

@Composable
internal actual fun rememberAccessibilityServiceState(
    listenToTouchExplorationState: Boolean,
    listenToSwitchAccessState: Boolean,
    listenToVoiceAccessState: Boolean,
): State<Boolean> {
    val touch = listenToTouchExplorationState && LocalPlatformScreenReader.current.isActive
    val other =
        remember(
            LocalWindowInfo.current.isWindowFocused,
            listenToSwitchAccessState,
            listenToVoiceAccessState,
        ) {
            (listenToSwitchAccessState || listenToVoiceAccessState) &&
                AndroidJni.withEnv {
                    val manager =
                        call(
                            application,
                            "getSystemService",
                            "(Ljava/lang/String;)Ljava/lang/Object;",
                            "accessibility",
                        )
                    if (!boolean(manager, "isEnabled")) return@withEnv false
                    val services =
                        call(
                            manager,
                            "getEnabledAccessibilityServiceList",
                            "(I)Ljava/util/List;",
                            -1,
                        )
                    (0 until int(services, "size")).any { index ->
                        val service = call(services, "get", "(I)Ljava/lang/Object;", index)
                        val settings = text(service, "getSettingsActivityName").orEmpty()
                        (listenToSwitchAccessState &&
                            settings.contains("SwitchAccess", ignoreCase = true)) ||
                            (listenToVoiceAccessState &&
                                settings.contains("VoiceAccess", ignoreCase = true))
                    }
                } == true
        }
    return rememberUpdatedState(touch || other)
}
