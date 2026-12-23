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

package androidx.compose.ui.text.platform

import androidx.compose.ui.internal.AndroidJni
import androidx.compose.ui.text.PlatformStringDelegate
import androidx.compose.ui.text.intl.Locale

internal actual fun ActualStringDelegate(): PlatformStringDelegate = AndroidStringDelegate

private object AndroidStringDelegate : PlatformStringDelegate {
    private fun convert(string: String, locale: Locale, method: String): String? =
        AndroidJni.withEnv {
            string(
                call(
                    javaString(string),
                    method,
                    "(Ljava/util/Locale;)Ljava/lang/String;",
                    locale(locale.toLanguageTag()),
                )
            )
        }

    override fun toUpperCase(string: String, locale: Locale): String =
        convert(string, locale, "toUpperCase") ?: string.uppercase()

    override fun toLowerCase(string: String, locale: Locale): String =
        convert(string, locale, "toLowerCase") ?: string.lowercase()

    override fun capitalize(string: String, locale: Locale): String =
        string.replaceFirstChar {
            if (!it.isLowerCase()) it.toString()
            else if (it.titlecase() != it.uppercase()) it.titlecase()
            else toUpperCase(it.toString(), locale)
        }

    override fun decapitalize(string: String, locale: Locale): String =
        string.replaceFirstChar { toLowerCase(it.toString(), locale) }
}
