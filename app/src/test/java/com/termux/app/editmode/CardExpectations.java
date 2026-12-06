package com.termux.app.editmode;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * (b) of the control sweep: the keys a card's control may change, written from the labels and the
 * card builders (the labels are the English strings the cards show). Prefixes of the sweep's flat
 * state map; null for a control nobody wrote an expectation for, which the sweep notes instead of
 * passing it silently. A control that opens another UI (an action) may change nothing: its entry is
 * the empty list.
 *
 * <p>A slider or switch is named by its own label, a chip by the label of the row it stands in.
 */
final class CardExpectations {

    private CardExpectations() { }

    private static final String[] NONE = {};

    private static String[] keyed(String key) {
        return new String[] {"keyed." + key, "keyedView." + key};
    }

    /** card family -> label -> prefixes. */
    private static final Map<String, Map<String, String[]>> BY_CARD = new HashMap<>();

    private static Map<String, String[]> card(String name) {
        Map<String, String[]> map = new HashMap<>();
        BY_CARD.put(name, map);
        return map;
    }

    static {
        Map<String, String[]> global = card("Global");
        global.put("Global", new String[] {"look.look", "look.global.", "look.depth", "look.shine"});
        global.put("Corners", new String[] {"look.corners"});
        global.put("Margin", keyed("margin"));
        global.put("Depth", new String[] {"look.depth"});
        global.put("Shine", new String[] {"look.shine"});
        global.put("Contrast", keyed("contrast"));
        global.put("Tint colour", new String[] {"look.tint"});
        global.put("Text size", new String[] {"launcher.textSize"});
        global.put("Icon pack", new String[] {"launcher.iconPack"});
        global.put("Opacity", new String[] {"look.custom.OPACITY", "look.global.OPACITY"});
        global.put("Blur", new String[] {"look.custom.BLUR", "look.global.BLUR"});
        global.put("Tint", new String[] {"look.customTint"});
        global.put("Text size > All settings", NONE);

        Map<String, String[]> keyboard = card("Keyboard");
        // The rig's Dock is Docked: there the card's Opacity and Blur are the Control bar's (one sheet).
        keyboard.put("Opacity", new String[] {"look.own.CONTROL_BAR.OPACITY"});
        keyboard.put("Blur", new String[] {"look.own.CONTROL_BAR.BLUR"});
        keyboard.put("Form", keyed("keyboard_form"));
        keyboard.put("Height", keyed("keyboard_height"));
        keyboard.put("Key spacing", keyed("key_spacing"));
        keyboard.put("Bottom padding", keyed("keyboard_bottom_padding"));
        keyboard.put("Width", keyed("keyboard_width"));
        keyboard.put("Floating height", keyed("keyboard_float_height"));
        keyboard.put("Split gap", keyed("keyboard_split_gap"));
        keyboard.put("Keyboard style", NONE);
        keyboard.put("Extra keys", NONE);

        Map<String, String[]> home = card("Home");
        home.put("Columns", new String[] {"home.columns"});
        home.put("Rows", new String[] {"home.rows"});
        home.put("Labels", keyed("labels_shown"));
        home.put("Icon size", keyed("icon_size"));
        home.put("Monochrome icons", keyed("monochrome"));
        home.put("Widget numerals", new String[] {"home.numerals"});
        home.put("A–Z letters", new String[] {"home.azEdge"});

        Map<String, String[]> wall = card("Wallpaper (built-in)");
        wall.put("Dim behind windows", new String[] {"wallpaper.dim"});
        wall.put("Drift", new String[] {"wallpaper.drift"});
        wall.put("Theme", new String[] {"wallpaper.theme"});
        wall.put("Colours from wallpaper", new String[] {"wallpaper.colours"});

        Map<String, String[]> dock = card("Dock card");
        dock.put("Opacity", new String[] {"look.own.CONTROL_BAR.OPACITY"});
        dock.put("Blur", new String[] {"look.own.CONTROL_BAR.BLUR"});
        dock.put("Apps per page", new String[] {"bar.appsPerPage"});
        dock.put("Frequent apps in dock", keyed("most_used_page"));
        dock.put("Reflection", new String[] {"bar.reflection"});
        dock.put("Rail side in landscape", new String[] {"bar.rail"});
        dock.put("Cells across", new String[] {"dock."});
        dock.put("Row height", new String[] {"dock."});
        dock.put("Form", keyed("dock_form"));

        Map<String, String[]> status = card("Status bar");
        status.put("Stands", new String[] {"bar.statusPlace"});
        status.put("Status style", new String[] {"bar.style"});
        status.put("Indicators", new String[] {"bar.detail"});
        status.put("Readings", new String[] {"bar.readings"});

        Map<String, String[]> ws = card("Workspace");
        ws.put("Opacity", new String[] {"look.own.WINDOWS.OPACITY"});
        ws.put("Blur", new String[] {"look.own.WINDOWS.BLUR"});
        ws.put("Rim", keyed("rim"));
        ws.put("Rim colour", keyed("rim_colour"));
        ws.put("Corners", keyed("window_corners"));
        ws.put("Gap", keyed("tile_gap"));
        ws.put("Title bar", keyed("title_bar"));
        ws.put("Unfocused dim", keyed("unfocused_dim"));
        ws.put("Text size", new String[] {"launcher.textSize"});
        ws.put("Font size", keyed("font_size"));
        ws.put("Font", keyed("font"));
        ws.put("Colours", new String[] {"colours.", "keyedView.scheme"});
        ws.put("Cursor", new String[] {"keyedView.cursor_style"});
        ws.put("Blink", new String[] {"keyedView.cursor_blink"});
        ws.put("Cursor trail", keyed("cursor_trail"));
        ws.put("Screen effect", keyed("effect"));
        ws.put("Screen events", keyed("screen_events"));
        ws.put("Composite signal", keyed("composite"));
        ws.put("Idle animations", keyed("idle_animations"));
        ws.put("Idle glitch rate", keyed("idle_tear_rate"));
        ws.put("Adaptive legibility", keyed("adaptive_legibility"));
    }

    /** The card's family: "WS: Dock card" and "Dock card" share one entry list. */
    @NonNull
    private static String family(@NonNull String card) {
        String name = card.startsWith("WS: ") ? card.substring(4) : card;
        return name.startsWith("Dock") ? "Dock card" : name;
    }

    private static final String[] DOCK_ITEMS = {"dock.layout.", "bar.readings"};

    @Nullable
    static String[] of(@NonNull String card, @NonNull String kind, @NonNull String ctx, @NonNull String label) {
        String name = card.startsWith("WS: ") ? card.substring(4) : card;
        // The Dock's item, row and block cards edit layouts (and the Readings block's own readings).
        if (name.startsWith("Dock button card") || name.startsWith("Dock row card")
                || name.startsWith("Dock block card")) {
            return kind.equals("ACTION") && label.equals("Replace") ? NONE : DOCK_ITEMS;
        }
        Map<String, String[]> map = BY_CARD.get(family(card));
        if (map == null) return null;
        boolean own = kind.equals("SLIDER") || kind.equals("SWITCH");
        String[] hit = map.get(own ? label : ctx);
        if (hit == null && !own) hit = map.get(ctx + " > " + label);
        return hit;
    }
}
