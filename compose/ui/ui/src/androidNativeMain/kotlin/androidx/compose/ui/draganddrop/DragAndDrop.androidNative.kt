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

package androidx.compose.ui.draganddrop

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.ClipEntry

/** A position in the root Compose scene. External clip data is readable only on drop. */
actual class DragAndDropEvent
internal constructor(val position: Offset, val data: DragAndDropTransferData)

internal actual val DragAndDropEvent.positionInRoot: Offset
    get() = position

/**
 * Text, HTML or URL for a drag. Transfers stay in the activity by default.
 *
 * Set [allowExternalDrop] to let another app receive the clip via Android's drag service. Without
 * the optional services adapter the operation stays local. URI permissions are never granted
 * implicitly.
 */
actual class DragAndDropTransferData(
    val clipEntry: ClipEntry,
    val allowExternalDrop: Boolean = false,
    val localState: Any? = null,
)
