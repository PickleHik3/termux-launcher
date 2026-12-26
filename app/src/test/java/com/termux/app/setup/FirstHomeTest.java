package com.termux.app.setup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.termux.app.launcher.widget.WidgetCellRect;
import com.termux.app.launcher.widget.builtin.BuiltinWidgetKind;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.List;

/** What a new install's first Home page starts with. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = android.os.Build.VERSION_CODES.P, application = android.app.Application.class)
public class FirstHomeTest {

    @Test
    public void theDateStandsBesideTheWeatherOrAClock() {
        for (boolean weather : new boolean[] {true, false}) {
            List<FirstHome.Card> cards = FirstHome.cards(4, 5, weather, null);
            assertEquals(2, cards.size());
            assertEquals(BuiltinWidgetKind.CALENDAR, cards.get(0).kind);
            assertEquals(new WidgetCellRect(0, 0, 2, 2), cards.get(0).cell);
            assertEquals("weather that cannot know the place says nothing",
                weather ? BuiltinWidgetKind.WEATHER : BuiltinWidgetKind.CLOCK, cards.get(1).kind);
            assertEquals(new WidgetCellRect(2, 0, 4, 2), cards.get(1).cell);
        }
    }

    @Test
    public void aWiderGridKeepsTheCardsTogether() {
        assertEquals("the odd column goes to the second", new WidgetCellRect(2, 0, 5, 2),
            FirstHome.cards(5, 6, false, null).get(1).cell);
        assertEquals("a tablet's cards keep their size", new WidgetCellRect(2, 0, 4, 2),
            FirstHome.cards(8, 5, false, null).get(1).cell);
    }

    @Test
    public void aGridTooNarrowForTwoCardsStartsEmpty() {
        assertTrue(FirstHome.cards(3, 5, true, null).isEmpty());
        assertTrue(FirstHome.cards(4, 1, true, null).isEmpty());
    }
}
