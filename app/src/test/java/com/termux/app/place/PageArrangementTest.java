package com.termux.app.place;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import com.termux.app.page.PageKind;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

/** Putting the keyboard or a bar away from its own menu, on the page the menu was opened over. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class PageArrangementTest {

    private static final PlaceOrientation P = PlaceOrientation.PORTRAIT;

    private PlaceLayoutStore store;

    @Before
    public void setUp() {
        Application app = RuntimeEnvironment.getApplication();
        SharedPreferences prefs = app.getSharedPreferences("page-arrangement-test", Context.MODE_PRIVATE);
        prefs.edit().clear().commit();
        store = new PlaceLayoutStore(new TermuxAppSharedPreferences(app, prefs, null));
    }

    private PageArrangement on(PageKind page) {
        return new PageArrangement(store, page, P);
    }

    @Test
    public void aBarPutAwayKeepsTheEdgeAndPlaceItComesBackTo() {
        Slot before = homeSlot(Element.AZ);
        assertFalse(before.hidden);

        on(PageKind.HOME).hide(Element.AZ);

        Slot after = homeSlot(Element.AZ);
        assertTrue(after.hidden);
        assertEquals("only shown or not changed", before, after.withHidden(false));
        assertFalse("the bar beside it stays", homeSlot(Element.APPS).hidden);
    }

    private Slot homeSlot(Element bar) {
        return store.resolve(P, PageKind.HOME).slot(bar);
    }

    @Test
    public void theKeyboardGoesOffWhereItsMenuWasOpened() {
        store.setHomeKeyboardAlwaysOn(true);
        store.setKeyboardShown(true);

        on(PageKind.HOME).hideKeyboard();
        assertFalse("Home's always-on switch", store.isHomeKeyboardAlwaysOn());
        assertTrue("a Workspace keeps its own", store.isKeyboardShown());

        store.setHomeKeyboardAlwaysOn(true);
        on(PageKind.TERMINAL).hideKeyboard();
        assertFalse("every window's switch", store.isKeyboardShown());
        assertTrue("and Home keeps its own", store.isHomeKeyboardAlwaysOn());
    }
}
