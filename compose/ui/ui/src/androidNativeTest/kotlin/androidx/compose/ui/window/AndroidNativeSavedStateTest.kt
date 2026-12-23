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

import androidx.compose.runtime.MutableDoubleState
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.snapshots.SnapshotMutableState
import androidx.savedstate.SavedState
import androidx.savedstate.read
import androidx.savedstate.savedState
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class AndroidNativeSavedStateTest {
    private fun encode(vararg items: Pair<String, Any?>): ByteArray =
        assertNotNull(AndroidNativeSavedState.encode(savedState(mapOf(*items))))

    private fun restore(vararg items: Pair<String, Any?>) =
        assertNotNull(AndroidNativeSavedState.decode(encode(*items))).read { toMap() }

    @Test
    fun nestedRegistryAndSnapshotStates() {
        val title = "a\u0000\uD83D\uDE80\uD800"
        val state =
            savedState(
                mapOf(
                    "title" to listOf(mutableStateOf(title, neverEqualPolicy())),
                    "page" to listOf(null, mutableIntStateOf(Int.MIN_VALUE)),
                    "duration" to mutableLongStateOf(Long.MAX_VALUE),
                    "scale" to mutableFloatStateOf(-0.5f),
                    "metric" to mutableDoubleStateOf(Double.MIN_VALUE),
                )
            )
        val nested = assertIs<SavedState>(restore("Compose" to state)["Compose"]).read { toMap() }
        val restored = assertIs<SnapshotMutableState<*>>((nested["title"] as List<*>).single())
        assertEquals(title, restored.value)
        assertSame(neverEqualPolicy<Any?>(), restored.policy)
        val page = assertIs<List<*>>(nested["page"])
        assertNull(page.first())
        assertEquals(Int.MIN_VALUE, assertIs<MutableIntState>(page.last()).intValue)
        assertEquals(Long.MAX_VALUE, assertIs<MutableLongState>(nested["duration"]).longValue)
        assertEquals(-0.5f, assertIs<MutableFloatState>(nested["scale"]).floatValue)
        assertEquals(Double.MIN_VALUE, assertIs<MutableDoubleState>(nested["metric"]).doubleValue)
    }

    @Test
    fun primitiveArraysAndContainerSavers() {
        val collection =
            mapOf<Any?, Any?>(
                "positions" to listOf(-1 to 2, 3 to Int.MAX_VALUE),
                1L to setOf(null, 3, "abc", 'z'),
                null to Triple(1.toByte(), true, -1.5),
            )
        val array = intArrayOf(-42, Int.MIN_VALUE, Int.MAX_VALUE)
        val bytes = byteArrayOf(-128, -1, 0, 127)
        val restored =
            restore(
                "collection" to collection,
                "int" to array,
                "binary" to bytes,
                "strings" to arrayOf("text", null, ""),
                "state" to mutableStateOf<Any?>(null),
            )
        assertEquals(collection, restored["collection"])
        assertContentEquals(array, restored["int"] as IntArray)
        assertContentEquals(bytes, restored["binary"] as ByteArray)
        assertEquals(listOf("text", null, ""), (restored["strings"] as Array<*>).toList())
        assertNull(assertIs<MutableState<*>>(restored["state"]).value)
    }

    @Test
    fun truncatedUnknownAndOversizedInputIsRejected() {
        val bytes = encode("hello" to listOf(true, 123L, "hi"))
        for (size in bytes.indices) {
            assertNull(AndroidNativeSavedState.decode(bytes.copyOf(size)))
        }
        assertNull(AndroidNativeSavedState.decode(bytes + 0.toByte()))
        assertNull(AndroidNativeSavedState.decode(bytes.copyOf().apply { this[0] = 42 }))
        assertNull(AndroidNativeSavedState.decode(bytes.copyOf().apply { this[4] = -1 }))
        assertNull(AndroidNativeSavedState.decode(bytes.copyOf().apply { this[8] = 127 }))
        assertNull(AndroidNativeSavedState.decode(ByteArray(AndroidNativeSavedState.MaxBytes + 1)))
    }

    @Test
    fun unsaveableAndCyclicEntriesDoNotLoseOtherValues() {
        val cyclic = mutableListOf<Any>()
        cyclic.add(cyclic)
        val restored =
            restore(
                "ok" to 17,
                "opaque" to Any(),
                "cycle" to cyclic,
                "oversized" to ByteArray(AndroidNativeSavedState.MaxBytes),
                "last" to true,
            )
        assertEquals(17, restored["ok"])
        assertFalse("opaque" in restored)
        assertFalse("cycle" in restored)
        assertFalse("oversized" in restored)
        assertTrue(restored["last"] as Boolean)
    }
}
