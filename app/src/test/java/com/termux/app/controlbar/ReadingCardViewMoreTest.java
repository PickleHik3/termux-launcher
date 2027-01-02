package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.dock.model.ReadingKind;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/** The status popover's More page: when it opens, what keeps it, and that the list is asked for only then. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class ReadingCardViewMoreTest {

    private final List<Boolean> told = new ArrayList<>();
    private boolean needsLocation;
    private int asks;

    private ReadingCardView card() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        ReadingCardView card = new ReadingCardView(activity, new ReadingCardView.Listener() {
            @Override public void onDismiss() { }

            @Override public void onProcesses(boolean open) {
                told.add(open);
            }

            @Override public boolean weatherNeedsLocation() {
                return needsLocation;
            }

            @Override public void onAllowLocation() {
                asks++;
            }
        });
        FrameLayout root = new FrameLayout(activity);
        root.addView(card, new FrameLayout.LayoutParams(1080, 2000));
        activity.setContentView(root, new ViewGroup.LayoutParams(1080, 2000));
        card.bind(new ReadingDetails(), false);
        return card;
    }

    private static void tab(@NonNull ReadingCardView card, int index) {
        assertTrue(card.tabAt(index).performClick());
    }

    @Test public void moreAsksForTheListAndKeepsItAcrossCpuAndMemory() {
        ReadingCardView card = card();
        tab(card, 0);
        card.openMore();
        assertTrue(card.isMoreOpen());
        assertEquals(List.of(true), told);
        tab(card, 1);
        assertTrue("Memory keeps More open", card.isMoreOpen());
        assertEquals(List.of(true), told);
        tab(card, 2);
        assertFalse("Battery has no list", card.isMoreOpen());
        assertEquals(List.of(true, false), told);
    }

    @Test public void tabsWithoutAListHaveNoMore() {
        ReadingCardView card = card();
        tab(card, 3);
        card.openMore();
        assertFalse(card.isMoreOpen());
        assertTrue(told.isEmpty());
    }

    /** Android asks for the location only from the button under what it is for, until it is allowed. */
    @Test public void theWeatherTabOffersTheLocationUntilItIsAllowed() {
        needsLocation = true;
        ReadingCardView card = card();
        tab(card, 3);
        assertEquals(0, asks);
        android.view.View allow = withText(card, com.termux.R.string.weather_card_allow_location);
        assertTrue(allow.isShown());
        allow.performClick();
        assertEquals(1, asks);
        needsLocation = false;
        card.bind(new ReadingDetails(), false);
        assertFalse(allow.isShown());
    }

    private static android.view.View withText(@NonNull ReadingCardView card, int text) {
        ArrayList<android.view.View> found = new ArrayList<>();
        card.findViewsWithText(found, card.getContext().getString(text),
            android.view.View.FIND_VIEWS_WITH_TEXT);
        assertEquals(1, found.size());
        return found.get(0);
    }

    @Test public void closingStopsTheList() {
        ReadingCardView card = card();
        tab(card, 1);
        card.openMore();
        card.close();
        assertEquals(List.of(true, false), told);
    }

    /**
     * Opened again while it closes, it stays open: under the glass each opening dresses a new
     * card, and the old card's close ending must not take the reopened popover away.
     */
    @Test public void reopenedWhileClosingItStaysOpen() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        root.setId(com.termux.R.id.window_layers_root);
        FrameLayout sheets = new FrameLayout(activity);
        sheets.setId(com.termux.R.id.window_layer_sheets);
        root.addView(sheets, new FrameLayout.LayoutParams(1080, 2000));
        android.view.View bar = new android.view.View(activity);
        root.addView(bar, new FrameLayout.LayoutParams(1080, 120));
        activity.setContentView(root, new ViewGroup.LayoutParams(1080, 2000));
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        ReadingCardView card = new ReadingCardView(activity, new ReadingCardView.Listener() {
            @Override public void onDismiss() { }
        });
        card.bind(new ReadingDetails(), false);
        android.graphics.Rect cell = new android.graphics.Rect(400, 0, 600, 120);

        assertTrue(card.show(bar, cell, ReadingKind.BATTERY));
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        card.close();
        assertTrue(card.show(bar, cell, ReadingKind.BATTERY));
        org.robolectric.shadows.ShadowLooper.shadowMainLooper().idleFor(java.time.Duration.ofMillis(
            StatusPopoverPlacement.CLOSE_MS + StatusPopoverPlacement.OPEN_MS + 100));

        assertTrue("still open", card.isOpen());
        assertEquals("still in the sheets layer", sheets, card.getParent());
    }
}
