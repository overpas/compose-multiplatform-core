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

package androidx.compose.ui.util

import kotlinx.cinterop.*
import platform.posix.RTLD_DEFAULT
import platform.posix.dlsym

// Kotlin/Native's platform headers target API 21. ATrace was added in API 23,
// and its counter API in 29. Do not make either a link-time requirement.
@PublishedApi
internal object AndroidTrace {
    private val enabled =
        dlsym(RTLD_DEFAULT, "ATrace_isEnabled")?.reinterpret<CFunction<() -> Boolean>>()
    private val begin =
        dlsym(RTLD_DEFAULT, "ATrace_beginSection")
            ?.reinterpret<CFunction<(CPointer<ByteVar>) -> Unit>>()
    private val end = dlsym(RTLD_DEFAULT, "ATrace_endSection")?.reinterpret<CFunction<() -> Unit>>()
    private val counter =
        dlsym(RTLD_DEFAULT, "ATrace_setCounter")
            ?.reinterpret<CFunction<(CPointer<ByteVar>, Long) -> Unit>>()

    fun beginSection(section: String): Boolean {
        if (enabled?.invoke() != true || begin == null || end == null) return false
        memScoped { begin(section.take(127).cstr.ptr) }
        return true
    }

    fun endSection() = checkNotNull(end).invoke()

    fun setCounter(name: String, value: Long) {
        if (enabled?.invoke() == true && counter != null)
            memScoped { counter(name.cstr.ptr, value) }
    }
}

actual inline fun <T> trace(sectionName: String, block: () -> T): T {
    if (!AndroidTrace.beginSection(sectionName)) return block()
    return try {
        block()
    } finally {
        AndroidTrace.endSection()
    }
}

actual fun traceValue(tag: String, value: Long) = AndroidTrace.setCounter(tag, value)
