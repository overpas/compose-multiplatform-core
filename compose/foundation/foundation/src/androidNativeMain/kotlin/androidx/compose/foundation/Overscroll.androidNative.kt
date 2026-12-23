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

package androidx.compose.foundation

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalAccessorScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.unit.Velocity
import kotlin.math.abs

internal actual val TapIndicationDelay: Long = 100L
internal actual val isRequestFocusOnMouseDown: Boolean
    get() = false

@Composable
internal actual fun rememberPlatformOverscrollEffect(): OverscrollEffect? = remember {
    StretchOverscroll()
}

internal actual fun CompositionLocalAccessorScope.defaultOverscrollFactory(): OverscrollFactory? =
    StretchFactory

private data object StretchFactory : OverscrollFactory {
    override fun createOverscrollEffect(): OverscrollEffect = StretchOverscroll()
}

/** Stretch only the unconsumed drag, with the edge under the finger fixed. */
private class StretchOverscroll : OverscrollEffect {
    private var stretch by mutableStateOf(Offset.Zero)
    override val isInProgress
        get() = stretch != Offset.Zero

    override fun applyToScroll(
        delta: Offset,
        source: NestedScrollSource,
        performScroll: (Offset) -> Offset,
    ): Offset {
        if (source != NestedScrollSource.UserInput) return performScroll(delta)
        fun release(distance: Float, change: Float) =
            if (distance * change < 0f) change.coerceIn(minOf(0f, -distance), maxOf(0f, -distance))
            else 0f
        val released = Offset(release(stretch.x, delta.x), release(stretch.y, delta.y))
        val scrolled = performScroll(delta - released)
        stretch += delta - scrolled
        return delta
    }

    override suspend fun applyToFling(
        velocity: Velocity,
        performFling: suspend (Velocity) -> Velocity,
    ) {
        val remaining = velocity - performFling(velocity)
        if (!isInProgress && remaining == Velocity.Zero) return
        try {
            animate(
                Offset.VectorConverter,
                stretch,
                Offset.Zero,
                Offset(remaining.x, remaining.y),
                spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
            ) { value, _ ->
                stretch = value
            }
        } finally {
            stretch = Offset.Zero
        }
    }

    override val node: DelegatableNode =
        object : Modifier.Node(), DrawModifierNode {
            override fun ContentDrawScope.draw() {
                val drag = stretch
                if (drag == Offset.Zero || size.isEmpty()) {
                    drawContent()
                    return
                }
                fun factor(pixels: Float, extent: Float) =
                    1f + 0.12f * abs(pixels) / (extent + abs(pixels))
                scale(
                    factor(drag.x, size.width),
                    factor(drag.y, size.height),
                    Offset(if (drag.x > 0) 0f else size.width, if (drag.y > 0) 0f else size.height),
                ) {
                    this@draw.drawContent()
                }
            }
        }
}
