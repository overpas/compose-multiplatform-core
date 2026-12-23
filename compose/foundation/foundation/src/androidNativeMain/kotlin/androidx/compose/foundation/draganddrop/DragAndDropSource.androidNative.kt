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

package androidx.compose.foundation.draganddrop

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.awaitPointerSlopOrCancellation
import androidx.compose.runtime.Immutable
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.DrawResult
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isPrimaryPressed

@Immutable
internal actual object DragAndDropSourceDefaults {
    actual val DefaultStartDetector: DragAndDropStartDetector = {
        awaitEachGesture {
            // Leave the press to clickable/selectable until a drag actually starts. Moving
            // before the timeout lets a scrollable parent take the gesture as usual.
            val down = awaitFirstDown(requireUnconsumed = false)
            if (down.type == PointerType.Mouse) {
                if (!currentEvent.buttons.isPrimaryPressed) return@awaitEachGesture
                awaitPointerSlopOrCancellation(down.id, down.type, orientation = null) { change, _
                    ->
                    change.consume()
                } ?: return@awaitEachGesture
            } else {
                awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
            }
            requestDragAndDropTransfer(down.position)
        }
    }
}

// CacheDrawScope owns the layer and releases it when the source detaches or its cache changes.
internal actual class CacheDrawScopeDragShadowCallback {
    private var layer: GraphicsLayer? = null

    actual fun drawDragShadow(drawScope: DrawScope) =
        with(drawScope) {
            drawLayer(checkNotNull(layer) { "Render the drag source before starting a transfer" })
        }

    actual fun cachePicture(scope: CacheDrawScope): DrawResult =
        with(scope) {
            val recorded = obtainGraphicsLayer()
            layer = recorded
            onDrawWithContent {
                // A Skiko layer caches drawing commands. Invalidate the shadow when the source
                // redraws, even when its size is unchanged (e.g. selection/ripple changes).
                recorded.record { this@onDrawWithContent.drawContent() }
                drawLayer(recorded)
            }
        }
}
