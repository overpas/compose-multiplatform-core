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
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.snapshots.SnapshotMutableState
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.savedstate.SavedState
import androidx.savedstate.read
import androidx.savedstate.savedState

/**
 * NativeActivity stores one byte array in the activity's saved instance state. Keep the wire format
 * independent of pointer width and leave space for Android's own state in the Binder transaction.
 * No class names, arbitrary constructors or native pointers are stored.
 */
internal object AndroidNativeSavedState {
    const val MaxBytes = 512 * 1024
    private const val MaxDepth = 64
    private const val Version = 0x434D5001 // CMP, format 1

    // Tags are serialized by ordinal. Append new ones or change Version.
    private enum class Tag {
        Null,
        False,
        True,
        Byte,
        Short,
        Int,
        Long,
        Float,
        Double,
        Char,
        String,
        State,
        List,
        Map,
        Set,
        Pair,
        Triple,
        Bytes,
        Shorts,
        Ints,
        Longs,
        Floats,
        Doubles,
        Chars,
        Booleans,
        Strings,
        States,
        Mutable,
        MutableInt,
        MutableLong,
        MutableFloat,
        MutableDouble,
    }

    fun encode(state: SavedState): ByteArray? =
        try {
            Writer().encode(state)
        } catch (_: Unsaveable) {
            null
        }

    fun decode(data: ByteArray): SavedState? {
        if (data.size !in 5..MaxBytes) return null
        return try {
            Reader(data).decode()
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: IndexOutOfBoundsException) {
            null
        } catch (_: ClassCastException) {
            null
        }
    }

    private class Unsaveable : Exception()

    private class Writer {
        private var buffer = ByteArray(1024)
        private var cursor = 0
        private var visited = 0

        fun encode(state: SavedState): ByteArray {
            int(Version)
            value(state, 0)
            return buffer.copyOf(cursor)
        }

        private fun byte(n: Int) {
            if (cursor == buffer.size) {
                if (cursor == MaxBytes) throw Unsaveable()
                buffer = buffer.copyOf(buffer.size * 2)
            }
            buffer[cursor++] = n.toByte()
        }

        private fun tag(type: Tag) = byte(type.ordinal)

        private fun short(n: Int) {
            byte(n)
            byte(n ushr 8)
        }

        private fun int(n: Int) {
            short(n)
            short(n ushr 16)
        }

        private fun long(n: Long) {
            int(n.toInt())
            int((n ushr 32).toInt())
        }

        private fun string(text: String) {
            int(text.length)
            for (c in text) short(c.code)
        }

        private fun state(state: SavedState, depth: Int) {
            val countPosition = cursor
            int(0)
            var count = 0
            for ((key, item) in state.read { toMap() }) {
                val start = cursor
                try {
                    string(key)
                    value(item, depth + 1)
                    count++
                } catch (_: Unsaveable) {
                    // An unsupported Saver result must not discard unrelated registry entries.
                    cursor = start
                }
            }
            val end = cursor
            cursor = countPosition
            int(count)
            cursor = end
        }

        private fun value(item: Any?, depth: Int) {
            if (depth > MaxDepth || ++visited > MaxBytes) throw Unsaveable()
            fun nested(v: Any?) = value(v, depth + 1)
            when (item) {
                null -> tag(Tag.Null)
                is Boolean -> tag(if (item) Tag.True else Tag.False)
                is Byte -> {
                    tag(Tag.Byte)
                    byte(item.toInt())
                }
                is Short -> {
                    tag(Tag.Short)
                    short(item.toInt())
                }
                is Int -> {
                    tag(Tag.Int)
                    int(item)
                }
                is Long -> {
                    tag(Tag.Long)
                    long(item)
                }
                is Float -> {
                    tag(Tag.Float)
                    int(item.toRawBits())
                }
                is Double -> {
                    tag(Tag.Double)
                    long(item.toRawBits())
                }
                is Char -> {
                    tag(Tag.Char)
                    short(item.code)
                }
                is String -> {
                    tag(Tag.String)
                    string(item)
                }
                is SavedState -> {
                    tag(Tag.State)
                    state(item, depth)
                }
                is List<*> -> {
                    tag(Tag.List)
                    int(item.size)
                    item.forEach { nested(it) }
                }
                is Set<*> -> {
                    tag(Tag.Set)
                    int(item.size)
                    item.forEach { nested(it) }
                }
                is Map<*, *> -> {
                    tag(Tag.Map)
                    int(item.size)
                    item.forEach { (k, v) ->
                        nested(k)
                        nested(v)
                    }
                }
                is Pair<*, *> -> {
                    tag(Tag.Pair)
                    nested(item.first)
                    nested(item.second)
                }
                is Triple<*, *, *> -> {
                    tag(Tag.Triple)
                    nested(item.first)
                    nested(item.second)
                    nested(item.third)
                }
                is BooleanArray -> {
                    tag(Tag.Booleans)
                    int(item.size)
                    item.forEach { byte(if (it) 1 else 0) }
                }
                is ByteArray -> {
                    tag(Tag.Bytes)
                    int(item.size)
                    item.forEach { byte(it.toInt()) }
                }
                is ShortArray -> {
                    tag(Tag.Shorts)
                    int(item.size)
                    item.forEach { short(it.toInt()) }
                }
                is IntArray -> {
                    tag(Tag.Ints)
                    int(item.size)
                    item.forEach { int(it) }
                }
                is LongArray -> {
                    tag(Tag.Longs)
                    int(item.size)
                    item.forEach { long(it) }
                }
                is FloatArray -> {
                    tag(Tag.Floats)
                    int(item.size)
                    item.forEach { int(it.toRawBits()) }
                }
                is DoubleArray -> {
                    tag(Tag.Doubles)
                    int(item.size)
                    item.forEach { long(it.toRawBits()) }
                }
                is CharArray -> {
                    tag(Tag.Chars)
                    int(item.size)
                    item.forEach { short(it.code) }
                }
                is Array<*> -> {
                    when {
                        item.all { it == null || it is String } -> tag(Tag.Strings)
                        item.all { it == null || it is SavedState } -> tag(Tag.States)
                        else -> throw Unsaveable()
                    }
                    int(item.size)
                    item.forEach { nested(it) }
                }
                is MutableIntState -> {
                    tag(Tag.MutableInt)
                    int(item.intValue)
                }
                is MutableLongState -> {
                    tag(Tag.MutableLong)
                    long(item.longValue)
                }
                is MutableFloatState -> {
                    tag(Tag.MutableFloat)
                    int(item.floatValue.toRawBits())
                }
                is MutableDoubleState -> {
                    tag(Tag.MutableDouble)
                    long(item.doubleValue.toRawBits())
                }
                is SnapshotMutableState<*> -> {
                    tag(Tag.Mutable)
                    byte(
                        when (item.policy) {
                            structuralEqualityPolicy<Any?>() -> 0
                            referentialEqualityPolicy<Any?>() -> 1
                            neverEqualPolicy<Any?>() -> 2
                            else -> throw Unsaveable()
                        }
                    )
                    nested(item.value)
                }
                else -> throw Unsaveable()
            }
        }
    }

    private class Reader(private val data: ByteArray) {
        private var cursor = 0
        private var remainingItems = data.size

        fun decode(): SavedState? {
            require(int() == Version)
            val result = value(0) as? SavedState
            require(cursor == data.size)
            return result
        }

        private fun byte() = data[cursor++].toInt() and 255

        private fun short() = byte() or (byte() shl 8)

        private fun int() = short() or (short() shl 16)

        private fun long() = (int().toLong() and 0xffffffffL) or (int().toLong() shl 32)

        private fun count(width: Int = 1): Int {
            val count = int()
            require(count in 0..((data.size - cursor) / width) && count <= remainingItems)
            remainingItems -= count
            return count
        }

        private fun string(): String = CharArray(count(2)) { short().toChar() }.concatToString()

        private fun value(depth: Int): Any? {
            require(depth <= MaxDepth)
            fun nested(): Any? = value(depth + 1)
            return when (Tag.entries[byte()]) {
                Tag.Null -> null
                Tag.True -> true
                Tag.False -> false
                Tag.Byte -> byte().toByte()
                Tag.Short -> short().toShort()
                Tag.Int -> int()
                Tag.Long -> long()
                Tag.Float -> Float.fromBits(int())
                Tag.Double -> Double.fromBits(long())
                Tag.Char -> short().toChar()
                Tag.String -> string()
                Tag.State -> {
                    val contents = mutableMapOf<String, Any?>()
                    repeat(count(5)) { contents[string()] = nested() }
                    savedState(contents)
                }
                Tag.List -> List(count()) { nested() }
                Tag.Set -> buildSet { repeat(this@Reader.count()) { add(nested()) } }
                Tag.Map -> buildMap { repeat(count(2)) { put(nested(), nested()) } }
                Tag.Pair -> Pair(nested(), nested())
                Tag.Triple -> Triple(nested(), nested(), nested())
                Tag.Bytes -> ByteArray(count()) { byte().toByte() }
                Tag.Shorts -> ShortArray(count(2)) { short().toShort() }
                Tag.Ints -> IntArray(count(4)) { int() }
                Tag.Longs -> LongArray(count(8)) { long() }
                Tag.Floats -> FloatArray(count(4)) { Float.fromBits(int()) }
                Tag.Doubles -> DoubleArray(count(8)) { Double.fromBits(long()) }
                Tag.Chars -> CharArray(count(2)) { short().toChar() }
                Tag.Booleans -> BooleanArray(count()) { byte() != 0 }
                Tag.Strings -> Array(count()) { nested() as String? }
                Tag.States -> Array(count()) { nested() as SavedState? }
                Tag.MutableInt -> mutableIntStateOf(int())
                Tag.MutableLong -> mutableLongStateOf(long())
                Tag.MutableFloat -> mutableFloatStateOf(Float.fromBits(int()))
                Tag.MutableDouble -> mutableDoubleStateOf(Double.fromBits(long()))
                Tag.Mutable -> {
                    val policy =
                        when (byte()) {
                            0 -> structuralEqualityPolicy<Any?>()
                            1 -> referentialEqualityPolicy<Any?>()
                            2 -> neverEqualPolicy<Any?>()
                            else -> throw IllegalArgumentException()
                        }
                    mutableStateOf(nested(), policy)
                }
            }
        }
    }
}
