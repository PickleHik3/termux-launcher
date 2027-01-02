package com.termux.app.controlbar.dock.edit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockButton;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockLayoutKind;
import com.termux.app.controlbar.dock.model.DockRow;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

/** Which widgets the editor's list may still offer: greyed only where another copy cannot go in. */
public class DockPlacesTest {

    private static DockRow row(DockRow.Show show, DockBlock... blocks) {
        DockItem[] items = new DockItem[blocks.length];
        for (int i = 0; i < blocks.length; i++) items[i] = DockItem.block(blocks[i], i * 630, 630);
        return DockRow.of(show, true, Arrays.asList(items));
    }

    private static DockLayouts home(DockRow... rows) {
        return DockLayouts.linked(DockLayout.of(Arrays.asList(rows)),
            DockLayout.of(Collections.singletonList(row(DockRow.Show.ALWAYS))));
    }

    private static boolean open(DockLayouts layouts, DockBlock block) {
        return DockPlaces.open(layouts, DockLayoutKind.HOME, block);
    }

    @Test
    public void aWidgetThatShowsAlwaysGoesInOnceAndEachLayoutCountsItsOwn() {
        DockLayouts always = home(row(DockRow.Show.ALWAYS, DockBlock.CLOCK));
        assertFalse(open(always, DockBlock.CLOCK));
        assertTrue(open(always, DockBlock.BATTERY));
        assertTrue("the Terminal Dock has none", DockPlaces.open(always, DockLayoutKind.TERMINAL, DockBlock.CLOCK));
        assertFalse("the top bar shows whichever keyboard",
            open(home(row(DockRow.Show.TOP, DockBlock.CLOCK), row(DockRow.Show.ALWAYS)), DockBlock.CLOCK));
    }

    @Test
    public void oneThatHidesWithAKeyboardStateMayStandInTheOther() {
        assertTrue(open(home(row(DockRow.Show.KEYBOARD_DOWN, DockBlock.CLOCK)), DockBlock.CLOCK));
        assertTrue(open(home(row(DockRow.Show.TYPING, DockBlock.CLOCK)), DockBlock.CLOCK));
        assertFalse("in both states already", open(home(row(DockRow.Show.KEYBOARD_DOWN, DockBlock.CLOCK),
            row(DockRow.Show.TYPING, DockBlock.CLOCK)), DockBlock.CLOCK));
        assertEquals("a row made for it shows when the first does not",
            Collections.singletonList(DockRow.Show.TYPING), DockPlaces.rowShows(
                home(row(DockRow.Show.KEYBOARD_DOWN, DockBlock.CLOCK)).of(DockLayoutKind.HOME), DockBlock.CLOCK, false));
    }

    @Test
    public void withNoRowOfTheOtherStateAndNoRoomForOneItIsClosed() {
        DockRow always = row(DockRow.Show.ALWAYS);
        assertFalse(open(home(row(DockRow.Show.KEYBOARD_DOWN, DockBlock.CLOCK), always, always, always), DockBlock.CLOCK));
        DockLayouts still = home(row(DockRow.Show.KEYBOARD_DOWN, DockBlock.CLOCK));
        still = still.with(DockLayoutKind.HOME, still.of(DockLayoutKind.HOME).withSteady(true));
        assertFalse("a Dock that stands still shows no typing row", open(still, DockBlock.CLOCK));
    }

    @Test
    public void theLettersStandOncePerDock() {
        assertTrue(open(home(row(DockRow.Show.ALWAYS)), DockBlock.AZ));
        assertFalse(open(home(row(DockRow.Show.KEYBOARD_DOWN, DockBlock.AZ)), DockBlock.AZ));
    }

    /** A button repeats as often as wanted; one on the top row stands only there, so it is closed. */
    @Test
    public void aButtonIsClosedOnlyWhileItStandsOnTheTopRow() {
        DockButton esc = DockButton.of(
            DockAct.key("esc"));
        DockItem item = DockItem.button(esc, 0, 210);
        assertTrue(DockPlaces.open(home(DockRow.of(DockRow.Show.ALWAYS, false, Collections.singletonList(item))),
            DockLayoutKind.HOME, esc));
        DockLayouts onTop = home(row(DockRow.Show.ALWAYS), DockRow.of(DockRow.Show.TOP, false, Collections.singletonList(item)));
        assertFalse(DockPlaces.open(onTop, DockLayoutKind.HOME, esc));
        assertTrue("each layout counts its own", DockPlaces.open(onTop, DockLayoutKind.TERMINAL, esc));
    }

    /** The list offers the frequent apps once: as the last page of the apps they are on the Dock too. */
    @Test
    public void theFrequentAppsAsAPageOfTheAppsArePlaced() {
        DockItem apps = DockItem.block(DockBlock.PINNED_APPS, 0, 1260);
        DockRow plain = DockRow.of(DockRow.Show.ALWAYS, true, Collections.singletonList(apps));
        DockRow paged = DockRow.of(DockRow.Show.ALWAYS, true, Collections.singletonList(apps.withFrequentPage(true)));
        assertTrue(open(home(plain), DockBlock.FREQUENT_APPS));
        assertFalse(open(home(paged), DockBlock.FREQUENT_APPS));
    }
}
