package com.termux.app.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;

import androidx.test.core.app.ApplicationProvider;

import com.termux.app.settings.ScreenRefresh.Part;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;
import com.termux.shared.termux.settings.registry.SettingDeclaration;
import com.termux.shared.termux.settings.registry.SettingDeclarations;
import com.termux.shared.termux.settings.registry.SettingRefresh;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;

/** A stored setting reaches every part of the screen that shows it, once, whoever wrote it. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class ScreenRefreshTest {
    private final SharedPreferences store = ApplicationProvider.getApplicationContext().getSharedPreferences("screen", Context.MODE_PRIVATE);
    private final ArrayDeque<Runnable> later = new ArrayDeque<>();
    private final List<Part> refreshed = new ArrayList<>();
    private ScreenRefresh screen;

    @Before
    public void setUp() {
        screen = new ScreenRefresh(store, later::add, refreshed::add);
    }

    private List<Part> ran() {
        while (!later.isEmpty()) later.remove().run();
        List<Part> all = new ArrayList<>(refreshed);
        refreshed.clear();
        return all;
    }

    @Test
    public void whatIsWrittenTogetherRefreshesEachPartOnceAndTheCardLast() {
        store.edit().putInt(TERMUX_APP.KEY_TRMX_BAR_APP_GAP, 7).putInt(TERMUX_APP.KEY_TRMX_WINDOWS_GAP, 3)
            .putInt(TERMUX_APP.KEY_TRMX_BAR_APP_ICON_SIZE, 80).putString(TERMUX_APP.KEY_TRMX_BAR_RAIL_SIDE, "left").commit();
        assertEquals("nothing in the middle of a write", Collections.emptyList(), refreshed);
        assertEquals(1, later.size());
        assertEquals(Arrays.asList(Part.PANES, Part.DOCK_PLACE, Part.DOCK_ITEMS, Part.EDIT_CARD), ran());
        store.edit().putBoolean(TERMUX_APP.KEY_TRMX_DOCK_HINTS, true).commit();
        assertEquals("and the next write anew", Arrays.asList(Part.DOCK_ITEMS, Part.EDIT_CARD), ran());
    }

    @Test
    public void aWriteDuringARefreshIsRefreshedAfterIt() {
        screen.close();
        screen = new ScreenRefresh(store, later::add, part -> {
            refreshed.add(part);
            if (part == Part.DOCK_FACES) store.edit().putBoolean(TERMUX_APP.KEY_TRMX_DOCK_NAMES, true).commit();
        });
        store.edit().putString(TERMUX_APP.KEY_TRMX_DOCK_CLOCK_FACE, "x").commit();
        assertEquals(Arrays.asList(Part.DOCK_FACES, Part.EDIT_CARD, Part.DOCK_ITEMS, Part.EDIT_CARD), ran());
    }

    @Test
    public void howFarWordsStandOutIsReadAgainBeforeEditModeShowsIt() {
        store.edit().putString(TERMUX_APP.KEY_TERMINAL_CONTRAST_LEVEL, "harder")
            .putBoolean(TERMUX_APP.KEY_ADAPTIVE_LEGIBILITY, true).commit();
        assertEquals(Arrays.asList(Part.READING, Part.EDIT_CARD), ran());
    }

    @Test
    public void whatNoPartShowsRefreshesOnlyEditModesCard() {
        store.edit().putInt("app_launcher_something_else", 1).commit();
        assertEquals(Collections.singletonList(Part.EDIT_CARD), ran());
        screen.close();
        store.edit().putInt(TERMUX_APP.KEY_TRMX_BAR_APP_GAP, 9).commit();
        assertEquals(Collections.emptyList(), ran());
    }

    /**
     * One way each: what a part of the screen shows is not refreshed by the applier too. The wallpaper's colours have the
     * styling reload for all but edit mode's own drawing. So have the Margin and the windows' corners, which
     * the keyboard, the sheets and Home's floats wear as well: no part here dresses those.
     */
    @Test
    public void aSettingIsRefreshedOneWay() {
        List<SettingDeclaration> reloaded = Arrays.asList(SettingDeclarations.WINDOWS_CORNERS, SettingDeclarations.WINDOWS_GAP,
            SettingDeclarations.BAR_MARGIN);
        List<String> twice = new ArrayList<>();
        for (SettingDeclaration each : SettingDeclarations.ALL) {
            if (each.store != SettingDeclaration.Store.APP_PREFERENCES || each.refresh == SettingRefresh.LISTENER) continue;
            EnumSet<Part> parts = ScreenRefresh.of(each.key);
            parts.remove(Part.EDIT_COLOURS);
            if (!parts.isEmpty() && !reloaded.contains(each)) twice.add(each.id + " is reloaded as " + each.refresh + ", and " + parts + " listens for it");
        }
        assertTrue(String.join("\n", twice), twice.isEmpty());
    }

    /** Nothing on screen shows these, so no part here may list one: it would be a setting that needs a refresh after all. */
    @Test
    public void aSettingNoScreenShowsHasNoPart() {
        List<String> shown = new ArrayList<>();
        for (SettingDeclaration each : SettingDeclarations.ALL)
            if (each.refresh == SettingRefresh.NONE && !ScreenRefresh.of(each.key).isEmpty()) shown.add(each.id);
        assertEquals(Collections.emptyList(), shown);
    }

    /** The other direction: nothing but a part here follows these, so one that is left out saves and changes nothing on screen. */
    @Test
    public void everySettingOfTheScreenLeftToListenersHasAPart() {
        List<String> none = new ArrayList<>();
        for (SettingDeclaration each : SettingDeclarations.ALL) {
            if (each.refresh != SettingRefresh.LISTENER || each.store != SettingDeclaration.Store.APP_PREFERENCES) continue;
            if (!each.id.matches("(bar|windows)\\..*|linux\\.opacity|terl\\.drawer_tool|home\\.(label.*|folders|lock_layout|numerals)"
                + "|notifications\\.dots|system\\.launcher_vibration|motion\\.(cursor_trail|idle_.*)"
                + "|terminal\\.(effect.*|control_style)|drawer\\.search_prefix.*|cutout\\..*|motion\\.wallpaper_parallax"
                + "|keyboard\\.key_corners|terminal\\.(contrast|adaptive_legibility)")) continue;
            if (ScreenRefresh.of(each.key).isEmpty()) none.add(each.id);
        }
        // Declared by an adapter, or by nobody: the walk above does not meet them.
        for (String key : new String[] {TERMUX_APP.KEY_IN_APP_KEYBOARD_KEY_MARGIN_SCALE, TERMUX_APP.KEY_APP_LAUNCHER_INPUT_CHAR,
            TERMUX_APP.KEY_STATUS_BAR_CUTOUT_OFFSET_X, TERMUX_APP.KEY_STATUS_BAR_CUTOUT_OFFSET_Y,
            TERMUX_APP.KEY_STATUS_BAR_CUTOUT_SCALE}) if (ScreenRefresh.of(key).isEmpty()) none.add(key);
        assertEquals(Collections.emptyList(), none);
    }
}
