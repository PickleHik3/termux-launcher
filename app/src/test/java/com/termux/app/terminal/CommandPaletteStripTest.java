package com.termux.app.terminal;

import com.termux.app.place.PlaceLayout.KeyboardForm;
import com.termux.app.launcher.LauncherEntries;
import com.termux.launcherctl.LauncherToolRegistry;

import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * The tile picker's choice of rows: decayed usage across every row kind, one chip per row, the
 * defaults behind it, scrollback search never; and the labels that tell rows of one tool apart.
 */
public class CommandPaletteStripTest {

    private static final Predicate<String> EVERYTHING = key -> true;
    private static final List<String> NO_FALLBACKS = Collections.emptyList();
    private static final Set<String> NONE = Collections.emptySet();
    private static final List<String> NOBODY = Collections.emptyList();
    /** Any small limit: the cases below are written for four slots. */
    private static final int LIMIT = 4;

    private static final String SPLIT = "keyboard.set_form {\"form\":\"split\"}";
    private static final String DOCKED = "keyboard.set_form {\"form\":\"docked\"}";
    private static final String FLOATING = "keyboard.set_form {\"form\":\"floating\"}";
    private static final String SCROLLBACK = LauncherToolRegistry.TOOL_TERMINAL_SEARCH_SCROLLBACK;

    private static String app(String stableId) {
        return LauncherToolRegistry.TOOL_APP_LAUNCH + " {\"query\":\"" + stableId + "\"}";
    }

    private static String contact(long id, String lookupKey, String number) {
        return LauncherToolRegistry.TOOL_CONTACT_OPEN + " {\"contact_id\":" + id
            + ",\"lookup_key\":\"" + lookupKey + "\",\"number\":\"" + number + "\"}";
    }

    private static Map<String, Double> usage(Object... keyThenScore) {
        Map<String, Double> out = new HashMap<>();
        for (int i = 0; i < keyThenScore.length; i += 2)
            out.put((String) keyThenScore[i], ((Number) keyThenScore[i + 1]).doubleValue());
        return out;
    }

    // ------------------------------------------------------------------ choosing rows

    @Test
    public void ranksActionsAppsAndContactsTogetherByDecayedUsage() {
        Map<String, Double> usage = usage(
            SPLIT, 2.0,
            app("shizuku"), 6.0,
            contact(7, "k7", "+1 555"), 2.5,
            app("steam"), 3.0,
            app("firefox"), 1.0);
        assertEquals(Arrays.asList(app("shizuku"), app("steam"), contact(7, "k7", "+1 555"), SPLIT),
            CommandPaletteStrip.pickKeys(usage, NONE, EVERYTHING, NO_FALLBACKS, LIMIT));
    }

    /** The phone's own blob: three keyboard types, scrollback search, five apps, a contact. */
    @Test
    public void thePhonesUsage_fillsTheStripWithAppsAndOneKeyboardType() {
        Map<String, Double> usage = usage(
            SPLIT, 2.0, DOCKED, 2.0, FLOATING, 1.0,
            SCROLLBACK, 1.0,
            app("shizuku"), 6.0, app("solid"), 4.0, app("steam"), 3.0,
            app("firefox"), 1.0, app("discord"), 1.0,
            contact(7, "k7", "+1 555"), 1.0);
        // split and docked tie; the key breaks it, so the strip is the same on every open.
        assertEquals(Arrays.asList(app("shizuku"), app("solid"), app("steam"), DOCKED),
            CommandPaletteStrip.pickKeys(usage, NONE, EVERYTHING, NO_FALLBACKS, LIMIT));
    }

    @Test
    public void scrollbackSearch_isNeverOffered() {
        Map<String, Double> usage = usage(SCROLLBACK, 50.0, SPLIT, 1.0);
        List<String> keys = CommandPaletteStrip.pickKeys(usage, NONE, EVERYTHING,
            Arrays.asList(SCROLLBACK, "session.new"), LIMIT);
        assertEquals(Arrays.asList(SPLIT, "session.new"), keys);
    }

    @Test
    public void fallbacksFillTheEmptySlots_inTheirOrder_withoutRepeatingARow() {
        Map<String, Double> usage = usage("pane.split_vertical", 3.0);
        List<String> fallbacks = Arrays.asList("terminal.toggle_soft_keyboard",
            "pane.split_vertical", "terminal.hints", "terminal.font_size_increase",
            "session.new");
        assertEquals(Arrays.asList("pane.split_vertical", "terminal.toggle_soft_keyboard",
                "terminal.hints", "terminal.font_size_increase"),
            CommandPaletteStrip.pickKeys(usage, NONE, EVERYTHING, fallbacks, LIMIT));
    }

    /** Fewer usable defaults than slots is a short strip, not a padded one. */
    @Test
    public void shortOfRows_isAShortStrip() {
        assertEquals(Collections.singletonList("session.new"),
            CommandPaletteStrip.pickKeys(Collections.<String, Double>emptyMap(), NONE, EVERYTHING,
                Arrays.asList(SCROLLBACK, "session.new"), LIMIT));
    }

    /** An uninstalled app (or a contact not loaded) gives its slot to the next row. */
    @Test
    public void unresolvableRows_giveTheirSlotToTheNext() {
        Map<String, Double> usage = usage(app("gone"), 9.0, app("steam"), 3.0, SPLIT, 2.0);
        Set<String> resolvable = new HashSet<>(Arrays.asList(app("steam"), SPLIT, "session.new"));
        assertEquals(Arrays.asList(app("steam"), SPLIT, "session.new"),
            CommandPaletteStrip.pickKeys(usage, NONE, resolvable::contains,
                Arrays.asList("session.new"), LIMIT));
    }

    /** A contact found by name and again by number is two keys, and one chip. */
    @Test
    public void oneContact_isOneChip() {
        Map<String, Double> usage = usage(
            contact(7, "k7", "+1 555"), 3.0,
            contact(7, "k7", "+1 777"), 2.0,
            contact(8, "k8", "+1 888"), 1.0);
        assertEquals(Arrays.asList(contact(7, "k7", "+1 555"), contact(8, "k8", "+1 888")),
            CommandPaletteStrip.pickKeys(usage, NONE, EVERYTHING, NO_FALLBACKS, LIMIT));
    }

    @Test
    public void unusedKeysAndTheLimit() {
        Map<String, Double> usage = usage(SPLIT, 0.0, DOCKED, 1.0, FLOATING, 0.5);
        assertEquals(Collections.singletonList(DOCKED),
            CommandPaletteStrip.pickKeys(usage, NONE, EVERYTHING, NO_FALLBACKS, 1));
        assertEquals(Arrays.asList(DOCKED, FLOATING),
            CommandPaletteStrip.pickKeys(usage, NONE, EVERYTHING, NO_FALLBACKS, LIMIT));
    }

    @Test
    public void keyParts() {
        assertEquals("keyboard.set_form", CommandPaletteStrip.toolOf(SPLIT));
        assertEquals("session.new", CommandPaletteStrip.toolOf("session.new"));
        assertEquals("split", CommandPaletteStrip.argumentsOf(SPLIT).optString("form"));
        assertEquals(null, CommandPaletteStrip.argumentsOf("session.new"));
        assertEquals(CommandPaletteStrip.identityOf(contact(7, "k7", "+1")),
            CommandPaletteStrip.identityOf(contact(7, "k7", "+2")));
        assertEquals(SPLIT, CommandPaletteStrip.identityOf(SPLIT));
    }

    /** An app opened from the Dock, the drawer or Home ranks as one opened from the palette. */
    @Test
    public void tiles_rankAppsByTheirLaunchesAnywhere() {
        Map<String, Double> palette = usage(app("whatsapp"), 2.0, SPLIT, 3.0);
        Map<String, Double> launcher = new HashMap<>();
        launcher.put("instagram", 9.0);   // opened from Home only
        launcher.put("whatsapp", 1.0);    // fewer launches counted than palette runs: the higher stands
        Map<String, Double> tiles = CommandPaletteStrip.tileUsage(palette, launcher);
        assertEquals(Arrays.asList(app("instagram"), SPLIT, app("whatsapp")),
            CommandPaletteStrip.pickKeys(tiles, NONE, EVERYTHING, NO_FALLBACKS, LIMIT));
    }

    /** The tiles lead from the terminal to everything else: neither Terminal nor going to it is one. */
    @Test
    public void tiles_neverOfferTerminal() {
        String terminal = LauncherEntries.terminal().stableId();
        Map<String, Double> palette = usage(CommandPaletteStrip.appKey(terminal), 9.0,
            LauncherToolRegistry.TOOL_WALL_TERMINAL, 8.0, app("whatsapp"), 2.0);
        assertEquals(Collections.singletonList(app("whatsapp")), CommandPaletteStrip.pickKeys(
            CommandPaletteStrip.tileUsage(palette, Collections.singletonMap(terminal, 20.0)), NONE,
            EVERYTHING, NO_FALLBACKS, LIMIT));
    }

    /** The strip resolves keys the way the palette writes them. */
    @Test
    public void keysMatchTheRowsThePaletteBuilds() {
        CommandPaletteFilter.Entry floating = TerminalCommandPalette.keyboardFormEntry(
            KeyboardForm.FLOATING, "Floating keyboard", "");
        assertEquals(FLOATING, CommandPaletteActionStats.keyFor(floating));
    }

    // ------------------------------------------------------------------ labels

    @Test
    public void tiles_rankByUseAndAllAppsStandsAmongThem() {
        Map<String, Double> usage = new HashMap<>();
        usage.put(app("a"), 5.0);
        usage.put("terl.all_apps", 3.0);
        usage.put(SPLIT, 1.0);
        assertEquals(Arrays.asList(app("a"), "terl.all_apps", SPLIT),
            CommandPaletteStrip.pickTileKeys(usage, NONE, NOBODY, EVERYTHING, NO_FALLBACKS, 8, "terl.all_apps"));
    }

    @Test
    public void tiles_unusedAllAppsLeadsAndTheGridNeverGrows() {
        Map<String, Double> usage = new HashMap<>();
        usage.put(app("a"), 5.0);
        usage.put(app("b"), 4.0);
        usage.put(app("c"), 3.0);
        assertEquals(Arrays.asList("terl.all_apps", app("a"), app("b")),
            CommandPaletteStrip.pickTileKeys(usage, NONE, NOBODY, EVERYTHING, NO_FALLBACKS, 3, "terl.all_apps"));
        assertEquals(Arrays.asList("terl.all_apps", app("a"), app("b"), app("c")),
            CommandPaletteStrip.pickTileKeys(usage, NONE, NOBODY, EVERYTHING, NO_FALLBACKS, 8, "terl.all_apps"));
    }

    @Test
    public void tiles_withNoUseAreAllAppsThenTheDefaults() {
        assertEquals(Arrays.asList("terl.all_apps", SPLIT),
            CommandPaletteStrip.pickTileKeys(Collections.<String, Double>emptyMap(), NONE, NOBODY, EVERYTHING,
                Collections.singletonList(SPLIT), 8, "terl.all_apps"));
    }

    /** An app in the Dock or on Home is offered only for a slot no other row used takes. */
    @Test
    public void anAppInReachStepsBehindTheOthersButAheadOfTheDefaults() {
        Map<String, Double> usage = usage(app("pinned"), 9.0, app("a"), 5.0, app("b"), 1.0);
        Set<String> inReach = Collections.singleton(app("pinned"));
        assertEquals(Arrays.asList(app("a"), app("b")),
            CommandPaletteStrip.pickKeys(usage, inReach, EVERYTHING, Arrays.asList(SPLIT), 2));
        assertEquals(Arrays.asList(app("a"), app("b"), app("pinned"), SPLIT),
            CommandPaletteStrip.pickKeys(usage, inReach, EVERYTHING, Arrays.asList(SPLIT), 4));
    }

    @Test
    public void people_areThoseOpenedLatelyThenStarredThenOpenedLongAgo() {
        String ann = contact(1, "a", "1"), bo = contact(2, "b", "2"), cy = contact(3, "c", "3");
        Map<String, Double> usage = usage(app("a"), 9.0, ann, 0.1, bo, 0.9);
        assertEquals(Arrays.asList(bo, cy),
            CommandPaletteStrip.people(usage, Collections.singletonList(cy), EVERYTHING));
        assertEquals("a starred person opened lately is there once", Arrays.asList(bo, ann),
            CommandPaletteStrip.people(usage, Collections.singletonList(contact(2, "b", "22")), EVERYTHING));
        assertEquals("someone deleted since is not offered", Arrays.asList(cy, ann),
            CommandPaletteStrip.people(usage, Collections.singletonList(cy), key -> !key.equals(bo)));
    }

    /** People end the tiles, and only there: however much used, they take no app's place. */
    @Test
    public void tiles_endOnThePeople() {
        String ann = contact(1, "a", "1");
        Map<String, Double> usage = usage(ann, 9.0, app("a"), 5.0, app("b"), 4.0, app("c"), 3.0);
        assertEquals(Arrays.asList("terl.all_apps", app("a"), app("b"), ann),
            CommandPaletteStrip.pickTileKeys(usage, NONE, Collections.singletonList(ann), EVERYTHING,
                NO_FALLBACKS, 4, "terl.all_apps"));
    }

    /** A starred contact's key is the one the palette writes, or its opening would count for another. */
    @Test
    public void aContactsKeyMatchesItsRow() throws JSONException {
        JSONObject row = new JSONObject().put("contact_id", 7L).put("lookup_key", "k7").put("number", "+1 555");
        assertEquals(CommandPaletteActionStats.keyFor(new CommandPaletteFilter.Entry(
            LauncherToolRegistry.TOOL_CONTACT_OPEN, "Ann", "", "", Collections.<String>emptyList(), true,
            null, false, LauncherToolRegistry.ToolRisk.LOW, row)),
            CommandPaletteStrip.contactKey(7, "k7", "+1 555"));
    }

    private static CommandPaletteFilter.Entry row(String tool, String title, String argument,
                                                  Object value) {
        JSONObject arguments = new JSONObject();
        try {
            arguments.put(argument, value);
        } catch (JSONException e) {
            throw new AssertionError(e);
        }
        return new CommandPaletteFilter.Entry(tool, title, "", "keyboard",
            Collections.<String>emptyList(), true, null, false, LauncherToolRegistry.ToolRisk.LOW,
            arguments);
    }
}
