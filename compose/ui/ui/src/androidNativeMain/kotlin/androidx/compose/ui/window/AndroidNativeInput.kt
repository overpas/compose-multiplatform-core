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

package androidx.compose.ui.window

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.InternalKeyEvent
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.HistoricalChange
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.internal.AndroidJni
import androidx.compose.ui.platform.DefaultInputModeManager
import androidx.compose.ui.platform.WindowInfoImpl
import androidx.compose.ui.scene.ComposeScene
import androidx.compose.ui.scene.ComposeScenePointer
import androidx.compose.ui.util.trace
import androidx.compose.ui.util.traceValue
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventInput
import cnames.structs.AInputEvent
import cnames.structs.AInputQueue
import kotlinx.cinterop.*
import platform.android.*

/** The queue and every AInputEvent belong to the activity. Only copied data reaches Compose. */
internal class AndroidNativeInput(
    private val activity: CPointer<ANativeActivity>,
    private val scene: ComposeScene,
    private val windowInfo: WindowInfoImpl,
    private val inputModeManager: DefaultInputModeManager,
    private val drag: AndroidNativeDragAndDrop,
    private val requestInputFrame: () -> Unit,
) : NavigationEventInput() {
    private var backCallback: jobject? = null
    private var backToken = 0L
    private var gestureInProgress = false
    private var backDown = false
    private var previousButtons = 0u
    private var queue: CPointer<AInputQueue>? = null
    private var callback: StableRef<AndroidNativeInput>? = null
    private var draining = false
    private var motionSequence = 0L
    private var lastMotionTime = 0L
    private var pollNextFrame = false

    private companion object {
        private var nextToken = 1L
        private val inputs = mutableMapOf<Long, AndroidNativeInput>()
        private val backEvent =
            AndroidJni.NativeMethod(
                "send",
                "(JIIFFFJ)V",
                staticCFunction {
                    _: CPointer<JNIEnvVar>?,
                    _: jclass?,
                    token: Long,
                    phase: Int,
                    edge: Int,
                    progress: Float,
                    x: Float,
                    y: Float,
                    time: Long ->
                    inputs[token]?.back(phase, NavigationEvent(edge, progress, x, y, time))
                    Unit
                },
            )
    }

    override fun onHasEnabledBackHandlersChanged(hasEnabledBackHandlers: Boolean) {
        if (!hasEnabledBackHandlers) {
            removeBackCallback()
        } else if (AndroidJni.sdkVersion >= 33 && backCallback == null) {
            val token = nextToken++
            backCallback =
                AndroidJni.withEnv {
                    createService("ComposeBack", activity.pointed.clazz, token, backEvent)?.let {
                        retain(it)
                    }
                }
            if (backCallback != null) {
                backToken = token
                inputs[token] = this
            }
        }
    }

    override fun onRemoved() = removeBackCallback()

    private fun removeBackCallback() {
        gestureInProgress = false
        val connection = backCallback ?: return
        inputs.remove(backToken)
        backCallback = null
        AndroidJni.withEnv {
            try {
                void(connection, "disconnect", "()V")
            } finally {
                release(connection)
            }
        }
    }

    private fun back(phase: Int, event: NavigationEvent) {
        if (!hasEnabledBackHandlers) return
        when (phase) {
            0 -> {
                gestureInProgress = true
                dispatchOnBackStarted(event)
            }
            1 -> if (gestureInProgress) dispatchOnBackProgressed(event)
            2 -> {
                gestureInProgress = false
                dispatchOnBackCompleted()
            }
            3 -> cancelGesture()
        }
    }

    private fun cancelGesture() {
        if (gestureInProgress) {
            gestureInProgress = false
            dispatchOnBackCancelled()
        }
    }

    fun attach(inputQueue: CPointer<AInputQueue>) {
        detach()
        queue = inputQueue
        val ref = StableRef.create(this)
        callback = ref
        AInputQueue_attachLooper(
            inputQueue,
            checkNotNull(ALooper_forThread()),
            0,
            staticCFunction { _, _, data ->
                checkNotNull(data).asStableRef<AndroidNativeInput>().get().drain()
                1
            },
            ref.asCPointer(),
        )
    }

    fun detach(inputQueue: CPointer<AInputQueue>? = queue) {
        if (inputQueue == null || inputQueue != queue) return
        AInputQueue_detachLooper(inputQueue)
        queue = null
        callback?.dispose()
        callback = null
        cancel()
    }

    fun cancel() {
        pollNextFrame = false
        drag.cancel()
        cancelGesture()
        previousButtons = 0u
        backDown = false
        windowInfo.keyboardModifiers = PointerKeyboardModifiers()
        scene.cancelPointerInput()
    }

    // ViewRoot can enqueue a batched move just before the animation callback. Its fd
    // won't be dispatched until after the frame. Read available input on this same looper
    // before recomposition and leave a busy queue to the ordinary fd callback.
    fun beforeFrame(): Boolean {
        val current = queue ?: return false
        if (AInputQueue_hasEvents(current) > 0) {
            trace("ComposeNative:inputBeforeFrame") { drain(limit = 8) }
        }
        if (lastMotionTime != 0L) {
            traceValue("ComposeNative:frameMotion", motionSequence)
            traceValue("ComposeNative:frameMotionTime", lastMotionTime)
        }
        return pollNextFrame.also { pollNextFrame = false }
    }

    private fun drain(limit: Int = Int.MAX_VALUE) {
        val current = queue ?: return
        if (draining) return
        draining = true
        try {
            drainQueue(current, limit)
        } finally {
            draining = false
        }
    }

    private fun drainQueue(current: CPointer<AInputQueue>, limit: Int) = memScoped {
        val next = alloc<CPointerVar<AInputEvent>>()
        var count = 0
        while (count < limit && queue == current && AInputQueue_getEvent(current, next.ptr) >= 0) {
            count++
            val event = checkNotNull(next.value)
            if (AInputQueue_preDispatchEvent(current, event) != 0) continue
            var handled = false
            try {
                handled =
                    when (AInputEvent_getType(event).toUInt()) {
                        AINPUT_EVENT_TYPE_MOTION ->
                            trace("ComposeNative:motion") {
                                traceValue("ComposeNative:inputMotion", ++motionSequence)
                                lastMotionTime = AMotionEvent_getEventTime(event)
                                motion(event, lastMotionTime / 1_000_000L)
                            }
                        AINPUT_EVENT_TYPE_KEY -> key(event)
                        else -> false
                    }
            } finally {
                AInputQueue_finishEvent(current, event, if (handled) 1 else 0)
            }
        }
    }

    private fun key(event: CPointer<AInputEvent>): Boolean {
        val code = AKeyEvent_getKeyCode(event)
        val type =
            when (AKeyEvent_getAction(event).toUInt()) {
                AKEY_EVENT_ACTION_DOWN -> KeyEventType.KeyDown
                AKEY_EVENT_ACTION_UP -> KeyEventType.KeyUp
                else -> return false
            }
        val meta = AKeyEvent_getMetaState(event)
        val modifiers = meta.toUInt().modifiers()
        windowInfo.keyboardModifiers = modifiers
        if (code != AKEYCODE_BACK.toInt()) inputModeManager.inputMode = InputMode.Keyboard
        val character =
            AndroidJni.withEnv {
                val map =
                    static(
                        "android/view/KeyCharacterMap",
                        "load",
                        "(I)Landroid/view/KeyCharacterMap;",
                        AInputEvent_getDeviceId(event),
                    )
                int(map, "get", "(II)I", code, meta)
            } ?: 0
        val key = KeyEvent(InternalKeyEvent(Key(code.toLong()), type, character, modifiers))
        if (scene.sendKeyEvent(key)) return true
        if (code != AKEYCODE_BACK.toInt()) return false
        if (type == KeyEventType.KeyDown) {
            if (AKeyEvent_getRepeatCount(event) == 0) backDown = hasEnabledBackHandlers
            return backDown
        }
        if (!backDown) return false
        backDown = false
        if (
            hasEnabledBackHandlers &&
                AKeyEvent_getFlags(event).toUInt() and AKEY_EVENT_FLAG_CANCELED == 0u
        ) {
            dispatchOnBackCompleted()
        }
        return true
    }

    @OptIn(UnsafeNumber::class)
    private fun motion(event: CPointer<AInputEvent>, time: Long): Boolean {
        val source = AInputEvent_getSource(event).toUInt()
        val action = AMotionEvent_getAction(event).toUInt()
        val masked = action and AMOTION_EVENT_ACTION_MASK
        if (source == AINPUT_SOURCE_ROTARY_ENCODER && masked == AMOTION_EVENT_ACTION_SCROLL) {
            val ticks =
                AMotionEvent_getAxisValue(event, AMOTION_EVENT_AXIS_SCROLL.toInt(), 0.convert())
            return scene.sendRotaryScrollEvent(-ticks * 64 * scene.density.density, 0f, time)
        }
        if (source and AINPUT_SOURCE_CLASS_POINTER == 0u) return false
        val count = AMotionEvent_getPointerCount(event).toInt()
        if (masked == AMOTION_EVENT_ACTION_CANCEL || count == 0) {
            cancel()
            return true
        }

        // The first move can arrive before any visual press feedback. Reserve a
        // callback now, then only renew it for frames receiving fresh motion.
        if (masked == AMOTION_EVENT_ACTION_DOWN) requestInputFrame()
        pollNextFrame = masked == AMOTION_EVENT_ACTION_DOWN || masked == AMOTION_EVENT_ACTION_MOVE

        val changed =
            ((action and AMOTION_EVENT_ACTION_POINTER_INDEX_MASK) shr
                    AMOTION_EVENT_ACTION_POINTER_INDEX_SHIFT)
                .toInt()
        val buttons = AMotionEvent_getButtonState(event).toUInt()
        val difference = buttons xor previousButtons
        previousButtons = buttons
        val type =
            when (masked) {
                AMOTION_EVENT_ACTION_DOWN,
                AMOTION_EVENT_ACTION_POINTER_DOWN -> PointerEventType.Press
                AMOTION_EVENT_ACTION_UP,
                AMOTION_EVENT_ACTION_POINTER_UP -> PointerEventType.Release
                AMOTION_EVENT_ACTION_MOVE,
                AMOTION_EVENT_ACTION_HOVER_MOVE -> PointerEventType.Move
                AMOTION_EVENT_ACTION_HOVER_ENTER -> PointerEventType.Enter
                AMOTION_EVENT_ACTION_HOVER_EXIT -> PointerEventType.Exit
                AMOTION_EVENT_ACTION_SCROLL -> PointerEventType.Scroll
                // The first press and final release also produce DOWN and UP events.
                AMOTION_EVENT_ACTION_BUTTON_PRESS ->
                    if (difference == 0u) return true else PointerEventType.Press
                AMOTION_EVENT_ACTION_BUTTON_RELEASE ->
                    if (difference == 0u) return true else PointerEventType.Release
                else -> return false
            }

        val history = AMotionEvent_getHistorySize(event).toInt()
        val pointers =
            List(count) { i ->
                val index = i.convert<platform.posix.size_t>()
                val tool =
                    when (AMotionEvent_getToolType(event, index).toUInt()) {
                        AMOTION_EVENT_TOOL_TYPE_MOUSE -> PointerType.Mouse
                        AMOTION_EVENT_TOOL_TYPE_STYLUS -> PointerType.Stylus
                        AMOTION_EVENT_TOOL_TYPE_ERASER -> PointerType.Eraser
                        else -> PointerType.Touch
                    }
                val pressed =
                    if (tool == PointerType.Mouse) buttons != 0u
                    else
                        when (masked) {
                            AMOTION_EVENT_ACTION_DOWN,
                            AMOTION_EVENT_ACTION_POINTER_DOWN,
                            AMOTION_EVENT_ACTION_MOVE -> true
                            AMOTION_EVENT_ACTION_POINTER_UP -> i != changed
                            else -> false
                        }
                ComposeScenePointer(
                    id = PointerId(AMotionEvent_getPointerId(event, index).toLong()),
                    position =
                        Offset(AMotionEvent_getX(event, index), AMotionEvent_getY(event, index)),
                    pressed = pressed,
                    type = tool,
                    pressure = AMotionEvent_getPressure(event, index),
                    historical =
                        List(history) { h ->
                            HistoricalChange(
                                AMotionEvent_getHistoricalEventTime(event, h.convert()) /
                                    1_000_000L,
                                Offset(
                                    AMotionEvent_getHistoricalX(event, index, h.convert()),
                                    AMotionEvent_getHistoricalY(event, index, h.convert()),
                                ),
                            )
                        },
                )
            }
        if (type == PointerEventType.Press) inputModeManager.inputMode = InputMode.Touch
        val modifiers = AMotionEvent_getMetaState(event).toUInt().modifiers()
        windowInfo.keyboardModifiers = modifiers
        if (drag.handle(pointers)) return true
        scene.sendPointerEvent(
            eventType = type,
            pointers = pointers,
            buttons =
                PointerButtons(
                    isPrimaryPressed = buttons and AMOTION_EVENT_BUTTON_PRIMARY != 0u,
                    isSecondaryPressed = buttons and AMOTION_EVENT_BUTTON_SECONDARY != 0u,
                    isTertiaryPressed = buttons and AMOTION_EVENT_BUTTON_TERTIARY != 0u,
                    isBackPressed = buttons and AMOTION_EVENT_BUTTON_BACK != 0u,
                    isForwardPressed = buttons and AMOTION_EVENT_BUTTON_FORWARD != 0u,
                ),
            keyboardModifiers = modifiers,
            scrollDelta =
                if (type == PointerEventType.Scroll)
                    Offset(
                        AMotionEvent_getAxisValue(
                            event,
                            AMOTION_EVENT_AXIS_HSCROLL.toInt(),
                            0.convert(),
                        ),
                        -AMotionEvent_getAxisValue(
                            event,
                            AMOTION_EVENT_AXIS_VSCROLL.toInt(),
                            0.convert(),
                        ),
                    )
                else Offset.Zero,
            timeMillis = time,
            button =
                when (difference) {
                    AMOTION_EVENT_BUTTON_PRIMARY -> PointerButton.Primary
                    AMOTION_EVENT_BUTTON_SECONDARY -> PointerButton.Secondary
                    AMOTION_EVENT_BUTTON_TERTIARY -> PointerButton.Tertiary
                    AMOTION_EVENT_BUTTON_BACK -> PointerButton.Back
                    AMOTION_EVENT_BUTTON_FORWARD -> PointerButton.Forward
                    else -> null
                },
        )
        return true
    }
}

private fun UInt.modifiers() =
    PointerKeyboardModifiers(
        isCtrlPressed = this and AMETA_CTRL_ON != 0u,
        isMetaPressed = this and AMETA_META_ON != 0u,
        isAltPressed = this and AMETA_ALT_ON != 0u,
        isShiftPressed = this and AMETA_SHIFT_ON != 0u,
        isSymPressed = this and AMETA_SYM_ON != 0u,
        isFunctionPressed = this and AMETA_FUNCTION_ON != 0u,
        isCapsLockOn = this and AMETA_CAPS_LOCK_ON != 0u,
        isScrollLockOn = this and AMETA_SCROLL_LOCK_ON != 0u,
        isNumLockOn = this and AMETA_NUM_LOCK_ON != 0u,
    )
