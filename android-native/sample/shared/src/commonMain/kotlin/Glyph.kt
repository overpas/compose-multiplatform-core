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

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

internal enum class Mark(val label: String) {
    Logo(""),
    Reset("Reset"),
    Play("Play animation"),
    Pause("Pause animation"),
    Shuffle(""),
    Check(""),
}

@Composable
internal fun Glyph(mark: Mark, color: Color = Ink) {
    Canvas(
        Modifier.size(if (mark == Mark.Logo) 33.dp else 23.dp).semantics {
            if (mark.label.isNotEmpty()) contentDescription = mark.label
        }
    ) {
        scale(size.minDimension / 24f, pivot = Offset.Zero) {
            fun line(x: Float, y: Float, x2: Float, y2: Float, width: Float = 2f) =
                drawLine(color, Offset(x, y), Offset(x2, y2), width, StrokeCap.Round)
            when (mark) {
                Mark.Logo ->
                    repeat(5) { i ->
                        rotate(i * 36f, Offset(12f, 12f)) {
                            drawOval(
                                color,
                                Offset(8f, 1.2f),
                                Size(8f, 21.6f),
                                style = Stroke(1.35f),
                            )
                        }
                    }
                Mark.Play ->
                    drawPath(
                        Path().apply {
                            moveTo(7f, 4.5f)
                            lineTo(19.5f, 12f)
                            lineTo(7f, 19.5f)
                            close()
                        },
                        color,
                    )
                Mark.Pause -> {
                    line(8.5f, 6f, 8.5f, 18f, 3.4f)
                    line(15.5f, 6f, 15.5f, 18f, 3.4f)
                }
                Mark.Shuffle -> {
                    line(3f, 6f, 6f, 6f)
                    line(6f, 6f, 9f, 9f)
                    line(3f, 18f, 6f, 18f)
                    line(6f, 18f, 16f, 6f)
                    line(16f, 6f, 21f, 6f)
                    line(13.5f, 15f, 16f, 18f)
                    line(16f, 18f, 21f, 18f)
                    for (y in listOf(6f, 18f)) {
                        line(18f, y - 3f, 21f, y)
                        line(18f, y + 3f, 21f, y)
                    }
                }
                Mark.Reset -> {
                    drawArc(
                        color,
                        215f,
                        293f,
                        false,
                        Offset(3.5f, 3.5f),
                        Size(17f, 17f),
                        style = Stroke(2f, cap = StrokeCap.Round),
                    )
                    line(4f, 3f, 4f, 8.5f)
                    line(4f, 8.5f, 9.5f, 8.5f)
                }
                Mark.Check -> {
                    line(5f, 12f, 10f, 17f, 2.6f)
                    line(10f, 17f, 19f, 7f, 2.6f)
                }
            }
        }
    }
}
