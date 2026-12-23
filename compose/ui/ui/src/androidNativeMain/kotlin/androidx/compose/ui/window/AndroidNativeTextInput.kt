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

@file:Suppress("DEPRECATION")

package androidx.compose.ui.window

import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.text.input.CommitTextCommand
import androidx.compose.ui.text.input.EditCommand
import androidx.compose.ui.text.input.FinishComposingTextCommand
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.ImeOptions
import androidx.compose.ui.text.input.PlatformTextInputService
import androidx.compose.ui.text.input.SetComposingRegionCommand
import androidx.compose.ui.text.input.SetSelectionCommand
import androidx.compose.ui.text.input.TextFieldValue
import kotlinx.cinterop.CPointer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import platform.android.ANativeActivity
import platform.android.ANativeActivity_hideSoftInput
import platform.android.ANativeActivity_showSoftInput

/** Adapts both the legacy TextFieldValue API and the state-based text input session. */
internal class AndroidNativeTextInput(
    private val activity: CPointer<ANativeActivity>,
    private val refreshImeVisibility: () -> Boolean,
) : PlatformTextInputService {
    private class Session(
        var value: TextFieldValue,
        val options: ImeOptions,
        val onEdit: (List<EditCommand>) -> Unit,
        val onAction: ((ImeAction) -> Unit)?,
        val currentValue: (() -> TextFieldValue)? = null,
    ) {
        var lastSynced = value
        var connection: AndroidImeConnection? = null
    }

    private var session: Session? = null
    private var requested = false
    private var imeWasVisible = false
    private var windowActive = false
    private var syncJob: Job? = null
    private var hideAnimation: Job? = null

    override fun startInput(
        value: TextFieldValue,
        imeOptions: ImeOptions,
        onEditCommand: (List<EditCommand>) -> Unit,
        onImeActionPerformed: (ImeAction) -> Unit,
    ) {
        begin(Session(value, imeOptions, onEditCommand, onImeActionPerformed))
    }

    suspend fun startInputMethod(request: PlatformTextInputMethodRequest): Nothing {
        val input =
            Session(
                request.value(),
                request.imeOptions,
                request.onEditCommand,
                request.onImeAction,
                request.value,
            )
        begin(input)
        try {
            awaitCancellation()
        } finally {
            if (session === input) stopInput()
        }
    }

    private fun begin(input: Session) {
        endSession()
        session = input
        input.connection =
            AndroidImeConnection.attach(activity, input.options, input.value) { action ->
                if (session === input && windowActive) {
                    input.connection?.let { sync(input, it) }
                    if (action != 0 && session === input) input.onAction?.invoke(action.imeAction)
                    checkImeVisibility()
                }
            }
        showSoftwareKeyboard()
    }

    fun setWindowActive(active: Boolean) {
        if (windowActive == active) return
        windowActive = active
        if (active && requested) showSoftwareKeyboard() else syncJob?.cancel()
    }

    override fun stopInput() {
        if (requested) hideSoftwareKeyboard()
        endSession()
    }

    fun close() {
        stopInput()
        hideAnimation?.cancel()
        hideAnimation = null
    }

    private fun endSession() {
        syncJob?.cancel()
        syncJob = null
        imeWasVisible = false
        session?.connection?.close()
        session = null
    }

    override fun showSoftwareKeyboard() {
        hideAnimation?.cancel()
        requested = true
        if (!windowActive) return
        val input = session ?: return
        val editor = input.connection
        if (editor == null) {
            ANativeActivity_showSoftInput(activity, 0u)
            return
        }
        syncJob?.cancel()
        syncJob =
            CoroutineScope(Dispatchers.Main).launch {
                // An editor added this turn may need one layout pass before it is served.
                var attempts = 0
                while (!editor.show() && ++attempts < 5) delay(24)
                if (editor.hasCallbacks) {
                    checkImeVisibility()
                    // Changes originating in the app must also reach the IME, including undo,
                    // selection handles, hardware input and programmatic replacements.
                    input.currentValue?.let { read ->
                        snapshotFlow(read).collect { syncFromCompose(input, editor) }
                    }
                } else {
                    // NativeActivity has no TextWatcher of its own. In a DEX-free APK, read the
                    // framework editor only while it is active and the keyboard is requested.
                    var tick = 0
                    while (isActive && input === session && windowActive && requested) {
                        sync(input, editor)
                        if (tick++ % 6 == 0) checkImeVisibility()
                        delay(32)
                    }
                }
            }
    }

    private fun checkImeVisibility() {
        val visible = refreshImeVisibility()
        if (imeWasVisible && !visible && windowActive) {
            // The keyboard may dismiss itself or be dismissed by Back without losing focus.
            requested = false
            syncJob?.cancel()
        }
        imeWasVisible = visible
    }

    override fun hideSoftwareKeyboard() {
        requested = false
        imeWasVisible = false
        syncJob?.cancel()
        session?.connection?.hide() ?: ANativeActivity_hideSoftInput(activity, 0u)
        // Android applies the final insets asynchronously. The EditText can be removed
        // immediately when a Done action disposes the field, taking its listener with it.
        hideAnimation?.cancel()
        if (refreshImeVisibility()) {
            hideAnimation =
                CoroutineScope(Dispatchers.Main).launch {
                    repeat(25) {
                        delay(40)
                        if (!refreshImeVisibility()) return@launch
                    }
                }
        }
    }

    override fun updateState(oldValue: TextFieldValue?, newValue: TextFieldValue) {
        val input = session ?: return
        input.value = newValue
        input.connection?.let { syncFromCompose(input, it) }
    }

    private fun syncFromCompose(input: Session, editor: AndroidImeConnection): Boolean {
        if (input !== session) return true
        val source = input.currentValue?.invoke() ?: input.value
        if (source == input.lastSynced) return false
        editor.update(input.lastSynced, source)
        input.lastSynced = source
        return true
    }

    private fun sync(input: Session, editor: AndroidImeConnection) {
        if (syncFromCompose(input, editor)) return
        val previous = input.lastSynced
        val incoming = editor.read() ?: return
        if (incoming == previous) return
        if (input.options.singleLine && '\n' in incoming.text) {
            editor.update(incoming, previous)
            input.onAction?.invoke(input.options.imeAction)
            return
        }
        input.lastSynced = incoming
        input.value = incoming
        input.onEdit(previous.commandsTo(incoming))
        // InputTransformation may have rejected or shortened the edit. It can leave
        // snapshot state unchanged, in which case the state observer won't be notified.
        if (input.currentValue != null) syncFromCompose(input, editor)
    }
}

internal val Int.imeAction: ImeAction
    get() =
        when (this) {
            1 -> ImeAction.None
            2 -> ImeAction.Go
            3 -> ImeAction.Search
            4 -> ImeAction.Send
            5 -> ImeAction.Next
            6 -> ImeAction.Done
            7 -> ImeAction.Previous
            else -> ImeAction.Default
        }

/** Preserve unchanged text, spans and undo history. Android and Compose both use UTF-16 offsets. */
internal fun TextFieldValue.commandsTo(next: TextFieldValue): List<EditCommand> = buildList {
    if (composition != null) add(FinishComposingTextCommand())
    if (text != next.text) {
        val start = text.commonPrefixWith(next.text).length
        val end = text.substring(start).commonSuffixWith(next.text.substring(start)).length
        add(SetSelectionCommand(start, text.length - end))
        add(CommitTextCommand(next.text.substring(start, next.text.length - end), 1))
    }
    add(SetSelectionCommand(next.selection.start, next.selection.end))
    next.composition?.let { add(SetComposingRegionCommand(it.min, it.max)) }
}
