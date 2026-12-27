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

package androidx.compose.ui.platform

import androidx.compose.ui.ExperimentalComposeUiApi
import cnames.structs.ALooper
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.resume
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.convert
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.staticCFunction
import kotlinx.cinterop.value
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.DisposableHandle
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.MainCoroutineDispatcher
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import platform.android.ALOOPER_EVENT_INPUT
import platform.android.ALooper_addFd
import platform.android.ALooper_forThread
import platform.posix.EINTR
import platform.posix.FD_CLOEXEC
import platform.posix.F_SETFD
import platform.posix.close
import platform.posix.errno
import platform.posix.fcntl
import platform.posix.pipe
import platform.posix.read
import platform.posix.write

/**
 * Supplies Dispatchers.Main and Main.immediate for a custom Android Native Compose host. Call on
 * the application's main looper before constructing a scene. The looper must run for the lifetime
 * of the process. ComposeNativeActivity already installs this dispatcher.
 */
@ExperimentalComposeUiApi
@Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE") // PublishedApi hook in coroutines-native.
fun installAndroidNativeMainDispatcher() {
    val looper = checkNotNull(ALooper_forThread()) { "Install Compose on an Android looper thread" }
    synchronized(installationLock) {
        if (mainQueue == null) {
            val queue = LooperQueue(looper)
            mainQueue = queue
            Dispatchers.injectMain(AndroidMainDispatcher(queue, false))
        } else {
            check(mainQueue?.looper == looper) { "Compose is already installed on another looper" }
        }
    }
}

// A retry from the prefetch scheduler may have been queued by the same vsync. Give
// the frame priority over that speculative work. Normal dispatch remains FIFO.
internal fun dispatchAndroidNativeFrame(block: () -> Unit) {
    checkNotNull(mainQueue).enqueue(Runnable { block() }, frame = true)
}

private val installationLock = SynchronizedObject()
private var mainQueue: LooperQueue? = null

@OptIn(InternalCoroutinesApi::class)
private class AndroidMainDispatcher(
    private val queue: LooperQueue,
    private val invokeImmediately: Boolean,
) : MainCoroutineDispatcher(), Delay {
    override val immediate: MainCoroutineDispatcher =
        if (invokeImmediately) this else AndroidMainDispatcher(queue, true)

    override fun isDispatchNeeded(context: CoroutineContext): Boolean =
        !invokeImmediately || ALooper_forThread() != queue.looper

    override fun dispatch(context: CoroutineContext, block: Runnable) = queue.enqueue(block)

    override fun scheduleResumeAfterDelay(
        timeMillis: Long,
        continuation: CancellableContinuation<Unit>,
    ) {
        val task =
            invokeOnTimeout(
                timeMillis,
                Runnable { continuation.resume(Unit) },
                continuation.context,
            )
        continuation.invokeOnCancellation { task.dispose() }
    }

    override fun invokeOnTimeout(
        timeMillis: Long,
        block: Runnable,
        context: CoroutineContext,
    ): DisposableHandle {
        // Use coroutines-native's timer, not a worker per callback. Dispatch the actual work
        // back through the looper, retaining cancellation until the callback starts.
        val timeout =
            CoroutineScope(Dispatchers.Unconfined).launch {
                kotlinx.coroutines.delay(timeMillis)
                withContext(this@AndroidMainDispatcher) { block.run() }
            }
        return DisposableHandle { timeout.cancel() }
    }
}

/**
 * A single process-wide pipe wakes the main looper. Only the empty-to-nonempty transition writes,
 * so there is at most one byte outstanding. Take a snapshot of pending tasks on each wake to let
 * input and frame callbacks run even if tasks continuously dispatch.
 */
@OptIn(kotlinx.cinterop.UnsafeNumber::class) // ssize_t depends on the Android ABI.
private class LooperQueue(val looper: CPointer<ALooper>) {
    private val lock = SynchronizedObject()
    private var pending = ArrayDeque<Runnable>()
    private val writer = memScoped {
        val fds = allocArray<IntVar>(2)
        check(pipe(fds) == 0) { "Could not create Compose wake pipe (errno=$errno)" }
        try {
            check(fcntl(fds[0], F_SETFD, FD_CLOEXEC) == 0)
            check(fcntl(fds[1], F_SETFD, FD_CLOEXEC) == 0)
            val registered =
                ALooper_addFd(
                    looper,
                    fds[0],
                    0,
                    ALOOPER_EVENT_INPUT.toInt(),
                    staticCFunction { fd, _, _ ->
                        checkNotNull(mainQueue).drain(fd)
                        1
                    },
                    null,
                )
            check(registered == 1) { "Could not attach Compose wake pipe" }
            fds[1]
        } catch (t: Throwable) {
            close(fds[0])
            close(fds[1])
            throw t
        }
    }

    fun enqueue(block: Runnable, frame: Boolean = false) {
        val wake =
            synchronized(lock) {
                if (frame) pending.addFirst(block) else pending.addLast(block)
                pending.size == 1
            }
        if (wake)
            memScoped {
                val signal = alloc<ByteVar>()
                signal.value = 1
                while (write(writer, signal.ptr, 1.convert()).toInt() < 0) check(errno == EINTR)
            }
    }

    fun drain(fd: Int) {
        memScoped {
            val signal = alloc<ByteVar>()
            while (read(fd, signal.ptr, 1.convert()).toInt() < 0) check(errno == EINTR)
        }
        val batch = synchronized(lock) { pending.also { pending = ArrayDeque() } }
        for (task in batch) task.run()
    }
}
