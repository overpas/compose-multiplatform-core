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

package org.jetbrains.compose.resources

import androidx.compose.ui.internal.AndroidJni
import androidx.compose.ui.text.intl.Locale
import kotlinx.cinterop.UnsafeNumber
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import org.jetbrains.compose.resources.vector.xmldom.Element
import org.jetbrains.compose.resources.vector.xmldom.parse
import platform.android.*
import platform.posix.SEEK_SET

internal actual fun ByteArray.toXmlElement(): Element = parse(decodeToString())

internal actual fun getPlatformResourceReader(): ResourceReader = AndroidAssetReader

private object AndroidAssetReader : ResourceReader {
    override suspend fun read(path: String): ByteArray = readAsset(path, 0, null)

    override suspend fun readPart(path: String, offset: Long, size: Long): ByteArray =
        readAsset(path, offset, size)

    override fun getUri(path: String): String = "file:///android_asset/$path"

    @OptIn(UnsafeNumber::class)
    private fun readAsset(path: String, offset: Long, length: Long?): ByteArray {
        require(offset >= 0 && (length == null || length >= 0))
        return AndroidJni.withEnv {
            val asset =
                AAssetManager_open(assets(), path, AASSET_MODE_RANDOM.toInt())
                    ?: throw MissingResourceException(path)
            try {
                val lengthInApk = AAsset_getLength64(asset)
                val size = length ?: lengthInApk
                require(size <= Int.MAX_VALUE && offset <= lengthInApk - size) {
                    "Asset '$path' of $lengthInApk bytes has no range at $offset of size $size"
                }
                if (offset != 0L && AAsset_seek64(asset, offset, SEEK_SET) != offset) {
                    throw MissingResourceException(path, "Could not seek to byte $offset")
                }
                // Compressed APK assets can return short reads even before the end of the file.
                val bytes = ByteArray(size.toInt())
                bytes.usePinned { pinned ->
                    var position = 0
                    while (position < bytes.size) {
                        val read =
                            AAsset_read(
                                asset,
                                pinned.addressOf(position),
                                (bytes.size - position).convert(),
                            )
                        if (read <= 0)
                            throw MissingResourceException(path, "Unexpected end of asset")
                        position += read
                    }
                }
                bytes
            } finally {
                AAsset_close(asset)
            }
        } ?: throw MissingResourceException(path, "No Android AssetManager is installed")
    }
}

@Suppress("DEPRECATION")
internal actual fun getSystemEnvironment(): ResourceEnvironment {
    val locale = Locale.current
    val (dark, density) =
        AndroidJni.withEnv {
            val config = checkNotNull(AConfiguration_new())
            try {
                AConfiguration_fromAssetManager(config, assets())
                val dark =
                    AConfiguration_getUiModeNight(config).toUInt() ==
                        ACONFIGURATION_UI_MODE_NIGHT_YES
                val dpi = AConfiguration_getDensity(config).takeIf { it in 1..65533 } ?: 160
                dark to (dpi / 160f)
            } finally {
                AConfiguration_delete(config)
            }
        } ?: (false to 1f)
    return ResourceEnvironment(
        language = LanguageQualifier(locale.language),
        script = ScriptQualifier(locale.script),
        region = RegionQualifier(locale.region),
        theme = ThemeQualifier.selectByValue(dark),
        density = DensityQualifier.selectByDensity(density),
    )
}
