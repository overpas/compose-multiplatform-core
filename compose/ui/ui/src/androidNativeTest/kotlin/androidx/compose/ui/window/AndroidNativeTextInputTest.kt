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

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.EditProcessor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.ImeOptions
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import kotlin.test.Test
import kotlin.test.assertEquals

class AndroidNativeTextInputTest {
    private fun apply(old: TextFieldValue, next: TextFieldValue) {
        val editor = EditProcessor()
        editor.reset(old, null)
        val actual = editor.apply(old.commandsTo(next))
        assertEquals(next.text, actual.text)
        assertEquals(next.selection, actual.selection)
        assertEquals(next.composition, actual.composition)
    }

    @Test
    fun selectionAndComposingText() {
        val initial = TextFieldValue("hello ", TextRange(6))
        val composing = TextFieldValue("hello wor", TextRange(9), TextRange(6, 9))
        val committed = TextFieldValue("hello world", TextRange(11))
        apply(initial, composing)
        apply(composing, committed)
        apply(committed, committed.copy(selection = TextRange(1, 5)))
        apply(committed, initial)
        apply(committed, TextFieldValue())
    }

    @Test
    fun supplementaryCharactersAndOverlappingPrefixSuffix() {
        val emoji = TextFieldValue("a\uD83C\uDF07a", TextRange(3))
        val replacement = TextFieldValue("a\uD83C\uDF02a", TextRange(3))
        apply(emoji, replacement)
        apply(replacement, TextFieldValue("aa", TextRange(1)))
        apply(TextFieldValue("aaaa"), TextFieldValue("aaaaa", TextRange(5)))
        apply(TextFieldValue("aaa"), TextFieldValue("a", TextRange(1)))
    }

    @Test
    fun editorActionsRoundTrip() {
        val actions =
            listOf(
                ImeAction.None,
                ImeAction.Go,
                ImeAction.Search,
                ImeAction.Send,
                ImeAction.Next,
                ImeAction.Done,
                ImeAction.Previous,
            )
        for (action in actions) {
            val options = ImeOptions(singleLine = true, imeAction = action)
            assertEquals(action, (options.androidImeOptions and 0xff).imeAction)
        }
        assertEquals(ImeAction.Default, 0.imeAction)
    }

    @Test
    fun keyboardOptionMapping() {
        assertEquals(0x3002, ImeOptions(keyboardType = KeyboardType.DecimalSigned).androidInputType)
        assertEquals(0x12, ImeOptions(keyboardType = KeyboardType.NumberPassword).androidInputType)
        assertEquals(
            0x80081,
            ImeOptions(singleLine = true, keyboardType = KeyboardType.Password).androidInputType,
        )
        assertEquals(
            0x2c001,
            ImeOptions(capitalization = KeyboardCapitalization.Sentences).androidInputType,
        )
        assertEquals(0x10000006, ImeOptions(singleLine = true).androidImeOptions)
        assertEquals(0x10000003, ImeOptions(imeAction = ImeAction.Search).androidImeOptions)
    }
}
