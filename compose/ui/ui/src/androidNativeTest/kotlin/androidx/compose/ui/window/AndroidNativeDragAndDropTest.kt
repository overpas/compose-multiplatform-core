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

import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragAndDropTransferData
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.FrameRecomposer
import androidx.compose.ui.platform.PlatformDragAndDropSource
import androidx.compose.ui.platform.installAndroidNativeMainDispatcher
import androidx.compose.ui.platform.registerSkikoComposeImplementation
import androidx.compose.ui.scene.CanvasLayersComposeScene
import androidx.compose.ui.scene.ComposeScenePointer
import androidx.compose.ui.scene.SingleComposeSceneRenderingScope
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import platform.android.ALooper_prepare

class AndroidNativeDragAndDropTest {
    @Test
    fun localDragRendersThenDeliversOrCancels() {
        checkNotNull(ALooper_prepare(0))
        installAndroidNativeMainDispatcher()
        registerSkikoComposeImplementation()
        val recomposer = FrameRecomposer(Dispatchers.Main)
        val scene = CanvasLayersComposeScene(frameRecomposer = recomposer, size = IntSize(128, 128))
        val manager = AndroidNativeDragAndDrop {}
        manager.attach(scene)
        val token = Any()
        val data = DragAndDropTransferData(ClipEntry.withText("Lagoon"), localState = token)
        val source =
            object : PlatformDragAndDropSource {
                override fun PlatformDragAndDropSource.StartTransferScope.startDragAndDropTransfer(
                    offset: Offset,
                    isTransferStarted: () -> Boolean,
                ) {
                    assertFalse(isTransferStarted())
                    assertFalse(startDragAndDropTransfer(data, Size.Unspecified) {})
                    assertFalse(
                        startDragAndDropTransfer(data, Size(Float.POSITIVE_INFINITY, 1f)) {}
                    )
                    assertTrue(
                        startDragAndDropTransfer(data, Size(10f, 10f)) { drawRect(Color.Red) }
                    )
                    assertTrue(isTransferStarted())
                }
            }
        var dropped: DragAndDropEvent? = null
        var ended = 0
        val target =
            object : DragAndDropTarget {
                override fun onDrop(event: DragAndDropEvent): Boolean {
                    dropped = event
                    return true
                }

                override fun onEnded(event: DragAndDropEvent) {
                    ended++
                }
            }
        fun pointer(pos: Float, down: Boolean = true) =
            manager.handle(listOf(ComposeScenePointer(PointerId(3), Offset(pos, pos), down)))
        try {
            val bitmap = ImageBitmap(128, 128)
            val canvas = Canvas(bitmap)
            scene.setContent {
                Box(
                    Modifier.size(64.dp)
                        .dragAndDropTarget(
                            shouldStartDragAndDrop = { it.data.clipEntry.clipMetadata.hasText() },
                            target = target,
                        )
                )
            }
            with(SingleComposeSceneRenderingScope {}) { scene.render(recomposer, canvas, 0) }

            assertFalse(pointer(111f))
            manager.requestDragAndDropTransfer(source, Offset.Unspecified)
            assertTrue(pointer(25f))
            manager.draw(canvas)
            val pixels = IntArray(128 * 128)
            bitmap.readPixels(pixels)
            assertEquals(Color.Red.toArgb(), pixels[25 * 128 + 25])
            manager.cancel()
            assertEquals(1, ended)
            assertEquals(null, dropped)

            assertFalse(pointer(111f))
            manager.requestDragAndDropTransfer(source, Offset(5f, 5f))
            assertTrue(pointer(21f))
            assertTrue(pointer(23f, down = false))
            val event = checkNotNull(dropped)
            assertSame(token, event.data.localState)
            assertEquals(Offset(23f, 23f), event.position)
            assertEquals("Lagoon", runBlocking { event.data.clipEntry.readPlainText() })
            assertEquals(2, ended)
        } finally {
            manager.close()
            scene.close()
            recomposer.close()
        }
    }
}
