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

@file:OptIn(org.jetbrains.skiko.InternalSkikoApi::class)

package androidx.compose.ui.window

import androidx.compose.ui.platform.PlatformPrefetchRequest
import androidx.compose.ui.platform.PlatformPrefetchRequestScope
import androidx.compose.ui.platform.PlatformPrefetchScheduler
import androidx.compose.ui.util.trace
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Runnable
import org.jetbrains.skiko.AndroidFrameClock

/**
 * Execute prefetch on the scene's looper, after drawing. If a request runs out of time,
 * Choreographer can give it a new budget without forcing a redraw of a static scene.
 */
internal class AndroidNativePrefetchScheduler(
    private val now: () -> Long = AndroidFrameClock::nowNanos,
    private val post: (() -> Unit) -> Unit = { block ->
        Dispatchers.Main.dispatch(EmptyCoroutineContext, Runnable { block() })
    },
    private val nextFrame: ((Long, Long) -> Unit) -> Unit = { AndroidFrameClock.post(it) },
) : PlatformPrefetchScheduler, PlatformPrefetchRequestScope {
    private val high = ArrayDeque<PlatformPrefetchRequest>()
    private val low = ArrayDeque<PlatformPrefetchRequest>()
    private var active = false
    private var closed = false
    private var scheduled = false
    private var lastDraw: Long? = null
    private var workDeadline = 0L
    private var frameInterval = 1_000_000_000L / 60
    private var idle = false

    fun setRefreshRate(hz: Float) {
        frameInterval = (1_000_000_000.0 / (hz.takeIf { it in 30f..480f } ?: 60f)).toLong()
    }

    fun setActive(active: Boolean) {
        this.active = active && !closed
        schedule()
    }

    fun onDraw(startNanos: Long, deadlineNanos: Long = 0L) {
        // A late callback is still an active draw, even when its vsync is several periods old.
        lastDraw = now()
        updateDeadline(startNanos, deadlineNanos)
    }

    private fun updateDeadline(startNanos: Long, deadlineNanos: Long) {
        // Never borrow from the next refresh, even if the preferred timeline is further out.
        // Leave time for input and the other callbacks on the looper.
        val nextRefresh = startNanos + frameInterval
        val limit = if (deadlineNanos == 0L) nextRefresh else minOf(nextRefresh, deadlineNanos)
        workDeadline = limit - frameInterval / 10
    }

    override fun scheduleHighPriorityPrefetch(request: PlatformPrefetchRequest) {
        if (closed) return
        high.addLast(request)
        schedule()
    }

    override fun scheduleLowPriorityPrefetch(request: PlatformPrefetchRequest) {
        if (closed) return
        low.addLast(request)
        schedule()
    }

    private fun schedule() {
        if (!active || scheduled || high.isEmpty() && low.isEmpty()) return
        scheduled = true
        post { trace("ComposeNative:prefetch") { drain() } }
    }

    // Reserve part of the frame for input and other display callbacks.
    override fun availableTimeNanos(): Long =
        if (idle) Long.MAX_VALUE else (workDeadline - now()).coerceAtLeast(0)

    private fun drain() {
        // As in Android's view scheduler, allow one request to make progress after two
        // frames without a draw. A large item must not starve on a fast display.
        idle = lastDraw?.let { now() - it > 2 * frameInterval } ?: true
        while (active && availableTimeNanos() > 0) {
            val queue = if (high.isEmpty()) low else high
            val request = queue.removeFirstOrNull() ?: break
            val more = with(request) { this@AndroidNativePrefetchScheduler.execute() }
            idle = false
            if (more) {
                if (!closed) queue.addFirst(request)
                break
            }
        }
        idle = false
        if (active && (high.isNotEmpty() || low.isNotEmpty())) {
            nextFrame { time, deadline ->
                scheduled = false
                updateDeadline(time, deadline)
                schedule()
            }
        } else {
            scheduled = false
        }
    }

    fun close() {
        closed = true
        active = false
        high.clear()
        low.clear()
    }
}
