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

import androidx.compose.ui.internal.AndroidJni
import platform.android.jobject

internal fun AndroidJni.parseUri(value: String): jobject? =
    static("android/net/Uri", "parse", "(Ljava/lang/String;)Landroid/net/Uri;", value)

private object AndroidUriHandler : UriHandler {
    override fun openUri(uri: String) {
        val launched =
            AndroidJni.withEnv {
                val intent =
                    construct(
                        "android/content/Intent",
                        "(Ljava/lang/String;Landroid/net/Uri;)V",
                        "android.intent.action.VIEW",
                        parseUri(uri),
                    )
                // Starting from the application context requires FLAG_ACTIVITY_NEW_TASK.
                call(intent, "addFlags", "(I)Landroid/content/Intent;", 0x10000000)
                void(application, "startActivity", "(Landroid/content/Intent;)V", intent)
            }
        require(launched != null) { "Could not open URI: $uri" }
    }
}

internal actual fun createPlatformUriHandler(): UriHandler = AndroidUriHandler
