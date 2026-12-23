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

package org.jetbrains.compose.sample.androidnative

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal enum class Pattern(val title: String, val parameter: String) {
    Rosette("Rosette", "Petals"),
    Ripple("Ripple", "Waves"),
    Orbit("Orbit", "Loops"),
}

internal enum class Palette(val title: String, val paper: Color, val a: Color, val b: Color) {
    Ember("Ember", Color(0xFFFFEADB), Color(0xFFFF6400), Color(0xFFAC1142)),
    Lagoon("Lagoon", Color(0xFFDBF4EE), Color(0xFF02ADA1), Color(0xFF05345F)),
    Iris("Iris", Color(0xFFECE8FF), Color(0xFF7357F5), Color(0xFF222261)),
    Rose("Rose", Color(0xFFFFE5EF), Color(0xFFF84289), Color(0xFF7F134B)),
    Moss("Moss", Color(0xFFEFF4CB), Color(0xFF97B71D), Color(0xFF164C3C)),
}

@Composable
internal fun Artwork(
    modifier: Modifier,
    title: String,
    pattern: Pattern,
    detail: Int,
    palette: Palette,
    playing: Boolean,
    angle: () -> Float,
    toggle: () -> Unit,
) {
    Box(modifier.clip(RoundedCornerShape(30.dp)).background(palette.paper)) {
        Box(
            Modifier.fillMaxSize()
                .semantics {
                    contentDescription =
                        "${palette.title} ${pattern.title}, $detail ${pattern.parameter}"
                }
                .drawWithCache {
                    val radius = size.minDimension * 0.431f
                    val figure = artworkPaths(pattern, detail, palette, size / 2f, radius)
                    val pen = Stroke(width = (radius / 167f).coerceAtLeast(1f))
                    onDrawBehind {
                        rotate(angle()) {
                            for ((path, color) in figure) drawPath(path, color, style = pen)
                        }
                    }
                }
        )
        Text(
            title.ifBlank { "FIG. 0${pattern.ordinal + 1}" },
            Modifier.align(Alignment.TopStart).padding(horizontal = 21.dp, vertical = 18.dp),
            color = palette.b,
            letterSpacing = 1.sp,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
        )
        IconButton(
            onClick = toggle,
            modifier =
                Modifier.align(Alignment.BottomEnd)
                    .padding(14.dp)
                    .size(48.dp)
                    .background(Color.White.copy(alpha = .94f), CircleShape),
        ) {
            Glyph(if (playing) Mark.Pause else Mark.Play)
        }
    }
}

// Compute the Bezier curves once per size, pattern or color change. Animation only rotates
// the cached drawing, so a new frame does not need to recompose the controls.
private fun artworkPaths(
    pattern: Pattern,
    detail: Int,
    palette: Palette,
    half: androidx.compose.ui.geometry.Size,
    radius: Float,
): List<Pair<Path, Color>> {
    val center = Offset(half.width, half.height)
    val count = if (pattern == Pattern.Ripple) 46 else 108
    return List(count) { i ->
        val fraction = i.toFloat() / count
        val turn = fraction * 2 * PI
        val ribbon = (1.0 + cos(detail * turn)) * .5
        val path = Path()
        when (pattern) {
            Pattern.Rosette,
            Pattern.Orbit -> {
                val ux = cos(turn).toFloat() * radius
                val uy = sin(turn).toFloat() * radius
                fun point(radial: Float, tangent: Float) =
                    Offset(
                        center.x + ux * radial - uy * tangent,
                        center.y + uy * radial + ux * tangent,
                    )
                val inner = if (pattern == Pattern.Rosette) .165f else -.47f
                val outer = if (pattern == Pattern.Rosette) .61f + .39f * ribbon.toFloat() else .98f
                val twist =
                    if (pattern == Pattern.Rosette) .30f else (.32 * sin(detail * turn)).toFloat()
                val width = if (pattern == Pattern.Rosette) .21f else .38f * ribbon.toFloat() + .04f
                val start = point(inner, 0f)
                val end = point(outer, 0f)
                path.moveTo(start.x, start.y)
                path.cubicTo(
                    point(inner + .06f, width + twist),
                    point(outer - .02f, width + twist),
                    end,
                )
                path.cubicTo(
                    point(outer - .02f, -width + twist),
                    point(inner + .08f, -width - twist),
                    start,
                )
                path.close()
            }
            Pattern.Ripple -> {
                val steps = 192
                for (step in 0..steps) {
                    val t = step * 2 * PI / steps
                    val r =
                        radius *
                            (.52 +
                                .27 * fraction +
                                .16 * cos(detail * t - turn * .7) +
                                .08 * sin(3 * t + turn))
                    val x = center.x + (cos(t) * r).toFloat()
                    val y = center.y + (sin(t) * r).toFloat()
                    if (step == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
            }
        }
        val shade =
            if (pattern == Pattern.Ripple) fraction else (.5 + .5 * sin(turn * 2 - .6)).toFloat()
        path to lerp(palette.a, palette.b, shade).copy(alpha = .82f)
    }
}

private fun Path.cubicTo(c1: Offset, c2: Offset, end: Offset) =
    cubicTo(c1.x, c1.y, c2.x, c2.y, end.x, end.y)
