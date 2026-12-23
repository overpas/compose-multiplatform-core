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
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.ui.test.ExperimentalTestApi::class,
)

package androidx.compose.foundation.text

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class AndroidTextMenuTest {
    private val field = Modifier.testTag("editor").width(260.dp)
    private val style = TextStyle(fontSize = 20.sp)
    private var clip: ClipEntry? = null

    private fun ComposeUiTest.editor(content: @Composable () -> Unit) {
        setContent {
            val clipboard =
                object : Clipboard by LocalClipboard.current {
                    override suspend fun getClipEntry() = clip

                    override suspend fun setClipEntry(clipEntry: ClipEntry?) {
                        clip = clipEntry
                    }
                }
            CompositionLocalProvider(LocalClipboard provides clipboard) {
                Box(Modifier.padding(100.dp)) { content() }
            }
        }
        val editor = onNodeWithTag("editor")
        editor.performTouchInput { click(center) }
        waitForIdle()
        editor.performTouchInput { longClick(Offset(14f, centerY), durationMillis = 800) }
        mainClock.advanceTimeBy(200)
        waitForIdle()
    }

    @Test
    fun selectionCanCopyToClipboard() = runComposeUiTest {
        val state = TextFieldState("one two")
        editor { BasicTextField(state, modifier = field, textStyle = style) }
        onNodeWithText(getLocalizedString(ContextMenuStrings.Copy)).performClick()
        waitForIdle()
        assertEquals("one", assertNotNull(clip).readPlainText())
        assertEquals("one two", state.text.toString())
    }

    @Test
    fun legacyFieldSelectsAllAndCuts() = runComposeUiTest {
        var value by mutableStateOf(TextFieldValue("blue red"))
        editor { BasicTextField(value, { value = it }, modifier = field, textStyle = style) }
        onNodeWithText(getLocalizedString(ContextMenuStrings.SelectAll)).performClick()
        onNodeWithText(getLocalizedString(ContextMenuStrings.Cut)).performClick()
        waitForIdle()
        assertEquals("", value.text)
        assertEquals("blue red", assertNotNull(clip).readPlainText())
    }

    @Test
    fun passwordOnlyAllowsPasting() = runComposeUiTest {
        clip = ClipEntry.withText("fresh")
        val state = TextFieldState("hidden")
        editor { BasicSecureTextField(state, modifier = field, textStyle = style) }
        onNodeWithText(getLocalizedString(ContextMenuStrings.Copy)).assertDoesNotExist()
        onNodeWithText(getLocalizedString(ContextMenuStrings.Cut)).assertDoesNotExist()
        // Android selects obscured text by character, without exposing word boundaries.
        val selection = state.selection
        val expected = "hidden".replaceRange(selection.min, selection.max, "fresh")
        onNodeWithText(getLocalizedString(ContextMenuStrings.Paste)).performClick()
        waitForIdle()
        assertEquals(expected, state.text.toString())
    }
}
