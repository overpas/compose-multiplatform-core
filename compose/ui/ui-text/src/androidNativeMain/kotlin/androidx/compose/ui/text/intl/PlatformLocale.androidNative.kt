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
@file:Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")

package androidx.compose.ui.text.intl

import androidx.compose.runtime.Immutable
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.internal.AndroidJni

internal actual fun createPlatformLocaleDelegate(): PlatformLocaleDelegate =
    object : PlatformLocaleDelegate {
        override val current: LocaleList
            get() {
                val tags =
                    AndroidJni.withEnv {
                        val list =
                            static(
                                "android/os/LocaleList",
                                "getDefault",
                                "()Landroid/os/LocaleList;",
                            )
                        text(list, "toLanguageTags")
                    }
                return LocaleList(tags?.takeIf { it.isNotBlank() } ?: "en-US")
            }
    }

@Immutable
actual class Locale actual constructor(languageTag: String) {
    private val tag: String
    actual val language: String
    actual val script: String
    actual val region: String

    init {
        // Retain extensions and variants for case conversion, calendar and number formatting.
        val input = languageTag.replace('_', '-')
        val canonical = AndroidJni.withEnv { text(locale(input), "toLanguageTag") } ?: input
        val parts = canonical.split('-').toMutableList()
        language = parts[0].lowercase().ifEmpty { "und" }
        parts[0] = language
        var index = 1
        script =
            parts
                .getOrNull(index)
                ?.takeIf { it.length == 4 && it.all(Char::isLetter) }
                ?.lowercase()
                ?.replaceFirstChar { it.uppercaseChar() }
                .orEmpty()
        if (script.isNotEmpty()) parts[index++] = script
        region =
            parts
                .getOrNull(index)
                ?.takeIf {
                    (it.length == 2 && it.all(Char::isLetter)) ||
                        (it.length == 3 && it.all(Char::isDigit))
                }
                ?.uppercase()
                .orEmpty()
        if (region.isNotEmpty()) parts[index] = region
        tag = parts.joinToString("-")
    }

    actual fun toLanguageTag(): String = tag

    actual override fun equals(other: Any?): Boolean = other is Locale && tag == other.tag

    actual override fun hashCode(): Int = tag.hashCode()

    actual override fun toString(): String = tag

    actual companion object {
        actual val current: Locale
            get() = platformLocaleDelegate.current[0]
    }
}

@InternalComposeUiApi
actual fun Locale.isRtl(): Boolean {
    val direction =
        AndroidJni.withEnv {
            staticInt(
                "android/text/TextUtils",
                "getLayoutDirectionFromLocale",
                "(Ljava/util/Locale;)I",
                locale(toLanguageTag()),
            )
        }
    if (direction != null) return direction == 1
    // Native executable tests and offscreen use may not have an Android VM.
    if (script.isNotEmpty()) return script in setOf("Arab", "Hebr", "Syrc", "Thaa", "Nkoo", "Adlm")
    return language in
        setOf("ar", "fa", "he", "iw", "ji", "yi", "ur", "ps", "dv", "sd", "ug", "ckb")
}
