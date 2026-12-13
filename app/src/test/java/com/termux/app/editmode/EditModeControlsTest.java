package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.look.TrmxLookIds;
import com.termux.app.look.TrmxProperty;
import com.termux.app.look.TrmxSurface;

import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class EditModeControlsTest {

    @Test
    public void aSurfacesOwnValuesLiveOnItsCard() {
        assertEquals(EditModeController.Card.BAR,
            EditModeControls.cardOf(TrmxLookIds.of(TrmxSurface.CONTROL_BAR, TrmxProperty.OPACITY)));
        assertEquals(EditModeController.Card.KEYBOARD,
            EditModeControls.cardOf(TrmxLookIds.of(TrmxSurface.KEYBOARD, TrmxProperty.BLUR)));
        assertEquals(EditModeController.Card.WINDOWS,
            EditModeControls.cardOf(TrmxLookIds.of(TrmxSurface.WINDOWS, TrmxProperty.OPACITY)));
    }

    @Test
    public void theLookCornersTintAndCustomLiveOnTheGlobalCard() {
        assertEquals(EditModeController.Card.GLOBAL, EditModeControls.cardOf(TrmxLookIds.LOOK));
        assertEquals(EditModeController.Card.GLOBAL, EditModeControls.cardOf(TrmxLookIds.CORNERS));
        assertEquals(EditModeController.Card.GLOBAL, EditModeControls.cardOf(TrmxLookIds.TINT));
        assertEquals(EditModeController.Card.GLOBAL,
            EditModeControls.cardOf(TrmxLookIds.ofCustom(TrmxProperty.BLUR)));
    }

    @Test
    public void everyRowAndItsCard() {
        assertNull("the Dock has no Margin of its own (#499)", EditModeControls.cardOf("bar.margin"));
        assertEquals("the one Margin is Global's (#499)",
            EditModeController.Card.GLOBAL, EditModeControls.cardOf("windows.gap"));
        assertEquals(EditModeController.Card.HOME,
            EditModeControls.of(EditSession.Setting.COLUMNS).card);
        assertEquals("Wallpaper tint is the Workspace's (2026-12-12)", EditModeController.Card.WINDOWS,
            EditModeControls.of(EditSession.Setting.DIM).card);
        assertEquals("Theme moved to Global's Colour tab", EditModeController.Card.GLOBAL,
            EditModeControls.of(EditSession.Setting.THEME).card);
        assertEquals("Colours from wallpaper moved to Global's Colour tab", EditModeController.Card.GLOBAL,
            EditModeControls.of(EditSession.Setting.COLOURS).card);
        assertEquals("Icon pack moved to Home's Icons tab", EditModeController.Card.HOME,
            EditModeControls.of(EditSession.Setting.ICON_PACK).card);
        assertNull(EditModeControls.cardOf("look.sheets.opacity"));
    }

    private static String source() throws IOException {
        for (String root : new String[] {"src/main", "app/src/main"}) {
            Path path = Paths.get(root, "java/com/termux/app/editmode/EditModeController.java");
            if (Files.exists(path)) return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
        }
        throw new IOException("EditModeController.java not found");
    }

    private static String body(String source, String method) {
        int start = source.indexOf(method + "(@NonNull Context context)");
        assertTrue(method, start >= 0);
        return source.substring(start, source.indexOf("\n    }\n", start));
    }

    private void assertPlaces(String body, EditModeController.Card card) throws Exception {
        Matcher setting = Pattern.compile("EditSession\\.Setting\\.([A-Z_]+)\\b(?!\\()").matcher(body);
        while (setting.find()) {
            java.lang.reflect.Field field = EditSession.Setting.class.getDeclaredField(setting.group(1));
            field.setAccessible(true);
            EditModeControls.Control control = EditModeControls.of((EditSession.Setting) field.get(null));
            assertNotNull(setting.group(1) + " is on the " + card + " card but not in EditModeControls", control);
            assertTrue(setting.group(1), control.card == card || control.alsoOn == card);
        }
        Matcher own = Pattern.compile("TrmxSurface\\.([A-Z_]+), TrmxProperty\\.([A-Z_]+)").matcher(body);
        while (own.find()) {
            EditModeControls.Control control = EditModeControls.of(EditSession.Setting.own(
                TrmxSurface.valueOf(own.group(1)), TrmxProperty.valueOf(own.group(2))));
            assertNotNull(own.group(), control);
            assertTrue(own.group(), control.card == card || control.alsoOn == card);
        }
        Matcher keyed = Pattern.compile("Keyed\\.([A-Z_]+)\\b").matcher(body);
        while (keyed.find()) {
            String key = (String) EditSession.Keyed.class.getField(keyed.group(1)).get(null);
            // Form's two choices are its values, not controls of their own.
            if (key.equals(EditSession.Keyed.DOCK_DOCKED) || key.equals(EditSession.Keyed.DOCK_FLOATING)) continue;
            boolean found = false;
            for (EditModeControls.Control control : EditModeControls.all()) {
                found |= control.card == card && (control.setting.equals(EditSession.Setting.keyedNumber(key))
                    || control.setting.equals(EditSession.Setting.keyedChoice(key)));
            }
            assertTrue(keyed.group() + " is on the " + card + " card but not in EditModeControls", found);
        }
        if (card == EditModeController.Card.GLOBAL) {
            for (TrmxProperty property : TrmxProperty.values()) {
                assertNotNull(property.name(), EditModeControls.of(EditSession.Setting.custom(property)));
            }
        }
    }

    /** The card builders place only what the one list puts on their card (Custom included). */
    @Test
    public void theCardBuildersPlaceWhatTheListPutsOnTheirCard() throws Exception {
        String source = source();
        assertPlaces(body(source, "buildKeyboardCard"), EditModeController.Card.KEYBOARD);
        assertPlaces(body(source, "buildGlobalCard"), EditModeController.Card.GLOBAL);
        assertPlaces(body(source, "buildWallpaperCard"), EditModeController.Card.WALLPAPER);
        assertPlaces(body(source, "buildHomeCard"), EditModeController.Card.HOME);
        assertPlaces(body(source, "buildBarCard"), EditModeController.Card.BAR);
        assertPlaces(body(source, "buildPanesCard"), EditModeController.Card.WINDOWS);
        int display = source.indexOf("private LinearLayout displayTab(");
        assertTrue("the Workspace card has a Display tab", display >= 0);
        assertPlaces(source.substring(display, source.indexOf("\n    }\n", display)),
            EditModeController.Card.WINDOWS);
    }

    /**
     * 2026-12-12: Display scaling moved to the Workspace card's Display tab, beside the Display's
     * touch and keyboard rows; Thicker glass behind text joined Global's Reading tab.
     */
    @Test
    public void theDisplaysSettingsAreOnTheWorkspacesDisplayTab() {
        EditModeController.Card win = EditModeController.Card.WINDOWS;
        for (String key : new String[] {EditSession.Keyed.DISPLAY_SCALE, EditSession.Keyed.DISPLAY_ANDROID_KEYBOARD,
                EditSession.Keyed.DISPLAY_AUTO_KEYBOARD}) {
            assertEquals(key, win, EditModeControls.of(EditSession.Setting.keyedNumber(key)).card);
        }
        for (String key : new String[] {EditSession.Keyed.TOUCH_MODE, EditSession.Keyed.DISPLAY_KEYBOARD_MODE}) {
            assertEquals(key, win, EditModeControls.of(EditSession.Setting.keyedChoice(key)).card);
        }
        assertEquals(EditModeController.Card.GLOBAL,
            EditModeControls.of(EditSession.Setting.READABLE_GLASS).card);
    }

    /** Round 2 (terl-decisions 2026-11-28): the Text tab's, the Pane tab's and the Keyboard card's new rows. */
    @Test
    public void theRoundTwoRowsLiveOnTheirCards() {
        EditModeController.Card win = EditModeController.Card.WINDOWS;
        EditModeController.Card kb = EditModeController.Card.KEYBOARD;
        assertEquals(win, EditModeControls.cardOf("windows.rim_colour"));
        assertEquals("the terminals' colours moved to Global's Colour tab", EditModeController.Card.GLOBAL,
            EditModeControls.cardOf(com.termux.app.settings.TerminalColoursAdapter.ID));
        assertEquals(win, EditModeControls.cardOf("terminal.cursor_style"));
        assertEquals(win, EditModeControls.cardOf("terminal.cursor_blink"));
        assertEquals(win, EditModeControls.cardOf(
            com.termux.shared.termux.settings.registry.FontSizeSettingsAdapter.FONT_SIZE));
        for (String effect : new String[] {"terminal.screen_events", "terminal.effect_composite",
            "motion.idle_animations", "motion.idle_tear_rate"}) {
            assertEquals(effect, win, EditModeControls.cardOf(effect));
        }
        assertEquals("Adaptive legibility moved to Global's Reading tab", EditModeController.Card.GLOBAL,
            EditModeControls.cardOf("terminal.adaptive_legibility"));
        assertNull("the strip's switch is no longer offered", EditModeControls.cardOf("terl.extra_keys"));
        assertEquals(kb, EditModeControls.cardOf(com.termux.app.settings.KeySpacingAdapter.ID));
        assertEquals(kb, EditModeControls.of(EditSession.Setting.keyedNumber(EditSession.Keyed.KEYBOARD_HEIGHT)).card);
    }

    /** A control's id is one the registry answers for, so Copy as config has a line to copy. */
    @Test
    public void everyControlsIdIsARegistryId() {
        java.util.Set<String> ids = new java.util.HashSet<>();
        for (com.termux.shared.termux.settings.registry.SettingDeclaration each
            : com.termux.shared.termux.settings.registry.SettingDeclarations.ALL) ids.add(each.id);
        ids.add(com.termux.app.settings.TerminalColoursAdapter.ID);
        ids.add(com.termux.app.settings.KeySpacingAdapter.ID);
        ids.add(com.termux.shared.termux.settings.registry.FontSizeSettingsAdapter.FONT_SIZE);
        for (EditModeControls.Control control : EditModeControls.all()) {
            if (control.id == null || control.id.equals("look") || control.id.startsWith("look.")) continue;
            assertTrue(control.id, ids.contains(control.id));
        }
    }

    /** Rows the cards no longer hold have no control, so search never offers them; their stored values still read. */
    @Test
    public void theRemovedRowsHaveNoControlButTheirSettingsStillRead() throws Exception {
        assertNull("the Rim switch is gone: the rim is always drawn", EditModeControls.cardOf("windows.rim"));
        assertNull(EditModeControls.of(EditSession.Setting.keyedNumber(EditSession.Keyed.RIM)));
        assertNull("Widget numerals is gone", EditModeControls.cardOf("home.numerals"));
        assertNull(EditModeControls.of(EditSession.Setting.NUMERALS));
        // The settings and their readers stay: Home's widgets read the numerals, the registry the rim.
        assertNotNull(EditSession.Home.class.getMethod("numerals"));
        assertNotNull(EditSession.Keyed.RIM);
        assertNotNull(com.termux.shared.termux.settings.registry.SettingDeclarations.WINDOWS_RIM);
        assertNotNull(com.termux.shared.termux.settings.registry.SettingDeclarations.HOME_NUMERALS);
        String source = source();
        for (String gone : new String[] {"edit_mode_rim,", "edit_mode_numerals,", "edit_mode_font_more",
            "mFontChips", "mNumeralsChips", "showWindowsTab", "mTextTabShown"}) {
            assertTrue(gone + " is gone from the card builders", !source.contains(gone));
        }
        assertTrue("the launcher's own text size is gone (2026-12-12)", !source.contains("TEXT_SIZE"));
    }

    private static int countOf(String text, String part) {
        int n = 0;
        for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + 1)) n++;
        return n;
    }

    @org.junit.Test public void aRowsTitleNamesItsControlsRegistryId() {
        org.junit.Assert.assertEquals("windows.rim_colour", EditModeControls.idOfTitle(com.termux.R.string.edit_mode_rim_colour));
        org.junit.Assert.assertNull("the Status card is gone", EditModeControls.idOfTitle(com.termux.R.string.edit_mode_status));
        org.junit.Assert.assertNull("Font has no config line", EditModeControls.idOfTitle(com.termux.R.string.edit_mode_font));
        org.junit.Assert.assertNull(EditModeControls.idOfTitle(0));
    }
}
