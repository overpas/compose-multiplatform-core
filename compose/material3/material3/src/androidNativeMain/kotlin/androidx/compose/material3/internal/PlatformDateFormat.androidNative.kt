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

package androidx.compose.material3.internal

import androidx.compose.material3.CalendarLocale
import androidx.compose.ui.internal.AndroidJni
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import platform.android.jobject

internal actual class PlatformDateFormat actual constructor(private val locale: CalendarLocale) {
    private val tag = locale.toLanguageTag()

    actual val firstDayOfWeek: Int by lazy {
        val day =
            AndroidJni.withEnv {
                val calendar =
                    static(
                        "java/util/Calendar",
                        "getInstance",
                        "(Ljava/util/Locale;)Ljava/util/Calendar;",
                        locale(tag),
                    )
                int(calendar, "getFirstDayOfWeek")
            } ?: 2
        // java.util.Calendar numbers Sunday as 1. Compose numbers Monday as 1.
        (day + 5) % 7 + 1
    }

    actual val weekdayNames: List<Pair<String, String>> by lazy {
        // 1970-01-05 was a Monday. Keep all date picker operations in UTC.
        val cache = mutableMapOf<String, Any>()
        List(7) { i ->
            val millis = (4L + i) * MillisecondsIn24Hours
            formatWithPattern(millis, "EEEE", cache) to formatWithPattern(millis, "EEEEE", cache)
        }
    }

    private fun AndroidJni.formatter(pattern: String, languageTag: String): jobject {
        val format =
            construct(
                "java/text/SimpleDateFormat",
                "(Ljava/lang/String;Ljava/util/Locale;)V",
                pattern,
                locale(languageTag),
            )
        val utc =
            static(
                "java/util/TimeZone",
                "getTimeZone",
                "(Ljava/lang/String;)Ljava/util/TimeZone;",
                "UTC",
            )
        void(format, "setTimeZone", "(Ljava/util/TimeZone;)V", utc)
        void(format, "setLenient", "(Z)V", false)
        return format
    }

    actual fun formatWithPattern(
        utcTimeMillis: Long,
        pattern: String,
        cache: MutableMap<String, Any>,
    ): String =
        AndroidJni.withEnv {
            val date = construct("java/util/Date", "(J)V", utcTimeMillis)
            string(
                call(
                    formatter(pattern, tag),
                    "format",
                    "(Ljava/util/Date;)Ljava/lang/String;",
                    date,
                )
            )
        }
            ?: Instant.fromEpochMilliseconds(utcTimeMillis)
                .toLocalDateTime(TimeZone.UTC)
                .date
                .toString()

    actual fun formatWithSkeleton(
        utcTimeMillis: Long,
        skeleton: String,
        cache: MutableMap<String, Any>,
    ): String {
        val pattern =
            cache.getOrPut("android:$tag:$skeleton") {
                AndroidJni.withEnv {
                    string(
                        static(
                            "android/text/format/DateFormat",
                            "getBestDateTimePattern",
                            "(Ljava/util/Locale;Ljava/lang/String;)Ljava/lang/String;",
                            locale(tag),
                            skeleton,
                        )
                    )
                } ?: skeleton
            } as String
        return formatWithPattern(utcTimeMillis, pattern, cache)
    }

    actual fun parse(
        date: String,
        pattern: String,
        locale: CalendarLocale,
        cache: MutableMap<String, Any>,
    ): CalendarDate? =
        AndroidJni.withEnv {
            val position = construct("java/text/ParsePosition", "(I)V", 0)
            val parsed =
                call(
                    formatter(pattern, locale.toLanguageTag()),
                    "parse",
                    "(Ljava/lang/String;Ljava/text/ParsePosition;)Ljava/util/Date;",
                    date,
                    position,
                ) ?: return@withEnv null
            if (int(position, "getIndex") != date.length) return@withEnv null
            Instant.fromEpochMilliseconds(long(parsed, "getTime")).toCalendarDate(TimeZone.UTC)
        }

    actual fun getDateInputFormat(): DateInputFormat {
        val pattern =
            AndroidJni.withEnv {
                val format =
                    static(
                        "java/text/DateFormat",
                        "getDateInstance",
                        "(ILjava/util/Locale;)Ljava/text/DateFormat;",
                        3,
                        locale(tag),
                    )
                text(format, "toPattern")
            }
        return datePatternAsInputFormat(
            pattern?.takeIf { it.any { c -> c in "/-." } } ?: "yyyy/MM/dd"
        )
    }

    actual fun is24HourFormat(): Boolean =
        AndroidJni.withEnv {
            val systemLocale = static("java/util/Locale", "getDefault", "()Ljava/util/Locale;")
            if (tag == text(systemLocale, "toLanguageTag")) {
                // The system clock preference overrides the default locale's usual hour cycle.
                staticBoolean(
                    "android/text/format/DateFormat",
                    "is24HourFormat",
                    "(Landroid/content/Context;)Z",
                    application,
                )
            } else {
                val format =
                    static(
                        "java/text/DateFormat",
                        "getTimeInstance",
                        "(ILjava/util/Locale;)Ljava/text/DateFormat;",
                        3,
                        locale(tag),
                    )
                val pattern = text(format, "toPattern").orEmpty().replace(Regex("'[^']*'"), "")
                'H' in pattern || 'k' in pattern
            }
        } ?: true
}
