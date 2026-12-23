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
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputConnectionWrapper;
import android.widget.EditText;

/**
 * Optional listener for Android's editor callbacks. Visible text, selection and editing policy
 * belong to Compose. Keep the framework's InputConnection for composing spans and OEM keyboards.
 */
public final class ComposeEditor extends EditText {
    private long session;
    private boolean pending;

    private static native void notifyInput(long session, int action);

    public ComposeEditor(Context context, long session) {
        super(context);
        this.session = session;
    }

    // TextWatcher and Selection callbacks can both fire inside one edit. Read the final
    // state after the input connection has applied its selection and composing spans.
    private final Runnable deliver = () -> {
        pending = false;
        if (session != 0) notifyInput(session, EditorInfo.IME_ACTION_UNSPECIFIED);
    };

    private void changed() {
        if (session != 0 && !pending) pending = post(deliver);
    }

    @Override protected void onTextChanged(CharSequence text, int start, int before, int count) {
        super.onTextChanged(text, start, before, count);
        changed();
    }

    @Override protected void onSelectionChanged(int start, int end) {
        super.onSelectionChanged(start, end);
        changed();
    }

    @Override public InputConnection onCreateInputConnection(EditorInfo info) {
        InputConnection base = super.onCreateInputConnection(info);
        if (base == null) return null;
        return new InputConnectionWrapper(base, false) {
            @Override public boolean finishComposingText() {
                boolean result = super.finishComposingText();
                changed();
                return result;
            }

            @Override public boolean setComposingRegion(int start, int end) {
                boolean result = super.setComposingRegion(start, end);
                changed();
                return result;
            }
        };
    }

    @Override public void onEditorAction(int action) {
        if (session == 0 || action == EditorInfo.IME_ACTION_UNSPECIFIED || action == EditorInfo.IME_ACTION_NONE) {
            super.onEditorAction(action);
            return;
        }
        removeCallbacks(deliver);
        pending = false;
        notifyInput(session, action);
    }

    @Override public WindowInsets onApplyWindowInsets(WindowInsets insets) {
        changed();
        return super.onApplyWindowInsets(insets);
    }

    public void disconnect() {
        session = 0;
        removeCallbacks(deliver);
    }
}
