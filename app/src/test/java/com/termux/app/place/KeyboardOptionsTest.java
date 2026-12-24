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

/** Turning the keyboard off from its own menu, on the page the menu was opened over. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class KeyboardOptionsTest {

    private static final PlaceOrientation P = PlaceOrientation.PORTRAIT;

    private PlaceLayoutStore store;

    @Before
    public void setUp() {
        Application app = RuntimeEnvironment.getApplication();
        SharedPreferences prefs = app.getSharedPreferences("keyboard-options-test", Context.MODE_PRIVATE);
        prefs.edit().clear().commit();
        store = new PlaceLayoutStore(new TermuxAppSharedPreferences(app, prefs, null));
    }

    private KeyboardOptions on(PageKind page) {
        return new KeyboardOptions(store, page, P);
    }

    @Test
    public void theKeyboardGoesOffWhereItsMenuWasOpened() {
        store.setHomeKeyboardAlwaysOn(true);
        store.setKeyboardShown(true);

        on(PageKind.HOME).turnOff();
        assertFalse("Home's always-on switch", store.isHomeKeyboardAlwaysOn());
        assertTrue("a Workspace keeps its own", store.isKeyboardShown());

        store.setHomeKeyboardAlwaysOn(true);
        on(PageKind.TERMINAL).turnOff();
        assertFalse("every window's switch", store.isKeyboardShown());
        assertTrue("and Home keeps its own", store.isHomeKeyboardAlwaysOn());
    }
}
