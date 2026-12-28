package com.termux.app.editmode;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * (b) of the control sweep: the keys a card's control may change, written from the labels and the
 * card builders (the labels are the English strings the cards show). Prefixes of the sweep's flat
 * state map; null for a control nobody wrote an expectation for, which fails the sweep once it
 * changes something. A control that opens another UI (an action) may change nothing: its entry is the
 * empty list.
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
        // A Look chip sets its preset's slab and light: Depth, Shine and Edge width (2026-12-13).
        for (String look : new String[] {"Frosted", "Tinted", "Clear", "Prism", "Solid", "Custom"}) {
            global.put(look, new String[] {"look.look", "look.global.", "look.depth", "look.shine",
                "look.edgeWidth", "look.grain"});
        }
        global.put("Corner radius", new String[] {"look.corners"});
        global.put("Margin", keyed("margin"));
        global.put("Full screen", keyed("full_screen"));
        global.put("Depth", new String[] {"look.depth"});
        global.put("Edge brightness", new String[] {"look.shine"});
        global.put("Contrast", keyed("contrast"));
        global.put("Tint colour", new String[] {"look.tint"});
        global.put("Thicker glass behind text", new String[] {"look.readableGlass"});
        // Colour: Theme and Colours from wallpaper (moved from the Wallpaper card), the terminals' scheme.
        global.put("Theme", new String[] {"wallpaper.theme"});
        global.put("Colours from wallpaper", new String[] {"wallpaper.colours"});
        global.put("Terminal colours", new String[] {"colours.", "keyedView.scheme"});
        // Reading: Adaptive legibility moved here from the Workspace card.
        global.put("Keep text readable", keyed("adaptive_legibility"));
        // Moving one under a shipped Look makes Custom of the worn Look first, then moves it.
        global.put("Opacity", new String[] {"look.custom.", "look.global.", "look.look"});
        global.put("Blur", new String[] {"look.custom.", "look.global.", "look.look"});
        global.put("Tint", new String[] {"look.customTint", "look.custom.", "look.global.", "look.look"});
        global.put("Grain", new String[] {"look.grain"});
        global.put("Edge width", new String[] {"look.edgeWidth"});
        global.put("All settings", NONE);

        Map<String, String[]> keyboard = card("Keyboard");
        // The rig's Dock is Docked: there the card's Opacity and Blur are the Control bar's (one sheet).
        keyboard.put("Opacity", new String[] {"look.own.CONTROL_BAR.OPACITY"});
        keyboard.put("Blur", new String[] {"look.own.CONTROL_BAR.BLUR"});
        keyboard.put("Form", keyed("keyboard_form"));
        keyboard.put("Height", keyed("keyboard_height"));
        keyboard.put("Key spacing", keyed("key_spacing"));
        keyboard.put("Key corners", keyed("key_corners"));
        keyboard.put("Bottom padding", keyed("keyboard_bottom_padding"));
        keyboard.put("Width", keyed("keyboard_width"));
        keyboard.put("Floating height", keyed("keyboard_float_height"));
        keyboard.put("Split gap", keyed("keyboard_split_gap"));
        keyboard.put("Keyboard style", NONE);
        keyboard.put("Extra keys", NONE);

        Map<String, String[]> home = card("Home");
        home.put("Columns", new String[] {"home.columns"});
        home.put("Rows", new String[] {"home.rows"});
        home.put("Show app labels", keyed("labels_shown"));
        home.put("Icon size", keyed("icon_size"));
        home.put("Monochrome icons", keyed("monochrome"));
        home.put("Icon pack", new String[] {"launcher.iconPack"});
        home.put("A–Z letters", new String[] {"home.azEdge"});
        home.put("Wallpaper tint", new String[] {"wallpaper.homeDim"});

        Map<String, String[]> wall = card("Wallpaper (built-in)");
        wall.put("Wallpaper tint", new String[] {"wallpaper.dim"});
        wall.put("Parallax", new String[] {"wallpaper.drift"});

        Map<String, String[]> dock = card("Dock card");
        dock.put("Opacity", new String[] {"look.own.CONTROL_BAR.OPACITY"});
        dock.put("Blur", new String[] {"look.own.CONTROL_BAR.BLUR"});
        dock.put("Icon size", new String[] {"bar.appIconSize"});
        // The stepper's row is named by the value it shows, which is a word at first.
        dock.put("More space between icons", new String[] {"bar.appGap"});
        dock.put("Apps per page", new String[] {"bar.appsPerPage"});
        dock.put("Dock side in landscape", new String[] {"bar.rail"});
        dock.put("Dock size in landscape", new String[] {"bar.railSize"});
        dock.put("Cells across", new String[] {"dock."});
        dock.put("Row height", new String[] {"dock."});
        dock.put("Form", keyed("dock_form"));

        Map<String, String[]> ws = card("Workspace");
        ws.put("Opacity", new String[] {"look.own.WINDOWS.OPACITY"});
        ws.put("Blur", new String[] {"look.own.WINDOWS.BLUR"});
        ws.put("Wallpaper tint", new String[] {"wallpaper.dim"});
        ws.put("Border colour", keyed("rim_colour"));
        // Its own colour's field: the button is named by the colour typed.
        ws.put("Apply", keyed("rim_colour"));
        ws.put("Corner radius", keyed("window_corners"));
        ws.put("Gap between panes", keyed("tile_gap"));
        ws.put("Title bar position", keyed("title_bar"));
        ws.put("Workspaces", keyed("workspaces_place"));
        ws.put("Fold panes into tabs", keyed("fold_tabs"));
        ws.put("Frame a single terminal", keyed("frame_single_pane"));
        ws.put("Frame a single Display", keyed("frame_single_display"));
        ws.put("Dim other panes", keyed("unfocused_dim"));
        ws.put("Terminal font size", keyed("font_size"));
        // The Display tab (2026-12-12): the Display's own scale.
        ws.put("Display scaling", keyed("display_scale"));
        // Font is one row to the Fonts page of Settings: it opens that, and changes nothing here.
        ws.put("Font", NONE);
        ws.put("Cursor", new String[] {"keyedView.cursor_style"});
        ws.put("Cursor animation", new String[] {"keyedView.cursor_blink"});
        ws.put("Cursor trail", keyed("cursor_trail"));
        ws.put("Screen effect", keyed("effect"));
        ws.put("CRT colour", keyed("effect"));
        ws.put("Control style", keyed("control_style"));
        ws.put("Effect strength", keyed("effect_strength"));
        ws.put("Screen curve", keyed("effect_curve"));
        ws.put("Screen events", keyed("screen_events"));
        ws.put("Composite signal", keyed("composite"));
        ws.put("Idle animations", keyed("idle_animations"));
        ws.put("Idle glitch rate", keyed("idle_tear_rate"));
    }

    /**
     * The card's family: "WS: Dock card" and "Dock card" share one entry list. The status bar has no
     * card of its own: it opens the card of the place in front.
     */
    @NonNull
    private static String family(@NonNull String card) {
        boolean workspace = card.startsWith("WS: ");
        String name = workspace ? card.substring(4) : card;
        if (name.equals("Status bar")) return workspace ? "Workspace" : "Home";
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
        if (hit == null && !own) hit = map.get(label);
        return hit;
    }
}
