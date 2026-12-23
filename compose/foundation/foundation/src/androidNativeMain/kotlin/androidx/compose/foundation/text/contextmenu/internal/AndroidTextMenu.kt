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

@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package androidx.compose.foundation.text.contextmenu.internal

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextContextMenuItems
import androidx.compose.foundation.text.contextmenu.builder.TextContextMenuBuilderScope
import androidx.compose.foundation.text.contextmenu.builder.item
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuItemWithComposableLeadingIcon
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuSession
import androidx.compose.foundation.text.contextmenu.provider.LocalTextContextMenuDropdownProvider
import androidx.compose.foundation.text.contextmenu.provider.LocalTextContextMenuToolbarProvider
import androidx.compose.foundation.text.contextmenu.provider.ProvideBasicTextContextMenu
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuDataProvider
import androidx.compose.foundation.text.getLocalizedString
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlin.math.roundToInt

internal fun TextContextMenuBuilderScope.androidAction(
    action: TextContextMenuItems,
    available: Boolean,
    onClick: () -> Unit,
) {
    if (!available) return
    item(key = action.key, label = getLocalizedString(action.stringId)) {
        onClick()
        if (action != TextContextMenuItems.SelectAll) close()
    }
}

@Composable
internal actual fun ProvideDefaultPlatformTextContextMenuProviders(
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    // Legacy fields and SelectionContainer install their toolbar handler on modifier,
    // so both providers need to be visible where that modifier is attached.
    val editor =
        @Composable {
            if (LocalTextContextMenuDropdownProvider.current == null) {
                ProvideDefaultTextContextMenuDropdown(modifier, content)
            } else {
                Box(modifier, propagateMinConstraints = true) { content() }
            }
        }
    if (LocalTextContextMenuToolbarProvider.current == null) {
        ProvideBasicTextContextMenu(
            providableCompositionLocal = LocalTextContextMenuToolbarProvider,
            contextMenu = { session, provider, coordinates ->
                AndroidTextToolbar(session, provider, coordinates)
            },
            content = editor,
        )
    } else {
        editor()
    }
}

/** A non-focusable popup keeps the editor's focus and its IME connection intact. */
@Composable
private fun AndroidTextToolbar(
    session: TextContextMenuSession,
    provider: TextContextMenuDataProvider,
    coordinates: () -> LayoutCoordinates,
) {
    val items by
        remember(provider) {
            derivedStateOf {
                provider
                    .data()
                    .components
                    .filterIsInstance<TextContextMenuItemWithComposableLeadingIcon>()
                    .filter { it.enabled }
            }
        }
    if (items.isEmpty()) return
    val density = LocalDensity.current
    val insets = WindowInsets.safeDrawing
    val gap = with(density) { 8.dp.roundToPx() }
    val position =
        remember(provider, coordinates, density, insets) {
            object : PopupPositionProvider {
                override fun calculatePosition(
                    anchorBounds: IntRect,
                    windowSize: IntSize,
                    layoutDirection: LayoutDirection,
                    popupContentSize: IntSize,
                ): IntOffset {
                    val bounds = provider.contentBounds(coordinates())
                    val x =
                        anchorBounds.left + bounds.center.x.roundToInt() -
                            popupContentSize.width / 2
                    val above =
                        anchorBounds.top + bounds.top.roundToInt() - popupContentSize.height - gap
                    val below = anchorBounds.top + bounds.bottom.roundToInt() + gap
                    val top = insets.getTop(density) + gap
                    val bottom =
                        windowSize.height -
                            insets.getBottom(density) -
                            popupContentSize.height -
                            gap
                    val left = insets.getLeft(density, layoutDirection)
                    val right =
                        windowSize.width -
                            insets.getRight(density, layoutDirection) -
                            popupContentSize.width
                    return IntOffset(
                        x.coerceIn(left, right.coerceAtLeast(left)),
                        (if (above >= top) above else below).coerceIn(
                            top,
                            bottom.coerceAtLeast(top),
                        ),
                    )
                }
            }
        }
    Popup(
        popupPositionProvider = position,
        onDismissRequest = session::close,
        properties = PopupProperties(focusable = false),
    ) {
        val dark = isSystemInDarkTheme()
        val color = if (dark) Color.White else Color(0xff202124)
        Row(
            Modifier.padding(6.dp)
                .shadow(4.dp, RoundedCornerShape(12.dp))
                .background(if (dark) Color(0xff303134) else Color.White)
                .horizontalScroll(rememberScrollState())
        ) {
            for (entry in items) {
                Row(
                    modifier =
                        Modifier.clickable(role = Role.Button) { entry.onClick(session) }
                            .defaultMinSize(minHeight = 48.dp, minWidth = 48.dp)
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    entry.leadingIcon?.invoke(color)
                    BasicText(
                        entry.label,
                        style = TextStyle(color = color, fontSize = 14.sp),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
