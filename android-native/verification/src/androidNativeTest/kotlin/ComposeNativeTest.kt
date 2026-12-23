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
    kotlinx.cinterop.ExperimentalForeignApi::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
    androidx.compose.ui.InternalComposeUiApi::class,
)

package androidx.compose.androidnative

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.installAndroidNativeMainDispatcher
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.text.intl.isRtl
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.use
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Image
import org.jetbrains.skia.impl.use
import platform.android.AKEYCODE_BACK
import platform.android.AKEYCODE_ENTER
import platform.android.ALooper_pollOnce
import platform.android.ALooper_prepare

class ComposeNativeTest {
    @BeforeTest
    fun prepareMain() {
        checkNotNull(ALooper_prepare(0))
        installAndroidNativeMainDispatcher()
    }

    @Test
    fun workerDispatchesToTheAndroidLooper() {
        var count = 0
        val main = Dispatchers.Main
        assertFalse(main.immediate.isDispatchNeeded(EmptyCoroutineContext))
        runBlocking {
            withContext(Dispatchers.Default) {
                assertTrue(main.immediate.isDispatchNeeded(EmptyCoroutineContext))
                repeat(200) { main.dispatch(EmptyCoroutineContext, Runnable { count++ }) }
            }
        }
        assertEquals(0, count)
        repeat(5) { if (count < 200) ALooper_pollOnce(100, null, null, null) }
        assertEquals(200, count)
    }

    @Test
    fun delayedTasksResumeOnTheLooperAndRespectCancellation() {
        val main = Dispatchers.Main.immediate
        val scope = CoroutineScope(main)
        var cancelledRan = false
        var resumedOnMain = false
        val cancelled =
            scope.launch {
                delay(10)
                cancelledRan = true
            }
        cancelled.cancel()
        val resumed =
            scope.launch {
                delay(30)
                resumedOnMain = !main.isDispatchNeeded(EmptyCoroutineContext)
            }
        assertFalse(resumedOnMain)
        repeat(20) { if (!resumed.isCompleted) ALooper_pollOnce(100, null, null, null) }
        assertTrue(resumedOnMain)
        assertTrue(cancelled.isCancelled)
        assertFalse(cancelledRan)
    }

    @Test
    fun snapshotChangesRecomposeAndRedraw() {
        var color by mutableStateOf(Color.Red)
        var compositions = 0
        var disposed = false
        ImageComposeScene(64, 64) {
                DisposableEffect(Unit) { onDispose { disposed = true } }
                SideEffect { compositions++ }
                Box(Modifier.fillMaxSize().background(color))
            }
            .use { scene ->
                assertEquals(Color.Red.toArgb(), scene.pixel(0))
                color = Color.Blue
                assertEquals(Color.Blue.toArgb(), scene.pixel(16))
                assertEquals(2, compositions)
            }
        assertTrue(disposed)
    }

    @Test
    fun pointerReleaseTriggersClickOnlyInsideDensityScaledBounds() {
        var clicks by mutableIntStateOf(0)
        ImageComposeScene(96, 96, density = Density(2f)) {
                Box(
                    Modifier.size(24.dp)
                        .background(if (clicks == 0) Color.Red else Color.Green)
                        .clickable { clicks++ }
                )
            }
            .use { scene ->
                scene.render(0L).close()
                scene.tap(84f, 84f, 10)
                assertEquals(0, clicks)
                scene.tap(34f, 34f, 100)
                assertEquals(Color.Green.toArgb(), scene.pixel(160, 34, 34))
                assertEquals(1, clicks)
            }
    }

    @Test
    fun clockAndAnimationAdvanceWithFrames() {
        var target by mutableStateOf(0f)
        var value = -1f
        var time = -1L
        ImageComposeScene(16, 16) {
                val current = animateFloatAsState(target, tween(100)).value
                SideEffect { value = current }
                LaunchedEffect(Unit) { time = withFrameNanos { it } }
            }
            .use { scene ->
                scene.render(0L).close()
                scene.render(16_000_000L).close()
                assertTrue(time >= 0)
                target = 1f
                for (millis in 32L..96L step 16L) scene.render(millis * 1_000_000).close()
                assertTrue(
                    value in 0.01f..0.99f,
                    "Expected an intermediate animation value, got $value",
                )
                scene.render(200_000_000L).close()
                scene.render(216_000_000L).close()
                assertEquals(1f, value)
            }
    }

    @Test
    fun materialTypographyAndLazyLayoutProduceInk() {
        var measured = 0
        ImageComposeScene(260, 120) {
                MaterialTheme {
                    LazyColumn(Modifier.fillMaxSize().background(Color.White)) {
                        items(100) { index ->
                            Text(
                                "Native Compose $index",
                                color = Color.Black,
                                onTextLayout = { measured++ },
                            )
                        }
                    }
                }
            }
            .use { scene ->
                scene.render(0L).use { image ->
                    Bitmap.makeFromImage(image).use { bitmap ->
                        assertTrue(
                            (0 until 120).any { y ->
                                (0 until 260).any { x ->
                                    bitmap.getColor(x, y) == Color.Black.toArgb()
                                }
                            }
                        )
                    }
                }
                assertTrue(measured in 1..20, "Lazy layout measured $measured rows")
                assertTrue(scene.semanticsOwners.isNotEmpty())
            }
    }

    @Test
    fun navigationUpdatesTheRenderedDestinationAndRestoresTheBackStack() {
        lateinit var controller: NavHostController
        ImageComposeScene(96, 96) {
                controller = rememberNavController()
                NavHost(controller, startDestination = "home") {
                    composable("home") {
                        Box(
                            Modifier.fillMaxSize().background(Color.Red).clickable {
                                controller.navigate("detail")
                            }
                        )
                    }
                    composable("detail") { Box(Modifier.fillMaxSize().background(Color.Green)) }
                }
            }
            .use { scene ->
                // DefaultNavTransitions uses a 700 ms fade. Include the frame that starts it
                // and allow the outgoing composition to be disposed before checking final colors.
                var frame = 0L
                fun advance(millis: Long): Int {
                    val end = frame + millis
                    while (frame < end) {
                        scene.render(frame * 1_000_000).close()
                        frame += 16
                    }
                    return scene.pixel(frame).also { frame += 16 }
                }
                assertEquals(Color.Red.toArgb(), advance(64))
                scene.tap(48f, 48f, frame)
                frame += 48
                val during = advance(320)
                assertTrue(during != Color.Green.toArgb() && during != Color.Red.toArgb())
                assertEquals(Color.Green.toArgb(), advance(640))
                assertEquals("detail", controller.currentDestination?.route)
                assertTrue(controller.popBackStack())
                assertEquals(Color.Red.toArgb(), advance(960))
                assertEquals("home", controller.currentDestination?.route)
            }
    }

    @Test
    fun adaptiveLayoutUsesDensityIndependentWindowWidth() {
        for (density in listOf(1f, 2f)) {
            ImageComposeScene(840, 400, density = Density(density)) {
                    val size = currentWindowAdaptiveInfoV2().windowSizeClass
                    val color = if (size.isWidthAtLeastBreakpoint(600)) Color.Blue else Color.Red
                    Box(Modifier.fillMaxSize().background(color))
                }
                .use { scene ->
                    val expected = if (density == 1f) Color.Blue else Color.Red
                    assertEquals(expected.toArgb(), scene.pixel(0))
                }
        }
    }

    @Test
    fun clipRepresentationsSurviveUnicode() = runBlocking {
        val text = "Compose \u0000 \uD83D\uDE80"
        val clip = ClipEntry.withUrl("https://example.com/", text, "<i>$text</i>")
        assertTrue(clip.clipMetadata.hasHtml())
        assertTrue(clip.clipMetadata.hasUrl())
        assertEquals(text, clip.readPlainText())
        assertEquals("https://example.com/", clip.readUrl())
        assertEquals("<i>$text</i>", clip.readHtml())
    }

    @Test
    fun keysAndLocaleKeepAndroidSemantics() {
        assertEquals(AKEYCODE_ENTER.toLong(), Key.Enter.keyCode)
        assertEquals(AKEYCODE_BACK.toLong(), Key.Back.keyCode)
        assertEquals("zh-Hant-TW", Locale("zh-hant-tw").toLanguageTag())
        assertTrue(Locale("ar-EG").isRtl())
        assertFalse(Locale("ar-Latn").isRtl())
    }

    private fun ImageComposeScene.pixel(millis: Long, x: Int = 32, y: Int = 32): Int =
        render(millis * 1_000_000).use { image: Image ->
            Bitmap.makeFromImage(image).use { it.getColor(x, y) }
        }

    private fun ImageComposeScene.tap(x: Float, y: Float, millis: Long) {
        val position = Offset(x, y)
        sendPointerEvent(
            PointerEventType.Press,
            position,
            timeMillis = millis,
            type = PointerType.Touch,
        )
        sendPointerEvent(
            PointerEventType.Release,
            position,
            timeMillis = millis + 35,
            type = PointerType.Touch,
        )
    }
}
