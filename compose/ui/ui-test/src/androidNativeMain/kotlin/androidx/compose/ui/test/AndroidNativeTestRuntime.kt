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

package androidx.compose.ui.test

import androidx.compose.ui.platform.installAndroidNativeMainDispatcher
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestResult
import platform.android.ALooper_forThread
import platform.android.ALooper_pollOnce
import platform.android.ALooper_prepare
import platform.android.ALooper_wake

/** A standalone native test executable has no Activity to create its main dispatcher. */
internal actual fun onSkikoReady(block: () -> TestResult): TestResult {
    val looper = checkNotNull(ALooper_forThread() ?: ALooper_prepare(0))
    installAndroidNativeMainDispatcher()
    // ComposeUiTest.setContent waits for initial layout only when called off the UI
    // thread. Keep the test driver and its virtual clock separate from the UI looper.
    return runBlocking {
        val test = async(Dispatchers.Default) { block() }
        test.invokeOnCompletion { ALooper_wake(looper) }
        while (!test.isCompleted) ALooper_pollOnce(-1, null, null, null)
        test.await()
    }
}

internal actual fun <T> runOnUiThread(action: () -> T): T =
    if (isOnUiThread()) action() else runBlocking(Dispatchers.Main) { action() }

internal actual fun isOnUiThread(): Boolean =
    !Dispatchers.Main.immediate.isDispatchNeeded(EmptyCoroutineContext)

internal actual fun sleep(timeMillis: Long) {
    if (!isOnUiThread()) return runBlocking { delay(timeMillis) }
    val deadline = TimeSource.Monotonic.markNow() + timeMillis.milliseconds
    while (deadline.hasNotPassedNow()) {
        val timeout =
            (-deadline.elapsedNow()).inWholeMilliseconds.coerceIn(1, Int.MAX_VALUE.toLong())
        ALooper_pollOnce(timeout.toInt(), null, null, null)
    }
}

@OptIn(ExperimentalTestApi::class)
internal actual fun SemanticsNodeInteraction.performClickImpl(): SemanticsNodeInteraction =
    performTouchInput {
        click()
    }
