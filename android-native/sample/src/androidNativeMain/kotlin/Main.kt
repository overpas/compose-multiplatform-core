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

@file:OptIn(
    kotlin.experimental.ExperimentalNativeApi::class,
    kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlinx.cinterop.UnsafeNumber::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
)

package org.jetbrains.compose.sample.androidnative

import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTransferData
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.window.ComposeNativeActivity
import kotlin.native.CName
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.CPointer
import org.jetbrains.skiko.GraphicsApi
import org.jetbrains.skiko.hostArch
import platform.android.ANativeActivity
import platform.posix.size_t

private object Swatches : PaletteTransfers {
    override fun pack(name: String) =
        DragAndDropTransferData(ClipEntry.withText(name), localState = name)

    override fun unpack(event: DragAndDropEvent) = event.data.localState as? String
}

@CName("ANativeActivity_onCreate")
fun onCreate(activity: CPointer<ANativeActivity>, savedState: COpaquePointer?, stateSize: size_t) {
    ComposeNativeActivity(activity, savedState, stateSize.toLong()) {
        Linework(architecture = hostArch.id, transfers = Swatches)
    }
}

// Running the same composition with an explicitly selected raster renderer also exercises
// devices that don't expose an EGL surface. Select with -Psoftware=true.
@CName("Linework_onCreateSoftware")
fun onCreateSoftware(
    activity: CPointer<ANativeActivity>,
    savedState: COpaquePointer?,
    stateSize: size_t,
) {
    ComposeNativeActivity(activity, savedState, stateSize.toLong(), GraphicsApi.SOFTWARE_FAST) {
        Linework(architecture = hostArch.id, transfers = Swatches)
    }
}
