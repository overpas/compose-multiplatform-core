/*
 * Copyright 2025 The Android Open Source Project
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

package androidx.compose.foundation.text.input.internal.selection

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.internal.hasText
import androidx.compose.foundation.text.TextContextMenuItems.Copy
import androidx.compose.foundation.text.TextContextMenuItems.Cut
import androidx.compose.foundation.text.TextContextMenuItems.Paste
import androidx.compose.foundation.text.TextContextMenuItems.SelectAll
import androidx.compose.foundation.text.TextDragObserver
import androidx.compose.foundation.text.contextmenu.internal.androidAction
import androidx.compose.foundation.text.contextmenu.modifier.appendTextContextMenuComponents
import androidx.compose.foundation.text.input.internal.TextLayoutState
import androidx.compose.foundation.text.input.internal.TransformedTextFieldState
import androidx.compose.foundation.text.selection.AndroidFieldMagnifier
import androidx.compose.foundation.text.selection.MouseSelectionObserver
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.platform.Clipboard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

/** Runs platform-specific text tap gestures logic. */
internal actual suspend fun TextFieldSelectionState.detectTextFieldTapGestures(
    pointerInputScope: PointerInputScope,
    interactionSource: MutableInteractionSource?,
    requestFocus: () -> Unit,
    showKeyboard: () -> Unit,
) =
    defaultDetectTextFieldTapGestures(
        pointerInputScope,
        interactionSource,
        requestFocus,
        showKeyboard,
    )

/** Runs platform-specific text selection gestures logic. */
internal actual suspend fun TextFieldSelectionState.textFieldSelectionGestures(
    pointerInputScope: PointerInputScope,
    mouseSelectionObserver: MouseSelectionObserver,
    textDragObserver: TextDragObserver,
) = pointerInputScope.defaultTextFieldSelectionGestures(mouseSelectionObserver, textDragObserver)

internal actual fun Modifier.addBasicTextFieldTextContextMenuComponents(
    state: TextFieldSelectionState,
    coroutineScope: CoroutineScope,
): Modifier = appendTextContextMenuComponents {
    with(state) {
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

internal actual class ClipboardPasteState actual constructor(private val clipboard: Clipboard) {
    private var _hasClip by mutableStateOf(false)
    private var _hasText by mutableStateOf(false)

    actual val hasText: Boolean
        get() = _hasText

    actual val hasClip: Boolean
        get() = _hasClip

    actual suspend fun update() {
        val clip = clipboard.getClipEntry()
        _hasClip = clip != null
        _hasText = clip.hasText()
    }
}

internal actual fun textFieldMagnifierNode(
    textFieldState: TransformedTextFieldState,
    textFieldSelectionState: TextFieldSelectionState,
    textLayoutState: TextLayoutState,
    visible: Boolean,
): TextFieldMagnifierNode =
    AndroidFieldMagnifier(textFieldState, textFieldSelectionState, textLayoutState, visible)
