package com.termux.app.setup;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.content.Context;
import android.view.View;
import android.view.WindowInsets;
import android.widget.FrameLayout;

import androidx.core.graphics.Insets;
import androidx.core.view.WindowInsetsCompat;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** With three-button navigation the system's buttons stood on the notice cards' own (2026-12-27). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class NoticeSheetInsetsTest {

    /** A layer as the shell leaves it: the window has insets, and none of them are dispatched here. */
    private static final class Layer extends FrameLayout {
        private WindowInsets window;

        Layer(Context context) { super(context); }

        void covered(int type, Insets insets) {
            window = new WindowInsetsCompat.Builder().setInsets(type, insets).build().toWindowInsets();
        }

        @Override public WindowInsets getRootWindowInsets() { return window; }
        @Override public WindowInsets dispatchApplyWindowInsets(WindowInsets insets) { return insets; }
    }

    @Test public void theSheetStandsClearOfTheSystemFromItsFirstFrameAndAfterATurn() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        Layer layer = new Layer(activity);
        activity.setContentView(layer);
        FrameLayout scrim = new FrameLayout(activity);
        View sheet = new View(activity);
        scrim.addView(sheet);

        layer.covered(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, 48));
        SetupUi.showSheet(layer, scrim, sheet, 20, 16);
        assertEquals(16 + 48, sheet.getPaddingBottom());

        layer.covered(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 48, 0));
        layer.getViewTreeObserver().dispatchOnGlobalLayout();
        assertEquals("the bar went to the side", 20 + 48, sheet.getPaddingRight());
        assertEquals(16, sheet.getPaddingBottom());

        layer.covered(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, 700));
        layer.getViewTreeObserver().dispatchOnGlobalLayout();
        assertEquals("the system keyboard came up", 16 + 700, sheet.getPaddingBottom());
    }
}
