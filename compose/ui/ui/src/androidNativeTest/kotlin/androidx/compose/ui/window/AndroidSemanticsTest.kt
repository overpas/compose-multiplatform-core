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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.installAndroidNativeMainDispatcher
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.copyText
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.editableText
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.password
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.setSelection
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.use
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import platform.android.ALooper_prepare

class AndroidSemanticsTest {
    @BeforeTest
    fun setup() {
        checkNotNull(ALooper_prepare(0))
        installAndroidNativeMainDispatcher()
    }

    @Test
    fun mergedButtonsAreClickableAndHiddenNodesAreExcluded() {
        var clicks = 0
        ImageComposeScene(100, 180) {
                Column {
                    Box(
                        Modifier.size(60.dp).semantics(mergeDescendants = true) {
                            onClick {
                                clicks++
                                true
                            }
                        }
                    ) {
                        Box(Modifier.size(40.dp).semantics { text = AnnotatedString("Press") })
                    }
                    Box(
                        Modifier.size(60.dp).semantics {
                            text = AnnotatedString("Disabled")
                            disabled()
                            onClick {
                                clicks++
                                true
                            }
                        }
                    )
                    Box(
                        Modifier.size(60.dp).semantics {
                            text = AnnotatedString("Hidden")
                            hideFromAccessibility()
                        }
                    )
                }
            }
            .use { scene ->
                scene.render(0).close()
                val tree = AndroidSemanticsTree(scene.semanticsOwners.toList())
                val button = tree.nodes.values.single { it.displayText == "Press" }
                assertEquals(button.id, tree.find(20f, 20f))
                assertTrue(button.perform(AndroidAction.Click))
                val disabled = tree.nodes.values.single { it.displayText == "Disabled" }
                assertFalse(disabled.perform(AndroidAction.Click))
                assertEquals(1, clicks)
                assertFalse(tree.nodes.values.any { it.displayText == "Hidden" })
            }
    }

    @Test
    fun passwordsStayMaskedAndCannotBeCopied() {
        ImageComposeScene(100, 100) {
                Box(
                    Modifier.size(80.dp).semantics {
                        password()
                        editableText = AnnotatedString("secret")
                        copyText { error("A password must never be sent to the clipboard") }
                        setSelection { _, _, _ -> true }
                    }
                )
            }
            .use { scene ->
                scene.render(0).close()
                val entry =
                    AndroidSemanticsTree(scene.semanticsOwners.toList()).nodes.values.single {
                        it.password
                    }
                assertEquals("••••••", entry.displayText)
                assertFalse(entry.perform(AndroidAction.Copy))
                assertFalse(entry.perform(AndroidAction.SetSelection, start = 0, end = 7))
                assertTrue(entry.perform(AndroidAction.SetSelection, start = 0, end = 6))
            }
    }

    @Test
    fun sliderActionsRespectStepSize() {
        var value = 5f
        ImageComposeScene(100, 100) {
                Box(
                    Modifier.size(80.dp).semantics {
                        progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..10f, 9)
                        setProgress {
                            value = it
                            true
                        }
                    }
                )
            }
            .use { scene ->
                scene.render(0).close()
                val entry =
                    AndroidSemanticsTree(scene.semanticsOwners.toList()).nodes.values.single()
                assertTrue(entry.perform(AndroidAction.Forward))
                assertEquals(6f, value)
                assertTrue(entry.perform(AndroidAction.Backward))
                assertEquals(4f, value)
                assertFalse(entry.perform(AndroidAction.SetProgress, progress = Float.NaN))
            }
    }
}
