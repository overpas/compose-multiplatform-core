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

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Point;
import android.view.DragEvent;
import android.view.View;
import android.view.ViewGroup;

/** A transparent drag target. Touch and mouse input still belong to NativeActivity. */
public final class ComposeDrag extends View {
    private long token;
    private boolean sending;

    private static native int send(long token, int action, float x, float y, int local,
                                   ClipDescription description, ClipData data);

    public ComposeDrag(Context context, long token) {
        super(context);
        this.token = token;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        ((Activity) context).addContentView(this, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    public boolean start(ClipData data, int[] pixels, int width, int height,
                         int touchX, int touchY, boolean global) {
        if (sending || token == 0) return false;
        Bitmap image = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888);
        DragShadowBuilder shadow = new DragShadowBuilder(this) {
            @Override public void onProvideShadowMetrics(Point size, Point touch) {
                size.set(width, height);
                touch.set(touchX, touchY);
            }

            @Override public void onDrawShadow(Canvas canvas) {
                canvas.drawBitmap(image, 0, 0, null);
            }
        };
        sending = startDragAndDrop(data, shadow, this, global ? DRAG_FLAG_GLOBAL : 0);
        return sending;
    }

    @Override public boolean onDragEvent(DragEvent event) {
        if (token == 0) return false;
        int action = event.getAction();
        boolean local = event.getLocalState() == this;
        boolean positioned = action == DragEvent.ACTION_DRAG_LOCATION || action == DragEvent.ACTION_DROP;
        boolean handled = send(token, action, positioned ? event.getX() : 0,
                positioned ? event.getY() : 0, local ? 1 : 0,
                action == DragEvent.ACTION_DRAG_STARTED ? event.getClipDescription() : null,
                action == DragEvent.ACTION_DROP ? event.getClipData() : null) != 0;
        if (local && action == DragEvent.ACTION_DRAG_ENDED) sending = false;
        // Always request completion of our own outgoing drag, even with no local target.
        return handled || (local && action == DragEvent.ACTION_DRAG_STARTED);
    }

    public void disconnect() {
        token = 0;
        if (sending) cancelDragAndDrop();
        if (getParent() instanceof ViewGroup) ((ViewGroup) getParent()).removeView(this);
    }
}
