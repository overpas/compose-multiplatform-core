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
import androidx.compose.ui.platform.dispatchAndroidNativeFrame
import androidx.compose.ui.platform.installAndroidNativeMainDispatcher
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Runnable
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
        val frames = ArrayDeque<(Long, Long) -> Unit>()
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
        frames.removeFirst()(clock, 0L)
        posted.removeFirst()()
        assertEquals(listOf("high", "low"), order)
        assertTrue(frames.isEmpty())
    }

    @Test
    fun lateDrawAndDelayedRetryCannotRestartTheBudget() {
        val posted = ArrayDeque<() -> Unit>()
        val frames = ArrayDeque<(Long, Long) -> Unit>()
        var clock = 35_000_000L
        val scheduler = AndroidNativePrefetchScheduler({ clock }, posted::addLast, frames::addLast)
        scheduler.setRefreshRate(100f)
        scheduler.setActive(true)
        scheduler.onDraw(0L, 8_000_000L)
        var observed = 0L
        scheduler.scheduleLowPriorityPrefetch(
            request { budget ->
                observed = budget
                false
            }
        )
        posted.removeFirst()()
        assertEquals(0L, observed)
        frames.removeFirst()(30_000_000L, 35_500_000L)
        posted.removeFirst()()
        assertEquals(0L, observed)
        clock = 42_000_000L
        frames.removeFirst()(40_000_000L, 47_000_000L)
        posted.removeFirst()()
        assertEquals(4_000_000L, observed)
        assertTrue(frames.isEmpty())
        scheduler.onDraw(40_000_000L, 60_000_000L)
        assertEquals(7_000_000L, scheduler.availableTimeNanos())
    }

    @Test
    fun pauseAndDisposePreventBackgroundWork() {
        val posted = ArrayDeque<() -> Unit>()
        val frames = ArrayDeque<(Long, Long) -> Unit>()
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
        frames.removeFirst()(0L, 0L)
        assertTrue(posted.isEmpty())
    }

    @Test
    fun frameRunsBeforeSpeculativeWorkWhileNormalDispatchStaysInOrder() {
        checkNotNull(ALooper_prepare(0))
        installAndroidNativeMainDispatcher()
        val events = mutableListOf<String>()
        Dispatchers.Main.dispatch(EmptyCoroutineContext, Runnable { events.add("prefetch") })
        Dispatchers.Main.dispatch(EmptyCoroutineContext, Runnable { events.add("other") })
        dispatchAndroidNativeFrame { events.add("frame") }
        repeat(10) { if (events.size < 3) ALooper_pollOnce(100, null, null, null) }
        assertEquals(listOf("frame", "prefetch", "other"), events)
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
