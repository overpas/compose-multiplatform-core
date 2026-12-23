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

package org.jetbrains.compose.androidnative;

import android.content.Context;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeProvider;

/**
 * A transparent host for the native semantics tree. Android requires a View and a provider
 * for virtual descendants. Drawing, layout, hit testing and actions belong to Compose.
 */
public final class ComposeAccessibility extends View {
    private static final int NONE = Integer.MIN_VALUE;
    private final AccessibilityManager manager;
    private long token;
    private int focused = NONE;
    private int hovered = NONE;
    private boolean pending;
    private final int[] location = new int[2];

    private static native boolean populate(long token, int id, AccessibilityNodeInfo node,
                                          View host, int x, int y);
    private static native boolean perform(long token, int id, int action, String text,
                                         int start, int end, float progress);
    private static native int find(long token, float x, float y);

    public ComposeAccessibility(Context context, long token) {
        super(context);
        this.token = token;
        manager = context.getSystemService(AccessibilityManager.class);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        setFocusable(false);
        setWillNotDraw(true);
    }

    private final AccessibilityNodeProvider provider = new AccessibilityNodeProvider() {
        @Override public AccessibilityNodeInfo createAccessibilityNodeInfo(int id) {
            if (token == 0) return null;
            View host = ComposeAccessibility.this;
            AccessibilityNodeInfo info = AccessibilityNodeInfo.obtain();
            if (id == HOST_VIEW_ID) {
                info.setSource(host);
                host.onInitializeAccessibilityNodeInfo(info);
            } else {
                info.setSource(host, id);
                info.setPackageName(getContext().getPackageName());
                info.setVisibleToUser(host.isShown());
                info.setAccessibilityFocused(id == focused);
                info.addAction(id == focused ? AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS
                        : AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS);
            }
            getLocationOnScreen(location);
            if (populate(token, id, info, host, location[0], location[1])) return info;
            info.recycle();
            return null;
        }

        @Override public AccessibilityNodeInfo findFocus(int focus) {
            if (token == 0) return null;
            int id = focus == AccessibilityNodeInfo.FOCUS_ACCESSIBILITY
                    ? focused : find(token, Float.NaN, Float.NaN);
            return id == NONE ? null : createAccessibilityNodeInfo(id);
        }

        @Override public boolean performAction(int id, int action, Bundle args) {
            if (token == 0) return false;
            if (id == HOST_VIEW_ID) return performAccessibilityAction(action, args);
            if (action == AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS) {
                if (focused == id) return false;
                if (focused != NONE) event(focused, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED);
                focused = id;
                event(id, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED);
                return true;
            }
            if (action == AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS) {
                if (focused != id) return false;
                focused = NONE;
                event(id, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED);
                return true;
            }
            Bundle extras = args == null ? Bundle.EMPTY : args;
            CharSequence text = extras.getCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE);
            boolean result = perform(token, id, action, text == null ? null : text.toString(),
                    extras.getInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, -1),
                    extras.getInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, -1),
                    extras.getFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, Float.NaN));
            if (result) {
                switch (action) {
                    case AccessibilityNodeInfo.ACTION_CLICK:
                        event(id, AccessibilityEvent.TYPE_VIEW_CLICKED);
                        break;
                    case AccessibilityNodeInfo.ACTION_LONG_CLICK:
                        event(id, AccessibilityEvent.TYPE_VIEW_LONG_CLICKED);
                        break;
                    case AccessibilityNodeInfo.ACTION_FOCUS:
                        event(id, AccessibilityEvent.TYPE_VIEW_FOCUSED);
                        break;
                }
                changed();
            }
            return result;
        }
    };

    @Override public AccessibilityNodeProvider getAccessibilityNodeProvider() {
        return provider;
    }

    @Override protected boolean dispatchHoverEvent(MotionEvent motion) {
        if (token == 0 || !manager.isTouchExplorationEnabled()) return super.dispatchHoverEvent(motion);
        int id = motion.getActionMasked() == MotionEvent.ACTION_HOVER_EXIT
                ? NONE : find(token, motion.getX(), motion.getY());
        if (id != hovered) {
            if (id != NONE) event(id, AccessibilityEvent.TYPE_VIEW_HOVER_ENTER);
            if (hovered != NONE) event(hovered, AccessibilityEvent.TYPE_VIEW_HOVER_EXIT);
            hovered = id;
        }
        return id != NONE;
    }

    private void event(int id, int type) {
        if (token == 0 || !manager.isEnabled() || getParent() == null) return;
        AccessibilityEvent event = AccessibilityEvent.obtain(type);
        event.setSource(this, id);
        event.setPackageName(getContext().getPackageName());
        event.setClassName(View.class.getName());
        if (type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            event.setContentChangeTypes(AccessibilityEvent.CONTENT_CHANGE_TYPE_SUBTREE);
        }
        getParent().requestSendAccessibilityEvent(this, event);
    }

    private final Runnable notifyTree = () -> {
        pending = false;
        event(AccessibilityNodeProvider.HOST_VIEW_ID, AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED);
    };

    public void changed() {
        if (token != 0 && !pending && manager.isEnabled()) {
            pending = postDelayed(notifyTree, 100L);
        }
    }

    public void disconnect() {
        token = 0;
        removeCallbacks(notifyTree);
    }
}
