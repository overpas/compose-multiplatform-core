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

import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTransferData
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isFinite
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.internal.AndroidJni
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.PlatformDragAndDropManager
import androidx.compose.ui.platform.PlatformDragAndDropSource
import androidx.compose.ui.platform.clipContent
import androidx.compose.ui.platform.clipData
import androidx.compose.ui.platform.clipMetadata
import androidx.compose.ui.scene.ComposeScene
import androidx.compose.ui.scene.ComposeSceneDragAndDropNode
import androidx.compose.ui.scene.ComposeScenePointer
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.cinterop.*
import platform.android.*

/** Shared target lifecycle for drags from the NDK input queue and Android's DragEvent service. */
private class DropSession
private constructor(
    val root: ComposeSceneDragAndDropNode,
    val transfer: DragAndDropTransferData,
    private var event: DragAndDropEvent,
) {
    private var entered = false

    companion object {
        fun start(
            root: ComposeSceneDragAndDropNode,
            transfer: DragAndDropTransferData,
            position: Offset,
        ): DropSession? {
            val event = DragAndDropEvent(position, transfer)
            if (!root.acceptDragAndDropTransfer(event)) return null
            root.onStarted(event)
            return DropSession(root, transfer, event)
        }
    }

    fun move(position: Offset) {
        event = DragAndDropEvent(position, transfer)
        if (!entered) {
            entered = true
            root.onEntered(event)
        }
        root.onMoved(event)
    }

    fun leave() {
        if (entered) root.onExited(event)
        entered = false
    }

    fun drop(position: Offset, data: DragAndDropTransferData = transfer): Boolean {
        move(position)
        event = DragAndDropEvent(position, data)
        return root.onDrop(event)
    }

    fun end() = root.onEnded(event)
}

internal class AndroidNativeDragAndDrop(private val invalidate: () -> Unit) :
    PlatformDragAndDropManager {
    override val isRequestDragAndDropTransferRequired = true

    private lateinit var scene: ComposeScene
    private var system: SystemDrag? = null
    private var pointer: PointerId? = null
    private var position = Offset.Zero
    private var local: DropSession? = null
    private var shadow: ImageBitmap? = null
    private var hotspot = Offset.Zero
    private val paint by lazy { Paint() }
    private var cancelSource = false

    fun attach(scene: ComposeScene, activity: CPointer<ANativeActivity>? = null) {
        this.scene = scene
        if (activity != null) system = SystemDrag.attach(activity, scene.rootDragAndDropNode)
    }

    override fun requestDragAndDropTransfer(source: PlatformDragAndDropSource, offset: Offset) {
        if (pointer == null || local != null) return
        var started = false
        val scope =
            object : PlatformDragAndDropSource.StartTransferScope {
                override fun startDragAndDropTransfer(
                    transferData: DragAndDropTransferData,
                    decorationSize: Size,
                    drawDragDecoration: DrawScope.() -> Unit,
                ): Boolean {
                    if (started) return true
                    if (
                        !decorationSize.isSpecified ||
                            !decorationSize.width.isFinite() ||
                            !decorationSize.height.isFinite() ||
                            decorationSize.width < 0f ||
                            decorationSize.height < 0f
                    )
                        return false
                    val width = ceil(decorationSize.width).toInt().coerceAtLeast(1)
                    val height = ceil(decorationSize.height).toInt().coerceAtLeast(1)
                    // Bound allocation even for an unconstrained scrollable source.
                    if (width.toLong() * height > 4096L * 4096) return false
                    val bitmap = ImageBitmap(width, height)
                    CanvasDrawScope()
                        .draw(
                            scene.density,
                            scene.layoutDirection,
                            Canvas(bitmap),
                            decorationSize,
                            drawDragDecoration,
                        )
                    hotspot =
                        if (offset.isFinite) {
                            Offset(
                                offset.x.coerceIn(0f, width - 1f),
                                offset.y.coerceIn(0f, height - 1f),
                            )
                        } else {
                            Offset((width - 1) / 2f, (height - 1) / 2f)
                        }
                    started = system?.start(transferData, bitmap, hotspot) == true
                    if (!started) {
                        val drag =
                            DropSession.start(scene.rootDragAndDropNode, transferData, position)
                                ?: return false
                        local = drag
                        shadow = bitmap
                        cancelSource = true
                        drag.move(position)
                        invalidate()
                        started = true
                    }
                    return true
                }
            }
        with(source) { scope.startDragAndDropTransfer(offset) { started } }
    }

    /** Called before sending the pointer event into the scene. */
    fun handle(pointers: List<ComposeScenePointer>): Boolean {
        val primary =
            if (pointer != null) pointers.firstOrNull { it.id == pointer }
            else pointers.firstOrNull { it.pressed }
        if (primary != null) position = primary.position
        pointer = primary?.takeIf { it.pressed }?.id
        val drag = local ?: return false
        // Cancelling synchronously inside requestDragAndDropTransfer would re-enter pointer
        // dispatch.
        if (cancelSource) {
            cancelSource = false
            scene.cancelPointerInput()
        }
        if (pointer == null) {
            try {
                if (primary != null) drag.drop(position)
            } finally {
                cancel()
            }
        } else {
            drag.move(position)
            invalidate()
        }
        return true
    }

    fun draw(canvas: Canvas) {
        shadow?.let { canvas.drawImage(it, position - hotspot, paint) }
    }

    fun cancel() {
        pointer = null
        val session = local ?: return
        local = null
        shadow = null
        cancelSource = false
        session.end()
        invalidate()
    }

    fun close() {
        cancel()
        system?.close()
        system = null
    }
}

/** The adapter is optional. The system sends ACTION_CANCEL to the NDK queue when it takes over. */
private class SystemDrag(
    private val token: Long,
    private val view: jobject,
    private val root: ComposeSceneDragAndDropNode,
) {
    companion object {
        private var nextToken = 1L
        private val targets = mutableMapOf<Long, SystemDrag>()
        private val send =
            AndroidJni.NativeMethod(
                "send",
                "(JIFFILandroid/content/ClipDescription;Landroid/content/ClipData;)I",
                staticCFunction {
                    _: CPointer<JNIEnvVar>?,
                    _: jclass?,
                    id: Long,
                    action: Int,
                    x: Float,
                    y: Float,
                    local: Int,
                    description: jobject?,
                    clip: jobject? ->
                    if (
                        targets[id]?.receive(action, Offset(x, y), local != 0, description, clip) ==
                            true
                    )
                        1
                    else 0
                },
            )

        fun attach(
            activity: CPointer<ANativeActivity>,
            root: ComposeSceneDragAndDropNode,
        ): SystemDrag? {
            val token = nextToken++
            val view =
                AndroidJni.withEnv {
                    createService("ComposeDrag", activity.pointed.clazz, token, send)?.let(::retain)
                } ?: return null
            return SystemDrag(token, view, root).also { targets[token] = it }
        }
    }

    private var outgoing: DragAndDropTransferData? = null
    private var session: DropSession? = null

    fun start(data: DragAndDropTransferData, bitmap: ImageBitmap, hotspot: Offset): Boolean {
        if (outgoing != null || session != null) return false
        val content = data.clipEntry.content ?: return false
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.readPixels(pixels)
        outgoing = data
        val started =
            AndroidJni.withEnv {
                boolean(
                    view,
                    "start",
                    "(Landroid/content/ClipData;[IIIIIZ)Z",
                    clipData(content),
                    intArray(pixels),
                    bitmap.width,
                    bitmap.height,
                    hotspot.x.roundToInt(),
                    hotspot.y.roundToInt(),
                    data.allowExternalDrop,
                )
            } == true
        if (!started) outgoing = null
        return started
    }

    private fun receive(
        action: Int,
        position: Offset,
        local: Boolean,
        description: jobject?,
        clip: jobject?,
    ): Boolean {
        when (action) {
            1 -> { // ACTION_DRAG_STARTED carries metadata only.
                val data =
                    if (local) outgoing
                    else
                        description?.let {
                            AndroidJni.withEnv {
                                val metadata = clipMetadata(it)
                                if (!metadata.hasText()) return@withEnv null
                                DragAndDropTransferData(ClipEntry(metadata) { null })
                            }
                        }
                session?.end()
                session = data?.let { DropSession.start(root, it, Offset.Zero) }
                return session != null
            }
            4 -> { // ACTION_DRAG_ENDED
                if (local) outgoing = null
                session?.end()
                session = null
                return true
            }
        }
        val drag = session ?: return false
        when (action) {
            2 -> drag.move(position)
            3 -> { // ACTION_DROP. Copy data before the framework recycles the event.
                if (local) return drag.drop(position)
                val item = clip?.let { AndroidJni.withEnv { clipContent(it) } } ?: return false
                val entry = ClipEntry(drag.transfer.clipEntry.clipMetadata) { item }
                return drag.drop(position, DragAndDropTransferData(entry))
            }
            5 -> Unit // ACTION_DRAG_ENTERED has no valid coordinates. Wait for the first location.
            6 -> drag.leave()
            else -> return false
        }
        return true
    }

    fun close() {
        targets.remove(token)
        session?.end()
        session = null
        outgoing = null
        AndroidJni.withEnv {
            try {
                void(view, "disconnect", "()V")
            } finally {
                release(view)
            }
        }
    }
}
