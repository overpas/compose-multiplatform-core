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

package androidx.compose.ui.autofill

/** Values also work on a native thread without a Java environment. */
private data class AndroidNativeFillableData(
    override val textValue: String? = null,
    override val booleanValue: Boolean? = null,
    override val listIndexValue: Int? = null,
    override val dateMillisValue: Long? = null,
) : FillableData

actual fun FillableData.Companion.createFromText(textValue: CharSequence): FillableData? =
    AndroidNativeFillableData(textValue = textValue.toString())

actual fun FillableData.Companion.createFromBoolean(booleanValue: Boolean): FillableData? =
    AndroidNativeFillableData(booleanValue = booleanValue)

actual fun FillableData.Companion.createFromListIndex(listIndexValue: Int): FillableData? =
    AndroidNativeFillableData(listIndexValue = listIndexValue)

actual fun FillableData.Companion.createFromDateMillis(dateMillisValue: Long): FillableData? =
    AndroidNativeFillableData(dateMillisValue = dateMillisValue)
