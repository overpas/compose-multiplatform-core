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

package androidx.compose.foundation.text.selection

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

internal actual fun PlatformSelectionHandleShape(
    density: Density,
    cursor: Rect,
    isStartHandler: Boolean,
): SelectionHandleShape =
    with(density) {
        // Android handles are a circle with a square top quadrant nearest the selection.
        val diameter = 25.dp.roundToPx().toFloat()
        val x = cursor.bottomCenter.x.roundToInt().toFloat()
        val y = cursor.bottom.roundToInt().toFloat()
        val bounds =
            Rect(Offset(if (isStartHandler) x - diameter else x, y), Size(diameter, diameter))
        // Test the fully covered pixels of the square. With an odd diameter its far edge
        // is antialiased into the arc, which the circle check already accounts for.
        val side = (diameter / 2f).toInt().toFloat()
        val corner = if (isStartHandler) x - side else x
        SelectionHandleShape(
            lineRect = Rect(Offset(corner, y), Size(side, side)),
            circleRect = bounds,
        )
    }
