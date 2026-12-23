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

@file:Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")

package androidx.compose.ui.platform

import androidx.compose.ui.internal.AndroidJni
import androidx.compose.ui.text.AnnotatedString
import platform.android.jobject

internal data class ClipContent(val plainText: String?, val html: String?, val url: String?)

actual class ClipEntry
internal constructor(actual val clipMetadata: ClipMetadata, read: () -> ClipContent?) {
    internal val content: ClipContent? by lazy(read)

    actual suspend fun readText(): String? = content?.let { it.plainText ?: it.html ?: it.url }

    actual suspend fun readPlainText(): String? = content?.plainText

    actual suspend fun readHtml(): String? = content?.html

    actual suspend fun readUrl(): String? = content?.url

    actual companion object {
        actual fun withText(plainText: String, html: String?): ClipEntry =
            ClipEntry(ClipMetadata(plainText = true, html = html != null)) {
                ClipContent(plainText, html, null)
            }

        actual fun withUrl(url: String, plainText: String, html: String?): ClipEntry =
            ClipEntry(ClipMetadata(plainText = true, html = html != null, url = true)) {
                ClipContent(plainText, html, url)
            }
    }
}

private fun AndroidJni.clipboardManager(): jobject? =
    call(application, "getSystemService", "(Ljava/lang/String;)Ljava/lang/Object;", "clipboard")

// Drag events use the same public clip formats as the system clipboard.
internal fun AndroidJni.clipMetadata(description: jobject): ClipMetadata {
    fun has(mime: String) = boolean(description, "hasMimeType", "(Ljava/lang/String;)Z", mime)
    return ClipMetadata(has("text/plain"), has("text/html"), has("text/uri-list"))
}

internal fun AndroidJni.clipContent(clip: jobject): ClipContent? {
    if (int(clip, "getItemCount") == 0) return null
    val item = call(clip, "getItemAt", "(I)Landroid/content/ClipData\$Item;", 0)
    val plain = call(item, "getText", "()Ljava/lang/CharSequence;")
    val uri = call(item, "getUri", "()Landroid/net/Uri;")
    return ClipContent(
        plain?.let { text(it, "toString") },
        text(item, "getHtmlText"),
        uri?.let { text(it, "toString") },
    )
}

internal fun AndroidJni.clipData(data: ClipContent?): jobject {
    val mime = buildList {
        if (data?.html != null) add("text/html")
        if (data?.url != null) add("text/uri-list")
        if (data?.plainText != null || isEmpty()) add("text/plain")
    }
    val uri = data?.url?.let { parseUri(it) }
    val item =
        construct(
            "android/content/ClipData\$Item",
            "(Ljava/lang/CharSequence;Ljava/lang/String;Landroid/content/Intent;Landroid/net/Uri;)V",
            data?.plainText.orEmpty(),
            data?.html,
            null,
            uri,
        )
    return construct(
        "android/content/ClipData",
        "(Ljava/lang/CharSequence;[Ljava/lang/String;Landroid/content/ClipData\$Item;)V",
        "",
        stringArray(mime),
        item,
    )
}

actual class NativeClipboard internal constructor() {
    internal fun read(): ClipEntry? =
        AndroidJni.withEnv {
            // Asking for the description alone must not trigger an Android paste notification.
            val description =
                call(
                    clipboardManager(),
                    "getPrimaryClipDescription",
                    "()Landroid/content/ClipDescription;",
                ) ?: return@withEnv null
            ClipEntry(clipMetadata(description), ::readContent)
        }

    private fun readContent(): ClipContent? =
        AndroidJni.withEnv {
            val clip =
                call(clipboardManager(), "getPrimaryClip", "()Landroid/content/ClipData;")
                    ?: return@withEnv null
            clipContent(clip)
        }

    internal fun write(entry: ClipEntry?) {
        val data = entry?.content
        AndroidJni.withEnv {
            val manager = clipboardManager()
            if (entry == null && AndroidJni.sdkVersion >= 28) {
                void(manager, "clearPrimaryClip", "()V")
                return@withEnv
            }
            // Before API 28 an empty item is used to clear the clipboard.
            val clip = clipData(data)
            void(manager, "setPrimaryClip", "(Landroid/content/ClipData;)V", clip)
        }
    }
}

private object AndroidClipboard : Clipboard, ClipboardManager {
    override val nativeClipboard = NativeClipboard()

    override fun getClip(): ClipEntry? = nativeClipboard.read()

    override fun setClip(clipEntry: ClipEntry?) = nativeClipboard.write(clipEntry)

    override fun hasText(): Boolean = getClip()?.clipMetadata?.hasText() == true

    override fun getText(): AnnotatedString? =
        getClip()?.content?.plainText?.let { AnnotatedString(it) }

    override fun setText(annotatedString: AnnotatedString) =
        setClip(ClipEntry.withText(annotatedString.text))

    override suspend fun getClipEntry(): ClipEntry? = getClip()

    override suspend fun setClipEntry(clipEntry: ClipEntry?) = setClip(clipEntry)
}

internal actual fun createPlatformClipboardManager(): ClipboardManager = AndroidClipboard

internal actual fun createPlatformClipboard(): Clipboard = AndroidClipboard
