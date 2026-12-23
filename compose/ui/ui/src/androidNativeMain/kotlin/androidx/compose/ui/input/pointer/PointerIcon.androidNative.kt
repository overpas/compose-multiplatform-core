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

package androidx.compose.ui.input.pointer

// android.view.PointerIcon system type IDs, supported from API 24.
internal enum class AndroidPointerIcon(val type: Int) : PointerIcon {
    Arrow(1000),
    Crosshair(1007),
    Text(1008),
    Hand(1002),
}

internal actual val pointerIconDefault: PointerIcon = AndroidPointerIcon.Arrow
internal actual val pointerIconCrosshair: PointerIcon = AndroidPointerIcon.Crosshair
internal actual val pointerIconText: PointerIcon = AndroidPointerIcon.Text
internal actual val pointerIconHand: PointerIcon = AndroidPointerIcon.Hand
