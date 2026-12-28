package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.graphics.RectF;

import androidx.annotation.NonNull;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.Arrays;
import java.util.List;

/** The apps on their way while the widget beside them comes or goes: every icon travels, none jumps. */
@RunWith(RobolectricTestRunner.class)
public class DeckMoveTest {

    private static final List<String> FIVE = Arrays.asList("a", "b", "c", "d", "e");

    private final DeckMove mMove = new DeckMove();
    private final float[] mAt = new float[5];

    @NonNull
    private static AppDeckLayout.Geometry deck(float width, int apps) {
        AppDeckLayout.Geometry g = new AppDeckLayout.Geometry();
        g.place(0f, width, 0f, 72f, 48f, 6f, 0, apps, 1f);
        return g;
    }

    private float across(@NonNull AppDeckLayout.Geometry deck, int app) {
        mMove.icon(deck, 0f, app, mAt);
        return mAt[0];
    }

    @Test public void eachIconGoesFromItsOldPlaceToItsNewOne() {
        AppDeckLayout.Geometry wide = deck(360f, 5);
        AppDeckLayout.Geometry narrow = deck(220f, 5);
        assertEquals("one page, then two", 1, wide.pages);
        assertEquals(2, narrow.pages);
        float[] old = new float[5];
        for (int i = 0; i < 5; i++) old[i] = across(wide, i);
        mMove.take(wide, 0f, FIVE, 1f);
        mMove.begin(FIVE);
        for (int i = 0; i < 5; i++) assertEquals("app " + i + " sets out where it stood", old[i], across(narrow, i), 0.01f);
        mMove.at(0.5f);
        float halfway = across(narrow, 1);
        mMove.at(1f);
        float there = across(narrow, 1);
        assertEquals(narrow.slotLeft(1) + narrow.targetPx / 2f, there, 0.01f);
        assertEquals((old[1] + there) / 2f, halfway, 0.01f);
        assertTrue("the app of the next page leaves past the edge", across(narrow, 4) > narrow.deckRight);
        assertEquals("the plane is there with them", narrow.deckRight, plane(narrow).right, 0.01f);
    }

    /** Music that stops while the player still opens its room: the icons turn round where they are. */
    @Test public void aMoveTurnedBackSetsOutFromWhereItIs() {
        AppDeckLayout.Geometry wide = deck(360f, 5);
        AppDeckLayout.Geometry narrow = deck(220f, 5);
        mMove.take(wide, 0f, FIVE, 1f);
        mMove.begin(FIVE);
        mMove.at(0.3f);
        float where = across(narrow, 3);
        float edge = plane(narrow).right;
        mMove.take(narrow, 0f, FIVE, 1f);
        mMove.begin(FIVE);
        assertEquals(where, across(wide, 3), 0.01f);
        assertEquals(edge, plane(wide).right, 0.01f);
    }

    /** The Frequent apps show as many as fit: one that no longer does leaves at the edge, its neighbours keep their icons. */
    @Test public void anAppThatNoLongerFitsLeavesPastTheEdge() {
        AppDeckLayout.Geometry wide = deck(360f, 5);
        AppDeckLayout.Geometry narrow = deck(220f, 3);
        float stood = across(wide, 4);
        mMove.take(wide, 0f, FIVE, 1f);
        mMove.begin(FIVE.subList(0, 3));
        assertEquals(2, mMove.gone());
        RectF cell = new RectF();
        assertEquals("it sets out where it stood", 0f, mMove.gone(narrow, 0f, 1, cell), 0.01f);
        assertEquals(stood, cell.centerX(), 0.01f);
        mMove.at(1f);
        assertTrue(stood + mMove.gone(narrow, 0f, 1, cell) > narrow.deckRight);
        assertEquals(0f, mMove.goneShown(), 0f);
    }

    /** One page has no page line: it fades in as the second page opens, and out as it closes. */
    @Test public void thePageLineComesWithTheSecondPage() {
        AppDeckLayout.Geometry wide = deck(360f, 5);
        AppDeckLayout.Geometry narrow = deck(220f, 5);
        mMove.take(wide, 0f, FIVE, 1f);
        mMove.begin(FIVE);
        assertEquals(2, mMove.pageLine(narrow, 0f, mAt));
        assertEquals(0f, mAt[3], 0f);
        mMove.end();
        assertEquals(2, mMove.pageLine(narrow, 0f, mAt));
        assertEquals(1f, mAt[3], 0f);
        assertEquals(narrow.pageLineLeft(), mAt[0], 0.01f);
        assertEquals(narrow.pageStretch(), mAt[1], 0.01f);
        assertEquals(narrow.litLeft(0f), mAt[2], 0.01f);
        assertEquals(0, mMove.pageLine(wide, 0f, mAt));
    }

    @NonNull
    private RectF plane(@NonNull AppDeckLayout.Geometry deck) {
        RectF plane = new RectF();
        mMove.plane(deck, plane);
        return plane;
    }
}
