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

package androidx.compose.material3.internal

import androidx.compose.material3.CalendarLocale
import kotlinx.cinterop.toKString
import platform.posix.getenv
import platform.posix.setenv
import platform.posix.tzset
import platform.posix.unsetenv

actual val supportsDateSkeleton: Boolean = true

actual fun calendarLocale(language: String, country: String) = CalendarLocale("$language-$country")

actual fun getTimeZone(): String = getenv("TZ")?.toKString().orEmpty()

actual fun setTimeZone(id: String) {
    if (id.isEmpty()) unsetenv("TZ") else setenv("TZ", id, 1)
    tzset()
}
