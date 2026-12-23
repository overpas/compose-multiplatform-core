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
    androidx.compose.ui.InternalComposeUiApi::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
)

package androidx.compose.foundation.text.selection

import androidx.compose.foundation.text.input.internal.TextLayoutState
import androidx.compose.foundation.text.input.internal.TransformedTextFieldState
import androidx.compose.foundation.text.input.internal.selection.TextFieldMagnifierNode
import androidx.compose.foundation.text.input.internal.selection.TextFieldSelectionState
import androidx.compose.foundation.text.input.internal.selection.calculateSelectionMagnifierCenterAndroid as fieldCenter
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.internal.AndroidJni
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ObserverModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.observeReads
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.window.LocalAndroidNativeActivity
import kotlinx.cinterop.pointed
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import platform.android.jobject

internal fun Modifier.androidTextMagnifier(center: (IntSize) -> Offset): Modifier =
    if (AndroidJni.sdkVersion < 28) this
    else
        animatedSelectionMagnifier(center) { position, onSize ->
            AndroidTextMagnifierNode(position, onSize)
        }

/**
 * A state-based field handles drawing and positioning in its core modifier and forwards these
 * callbacks to us. The core modifier already drew the text when it calls [draw].
 */
internal class AndroidFieldMagnifier(
    state: TransformedTextFieldState,
    selection: TextFieldSelectionState,
    layout: TextLayoutState,
    visible: Boolean,
) : TextFieldMagnifierNode() {
    private var size by mutableStateOf(IntSize.Zero)
    private var source by mutableStateOf(state)
    private var handles by mutableStateOf(selection)
    private var textLayout by mutableStateOf(layout)
    private var enabled by mutableStateOf(visible)
    private val magnifier =
        delegate(
            AndroidTextMagnifierNode(
                center = {
                    if (enabled) fieldCenter(source, handles, textLayout, size)
                    else Offset.Unspecified
                },
                onSize = { size = it },
            )
        )

    override fun update(
        textFieldState: TransformedTextFieldState,
        textFieldSelectionState: TextFieldSelectionState,
        textLayoutState: TextLayoutState,
        visible: Boolean,
    ) {
        source = textFieldState
        handles = textFieldSelectionState
        textLayout = textLayoutState
        enabled = visible
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        magnifier.onGloballyPositioned(coordinates)
    }

    override fun ContentDrawScope.draw() {
        magnifier.onContentDrawn()
    }
}

/**
 * Android's magnifier can sample the NativeActivity surface through its decor view. Keep a global
 * reference only for the duration of the drag. There is no editor View below the finger.
 */
private class AndroidTextMagnifierNode(
    private val center: () -> Offset,
    private val onSize: (IntSize) -> Unit,
) :
    Modifier.Node(),
    DrawModifierNode,
    GlobalPositionAwareModifierNode,
    CompositionLocalConsumerModifierNode,
    ObserverModifierNode {
    private var coordinates: LayoutCoordinates? = null
    private var widget: jobject? = null
    private var pendingUpdate: Job? = null

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        if (AndroidJni.sdkVersion < 28) return
        this.coordinates = coordinates
        onObservedReadsChanged()
    }

    override fun onObservedReadsChanged() {
        if (!isAttached) return
        observeReads {
            val offset = center()
            val layout = coordinates
            if (layout == null || !layout.isAttached || !offset.isSpecified) {
                dismiss()
                return@observeReads
            }
            // Handles can be inside an offset scene layer, such as a sheet or popup.
            val point = layout.localToWindow(offset)
            val activity = currentValueOf(LocalAndroidNativeActivity)
            if (activity == null || !point.x.isFinite() || !point.y.isFinite()) {
                dismiss()
                return@observeReads
            }
            AndroidJni.withEnv {
                if (widget == null) {
                    val window =
                        call(activity.pointed.clazz, "getWindow", "()Landroid/view/Window;")
                    val view = call(window, "getDecorView", "()Landroid/view/View;")
                    val lens = construct("android/widget/Magnifier", "(Landroid/view/View;)V", view)
                    onSize(IntSize(int(lens, "getWidth"), int(lens, "getHeight")))
                    widget = retain(lens)
                }
                void(widget, "show", "(FF)V", point.x, point.y)
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        onContentDrawn()
    }

    fun onContentDrawn() {
        if (widget == null || pendingUpdate?.isActive == true) return
        // PixelCopy must run after Skia has presented the new text and selection.
        pendingUpdate =
            coroutineScope.launch {
                withFrameNanos {}
                widget?.let { AndroidJni.withEnv { void(it, "update", "()V") } }
            }
    }

    private fun dismiss() {
        val lens = widget ?: return
        widget = null
        pendingUpdate?.cancel()
        pendingUpdate = null
        AndroidJni.withEnv {
            try {
                void(lens, "dismiss", "()V")
            } finally {
                release(lens)
            }
        }
    }

    override fun onDetach() {
        dismiss()
        coordinates = null
    }
}
