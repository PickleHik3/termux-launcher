package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;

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

    private ReadingCardView card() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        ReadingCardView card = new ReadingCardView(activity, new ReadingCardView.Listener() {
            @Override public void onDismiss() { }

            @Override public void onProcesses(boolean open) {
                told.add(open);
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

    @Test public void closingStopsTheList() {
        ReadingCardView card = card();
        tab(card, 1);
        card.openMore();
        card.close();
        assertEquals(List.of(true, false), told);
    }
}
