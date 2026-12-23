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

import androidx.compose.ui.internal.AndroidJni
import androidx.compose.ui.platform.PlatformPrefetchRequest
import androidx.compose.ui.platform.PlatformPrefetchRequestScope
import androidx.compose.ui.platform.PlatformPrefetchScheduler
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.cinterop.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Runnable
import org.jetbrains.skiko.currentNanoTime
import platform.posix.RTLD_DEFAULT
import platform.posix.dlsym

/**
 * Execute prefetch on the scene's looper, after drawing. If a request runs out of time,
 * Choreographer can give it a new budget without forcing a redraw of a static scene.
 */
internal class AndroidNativePrefetchScheduler(
    private val now: () -> Long = ::currentNanoTime,
    private val post: (() -> Unit) -> Unit = { block ->
        Dispatchers.Main.dispatch(EmptyCoroutineContext, Runnable { block() })
    },
    private val nextFrame: (() -> Unit) -> Unit = { block -> AndroidFrameCallback.post(block) },
) : PlatformPrefetchScheduler, PlatformPrefetchRequestScope {
    private val high = ArrayDeque<PlatformPrefetchRequest>()
    private val low = ArrayDeque<PlatformPrefetchRequest>()
    private var active = false
    private var closed = false
    private var scheduled = false
    private var lastDraw: Long? = null
    private var frameStart = 0L
    private var frameInterval = 1_000_000_000L / 60
    private var idle = false

    fun setRefreshRate(hz: Float) {
        frameInterval = (1_000_000_000.0 / (hz.takeIf { it in 30f..480f } ?: 60f)).toLong()
    }

    fun setActive(active: Boolean) {
        this.active = active && !closed
        schedule()
    }

    fun onDraw(startNanos: Long) {
        lastDraw = startNanos
        frameStart = startNanos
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
        post(::drain)
    }

    // Reserve part of the frame for input and other display callbacks.
    override fun availableTimeNanos(): Long =
        if (idle) Long.MAX_VALUE else (frameStart + frameInterval * 9 / 10 - now()).coerceAtLeast(0)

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
            nextFrame {
                scheduled = false
                frameStart = now()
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

// Kotlin/Native's Android platform KLIBs target API 21. Resolve newer NDK symbols at runtime.
private object AndroidFrameCallback {
    private val current =
        checkNotNull(dlsym(RTLD_DEFAULT, "AChoreographer_getInstance"))
            .reinterpret<CFunction<() -> COpaquePointer?>>()
    private val modern = AndroidJni.sdkVersion >= 29
    private val enqueue =
        checkNotNull(
                dlsym(
                    RTLD_DEFAULT,
                    if (modern) "AChoreographer_postFrameCallback64"
                    else "AChoreographer_postFrameCallback",
                )
            )
            .reinterpret<CFunction<(COpaquePointer, COpaquePointer, COpaquePointer) -> Unit>>()

    fun post(block: () -> Unit) {
        // Before API 29 the first argument is a C long, including on 32-bit ABIs.
        val callback =
            if (modern || sizeOf<COpaquePointerVar>() == 8L) {
                staticCFunction { _: Long, data: COpaquePointer -> invoke(data) }
            } else {
                staticCFunction { _: Int, data: COpaquePointer -> invoke(data) }
            }
        enqueue(checkNotNull(current()), callback, StableRef.create(block).asCPointer())
    }

    private fun invoke(data: COpaquePointer) {
        val ref = data.asStableRef<() -> Unit>()
        val block = ref.get()
        ref.dispose()
        block()
    }
}
