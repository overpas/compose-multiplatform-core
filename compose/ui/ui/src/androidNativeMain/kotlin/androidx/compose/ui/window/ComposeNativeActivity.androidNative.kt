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

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.LocalSystemTheme
import androidx.compose.ui.SystemTheme
import androidx.compose.ui.graphics.SkiaCanvasHolder
import androidx.compose.ui.internal.AndroidJni
import androidx.compose.ui.platform.DefaultArchitectureComponentsOwner
import androidx.compose.ui.platform.FrameRecomposer
import androidx.compose.ui.platform.dispatchAndroidNativeFrame
import androidx.compose.ui.platform.installAndroidNativeMainDispatcher
import androidx.compose.ui.platform.registerSkikoComposeImplementation
import androidx.compose.ui.scene.CanvasLayersComposeScene
import androidx.compose.ui.scene.SingleComposeSceneRenderingScope
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toDpSize
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.util.trace
import androidx.compose.ui.util.traceValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.enableSavedStateHandles
import androidx.savedstate.SavedState
import cnames.structs.ANativeWindow
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.cinterop.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Runnable
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.Graphics
import org.jetbrains.skiko.GraphicsApi
import org.jetbrains.skiko.RenderException
import org.jetbrains.skiko.SkiaLayer
import org.jetbrains.skiko.SkikoRenderDelegate
import platform.android.*
import platform.posix.malloc
import platform.posix.memcpy
import platform.posix.size_tVar

/**
 * Android activity hosting the current composition, or null for an offscreen scene.
 *
 * This pointer belongs to the Android framework. Access it only on the main looper, while the host
 * activity is alive. Never save it across activity recreation.
 */
@ExperimentalComposeUiApi
val LocalAndroidNativeActivity = staticCompositionLocalOf<CPointer<ANativeActivity>?> { null }

/**
 * Hosts [content] in Android's framework NativeActivity (API 24+). Call once from the library's
 * exported ANativeActivity_onCreate and forward its saved state arguments.
 *
 * Owns the activity's instance and callbacks until onDestroy. A window can be detached and replaced
 * without disposing the composition. Android drives the looper, input queue, lifecycle and
 * Choreographer. Rendering uses Skiko OpenGL with a raster fallback.
 *
 * Use [GraphicsApi.SOFTWARE_FAST] to request raster rendering explicitly, or call
 * [org.jetbrains.skiko.androidVulkanApi] to request Vulkan with GL and raster fallbacks.
 * Use primitive, string, array, list, set and map representations for custom rememberSaveable savers.
 */
@ExperimentalComposeUiApi
@OptIn(UnsafeNumber::class)
fun ComposeNativeActivity(
    activity: CPointer<ANativeActivity>,
    savedState: COpaquePointer? = null,
    stateSize: Long = 0,
    renderApi: GraphicsApi = GraphicsApi.OPENGL,
    content: @Composable () -> Unit,
) {
    require(activity.pointed.sdkVersion >= 24) {
        "Android Native Compose requires Android 7.0 or newer"
    }
    check(activity.pointed.instance == null) { "NativeActivity already has a host" }
    val callbacks = checkNotNull(activity.pointed.callbacks).pointed
    AndroidJni.install(activity)
    installAndroidNativeMainDispatcher()
    registerSkikoComposeImplementation()
    prepareSystemFonts()
    val restored =
        if (savedState != null && stateSize in 1..AndroidNativeSavedState.MaxBytes.toLong()) {
            AndroidNativeSavedState.decode(savedState.readBytes(stateSize.toInt()))
        } else null
    val host = NativeActivityHost(activity, restored, renderApi, content)
    activity.pointed.instance = StableRef.create(host).asCPointer()

    callbacks.onStart = staticCFunction { owner -> owner.host.lifecycle(Lifecycle.State.STARTED) }
    callbacks.onResume = staticCFunction { owner -> owner.host.lifecycle(Lifecycle.State.RESUMED) }
    callbacks.onPause = staticCFunction { owner -> owner.host.lifecycle(Lifecycle.State.STARTED) }
    callbacks.onStop = staticCFunction { owner -> owner.host.lifecycle(Lifecycle.State.CREATED) }
    callbacks.onWindowFocusChanged = staticCFunction { owner, focus ->
        owner.host.focus(focus != 0)
    }
    callbacks.onConfigurationChanged = staticCFunction { owner ->
        owner.host.configurationChanged()
    }
    callbacks.onContentRectChanged = staticCFunction { owner, _ -> owner.host.resize() }
    callbacks.onNativeWindowCreated = staticCFunction { owner, window ->
        owner.host.attach(checkNotNull(window))
    }
    callbacks.onNativeWindowResized = staticCFunction { owner, _ -> owner.host.resize() }
    callbacks.onNativeWindowRedrawNeeded = staticCFunction { owner, _ -> owner.host.redraw() }
    callbacks.onNativeWindowDestroyed = staticCFunction { owner, window ->
        owner.host.detach(window)
    }
    callbacks.onInputQueueCreated = staticCFunction { owner, queue ->
        owner.host.input.attach(checkNotNull(queue))
    }
    callbacks.onInputQueueDestroyed = staticCFunction { owner, queue ->
        owner.host.input.detach(queue)
    }
    callbacks.onLowMemory = staticCFunction { _ -> Graphics.purgeAllCaches() }
    callbacks.onSaveInstanceState = staticCFunction { owner, length -> owner.host.save(length) }
    callbacks.onDestroy = staticCFunction { owner ->
        val activity = checkNotNull(owner)
        val ref = checkNotNull(activity.pointed.instance).asStableRef<NativeActivityHost>()
        try {
            ref.get().close()
        } finally {
            activity.pointed.instance = null
            ref.dispose()
        }
    }
}

// Called on Android's activity looper. Skia's Android font manager scans the system
// font configuration exactly once per process. First text layout shares the same
// thread-safe manager and can use it as soon as it is ready. No Activity is retained.
private var requestedFonts = false

private fun prepareSystemFonts() {
    if (requestedFonts) return
    requestedFonts = true
    Dispatchers.Default.dispatch(
        EmptyCoroutineContext,
        Runnable { trace("ComposeNative:fonts") { FontMgr.default.familiesCount } },
    )
}

private val CPointer<ANativeActivity>?.host: NativeActivityHost
    get() = checkNotNull(this?.pointed?.instance).asStableRef<NativeActivityHost>().get()

private class NativeActivityHost(
    activity: CPointer<ANativeActivity>,
    restored: SavedState?,
    renderApi: GraphicsApi,
    content: @Composable () -> Unit,
) : SkikoRenderDelegate {
    private var visible = false
    private var closed = false
    private var windowUpdatePending = false
    @OptIn(org.jetbrains.skiko.InternalSkikoApi::class)
    private val layer =
        SkiaLayer().also {
            it.renderApi = renderApi
            it.renderDelegate = this
            it.enableRenderThread(::dispatchAndroidNativeFrame, ::beforeFrame)
            it.prepareRenderThread()
        }
    private val owner =
        DefaultArchitectureComponentsOwner(savedState = restored).apply {
            enableSavedStateHandles()
            setLifecycleState(Lifecycle.State.CREATED)
        }
    private val context =
        AndroidNativePlatformContext(activity, owner, ::requestFrame).apply {
            updateConfiguration()
        }
    private val canvasHolder = SkiaCanvasHolder()
    private val recomposer = FrameRecomposer(Dispatchers.Main, ::requestFrame)
    private val rendering = SingleComposeSceneRenderingScope(::requestFrame)
    private val scene =
        CanvasLayersComposeScene(
            frameRecomposer = recomposer,
            density = context.density,
            layoutDirection = context.layoutDirection,
            platformContext = context,
            invalidateLayout = rendering::onSceneInvalidation,
            invalidateDraw = rendering::onSceneInvalidation,
        )
    @OptIn(org.jetbrains.skiko.InternalSkikoApi::class)
    val input =
        AndroidNativeInput(
            activity,
            scene,
            context.windowInfo,
            context.inputModeManager,
            context.dragAndDropManager,
            layer::requestInputFrame,
        )

    init {
        context.dragAndDropManager.attach(scene, activity)
        owner.navigationEventDispatcher.addInput(input)
        scene.setContent {
            @Suppress("DEPRECATION")
            CompositionLocalProvider(
                LocalAndroidNativeActivity provides activity,
                LocalSystemTheme provides context.systemTheme,
                content = content,
            )
        }
    }

    fun lifecycle(state: Lifecycle.State) {
        visible = state.isAtLeast(Lifecycle.State.STARTED)
        context.prefetchScheduler.setActive(visible && layer.component != null)
        owner.setLifecycleState(state)
        context.textInputService.setWindowActive(visible && context.windowInfo.isWindowFocused)
        if (visible) requestFrame() else input.cancel()
    }

    fun focus(focused: Boolean) {
        context.windowInfo.isWindowFocused = focused
        context.textInputService.setWindowActive(visible && focused)
        if (focused) resize() else input.cancel()
    }

    fun configurationChanged() {
        context.updateConfiguration()
        scene.density = context.density
        scene.layoutDirection = context.layoutDirection
        requestFrame()
    }

    @OptIn(org.jetbrains.skiko.InternalSkikoApi::class)
    fun attach(window: CPointer<ANativeWindow>) {
        try {
            layer.attachTo(window)
        } catch (failure: RenderException) {
            if (layer.renderApi != GraphicsApi.OPENGL) throw failure
            __android_log_write(
                ANDROID_LOG_WARN.toInt(),
                "ComposeNative",
                "OpenGL unavailable, using raster rendering: ${failure.message}",
            )
            layer.renderApi = GraphicsApi.SOFTWARE_FAST
            layer.attachTo(window)
        }
        context.prefetchScheduler.setActive(visible)
        resize()
    }

    fun detach(window: CPointer<ANativeWindow>?) {
        if (layer.component != window) return
        context.prefetchScheduler.setActive(false)
        input.cancel()
        layer.detach()
    }

    fun resize() {
        // Window creation, resizing, content-rect changes and focus often arrive together.
        // Query the latest insets once, before either a synchronous or a scheduled frame.
        windowUpdatePending = true
        requestFrame()
    }

    fun redraw() {
        // NativeActivity waits for a completed frame before returning to SurfaceFlinger.
        layer.needRender(throttledToVsync = false)
    }

    private fun requestFrame() {
        // Snapshot changes can originate on a worker. Skiko/Choreographer are looper-bound.
        val main = Dispatchers.Main.immediate
        if (main.isDispatchNeeded(EmptyCoroutineContext)) {
            main.dispatch(EmptyCoroutineContext, Runnable { requestFrame() })
        } else if (visible && !closed) {
            layer.needRender()
        }
    }

    private fun beforeFrame(): Boolean = visible && !closed && input.beforeFrame()

    @OptIn(org.jetbrains.skiko.InternalSkikoApi::class)
    override fun onRender(canvas: Canvas, width: Int, height: Int, nanoTime: Long) {
        context.prefetchScheduler.onDraw(nanoTime, layer.frameDeadlineNanos)
        traceValue("ComposeNative:frameTime", nanoTime)
        traceValue("ComposeNative:deadline", layer.frameDeadlineNanos)
        if (closed || layer.component == null) return
        if (windowUpdatePending) {
            windowUpdatePending = false
            trace("ComposeNative:window") { context.updateWindow() }
        }
        val size = IntSize(width, height)
        context.windowInfo.containerSize = size
        context.windowInfo.containerDpSize = size.toSize().toDpSize(scene.density)
        if (scene.size != size) scene.size = size
        canvas.clear(if (context.systemTheme == SystemTheme.Dark) 0xff000000.toInt() else -1)
        with(rendering) {
            canvasHolder.drawInto(canvas) {
                trace("ComposeNative:scene") {
                    scene.render(recomposer, this@drawInto, nanoTime)
                }
                context.dragAndDropManager.draw(this@drawInto)
            }
        }
        trace("ComposeNative:services") { context.semanticsOwnerListener?.onFrame() }
    }

    @OptIn(UnsafeNumber::class)
    fun save(length: CPointer<size_tVar>?): COpaquePointer? {
        if (length == null) return null
        length.pointed.value = 0.convert()
        val bytes = AndroidNativeSavedState.encode(owner.saveState()) ?: return null
        // Android takes ownership of a malloc allocation and releases it with free().
        val data = malloc(bytes.size.convert()) ?: return null
        bytes.usePinned { memcpy(data, it.addressOf(0), bytes.size.convert()) }
        length.pointed.value = bytes.size.convert()
        return data
    }

    fun close() {
        closed = true
        context.prefetchScheduler.close()
        context.dragAndDropManager.close()
        input.detach()
        owner.navigationEventDispatcher.removeInput(input)
        layer.detach()
        layer.renderDelegate = null
        owner.setLifecycleState(Lifecycle.State.DESTROYED)
        scene.close()
        recomposer.close()
        context.textInputService.close()
        context.semanticsOwnerListener?.close()
    }
}
