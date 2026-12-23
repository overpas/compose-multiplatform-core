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

package org.jetbrains.compose.sample.androidnative;

import static android.view.accessibility.AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE;
import static android.view.accessibility.AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE;
import static android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK;
import static android.view.accessibility.AccessibilityNodeInfo.ACTION_SET_TEXT;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Instrumentation;
import android.app.NativeActivity;
import android.app.UiAutomation;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.SparseArray;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.autofill.AutofillValue;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import androidx.test.platform.app.InstrumentationRegistry;

import java.util.function.Predicate;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/** End-to-end tests through the Android framework. No direct access to the Compose state. */
@RunWith(AndroidJUnit4.class)
public final class LineworkTest {
    private Instrumentation driver;
    private UiAutomation automation;
    private ActivityScenario<NativeActivity> scenario;

    @Before public void start() {
        driver = InstrumentationRegistry.getInstrumentation();
        automation = driver.getUiAutomation();
        Intent launch = new Intent(driver.getTargetContext(), NativeActivity.class);
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        scenario = ActivityScenario.launch(launch);
        await("Ember Rosette, 8 Petals");
    }

    @After public void close() {
        if (scenario != null) scenario.close();
    }

    @Test public void selectAdjustReset() {
        click("Ripple");
        await("Ember Ripple, 8 Waves");
        click("Lagoon");
        await("Lagoon Ripple, 8 Waves");
        assertTrue(await("Ripple").isSelected());
        assertTrue(await("Lagoon").isChecked());
        assertFalse(await("Ember").isChecked());
        Bundle args = new Bundle();
        args.putFloat(ACTION_ARGUMENT_PROGRESS_VALUE, 12f);
        AccessibilityNodeInfo slider = await("slider", n -> "android.widget.SeekBar".contentEquals(n.getClassName()));
        assertTrue(slider.performAction(android.R.id.accessibilityActionSetProgress, args));
        await("Lagoon Ripple, 12 Waves");
        click("Reset");
        await("Ember Rosette, 8 Petals");
    }

    @Test public void dialogEditingAndBack() {
        click("About and edit title");
        await("About Linework");
        assertNull(find(automation.getRootInActiveWindow(), named("Shuffle")));
        String value = "Կապույտ \uD83C\uDF0A";
        setEditor(value);
        await("edited title", n -> n.isEditable() && value.equals(String.valueOf(n.getText())));
        click("Done");
        await(value);
        click("About and edit title");
        await("About Linework");
        driver.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
        await("Shuffle");
        await(value);
    }

    @Test @SdkSuppress(minSdkVersion = 33) // AccessibilityNodeInfo.getUniqueId
    public void frameworkAutofillUsesTheVirtualEditor() {
        click("About and edit title");
        String id = await("title editor", AccessibilityNodeInfo::isEditable).getUniqueId();
        assertTrue(id != null && id.startsWith("compose:"));
        int virtualId = Integer.parseInt(id.substring("compose:".length()));
        String value = "Tide \uD83C\uDF0A";
        scenario.onActivity(activity -> {
            ViewGroup root = activity.findViewById(android.R.id.content);
            for (int i = 0; i < root.getChildCount(); i++) {
                View child = root.getChildAt(i);
                if (child.getClass().getName().equals("org.jetbrains.compose.androidnative.ComposeAutofill")) {
                    SparseArray<AutofillValue> fields = new SparseArray<>();
                    fields.put(virtualId, AutofillValue.forText(value));
                    child.autofill(fields);
                    return;
                }
            }
            throw new AssertionError("No framework autofill adapter");
        });
        await("autofilled title", n -> n.isEditable() && value.equals(String.valueOf(n.getText())));
        click("Done");
        await(value);
    }

    @Test public void swatchDragAndTap() {
        Rect swatch = new Rect();
        Rect artwork = new Rect();
        await("Lagoon").getBoundsInScreen(swatch);
        await("Ember Rosette, 8 Petals").getBoundsInScreen(artwork);
        int x = swatch.centerX();
        int y = swatch.centerY();
        long start = SystemClock.uptimeMillis();
        touch(start, MotionEvent.ACTION_DOWN, x, y);
        SystemClock.sleep(ViewConfiguration.getLongPressTimeout() + 250);
        for (int i = 1; i <= 12; i++) {
            touch(start, MotionEvent.ACTION_MOVE,
                    x + (artwork.centerX() - x) * i / 12f,
                    y + (artwork.centerY() - y) * i / 12f);
            SystemClock.sleep(24);
        }
        touch(start, MotionEvent.ACTION_UP, artwork.centerX(), artwork.centerY());
        await("Lagoon Rosette, 8 Petals");

        // A quick tap still belongs to the radio button.
        await("Moss").getBoundsInScreen(swatch);
        start = SystemClock.uptimeMillis();
        touch(start, MotionEvent.ACTION_DOWN, swatch.centerX(), swatch.centerY());
        touch(start, MotionEvent.ACTION_UP, swatch.centerX(), swatch.centerY());
        await("Moss Rosette, 8 Petals");
    }

    @Test public void longPressCutsAndPastesThroughSystemClipboard() {
        click("About and edit title");
        setEditor("Cobalt");
        assertTrue(await("editor", AccessibilityNodeInfo::isEditable).performAction(ACTION_CLICK));
        await("focused editor", n -> n.isEditable() && n.isFocused());
        longPressEditor();
        await("Copy");
        click("Cut");
        await("empty editor", n -> n.isEditable() && (n.getText() == null || n.getText().length() == 0));
        longPressEditor();
        click("Paste");
        await("restored text", n -> n.isEditable() && "Cobalt".equals(String.valueOf(n.getText())));
        click("Done");
        await("Cobalt");
    }

    @Test public void resetRestoresOriginalFrameWhilePlaying() {
        Rect area = new Rect();
        await("Ember Rosette, 8 Petals").getBoundsInScreen(area);
        // Keep only the paths, away from the title, controls and system bars.
        area.inset(area.width() / 4, area.height() / 4);
        driver.waitForIdleSync();
        Bitmap original = capture(area);
        try {
            click("Play animation");
            await("Pause animation");
            awaitFrame(area, original, false);
            click("Reset");
            await("Play animation");
            awaitFrame(area, original, true);
        } finally {
            original.recycle();
        }
    }

    private Bitmap capture(Rect area) {
        Bitmap screen = automation.takeScreenshot();
        try {
            return Bitmap.createBitmap(screen, area.left, area.top, area.width(), area.height());
        } finally {
            screen.recycle();
        }
    }

    private void awaitFrame(Rect area, Bitmap original, boolean expectOriginal) {
        long deadline = SystemClock.uptimeMillis() + 5000;
        do {
            SystemClock.sleep(100);
            Bitmap frame = capture(area);
            try {
                if (frame.sameAs(original) == expectOriginal) return;
            } finally {
                frame.recycle();
            }
        } while (SystemClock.uptimeMillis() < deadline);
        throw new AssertionError(expectOriginal ? "Reset left a rotated image" : "Image never moved");
    }

    @Test public void animationAndWindowRecreation() {
        click("Play animation");
        await("Pause animation");
        click("Pause animation");
        await("Play animation");
        click("Orbit");
        await("Ember Orbit, 8 Loops");
        scenario.recreate();
        await("Ember Orbit, 8 Loops");
        assertTrue(await("Orbit").isSelected());
    }

    private void setEditor(String value) {
        Bundle args = new Bundle();
        args.putCharSequence(ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value);
        assertTrue(await("title editor", AccessibilityNodeInfo::isEditable).performAction(ACTION_SET_TEXT, args));
    }

    private void longPressEditor() {
        // Wait for the IME and sheet to finish moving before injecting a gesture.
        driver.waitForIdleSync();
        SystemClock.sleep(500);
        Rect bounds = new Rect();
        await("editor", AccessibilityNodeInfo::isEditable).getBoundsInScreen(bounds);
        float x = bounds.left + 24 * driver.getTargetContext().getResources().getDisplayMetrics().density;
        long start = SystemClock.uptimeMillis();
        touch(start, MotionEvent.ACTION_DOWN, x, bounds.centerY());
        SystemClock.sleep(ViewConfiguration.getLongPressTimeout() + 200);
        touch(start, MotionEvent.ACTION_UP, x, bounds.centerY());
    }

    private void touch(long start, int action, float x, float y) {
        MotionEvent event = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, x, y, 0);
        event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        try {
            // WindowManager takes ownership of the gesture after startDragAndDrop().
            // UiAutomation can finish that gesture on the framework drag surface.
            assertTrue(automation.injectInputEvent(event, true));
        } finally {
            event.recycle();
        }
    }

    private void click(String label) {
        assertTrue("Click " + label, await(label).performAction(ACTION_CLICK));
    }

    private static Predicate<AccessibilityNodeInfo> named(String label) {
        return n -> label.equals(String.valueOf(n.getText())) ||
                label.equals(String.valueOf(n.getContentDescription()));
    }

    private AccessibilityNodeInfo await(String label) {
        return await(label, named(label));
    }

    private AccessibilityNodeInfo await(String description, Predicate<AccessibilityNodeInfo> match) {
        long deadline = SystemClock.uptimeMillis() + 7000;
        do {
            AccessibilityNodeInfo result = find(automation.getRootInActiveWindow(), match);
            if (result != null) return result;
            SystemClock.sleep(50);
        } while (SystemClock.uptimeMillis() < deadline);
        throw new AssertionError("Missing accessibility node for " + description);
    }

    private static AccessibilityNodeInfo find(AccessibilityNodeInfo node, Predicate<AccessibilityNodeInfo> match) {
        if (node == null) return null;
        if (match.test(node)) return node;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo result = find(node.getChild(i), match);
            if (result != null) return result;
        }
        return null;
    }
}
