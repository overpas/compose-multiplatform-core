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

import android.annotation.TargetApi;
import android.app.Activity;
import android.content.Context;
import android.graphics.Rect;
import android.text.InputType;
import android.util.SparseArray;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewStructure;
import android.view.autofill.AutofillManager;
import android.view.autofill.AutofillValue;

/** Android's virtual-view autofill protocol, loaded only on Android 8.0 and later. */
@TargetApi(26)
public final class ComposeAutofill extends View {
    private static native void populate(long token, ViewStructure parent);
    private static native void fill(long token, int id, int type, String text, long number);

    private long token;
    private final AutofillManager manager;

    public ComposeAutofill(Context context, long token) {
        super(context);
        this.token = token;
        manager = context.getSystemService(AutofillManager.class);
        setImportantForAutofill(IMPORTANT_FOR_AUTOFILL_YES);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        ((Activity) context).addContentView(this, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    public boolean available() {
        return token != 0 && manager != null && manager.isEnabled() && isAttachedToWindow();
    }

    @Override public void onProvideAutofillVirtualStructure(ViewStructure structure, int flags) {
        super.onProvideAutofillVirtualStructure(structure, flags);
        if (token != 0) populate(token, structure);
    }

    public void field(ViewStructure parent, int id, int type, int x, int y, int width, int height,
                      boolean focused, boolean password, String[] hints, AutofillValue value) {
        ViewStructure child = parent.newChild(parent.addChildCount(1));
        child.setAutofillId(parent.getAutofillId(), id);
        child.setId(id, getContext().getPackageName(), null, null);
        child.setAutofillType(type);
        child.setDimens(x, y, 0, 0, width, height);
        child.setFocusable(true);
        child.setFocused(focused);
        child.setDataIsSensitive(true);
        child.setClassName(type == AUTOFILL_TYPE_TEXT ? "android.widget.EditText" : "android.view.View");
        if (password) child.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        if (hints.length != 0) child.setAutofillHints(hints);
        if (value != null) child.setAutofillValue(value);
    }

    @Override public void autofill(SparseArray<AutofillValue> values) {
        if (token == 0) return;
        for (int i = 0; i < values.size(); i++) {
            int id = values.keyAt(i);
            AutofillValue value = values.valueAt(i);
            if (value == null) continue;
            if (value.isText()) fill(token, id, AUTOFILL_TYPE_TEXT, value.getTextValue().toString(), 0);
            else if (value.isToggle()) fill(token, id, AUTOFILL_TYPE_TOGGLE, null, value.getToggleValue() ? 1 : 0);
            else if (value.isList()) fill(token, id, AUTOFILL_TYPE_LIST, null, value.getListValue());
            else if (value.isDate()) fill(token, id, AUTOFILL_TYPE_DATE, null, value.getDateValue());
        }
    }

    private Rect screenBounds(int left, int top, int right, int bottom) {
        int[] origin = new int[2];
        getLocationOnScreen(origin);
        Rect bounds = new Rect(left, top, right, bottom);
        bounds.offset(origin[0], origin[1]);
        return bounds;
    }

    public void entered(int id, int left, int top, int right, int bottom) {
        manager.notifyViewEntered(this, id, screenBounds(left, top, right, bottom));
    }

    public void request(int id, int left, int top, int right, int bottom) {
        if (available()) manager.requestAutofill(this, id, screenBounds(left, top, right, bottom));
    }

    public void exited(int id) { manager.notifyViewExited(this, id); }

    public void valueChanged(int id, AutofillValue value) {
        manager.notifyValueChanged(this, id, value);
    }

    public void visibility(int id, boolean visible) {
        if (android.os.Build.VERSION.SDK_INT >= 27) {
            manager.notifyViewVisibilityChanged(this, id, visible);
        }
    }

    public void finish(boolean commit) {
        if (manager == null) return;
        if (commit) manager.commit();
        else manager.cancel();
    }

    public void disconnect() {
        token = 0;
        if (getParent() instanceof ViewGroup) ((ViewGroup) getParent()).removeView(this);
    }
}
