/*
 * Copyright 2020 The Android Open Source Project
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

package androidx.compose.ui.platform

// Platforms that do not expose a clip description keep the conservative defaults.
actual class ClipMetadata internal constructor(
    private val plainText: Boolean = false,
    private val html: Boolean = false,
    private val url: Boolean = false,
) {
    actual fun hasText(): Boolean = plainText || html || url

    actual fun hasPlainText(): Boolean = plainText

    actual fun hasHtml(): Boolean = html

    actual fun hasUrl(): Boolean = url
}

@Suppress("DEPRECATION")
internal expect fun createPlatformClipboardManager(): ClipboardManager

internal expect fun createPlatformClipboard(): Clipboard
