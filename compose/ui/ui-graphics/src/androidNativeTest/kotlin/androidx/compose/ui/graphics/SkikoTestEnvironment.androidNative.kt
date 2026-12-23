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

@file:OptIn(ExperimentalStdlibApi::class, androidx.compose.ui.InternalComposeUiApi::class)

package androidx.compose.ui.graphics

import androidx.compose.ui.platform.registerSkikoComposeImplementation
import kotlin.native.EagerInitialization

// These graphics tests run before a scene or activity has registered the rendering backend.
@Suppress("DEPRECATION")
@EagerInitialization
private val graphicsBackend = registerSkikoComposeImplementation()
