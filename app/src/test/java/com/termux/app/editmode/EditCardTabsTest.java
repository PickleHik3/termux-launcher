package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.view.ViewCompat;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** The one tab row: groups switch in place, the card scrolls to its top, the tab says it is selected. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class EditCardTabsTest {

    private Context context;
    private View[] groups;
    private int told = -1;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        context.setTheme(com.google.android.material.R.style.Theme_MaterialComponents_DayNight);
        groups = new View[] {new View(context), new View(context), new View(context)};
    }

    private EditCardTabs tabs(int selected) {
        return EditCardTabs.build(context, new CharSequence[] {"One", "Two", "Three"}, groups, selected,
            index -> told = index);
    }

    private TextView chip(EditCardTabs tabs, int index) {
        return (TextView) ((LinearLayout) tabs.row()).getChildAt(index);
    }

    @Test public void theSelectedTabsGroupShowsAndTheOthersGo() {
        EditCardTabs tabs = tabs(1);
        assertEquals(View.GONE, groups[0].getVisibility());
        assertEquals(View.VISIBLE, groups[1].getVisibility());
        assertEquals(View.GONE, groups[2].getVisibility());
        assertEquals(1, tabs.selected());
        assertEquals(3, tabs.count());
    }

    @Test public void aTapSwitchesInPlaceAndTellsTheOwner() {
        EditCardTabs tabs = tabs(0);
        chip(tabs, 2).performClick();
        assertEquals(2, told);
        assertEquals(2, tabs.selected());
        assertEquals(View.VISIBLE, groups[2].getVisibility());
        assertEquals(View.GONE, groups[0].getVisibility());
        // The same tab again says nothing.
        told = -1;
        chip(tabs, 2).performClick();
        assertEquals(-1, told);
    }

    @Test public void aRestoreSwitchesWithoutTellingAndStaysInRange() {
        EditCardTabs tabs = tabs(0);
        tabs.select(2);
        assertEquals(-1, told);
        assertEquals(View.VISIBLE, groups[2].getVisibility());
        tabs.select(9);
        assertEquals("held to the last tab", 2, tabs.selected());
    }

    @Test public void theChosenTabIsRingedAndSaysSelected() {
        EditCardTabs tabs = tabs(0);
        assertTrue(chip(tabs, 0).isSelected());
        assertEquals(context.getString(com.termux.R.string.edit_mode_tab_selected),
            String.valueOf(ViewCompat.getStateDescription(chip(tabs, 0))));
        chip(tabs, 1).performClick();
        assertTrue(chip(tabs, 1).isSelected());
        assertEquals(false, chip(tabs, 0).isSelected());
        assertEquals("null", String.valueOf(ViewCompat.getStateDescription(chip(tabs, 0))));
    }

    @Test public void aTapScrollsTheCardToItsTop() {
        ScrollView scroll = new ScrollView(context);
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(card);
        EditCardTabs tabs = tabs(0);
        EditCardTabs.addTo(card, 0, tabs, 0);
        for (View group : groups) card.addView(group);
        scroll.layout(0, 0, 100, 50);
        scroll.scrollTo(0, 30);
        chip(tabs, 1).performClick();
        assertEquals(0, scroll.getScrollY());
    }

    @Test(expected = IllegalArgumentException.class)
    public void oneGroupPerTab() {
        EditCardTabs.build(context, new CharSequence[] {"One", "Two"}, groups, 0, null);
    }
}
