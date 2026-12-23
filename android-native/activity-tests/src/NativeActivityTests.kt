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

@file:OptIn(
    androidx.compose.ui.InternalComposeUiApi::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
    kotlinx.cinterop.UnsafeNumber::class,
)

package androidx.compose.androidnative.tests

import androidx.compose.ui.internal.AndroidJni
import androidx.compose.ui.platform.installAndroidNativeMainDispatcher
import androidx.compose.ui.platform.registerSkikoComposeImplementation
import kotlin.native.CName
import kotlin.native.internal.test.GeneratedSuites
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.CPointer
import platform.android.ANDROID_LOG_INFO
import platform.android.ANativeActivity
import platform.android.ANativeActivity_finish
import platform.android.__android_log_write
import platform.posix.size_t

private fun report(text: String) {
    __android_log_write(ANDROID_LOG_INFO.toInt(), "ComposeNativeTests", text)
}

// Android framework services are available only inside an application. The stock
// Kotlin/Native test runner writes to stdout, which NativeActivity does not forward.
@CName("ANativeActivity_onCreate")
fun runTests(activity: CPointer<ANativeActivity>, savedState: COpaquePointer?, stateSize: size_t) {
    var passed = 0
    var ignored = 0
    var failed = 0
    try {
        AndroidJni.install(activity)
        installAndroidNativeMainDispatcher()
        registerSkikoComposeImplementation()
        for (suite in GeneratedSuites.suites) {
            val tests = suite.testCases.values.filterNot { it.ignored || suite.ignored }
            ignored += suite.size - tests.size
            if (tests.isEmpty()) continue
            suite.doBeforeClass()
            try {
                for (test in tests) {
                    try {
                        test.run()
                        passed++
                    } catch (error: Throwable) {
                        failed++
                        report("FAILED ${suite.name}.${test.name}\n${error.stackTraceToString()}")
                    }
                }
            } finally {
                suite.doAfterClass()
            }
        }
    } catch (error: Throwable) {
        failed++
        report("FAILED ${error.stackTraceToString()}")
    } finally {
        report("RESULT passed=$passed ignored=$ignored failed=$failed")
        ANativeActivity_finish(activity)
    }
}
