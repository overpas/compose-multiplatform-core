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
import androidx.compose.ui.platform.PlatformContext
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions as Actions
import androidx.compose.ui.semantics.SemanticsConfiguration
import androidx.compose.ui.semantics.SemanticsInfo
import androidx.compose.ui.semantics.SemanticsListener
import androidx.compose.ui.semantics.SemanticsOwner
import androidx.compose.ui.semantics.SemanticsProperties as Properties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.util.trace
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.pointed
import kotlinx.cinterop.staticCFunction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import platform.android.ANativeActivity
import platform.android.JNIEnvVar
import platform.android.jclass
import platform.android.jobject
import platform.android.jstring

/**
 * Optional bridge to a standard Android AccessibilityNodeProvider. The scene owns its semantics
 * nodes. Build a snapshot only when the framework requests one. All callbacks run on the looper.
 */
internal class AndroidNativeAccessibility
private constructor(
    private val token: Long,
    private val view: jobject,
    activity: CPointer<ANativeActivity>,
) : PlatformContext.SemanticsOwnerListener, AutoCloseable {
    companion object {
        private var nextToken = 1L
        private val hosts = mutableMapOf<Long, AndroidNativeAccessibility>()
        private val populate =
            AndroidJni.NativeMethod(
                "populate",
                "(JILandroid/view/accessibility/AccessibilityNodeInfo;Landroid/view/View;II)Z",
                staticCFunction {
                    _: CPointer<JNIEnvVar>?,
                    _: jclass?,
                    key: Long,
                    id: Int,
                    info: jobject?,
                    host: jobject?,
                    x: Int,
                    y: Int ->
                    val tree = hosts[key]?.tree
                    val ok =
                        tree != null &&
                            AndroidJni.withEnv { describe(tree, id, info, host, x, y) } == true
                    if (ok) 1.toUByte() else 0.toUByte()
                },
            )
        private val perform =
            AndroidJni.NativeMethod(
                "perform",
                "(JIILjava/lang/String;IIF)Z",
                staticCFunction {
                    _: CPointer<JNIEnvVar>?,
                    _: jclass?,
                    key: Long,
                    id: Int,
                    action: Int,
                    content: jstring?,
                    start: Int,
                    end: Int,
                    value: Float ->
                    val text = if (content != null) AndroidJni.withEnv { string(content) } else null
                    val ok =
                        hosts[key]?.tree?.nodes?.get(id)?.perform(action, text, start, end, value)
                    if (ok == true) 1.toUByte() else 0.toUByte()
                },
            )
        private val find =
            AndroidJni.NativeMethod(
                "find",
                "(JFF)I",
                staticCFunction { _: CPointer<JNIEnvVar>?, _: jclass?, key: Long, x: Float, y: Float
                    ->
                    hosts[key]?.tree?.find(x, y) ?: AndroidSemanticsTree.NoNode
                },
            )

        fun attach(activity: CPointer<ANativeActivity>): AndroidNativeAccessibility? =
            AndroidJni.withEnv {
                val owner = activity.pointed.clazz
                val token = nextToken++
                val view =
                    createService("ComposeAccessibility", owner, token, populate, perform, find)
                        ?: return@withEnv null
                val params = construct("android/view/ViewGroup\$LayoutParams", "(II)V", -1, -1)
                void(
                    owner,
                    "addContentView",
                    "(Landroid/view/View;Landroid/view/ViewGroup\$LayoutParams;)V",
                    view,
                    params,
                )
                AndroidNativeAccessibility(token, retain(view), activity).also { hosts[token] = it }
            }
    }

    private val owners = mutableListOf<SemanticsOwner>()
    private var snapshot: AndroidSemanticsTree? = null
    private var pending = false
    private val tree: AndroidSemanticsTree
        get() = snapshot ?: AndroidSemanticsTree(owners).also { snapshot = it }

    val autofill = AndroidNativeAutofill.attach(activity) { tree }
    private var visibilityUpdate: Job? = null
    private val fieldChanges = AutofillChanges()

    private fun updateFields() {
        trace("ComposeNative:autofill") {
            autofill?.changed(owners.any { it.rootInfo.hasAutofillAction() })
        }
    }

    // The occlusion pass also visits every non-field sibling. During scrolling coalesce
    // layout updates like ComposeAccessibility.changed(), even if the scene stops drawing.
    // Focus, edits and modal transitions still get processed on their first frame.
    private fun scheduleFields() {
        if (autofill == null) return
        if (fieldChanges.immediate) {
            fieldChanges.immediate = false
            visibilityUpdate?.cancel()
            visibilityUpdate = null
            updateFields()
        } else if (visibilityUpdate == null) {
            visibilityUpdate = CoroutineScope(Dispatchers.Main).launch {
                delay(100)
                visibilityUpdate = null
                updateFields()
            }
        }
    }

    override fun onSemanticsOwnerAppended(semanticsOwner: SemanticsOwner) {
        owners.add(semanticsOwner)
        if (autofill != null) semanticsOwner.listeners.add(fieldChanges)
        fieldChanges.immediate = true
        invalidate()
    }

    override fun onSemanticsOwnerRemoved(semanticsOwner: SemanticsOwner) {
        owners.remove(semanticsOwner)
        semanticsOwner.listeners.remove(fieldChanges)
        fieldChanges.immediate = true
        invalidate()
    }

    override fun onSemanticsChange(semanticsOwner: SemanticsOwner) = invalidate()

    override fun onLayoutChange(semanticsOwner: SemanticsOwner, semanticsNodeId: Int) = invalidate()

    private fun invalidate() {
        snapshot = null
        pending = true
    }

    fun onFrame() {
        if (pending) {
            pending = false
            AndroidJni.withEnv { void(view, "changed", "()V") }
            scheduleFields()
        }
    }

    override fun close() {
        hosts.remove(token)
        visibilityUpdate?.cancel()
        visibilityUpdate = null
        for (owner in owners) owner.listeners.remove(fieldChanges)
        autofill?.close()
        snapshot = null
        owners.clear()
        AndroidJni.withEnv {
            try {
                void(view, "disconnect", "()V")
                val parent = call(view, "getParent", "()Landroid/view/ViewParent;")
                if (parent != null) void(parent, "removeView", "(Landroid/view/View;)V", view)
            } finally {
                release(view)
            }
        }
    }
}

internal class AutofillChanges : SemanticsListener {
    var immediate = true

    override fun onSemanticsChanged(
        semanticsInfo: SemanticsInfo,
        previousSemanticsConfiguration: SemanticsConfiguration?,
    ) {
        if (immediate) return
        val old = previousSemanticsConfiguration
        val new = semanticsInfo.semanticsConfiguration
        immediate =
            (old?.getOrNull(Properties.Focused) == true) !=
                (new?.getOrNull(Properties.Focused) == true) ||
                (old != null &&
                    new != null &&
                    old.getOrNull(Properties.FillableData) != new.getOrNull(Properties.FillableData)) ||
                old?.getOrNull(Properties.ContentType) != new?.getOrNull(Properties.ContentType) ||
                old?.contains(Properties.IsDialog) == true ||
                new?.contains(Properties.IsDialog) == true
    }
}

private const val NodeInfo = "android/view/accessibility/AccessibilityNodeInfo"

private fun AndroidJni.describe(
    tree: AndroidSemanticsTree,
    id: Int,
    info: jobject?,
    view: jobject?,
    screenX: Int,
    screenY: Int,
): Boolean {
    fun children(ids: List<Int>) {
        for (child in ids) void(info, "addChild", "(Landroid/view/View;I)V", view, child)
    }
    if (id == AndroidSemanticsTree.Host) {
        children(tree.children)
        return true
    }
    val entry = tree.nodes[id] ?: return false
    if (AndroidJni.sdkVersion >= 33) {
        void(info, "setUniqueId", "(Ljava/lang/String;)V", "compose:$id")
    }
    val config = entry.config
    val bounds = entry.bounds
    val parent = entry.parent
    if (parent != null) void(info, "setParent", "(Landroid/view/View;I)V", view, parent.id)
    else void(info, "setParent", "(Landroid/view/View;)V", view)
    children(entry.children)
    fun rectangle(dx: Int, dy: Int) =
        construct(
            "android/graphics/Rect",
            "(IIII)V",
            bounds.left + dx,
            bounds.top + dy,
            bounds.right + dx,
            bounds.bottom + dy,
        )
    void(info, "setBoundsInScreen", "(Landroid/graphics/Rect;)V", rectangle(screenX, screenY))
    void(
        info,
        "setBoundsInParent",
        "(Landroid/graphics/Rect;)V",
        rectangle(-(parent?.bounds?.left ?: 0), -(parent?.bounds?.top ?: 0)),
    )

    fun flag(name: String, value: Boolean) = void(info, name, "(Z)V", value)
    fun label(name: String, value: String?) {
        if (value != null) void(info, name, "(Ljava/lang/CharSequence;)V", value)
    }
    fun action(code: Int) {
        if (code <= AndroidAction.SetText) {
            void(info, "addAction", "(I)V", code)
        } else {
            val type = "$NodeInfo\$AccessibilityAction"
            val item = construct(type, "(ILjava/lang/CharSequence;)V", code, null)
            void(info, "addAction", "(L$type;)V", item)
        }
    }

    val role = config.getOrNull(Properties.Role)
    val editable = config.getOrNull(Properties.EditableText)
    val text = entry.displayText
    val range = config.getOrNull(Properties.ProgressBarRangeInfo)
    val adjustable = config.contains(Actions.SetProgress)
    val clickable = config.contains(Actions.OnClick)
    val selected = config.getOrNull(Properties.Selected)
    val toggle = config.getOrNull(Properties.ToggleableState)
    val checked =
        if (role == Role.RadioButton) selected else toggle?.let { it == ToggleableState.On }
    val focus = config.getOrNull(Properties.Focused)
    val className =
        when {
            editable != null -> "EditText"
            adjustable -> "SeekBar"
            range != null -> "ProgressBar"
            role == Role.Button -> "Button"
            role == Role.Checkbox -> "CheckBox"
            role == Role.Switch -> "Switch"
            role == Role.RadioButton -> "RadioButton"
            role == Role.Image -> "ImageView"
            role == Role.DropdownList -> "Spinner"
            text != null -> "TextView"
            config.contains(Properties.VerticalScrollAxisRange) -> "ScrollView"
            config.contains(Properties.HorizontalScrollAxisRange) -> "HorizontalScrollView"
            else -> null
        }
    label("setClassName", className?.let { "android.widget.$it" } ?: "android.view.View")
    label("setText", text)
    label(
        "setContentDescription",
        config.getOrNull(Properties.ContentDescription)?.joinToString(", "),
    )
    label("setError", config.getOrNull(Properties.Error))
    flag("setContentInvalid", config.contains(Properties.Error))
    flag("setPassword", entry.password)
    flag("setEnabled", entry.enabled)
    flag("setFocusable", focus != null)
    flag("setFocused", focus == true)
    flag("setClickable", clickable)
    flag("setLongClickable", config.contains(Actions.OnLongClick))
    flag("setEditable", config.contains(Actions.SetText))
    flag("setSelected", selected == true)
    flag("setCheckable", checked != null)
    flag("setChecked", checked == true)
    flag("setDismissable", config.contains(Actions.Dismiss))
    val hint =
        config.getOrNull(Properties.HintText)
            ?: if (editable != null && !entry.password) {
                config.getOrNull(Properties.Text)?.joinToString(" ") { it.text }
            } else null
    if (hint != null) {
        if (AndroidJni.sdkVersion >= 26) {
            label("setHintText", hint)
            flag("setShowingHintText", text.isNullOrEmpty())
        }
        if (text.isNullOrEmpty()) label("setText", hint)
    }
    if (AndroidJni.sdkVersion >= 28) {
        flag("setHeading", config.contains(Properties.Heading))
        label("setPaneTitle", config.getOrNull(Properties.PaneTitle))
    }
    if (AndroidJni.sdkVersion >= 30)
        label("setStateDescription", config.getOrNull(Properties.StateDescription))
    config.getOrNull(Properties.TextSelectionRange)?.let {
        void(info, "setTextSelection", "(II)V", it.start, it.end)
    }
    if (range != null && range != ProgressBarRangeInfo.Indeterminate) {
        val type = "$NodeInfo\$RangeInfo"
        val data =
            static(
                type,
                "obtain",
                "(IFFF)L$type;",
                1,
                range.range.start,
                range.range.endInclusive,
                range.current,
            )
        void(info, "setRangeInfo", "(L$type;)V", data)
    }
    if (!entry.enabled) return true
    if (focus == false && config.contains(Actions.RequestFocus)) action(AndroidAction.Focus)
    if (clickable) action(AndroidAction.Click)
    if (config.contains(Actions.OnLongClick)) action(AndroidAction.LongClick)
    if (config.contains(Actions.Expand)) action(AndroidAction.Expand)
    if (config.contains(Actions.Collapse)) action(AndroidAction.Collapse)
    if (config.contains(Actions.Dismiss)) action(AndroidAction.Dismiss)
    if (!entry.password && config.contains(Actions.CopyText)) action(AndroidAction.Copy)
    if (!entry.password && config.contains(Actions.CutText)) action(AndroidAction.Cut)
    if (config.contains(Actions.PasteText)) action(AndroidAction.Paste)
    if (config.contains(Actions.SetSelection)) action(AndroidAction.SetSelection)
    if (config.contains(Actions.SetText)) action(AndroidAction.SetText)
    if (AndroidJni.sdkVersion >= 30 && config.contains(Actions.OnImeAction))
        action(AndroidAction.ImeEnter)
    if (adjustable) action(AndroidAction.SetProgress)
    val axis =
        config.getOrNull(Properties.VerticalScrollAxisRange)
            ?: config.getOrNull(Properties.HorizontalScrollAxisRange)
    if (adjustable && range != null) {
        flag("setScrollable", true)
        if (range.current < range.range.endInclusive) action(AndroidAction.Forward)
        if (range.current > range.range.start) action(AndroidAction.Backward)
    } else if (axis != null && axis.maxValue() > 0f && config.contains(Actions.ScrollBy)) {
        flag("setScrollable", true)
        if (axis.value() < axis.maxValue()) {
            action(if (axis.reverseScrolling) AndroidAction.Backward else AndroidAction.Forward)
        }
        if (axis.value() > 0f) {
            action(if (axis.reverseScrolling) AndroidAction.Forward else AndroidAction.Backward)
        }
    }
    return true
}
