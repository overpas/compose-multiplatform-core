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

import androidx.compose.ui.semantics.SemanticsActions as Actions
import androidx.compose.ui.semantics.SemanticsConfiguration
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsOwner
import androidx.compose.ui.semantics.SemanticsProperties as Properties
import androidx.compose.ui.semantics.forEachUncoveredSemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.isHidden
import androidx.compose.ui.semantics.isImportantForAccessibility
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.IntRect
import kotlin.math.roundToInt

/** Virtual descendants of the NativeActivity's accessibility view, in paint order. */
internal class AndroidSemanticsTree(owners: List<SemanticsOwner>) {
    val children = mutableListOf<Int>()
    val nodes = mutableMapOf<Int, AndroidSemanticsNode>()

    init {
        for (owner in owners) {
            val root = owner.rootSemanticsNode
            val offset = root.positionInWindow
            val dx = offset.x.roundToInt()
            val dy = offset.y.roundToInt()
            val visible = mutableMapOf<Int, IntRect>()
            var isModal = false
            owner.forEachUncoveredSemanticsNode { node, left, top, right, bottom, hidden ->
                if (!hidden && node.unmergedConfig.contains(Properties.IsDialog)) isModal = true
                if (!hidden && right > left && bottom > top) {
                    visible[node.id] = IntRect(left + dx, top + dy, right + dx, bottom + dy)
                }
            }
            // A modal dialog blocks access to earlier scene layers. Non-modal popups
            // (including selection handles) must leave the underlying controls accessible.
            if (isModal) {
                nodes.clear()
                children.clear()
            }
            // Use the merged tree for labels and actions, and the visible touch bounds from
            // the underlying layout. A button with an icon and a label is one virtual node.
            fun visit(node: SemanticsNode, parent: AndroidSemanticsNode?) {
                if (node.isHidden) return
                val bounds = visible[node.id]
                var next = parent
                if (bounds != null && node.isImportantForAccessibility) {
                    val entry = AndroidSemanticsNode(node.id, node.config, bounds, parent)
                    nodes[entry.id] = entry
                    (parent?.children ?: children).add(entry.id)
                    next = entry
                }
                for (child in node.children) visit(child, next)
            }
            for (child in root.children) visit(child, null)
        }
    }

    fun find(x: Float, y: Float): Int {
        if (x.isNaN()) {
            return nodes.values.firstOrNull { it.config.getOrNull(Properties.Focused) == true }?.id
                ?: NoNode
        }
        return nodes.values
            .lastOrNull {
                val box = it.bounds
                x >= box.left && y >= box.top && x < box.right && y < box.bottom
            }
            ?.id ?: NoNode
    }

    companion object {
        const val NoNode = Int.MIN_VALUE
        const val Host = -1
    }
}

// AccessibilityNodeInfo and android.R.id action identifiers, stable across Android ABIs.
internal object AndroidAction {
    const val Focus = 1
    const val Click = 16
    const val LongClick = 32
    const val Forward = 4096
    const val Backward = 8192
    const val Copy = 16384
    const val Paste = 32768
    const val Cut = 65536
    const val SetSelection = 131072
    const val Expand = 262144
    const val Collapse = 524288
    const val Dismiss = 1048576
    const val SetText = 2097152
    const val SetProgress = 16908349
    const val ImeEnter = 16908372
}

internal class AndroidSemanticsNode(
    val id: Int,
    val config: SemanticsConfiguration,
    val bounds: IntRect,
    val parent: AndroidSemanticsNode?,
) {
    val children = mutableListOf<Int>()
    val enabled
        get() = !config.contains(Properties.Disabled)

    val password
        get() = config.contains(Properties.Password)

    val displayText: String?
        get() {
            val text =
                config.getOrNull(Properties.EditableText)?.text
                    ?: config.getOrNull(Properties.Text)?.joinToString("\n") { it.text }
                    ?: return null
            return if (password) "•".repeat(text.length) else text
        }

    fun perform(
        action: Int,
        text: String? = null,
        start: Int = -1,
        end: Int = -1,
        progress: Float = Float.NaN,
    ): Boolean {
        if (!enabled) return false
        return when (action) {
            AndroidAction.Focus -> config.getOrNull(Actions.RequestFocus)?.action?.invoke()
            AndroidAction.Click -> config.getOrNull(Actions.OnClick)?.action?.invoke()
            AndroidAction.LongClick -> config.getOrNull(Actions.OnLongClick)?.action?.invoke()
            AndroidAction.Expand -> config.getOrNull(Actions.Expand)?.action?.invoke()
            AndroidAction.Collapse -> config.getOrNull(Actions.Collapse)?.action?.invoke()
            AndroidAction.Dismiss -> config.getOrNull(Actions.Dismiss)?.action?.invoke()
            AndroidAction.Copy ->
                !password && config.getOrNull(Actions.CopyText)?.action?.invoke() == true
            AndroidAction.Cut ->
                !password && config.getOrNull(Actions.CutText)?.action?.invoke() == true
            AndroidAction.Paste -> config.getOrNull(Actions.PasteText)?.action?.invoke()
            AndroidAction.ImeEnter -> config.getOrNull(Actions.OnImeAction)?.action?.invoke()
            AndroidAction.SetText ->
                config.getOrNull(Actions.SetText)?.action?.invoke(AnnotatedString(text.orEmpty()))
            AndroidAction.SetSelection -> {
                val length =
                    config.getOrNull(Properties.EditableText)?.length
                        ?: config.getOrNull(Properties.Text)?.firstOrNull()?.length
                        ?: return false
                if (start !in 0..length || end !in 0..length) return false
                config.getOrNull(Actions.SetSelection)?.action?.invoke(start, end, false)
            }
            AndroidAction.SetProgress -> {
                if (!progress.isFinite()) return false
                config.getOrNull(Actions.SetProgress)?.action?.invoke(progress)
            }
            AndroidAction.Forward -> scroll(1f)
            AndroidAction.Backward -> scroll(-1f)
            else -> false
        } == true
    }

    private fun scroll(direction: Float): Boolean {
        val range = config.getOrNull(Properties.ProgressBarRangeInfo)
        val adjust = config.getOrNull(Actions.SetProgress)?.action
        if (range != null && adjust != null) {
            val steps = if (range.steps > 0) range.steps + 1 else 20
            val step = (range.range.endInclusive - range.range.start) / steps
            return adjust((range.current + direction * step).coerceIn(range.range))
        }
        val scroll = config.getOrNull(Actions.ScrollBy)?.action ?: return false
        val vertical = config.getOrNull(Properties.VerticalScrollAxisRange)
        val horizontal = config.getOrNull(Properties.HorizontalScrollAxisRange)
        val axis = vertical ?: horizontal ?: return false
        val sign = if (axis.reverseScrolling) -direction else direction
        return if (vertical != null) scroll(0f, bounds.height * sign)
        else scroll(bounds.width * sign, 0f)
    }
}
