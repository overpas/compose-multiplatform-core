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
import android.content.Context;
import android.os.Build;
import android.os.SystemClock;
import android.window.BackEvent;
import android.window.OnBackAnimationCallback;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

/** Loaded on API 33+ only. Leave back-to-home to the system when no handler is enabled. */
public final class ComposeBack {
    private final OnBackInvokedDispatcher dispatcher;
    private final OnBackInvokedCallback callback;
    private long token;

    private static native void send(long token, int phase, int edge, float progress,
                                    float x, float y, long timeMillis);

    public ComposeBack(Context activity, long token) {
        this.token = token;
        dispatcher = ((Activity) activity).getOnBackInvokedDispatcher();
        callback = Build.VERSION.SDK_INT >= 34 ? new Animated(this) : () -> complete(2);
        dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback);
    }

    private void complete(int phase) {
        if (token != 0) send(token, phase, 2, 0, 0, 0, SystemClock.uptimeMillis());
    }

    public void disconnect() {
        token = 0;
        dispatcher.unregisterOnBackInvokedCallback(callback);
    }

    private static final class Animated implements OnBackAnimationCallback {
        private final ComposeBack owner;

        Animated(ComposeBack owner) { this.owner = owner; }

        private void update(int phase, BackEvent event) {
            if (owner.token != 0) {
                send(owner.token, phase, event.getSwipeEdge(), event.getProgress(),
                        event.getTouchX(), event.getTouchY(), SystemClock.uptimeMillis());
            }
        }

        @Override public void onBackStarted(BackEvent event) { update(0, event); }
        @Override public void onBackProgressed(BackEvent event) { update(1, event); }
        @Override public void onBackInvoked() { owner.complete(2); }
        @Override public void onBackCancelled() { owner.complete(3); }
    }
}
