package com.termux.app.place;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;

import com.termux.app.page.PageKind;
import com.termux.app.wall.WallPages;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The keyboard while Home turns from one of its pages to another. */
public class HomePagesKeyboardTest {

    private static final int UP = PlaceKeyboard.PAGE_UP;
    private static final int DOWN = PlaceKeyboard.PAGE_DOWN;

    private static final class Home implements HomePagesKeyboard.Host {
        float shift;
        boolean settling;
        boolean wallSlides;
        int index;
        final WallPages pages = WallPages.EMPTY.add(PageKind.HOME, WallPages.END, null).pages
            .add(PageKind.HOME, WallPages.END, null).pages
            .add(PageKind.HOME, WallPages.END, null).pages;
        final Map<Integer, Integer> keyboards = new HashMap<>();
        final List<String> did = new ArrayList<>();

        void keyboards(int... perPage) {
            for (int i = 0; i < perPage.length; i++)
                keyboards.put(pages.homePageIdsForRepository().get(i), perPage[i]);
        }

        @Override public float shift() { return shift; }
        @Override public boolean settling() { return settling; }
        @Override public int pageIndex() { return index; }
        @NonNull @Override public WallPages pages() { return pages; }
        @Override public int revision() { return 1; }
        @Override public int keyboardOf(int pageId) { return keyboards.get(pageId); }
        @Override public boolean wallSlides() { return wallSlides; }
        @Override public void ride(int leaving, int arriving, float progress, int direction) {
            did.add((leaving == UP ? "up" : "down") + ">" + (arriving == UP ? "up" : "down") + " "
                + progress + (direction == KeyboardRide.LEAVES_LEFT ? " left" : " right"));
        }
        @Override public void endRide() { did.add("end"); }
        @Override public void atRest() { did.add("rest"); }
    }

    private final Home home = new Home();
    private final HomePagesKeyboard keyboard = new HomePagesKeyboard(home);

    private void shift(float shift) {
        home.shift = shift;
        keyboard.onShifted();
    }

    @Test
    public void theKeyboardRidesOutWithThePageThatHasItUp() {
        home.keyboards(UP, DOWN, DOWN);
        shift(-0.25f);
        shift(-0.5f);
        assertEquals(Arrays.asList("up>down 0.25 left", "up>down 0.5 left"), home.did);
        home.did.clear();

        // Let go: nothing is written until the page rests, and then once.
        home.settling = true;
        shift(0f);
        assertTrue(home.did.isEmpty());
        home.settling = false;
        home.index = 1;
        shift(0f);
        shift(0f);
        assertEquals(Arrays.asList("end", "rest"), home.did);
    }

    /** Reversed through the start, the page on the other side answers for its own keyboard. */
    @Test
    public void aSwipeTurnedBackPastTheStartMeetsTheOtherNeighbour() {
        home.index = 1;
        home.keyboards(UP, DOWN, DOWN);
        shift(-0.2f);
        assertTrue("both have it down: it stays", home.did.isEmpty());
        shift(0.2f);
        assertEquals(Arrays.asList("down>up 0.2 right"), home.did);
        shift(-0.1f);
        assertEquals("end", home.did.get(1));
    }

    /** A page with no keyboard of its own, or no page at all, leaves it where it is. */
    @Test
    public void aPageThatKeepsNoneMovesNothing() {
        home.keyboards(UP, PlaceKeyboard.PAGE_REST, DOWN);
        shift(-0.4f);
        shift(0.4f);
        assertTrue(home.did.isEmpty());
        shift(0f);
        assertEquals(Arrays.asList("rest"), home.did);
    }

    @Test
    public void theWallMovesTheKeyboardWhileItSlidesItself() {
        home.keyboards(UP, DOWN, DOWN);
        home.wallSlides = true;
        shift(-0.4f);
        assertTrue(home.did.isEmpty());
    }
}
