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

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentDataType
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.autofill.FillableData
import androidx.compose.ui.autofill.PlatformAutofillManager
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.requestAutofill
import androidx.compose.ui.node.requireSemanticsInfo
import androidx.compose.ui.platform.FrameRecomposer
import androidx.compose.ui.platform.PlatformContext
import androidx.compose.ui.platform.installAndroidNativeMainDispatcher
import androidx.compose.ui.platform.registerSkikoComposeImplementation
import androidx.compose.ui.scene.CanvasLayersComposeScene
import androidx.compose.ui.scene.SingleComposeSceneRenderingScope
import androidx.compose.ui.semantics.SemanticsConfiguration
import androidx.compose.ui.semantics.contentDataType
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onFillData
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import platform.android.ALooper_prepare

class AndroidNativeAutofillTest {
    private var received: FillableData? = null

    private fun field(type: ContentDataType, enabled: Boolean = true): AndroidSemanticsNode {
        val config =
            SemanticsConfiguration().apply {
                if (!enabled) disabled()
                contentDataType = type
                onFillData {
                    received = it
                    true
                }
            }
        return AndroidSemanticsNode(1, config, IntRect(0, 0, 200, 80), null)
    }

    private data class FieldElement(val field: Modifier.Node) :
        ModifierNodeElement<Modifier.Node>() {
        override fun create() = field

        override fun update(node: Modifier.Node) = Unit
    }

    @Test
    fun explicitRequestReachesTheHostOnlyWhileAttached() {
        checkNotNull(ALooper_prepare(0))
        installAndroidNativeMainDispatcher()
        registerSkikoComposeImplementation()
        val requests = mutableListOf<Int>()
        val context =
            object : PlatformContext.Empty() {
                override val autofillManager =
                    object : PlatformAutofillManager() {
                        override fun requestAutofill(semanticsId: Int) {
                            requests.add(semanticsId)
                        }

                        override fun cancel() = Unit

                        override fun commit() = Unit
                    }
            }
        val recomposer = FrameRecomposer(Dispatchers.Main)
        val scene =
            CanvasLayersComposeScene(
                frameRecomposer = recomposer,
                platformContext = context,
                size = IntSize(128, 128),
            )
        val field = object : Modifier.Node() {}
        try {
            field.requestAutofill()
            assertTrue(requests.isEmpty())
            scene.setContent { Box(Modifier.size(32.dp).then(FieldElement(field))) }
            val canvas = Canvas(ImageBitmap(128, 128))
            with(SingleComposeSceneRenderingScope {}) { scene.render(recomposer, canvas, 0) }
            field.requestAutofill()
            assertEquals(listOf(field.requireSemanticsInfo().semanticsId), requests)
        } finally {
            scene.close()
            recomposer.close()
        }
        field.requestAutofill()
        assertEquals(1, requests.size)
    }

    @Test
    fun translatesCombinedContentTypes() {
        val hints = ContentType.Username + ContentType.EmailAddress + ContentType.Username
        assertEquals(setOf("username", "emailAddress"), hints.androidHints().toSet())
        assertEquals(listOf("smsOTPCode"), ContentType.SmsOtpCode.androidHints())
    }

    @Test
    fun typedVirtualFieldActions() {
        assertTrue(field(ContentDataType.Text).autofill(1, "Café \uD83C\uDF0A", 0))
        assertEquals("Café \uD83C\uDF0A", received?.textValue)
        assertTrue(field(ContentDataType.Toggle).autofill(2, null, 1))
        assertEquals(true, received?.booleanValue)
        assertNull(received?.textValue)
        assertTrue(field(ContentDataType.List).autofill(3, null, 7))
        assertEquals(7, received?.listIndexValue)
        assertTrue(field(ContentDataType.Date).autofill(4, null, 1_765_411_200_000L))
        assertEquals(1_765_411_200_000L, received?.dateMillisValue)
    }

    @Test
    fun disabledAndMismatchedFieldsRejectChanges() {
        assertFalse(field(ContentDataType.Text, enabled = false).autofill(1, "text", 0))
        assertFalse(field(ContentDataType.None).autofill(1, "text", 0))
        assertFalse(field(ContentDataType.List).autofill(1, "text", 0))
        assertFalse(field(ContentDataType.Text).autofill(1, null, 0))
        assertNull(received)
    }
}
