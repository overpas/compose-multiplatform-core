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

@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)

package androidx.compose.material3

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.internal.AndroidJni
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.text.intl.Locale

actual typealias CalendarLocale = Locale

@Composable
@ReadOnlyComposable
internal actual fun defaultLocale(): CalendarLocale = LocalLocale.current

internal actual fun Int.toLocalString(
    minDigits: Int,
    maxDigits: Int,
    isGroupingUsed: Boolean,
    locale: CalendarLocale?,
): String =
    AndroidJni.withEnv {
        val format =
            if (locale == null) {
                static("java/text/NumberFormat", "getIntegerInstance", "()Ljava/text/NumberFormat;")
            } else {
                static(
                    "java/text/NumberFormat",
                    "getIntegerInstance",
                    "(Ljava/util/Locale;)Ljava/text/NumberFormat;",
                    locale(locale.toLanguageTag()),
                )
            }
        void(format, "setGroupingUsed", "(Z)V", isGroupingUsed)
        void(format, "setMaximumIntegerDigits", "(I)V", maxDigits)
        void(format, "setMinimumIntegerDigits", "(I)V", minDigits)
        string(call(format, "format", "(J)Ljava/lang/String;", this@toLocalString.toLong()))
    } ?: toString().padStart(minDigits, '0')
