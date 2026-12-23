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

@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package org.jetbrains.compose.sample.androidnative

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.draganddrop.dragAndDropSource
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragAndDropTransferData
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlin.random.Random
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.sample.resources.*

internal val Ink = Color(0xFF20201F)
private val Paper = Color(0xFFFAF9F6)
private val Soft = Color(0xFFEDECE8)
private val Muted = Color(0xFF696862)

/** The platform source set defines how to encode a swatch in a drag event. */
interface PaletteTransfers {
    fun pack(name: String): DragAndDropTransferData

    fun unpack(event: DragAndDropEvent): String?
}

/** Shared UI compiled as a KLIB. Only the tiny NativeActivity entry point has a C ABI. */
@Composable
fun Linework(architecture: String, transfers: PaletteTransfers) {
    var patternIndex by rememberSaveable { mutableIntStateOf(0) }
    var detail by rememberSaveable { mutableIntStateOf(8) }
    var paletteIndex by rememberSaveable { mutableIntStateOf(0) }
    val title = rememberTextFieldState()
    var playing by rememberSaveable { mutableStateOf(false) }
    var showInfo by rememberSaveable { mutableStateOf(false) }
    val pattern = Pattern.entries[patternIndex]
    val palette = Palette.entries[paletteIndex]

    var angle by rememberSaveable { mutableFloatStateOf(0f) }
    if (playing) {
        LaunchedEffect(Unit) {
            var last = withFrameNanos { it }
            while (true) {
                val now = withFrameNanos { it }
                if (!playing) break
                angle = (angle + (now - last).coerceIn(0, 50_000_000) * 0.000000015f) % 360f
                last = now
            }
        }
    }

    var hovering by remember { mutableStateOf(false) }
    val target =
        remember(transfers) {
            object : DragAndDropTarget {
                override fun onEntered(event: DragAndDropEvent) {
                    hovering = true
                }

                override fun onExited(event: DragAndDropEvent) {
                    hovering = false
                }

                override fun onEnded(event: DragAndDropEvent) {
                    hovering = false
                }

                override fun onDrop(event: DragAndDropEvent): Boolean {
                    val name = transfers.unpack(event)
                    val color = Palette.entries.firstOrNull { it.title == name } ?: return false
                    paletteIndex = color.ordinal
                    return true
                }
            }
        }

    MaterialTheme(
        lightColorScheme(primary = Ink, onPrimary = Color.White, surface = Paper, onSurface = Ink)
    ) {
        val artwork: @Composable (Modifier) -> Unit = { modifier ->
            val surface = modifier.dragAndDropTarget({ transfers.unpack(it) != null }, target)
            Artwork(
                if (hovering) surface.border(2.dp, palette.a, RoundedCornerShape(30.dp))
                else surface,
                title.text.toString(),
                pattern,
                detail,
                palette,
                playing,
                angle = { angle },
            ) {
                playing = !playing
            }
        }
        val controls: @Composable (Dp) -> Unit = { spacing ->
            Controls(
                pattern,
                detail,
                palette,
                spacing = spacing,
                transfers = transfers,
                onPattern = { patternIndex = it.ordinal },
                onDetail = { detail = it },
                onPalette = { paletteIndex = it.ordinal },
                shuffle = {
                    patternIndex = Random.nextInt(Pattern.entries.size)
                    paletteIndex =
                        (paletteIndex + Random.nextInt(1, Palette.entries.size)) %
                            Palette.entries.size
                    detail = Random.nextInt(4, 17)
                },
                reset = {
                    patternIndex = 0
                    paletteIndex = 0
                    detail = 8
                    playing = false
                    angle = 0f
                    title.clearText()
                },
            )
        }
        BoxWithConstraints(
            Modifier.fillMaxSize()
                .background(Paper)
                .safeDrawingPadding()
                .padding(horizontal = 22.dp)
        ) {
            if (maxWidth >= 610.dp) {
                val spacing = if (maxHeight < 425.dp) 10.dp else 23.dp
                Row(
                    Modifier.fillMaxSize().padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(32.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        artwork(Modifier.aspectRatio(1f))
                    }
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                        Header { showInfo = true }
                        Spacer(Modifier.height(spacing))
                        controls(spacing)
                    }
                }
            } else {
                val height = maxHeight
                Column(
                    Modifier.fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .heightIn(min = height)
                        .padding(top = 10.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Header { showInfo = true }
                    Spacer(Modifier.height(16.dp))
                    artwork(Modifier.fillMaxWidth().aspectRatio(1f))
                    Spacer(Modifier.height(22.dp))
                    controls(23.dp)
                }
            }
        }
        if (showInfo) {
            ModalBottomSheet(
                onDismissRequest = { showInfo = false },
                sheetState =
                    rememberBottomSheetState(
                        SheetValue.Hidden,
                        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
                    ),
                containerColor = Paper,
            ) {
                Column(
                    Modifier.fillMaxWidth()
                        .imePadding()
                        .verticalScroll(rememberScrollState())
                        .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(
                        stringResource(Res.string.about_title),
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        stringResource(Res.string.about_text, architecture),
                        color = Muted,
                        lineHeight = 23.sp,
                    )
                    OutlinedTextField(
                        state = title,
                        label = { Text(stringResource(Res.string.artwork_title)) },
                        inputTransformation = InputTransformation.maxLengthTrim(20),
                        lineLimits = TextFieldLineLimits.SingleLine,
                        onKeyboardAction = { showInfo = false },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = { showInfo = false },
                        modifier = Modifier.fillMaxWidth().height(54.dp),
                    ) {
                        Text(stringResource(Res.string.done), fontSize = 16.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun Header(onInfo: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Glyph(Mark.Logo, Color(0xFFFF591B))
        Spacer(Modifier.width(9.dp))
        Text(
            stringResource(Res.string.app_title),
            fontSize = 28.sp,
            letterSpacing = (-1.1).sp,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.weight(1f))
        IconButton(
            onClick = onInfo,
            modifier = Modifier.size(46.dp).background(Soft, CircleShape),
        ) {
            Icon(
                painterResource(Res.drawable.info),
                stringResource(Res.string.info_description),
                modifier = Modifier.size(23.dp),
                tint = Ink,
            )
        }
    }
}

@Composable
private fun Controls(
    pattern: Pattern,
    detail: Int,
    palette: Palette,
    spacing: Dp,
    transfers: PaletteTransfers,
    onPattern: (Pattern) -> Unit,
    onDetail: (Int) -> Unit,
    onPalette: (Palette) -> Unit,
    shuffle: () -> Unit,
    reset: () -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing)) {
        Row(
            Modifier.fillMaxWidth()
                .height(52.dp)
                .clip(CircleShape)
                .background(Soft)
                .selectableGroup()
                .padding(4.dp)
        ) {
            for (item in Pattern.entries) {
                val selected = item == pattern
                Box(
                    Modifier.weight(1f)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(if (selected) Color.White else Color.Transparent)
                        .selectable(selected, role = Role.Tab) { onPattern(item) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        item.title,
                        fontSize = 15.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) Ink else Muted,
                    )
                }
            }
        }
        Column {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(pattern.parameter, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                Spacer(Modifier.weight(1f))
                Text(
                    "$detail",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    modifier =
                        Modifier.clip(CircleShape)
                            .background(Soft)
                            .padding(horizontal = 14.dp, vertical = 4.dp),
                )
            }
            val slider = rememberSliderState(detail.toFloat(), steps = 11, trackRange = 4f..16f)
            slider.value = detail.toFloat()
            Slider(
                state = slider,
                onValueChange = { onDetail(it.roundToInt()) },
                colors =
                    SliderDefaults.colors(
                        activeTrackColor = Ink,
                        inactiveTrackColor = Soft,
                        thumbColor = Ink,
                        inactiveTickColor = Color(0xFFBAB9B3),
                        activeTickColor = Color.White,
                    ),
                modifier =
                    Modifier.fillMaxWidth().semantics { contentDescription = pattern.parameter },
            )
        }
        Row(
            Modifier.fillMaxWidth().selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(Res.string.palette),
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.weight(1f))
            for (item in Palette.entries) {
                val selected = item == palette
                Box(
                    Modifier.widthIn(max = 53.dp)
                        .weight(1f, fill = false)
                        .size(50.dp)
                        .clip(CircleShape)
                        .dragAndDropSource { _ -> transfers.pack(item.title) }
                        .selectable(selected, role = Role.RadioButton) { onPalette(item) }
                        .semantics { contentDescription = item.title }
                        .padding(3.dp)
                        .border(2.dp, if (selected) Ink else Color.Transparent, CircleShape)
                        .padding(5.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(item.a, item.b))),
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) Glyph(Mark.Check, Color.White)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = shuffle, modifier = Modifier.weight(1f).height(58.dp)) {
                Glyph(Mark.Shuffle, Color.White)
                Spacer(Modifier.width(10.dp))
                Text(
                    stringResource(Res.string.shuffle),
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 17.sp,
                )
            }
            IconButton(
                onClick = reset,
                modifier = Modifier.size(58.dp).background(Soft, CircleShape),
            ) {
                Glyph(Mark.Reset)
            }
        }
    }
}
