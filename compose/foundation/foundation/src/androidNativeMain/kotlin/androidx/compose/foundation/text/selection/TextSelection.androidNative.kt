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

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.requiredSizeIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.text.Handle
import androidx.compose.foundation.text.KeyCommand
import androidx.compose.foundation.text.TextContextMenuItems.Copy
import androidx.compose.foundation.text.TextContextMenuItems.Cut
import androidx.compose.foundation.text.TextContextMenuItems.Paste
import androidx.compose.foundation.text.TextContextMenuItems.SelectAll
import androidx.compose.foundation.text.contextmenu.internal.androidAction
import androidx.compose.foundation.text.contextmenu.modifier.appendTextContextMenuComponents
import androidx.compose.foundation.text.platformDefaultKeyMapping
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.isSpecified
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

@Composable
internal actual fun SelectionHandle(
    offsetProvider: OffsetProvider,
    isStartHandle: Boolean,
    direction: ResolvedTextDirection,
    handlesCrossed: Boolean,
    minTouchTargetSize: DpSize,
    lineHeight: Float,
    modifier: Modifier,
) {
    // Both handles hang below the baseline, clear of the floating selection toolbar. Resolve
    // direction from the text run (including crossed handles), not the window's layout direction.
    val left = isLeftSelectionHandle(isStartHandle, direction, handlesCrossed)
    val anchor = if (left) AbsoluteAlignment.TopRight else AbsoluteAlignment.TopLeft
    val color = LocalTextSelectionColors.current.handleColor
    val handle =
        modifier.semantics {
            val position = offsetProvider.provide()
            this[SelectionHandleInfoKey] =
                SelectionHandleInfo(
                    handle = if (isStartHandle) Handle.SelectionStart else Handle.SelectionEnd,
                    position = position,
                    anchor = if (left) SelectionHandleAnchor.Left else SelectionHandleAnchor.Right,
                    visible = position.isSpecified,
                )
        }
    HandlePopup(offsetProvider, anchor) {
        val target =
            if (minTouchTargetSize.isSpecified) {
                handle
                    .requiredSizeIn(minTouchTargetSize.width, minTouchTargetSize.height)
                    .wrapContentSize(anchor)
            } else handle
        Spacer(
            target.size(HandleWidth, HandleHeight).drawWithCache {
                val radius = CornerRadius(size.minDimension / 2f)
                val outline =
                    Path().apply {
                        addRoundRect(
                            RoundRect(
                                Rect(Offset.Zero, size),
                                topLeft = if (left) radius else CornerRadius.Zero,
                                topRight = if (left) CornerRadius.Zero else radius,
                                bottomLeft = radius,
                                bottomRight = radius,
                            )
                        )
                    }
                onDrawBehind { if (offsetProvider.provide().isSpecified) drawPath(outline, color) }
            }
        )
    }
}

internal actual fun Modifier.textFieldMagnifier(manager: TextFieldSelectionManager): Modifier =
    androidTextMagnifier { size ->
        calculateSelectionMagnifierCenterAndroid(manager, size)
    }

/** Whether the selection handle is in the visible bound of the TextField. */
internal actual fun TextFieldSelectionManager.isSelectionHandleInVisibleBound(
    isStartHandle: Boolean
): Boolean = isSelectionHandleInVisibleBoundDefault(isStartHandle)

internal actual fun Modifier.addBasicTextFieldTextContextMenuComponents(
    manager: TextFieldSelectionManager,
    coroutineScope: CoroutineScope,
): Modifier = appendTextContextMenuComponents {
    with(manager) {
        separator()
        androidAction(Cut, canShowCutMenuItem()) {
            coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) { cut() }
        }
        androidAction(Copy, canShowCopyMenuItem()) {
            coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) { copy() }
        }
        androidAction(Paste, canShowPasteMenuItem()) {
            coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) { paste() }
        }
        androidAction(SelectAll, canShowSelectAllMenuItem()) { selectAll() }
        separator()
    }
}

internal actual val FirstLongPressSelectionAdjustment: SelectionAdjustment
    get() = SelectionAdjustment.Word

private val DefaultSelectionColor = Color(0xFF4286F4)

@Stable
internal actual val DefaultTextSelectionColors =
    TextSelectionColors(
        handleColor = DefaultSelectionColor,
        backgroundColor = DefaultSelectionColor.copy(alpha = 0.4f),
    )

internal actual fun isCopyKeyEvent(keyEvent: KeyEvent): Boolean =
    platformDefaultKeyMapping.map(keyEvent) == KeyCommand.COPY

internal actual fun Modifier.selectionMagnifier(manager: SelectionManager): Modifier =
    androidTextMagnifier { size ->
        calculateSelectionMagnifierCenterAndroid(manager, size)
    }

internal actual fun Modifier.addSelectionContainerTextContextMenuComponents(
    selectionManager: SelectionManager
): Modifier = appendTextContextMenuComponents {
    with(selectionManager) {
        separator()
        androidAction(Copy, isNonEmptySelection()) { copy() }
        androidAction(SelectAll, !isEntireContainerSelected()) { selectAll() }
        separator()
    }
}
