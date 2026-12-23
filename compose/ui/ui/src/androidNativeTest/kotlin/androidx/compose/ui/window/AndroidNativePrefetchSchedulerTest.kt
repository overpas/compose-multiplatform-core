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

package androidx.compose.ui.window

import androidx.compose.ui.platform.PlatformPrefetchRequest
import androidx.compose.ui.platform.PlatformPrefetchRequestScope
import androidx.compose.ui.platform.installAndroidNativeMainDispatcher
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import platform.android.ALooper_pollOnce
import platform.android.ALooper_prepare

class AndroidNativePrefetchSchedulerTest {
    private fun request(run: (Long) -> Boolean) =
        object : PlatformPrefetchRequest {
            override fun PlatformPrefetchRequestScope.execute(): Boolean = run(availableTimeNanos())
        }

    @Test
    fun priorityAndDeadlineAreRespected() {
        val posted = ArrayDeque<() -> Unit>()
        val frames = ArrayDeque<() -> Unit>()
        var clock = 0L
        val scheduler = AndroidNativePrefetchScheduler({ clock }, posted::addLast, frames::addLast)
        scheduler.setRefreshRate(100f)
        scheduler.setActive(true)
        scheduler.onDraw(clock)
        val order = mutableListOf<String>()
        scheduler.scheduleLowPriorityPrefetch(
            request {
                order += "low"
                false
            }
        )
        scheduler.scheduleHighPriorityPrefetch(
            request { budget ->
                order += "high"
                assertEquals(9_000_000L, budget)
                clock += budget
                false
            }
        )
        assertEquals(1, posted.size)
        posted.removeFirst()()
        assertEquals(listOf("high"), order)
        assertTrue(posted.isEmpty())
        clock += 1_000_000
        frames.removeFirst()()
        posted.removeFirst()()
        assertEquals(listOf("high", "low"), order)
        assertTrue(frames.isEmpty())
    }

    @Test
    fun pauseAndDisposePreventBackgroundWork() {
        val posted = ArrayDeque<() -> Unit>()
        val frames = ArrayDeque<() -> Unit>()
        val scheduler = AndroidNativePrefetchScheduler({ 0L }, posted::addLast, frames::addLast)
        var count = 0
        scheduler.scheduleHighPriorityPrefetch(
            request {
                count++
                true
            }
        )
        assertTrue(posted.isEmpty())
        scheduler.setActive(true)
        scheduler.setActive(false)
        posted.removeFirst()()
        assertEquals(0, count)
        scheduler.setActive(true)
        posted.removeFirst()()
        assertEquals(1, count)
        scheduler.close()
        frames.removeFirst()()
        assertTrue(posted.isEmpty())
    }

    @Test
    fun unfinishedWorkResumesThroughAndroidChoreographer() {
        checkNotNull(ALooper_prepare(0))
        installAndroidNativeMainDispatcher()
        val scheduler = AndroidNativePrefetchScheduler()
        var calls = 0
        scheduler.setActive(true)
        scheduler.scheduleHighPriorityPrefetch(request { ++calls < 2 })
        repeat(20) { if (calls < 2) ALooper_pollOnce(100, null, null, null) }
        scheduler.close()
        assertEquals(2, calls)
    }
}
