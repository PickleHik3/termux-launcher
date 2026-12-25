package com.termux.app.launcher.popup;

import android.app.Activity;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/** A confirm card: over what it is about, as big as itself, and its answers. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "w411dp-h891dp")
public class ConfirmCardTest {

    private static final Rect SCREEN = new Rect(0, 100, 1080, 2300);

    @Test public void itStandsCentredOverTheWindowItIsAbout() {
        Rect window = new Rect(100, 400, 900, 1200);
        assertArrayEquals(new int[] {500 - 300, 800 - 100},
            ConfirmCard.place(600, 200, window, SCREEN, 40));
    }

    @Test public void withNothingGivenItStandsInTheScreensMiddle() {
        assertArrayEquals(new int[] {540 - 300, 1200 - 100},
            ConfirmCard.place(600, 200, null, SCREEN, 40));
    }

    @Test public void aWindowAtTheEdgeKeepsTheCardOnScreen() {
        Rect window = new Rect(-400, 0, 200, 300);
        assertArrayEquals(new int[] {40, 140}, ConfirmCard.place(600, 200, window, SCREEN, 40));
    }

    /** The question is a card, not a plane over the whole screen (the developer, 2026-12-17). */
    @Test public void theCardIsAsBigAsItselfAndCloseRunsOnce() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        activity.setContentView(root);
        ConfirmCard card = new ConfirmCard(root);
        int[] closed = {0};

        card.show("Close top?", "Something is still running in this window.", "Cancel", () -> { }, "Close",
            null, () -> closed[0]++);

        PopupWindow popup = card.popup();
        assertNotNull(popup);
        assertTrue(popup.isShowing());
        int screen = activity.getResources().getDisplayMetrics().widthPixels;
        assertTrue("narrower than the screen", popup.getWidth() < screen);
        assertTrue("shorter than the screen", popup.getHeight() > 0
            && popup.getHeight() < activity.getResources().getDisplayMetrics().heightPixels / 2);
        View content = popup.getContentView();
        assertNotNull(find(content, "Something is still running in this window."));
        assertEquals("nothing closes before the answer", 0, closed[0]);

        find(content, "Close").performClick();
        assertEquals(1, closed[0]);
        assertFalse("the card goes with the answer", card.isShowing());
    }

    @Test public void cancelClosesNothing() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        activity.setContentView(root);
        ConfirmCard card = new ConfirmCard(root);
        int[] closed = {0};
        card.show("Close top?", "Running.", "Cancel", () -> { }, "Close", null, () -> closed[0]++);

        find(card.popup().getContentView(), "Cancel").performClick();

        assertEquals(0, closed[0]);
        assertFalse(card.isShowing());
    }

    /**
     * The phone's keyboard rising while the card is up lifts it above the keys; the keyboard
     * going takes it back over its window (the developer, 2026-12-17).
     */
    @Test public void theCardRidesAboveTheKeyboardAndBackWhenItGoes() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        root.setId(com.termux.R.id.window_layers_root);
        FrameLayout sheets = new FrameLayout(activity);
        sheets.setId(com.termux.R.id.window_layer_sheets);
        View owner = new View(activity);
        sheets.addView(owner, new FrameLayout.LayoutParams(100, 100));
        root.addView(sheets, new FrameLayout.LayoutParams(720, 1280));
        activity.setContentView(root, new ViewGroup.LayoutParams(720, 1280));
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        int[] at = new int[2];
        sheets.getLocationInWindow(at);
        // A window low on the screen, as a pane above the Dock is.
        Rect window = new Rect(at[0] + 60, at[1] + 800, at[0] + 660, at[1] + 1200);
        ConfirmCard card = new ConfirmCard(owner);
        card.show("Close top?", "Running.", "Cancel", () -> { }, "Close", window, () -> { });
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        LayerPopupWindow popup = (LayerPopupWindow) card.popup();
        View slot = popup.slotForTest();
        float restingTop = slot.getTranslationY();
        int height = popup.getHeight();
        assertEquals("over its window", window.centerY() - at[1], restingTop + height / 2f, 1f);

        LayerPopups popups = LayerPopups.of(owner);
        popups.onImeMoved(700, 1280);
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        float imeTopInSheets = (1280 - 700) - at[1];
        assertTrue("above the keys", slot.getTranslationY() + height <= imeTopInSheets);

        popups.onImeMoved(0, 1280);
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertEquals("back over its window", restingTop, slot.getTranslationY(), 0.5f);
    }

    @NonNull
    private static View find(@NonNull View view, @NonNull String text) {
        View found = findOrNull(view, text);
        assertNotNull(text, found);
        return found;
    }

    @Nullable
    private static View findOrNull(@NonNull View view, @NonNull String text) {
        if (view instanceof TextView && text.contentEquals(((TextView) view).getText())) return view;
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            View found = findOrNull(group.getChildAt(i), text);
            if (found != null) return found;
        }
        return null;
    }
}
