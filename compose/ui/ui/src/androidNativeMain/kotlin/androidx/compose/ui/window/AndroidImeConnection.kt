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

import androidx.compose.ui.internal.AndroidJni
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.ImeOptions
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.pointed
import kotlinx.cinterop.staticCFunction
import platform.android.ANativeActivity
import platform.android.JNIEnvVar
import platform.android.jclass
import platform.android.jobject

/**
 * The framework NativeContentView has no InputConnection. Attach a transparent framework editor
 * while a Compose text field owns focus. It supplies Android's real Editable and InputConnection,
 * including selection, composing spans and non-keyboard IME commits. All visible text, hit testing
 * and selection UI remain in Compose.
 */
internal class AndroidImeConnection
private constructor(private val editor: jobject, private val token: Long) : AutoCloseable {
    val hasCallbacks
        get() = token != 0L

    companion object {
        // All events arrive on the activity looper. A late callback after detachment can
        // safely be ignored without dereferencing an expired native pointer.
        private var nextToken = 1L
        private val listeners = mutableMapOf<Long, (Int) -> Unit>()
        private val notifyInput =
            AndroidJni.NativeMethod(
                "notifyInput",
                "(JI)V",
                staticCFunction { _: CPointer<JNIEnvVar>?, _: jclass?, token: Long, action: Int ->
                    listeners[token]?.invoke(action)
                    Unit
                },
            )

        fun attach(
            activity: CPointer<ANativeActivity>,
            options: ImeOptions,
            initial: TextFieldValue,
            onChange: (Int) -> Unit,
        ): AndroidImeConnection? =
            AndroidJni.withEnv {
                val owner = activity.pointed.clazz
                val id = nextToken++
                val service = createService("ComposeEditor", owner, id, notifyInput)
                val view =
                    service
                        ?: construct(
                            "android/widget/EditText",
                            "(Landroid/content/Context;)V",
                            owner,
                        )
                void(view, "setAlpha", "(F)V", 0f)
                void(view, "setSaveEnabled", "(Z)V", false)
                void(view, "setImportantForAccessibility", "(I)V", 2)
                if (AndroidJni.sdkVersion >= 26) void(view, "setImportantForAutofill", "(I)V", 8)
                void(view, "setCursorVisible", "(Z)V", false)
                void(view, "setFocusableInTouchMode", "(Z)V", true)
                void(view, "setSingleLine", "(Z)V", options.singleLine)
                void(view, "setRawInputType", "(I)V", options.androidInputType)
                void(view, "setImeOptions", "(I)V", options.androidImeOptions)
                void(view, "setText", "(Ljava/lang/CharSequence;)V", initial.text)
                void(view, "setSelection", "(II)V", initial.selection.start, initial.selection.end)
                val params = construct("android/view/ViewGroup\$LayoutParams", "(II)V", 1, 1)
                void(
                    owner,
                    "addContentView",
                    "(Landroid/view/View;Landroid/view/ViewGroup\$LayoutParams;)V",
                    view,
                    params,
                )
                val connection = AndroidImeConnection(retain(view), if (service != null) id else 0L)
                if (service != null) listeners[id] = onChange
                connection
            }
    }

    private fun AndroidJni.inputMethodManager() =
        call(
            application,
            "getSystemService",
            "(Ljava/lang/String;)Ljava/lang/Object;",
            "input_method",
        )

    fun show(): Boolean =
        AndroidJni.withEnv {
            boolean(editor, "requestFocus")
            boolean(inputMethodManager(), "showSoftInput", "(Landroid/view/View;I)Z", editor, 0)
        } == true

    fun hide() {
        AndroidJni.withEnv {
            val token = call(editor, "getWindowToken", "()Landroid/os/IBinder;")
            boolean(
                inputMethodManager(),
                "hideSoftInputFromWindow",
                "(Landroid/os/IBinder;I)Z",
                token,
                0,
            )
        }
    }

    fun read(): TextFieldValue? =
        AndroidJni.withEnv {
            val editable = call(editor, "getText", "()Landroid/text/Editable;")
            val text = text(editable, "toString") ?: return@withEnv null
            val start = int(editor, "getSelectionStart")
            val end = int(editor, "getSelectionEnd")
            if (start < 0 || end < 0) return@withEnv null
            fun span(method: String) =
                staticInt(
                    "android/view/inputmethod/BaseInputConnection",
                    method,
                    "(Landroid/text/Spannable;)I",
                    editable,
                )
            val from = span("getComposingSpanStart")
            val to = span("getComposingSpanEnd")
            TextFieldValue(
                text,
                TextRange(start, end),
                if (from >= 0 && to > from) TextRange(from, to) else null,
            )
        }

    fun update(old: TextFieldValue, value: TextFieldValue) {
        AndroidJni.withEnv {
            if (old.text != value.text || old.composition != null && value.composition == null) {
                void(editor, "setText", "(Ljava/lang/CharSequence;)V", value.text)
            }
            void(editor, "setSelection", "(II)V", value.selection.start, value.selection.end)
        }
    }

    override fun close() {
        if (hasCallbacks) {
            listeners.remove(token)
            AndroidJni.withEnv { void(editor, "disconnect", "()V") }
        }
        AndroidJni.withEnv {
            try {
                val parent = call(editor, "getParent", "()Landroid/view/ViewParent;")
                if (parent != null) void(parent, "removeView", "(Landroid/view/View;)V", editor)
            } finally {
                release(editor)
            }
        }
    }
}

// android.text.InputType and android.view.inputmethod.EditorInfo are not part of the NDK.
internal val ImeOptions.androidInputType: Int
    get() {
        when (keyboardType) {
            KeyboardType.Number -> return 0x02
            KeyboardType.NumberSigned -> return 0x1002
            KeyboardType.Decimal -> return 0x2002
            KeyboardType.DecimalSigned -> return 0x3002
            KeyboardType.NumberPassword -> return 0x12
            KeyboardType.NumberPasswordSigned -> return 0x1012
            KeyboardType.DecimalPassword -> return 0x2012
            KeyboardType.DecimalPasswordSigned -> return 0x3012
            KeyboardType.Phone -> return 0x03
            KeyboardType.DateTime -> return 0x04
            KeyboardType.Date -> return 0x14
            KeyboardType.Time -> return 0x24
        }
        val variation =
            when (keyboardType) {
                KeyboardType.Uri -> 0x10
                KeyboardType.Email -> 0x20
                KeyboardType.EmailSubject -> 0x30
                KeyboardType.ShortMessage -> 0x40
                KeyboardType.LongMessage -> 0x50
                KeyboardType.PersonName -> 0x60
                KeyboardType.PostalAddress -> 0x70
                KeyboardType.Password -> 0x80
                KeyboardType.PasswordVisible -> 0x90
                KeyboardType.Filter -> 0xb0
                KeyboardType.Phonetic -> 0xc0
                else -> 0
            }
        val caps =
            when (capitalization) {
                KeyboardCapitalization.Characters -> 0x1000
                KeyboardCapitalization.Words -> 0x2000
                KeyboardCapitalization.Sentences -> 0x4000
                else -> 0
            }
        val suggestions =
            if (autoCorrect && variation != 0x80 && variation != 0x90) 0x8000 else 0x80000
        return 1 or variation or caps or suggestions or (if (singleLine) 0 else 0x20000)
    }

internal val ImeOptions.androidImeOptions: Int
    get() {
        val action =
            when (imeAction) {
                ImeAction.None -> 1
                ImeAction.Go -> 2
                ImeAction.Search -> 3
                ImeAction.Send -> 4
                ImeAction.Next -> 5
                ImeAction.Done -> 6
                ImeAction.Previous -> 7
                else -> if (singleLine) 6 else 0
            }
        val ascii = if (keyboardType == KeyboardType.Ascii) Int.MIN_VALUE else 0
        return 0x10000000 or ascii or action // IME_FLAG_NO_EXTRACT_UI
    }
