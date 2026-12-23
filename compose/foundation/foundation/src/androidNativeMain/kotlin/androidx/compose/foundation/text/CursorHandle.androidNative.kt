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

package androidx.compose.foundation.text

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.requiredSizeIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.text.selection.HandlePopup
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.OffsetProvider
import androidx.compose.foundation.text.selection.SelectionHandleAnchor
import androidx.compose.foundation.text.selection.SelectionHandleInfo
import androidx.compose.foundation.text.selection.SelectionHandleInfoKey
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified

internal actual fun KeyEvent.cancelsTextSelection(): Boolean = key == Key.Escape || key == Key.Back

// The Android IME owns its symbol and emoji picker. There is no separate desktop palette.
internal actual fun showCharacterPalette() = Unit

@Composable
internal actual fun CursorHandle(
    offsetProvider: OffsetProvider,
    modifier: Modifier,
    minTouchTargetSize: DpSize,
) {
    // A hardware keyboard or a programmatic focus change needs only the caret.
    if (LocalInputModeManager.current.inputMode != InputMode.Touch) return
    val color = LocalTextSelectionColors.current.handleColor
    val handle =
        modifier.semantics {
            val position = offsetProvider.provide()
            this[SelectionHandleInfoKey] =
                SelectionHandleInfo(
                    handle = Handle.Cursor,
                    position = position,
                    anchor = SelectionHandleAnchor.Middle,
                    visible = position.isSpecified,
                )
        }
    HandlePopup(offsetProvider, Alignment.TopCenter) {
        val target =
            if (minTouchTargetSize.isSpecified) {
                handle
                    .requiredSizeIn(minTouchTargetSize.width, minTouchTargetSize.height)
                    .wrapContentSize(Alignment.TopCenter)
            } else handle
        Spacer(
            target.size(20.dp, 24.dp).drawBehind {
                if (!offsetProvider.provide().isSpecified) return@drawBehind
                val r = size.width / 2f
                val cy = size.height - r
                drawCircle(color, r, Offset(r, cy))
                drawPath(
                    Path().apply {
                        moveTo(r, 0f)
                        lineTo(r * 0.29f, cy - r * 0.71f)
                        lineTo(r * 1.71f, cy - r * 0.71f)
                        close()
                    },
                    color,
                )
            }
        )
    }
}
