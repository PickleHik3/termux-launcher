package com.termux.app.controlbar;

import android.content.Context;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.model.ControlBarTool;
import com.termux.app.controlbar.dock.model.ControlBarToolOrder;
import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockButton;
import com.termux.app.models.LauncherToolRegistry;
import com.termux.shared.termux.extrakeys.ExtraKeysConstants;

import java.util.Locale;

/**
 * How a Dock button looks in the Bare look (design review, 2026-12-03), pure: what its legend says,
 * at which size, and how each state paints its plate and legend. {@link DockButtonDrawer} turns the
 * answers into pixels with the Dock's own ink and accent, so every theme and the scheme follow.
 */
public final class DockButtonLook {

    /** A divider: how wide its rule is, how far short of its line's top and bottom it stops, and its ink's alpha. */
    static final float DIVIDER_WIDTH_DP = 1.5f;
    static final float DIVIDER_INSET_DP = 12f;
    static final float DIVIDER_ALPHA = 0.35f;

    /** The plate's height inside a row, dp, and its corners. */
    public static final float PLATE_DP = 38f;
    public static final float PLATE_CORNER_DP = 12f;
    /** One character or a symbol, sp. */
    static final float SYMBOL_SP = BarType.LABEL_SP;
    /** A word of two letters or more (Esc, Ctrl, Home, PgUp), sp. */
    static final float WORD_SP = 12f;
    /** A typed text's legend, in the monospace, sp. */
    static final float TEXT_SP = BarType.SEGMENT_SP;
    /** The second key's legend in the cell's top right corner, sp, its ink and its insets. */
    static final float UP_SP = 10.5f;
    static final float UP_INK = 0.74f;
    static final float UP_TOP_DP = 3f;
    static final float UP_END_DP = 5f;
    /** An action's icon as the second key, dp. */
    static final float UP_GLYPH_DP = 12f;
    /** A number button's number stands this far above its cap's bottom, at the cap's end. */
    static final float NUMBER_BOTTOM_DP = 3f;
    /** A button with nothing to act on: its ink. */
    static final float DIM_INK = 0.45f;
    /** The plate's fill pressed (the ink) and armed (the accent). */
    static final float PRESSED_PLATE = 0.10f;
    /** A key cap's fill, in the Dock's ink: the faint ink fill the Bare look already uses for a plate. */
    static final float CAP_FILL = PRESSED_PLATE;
    static final float ARMED_PLATE = 0.20f;
    /** The armed plate's outline in the accent: its width and alpha. */
    static final float ARMED_OUTLINE_DP = CapsuleLook.BORDER_DP;
    static final float ARMED_OUTLINE = 0.42f;
    /** The locked modifier's underline: its size and its bottom's height over the plate's. */
    static final float LOCK_LINE_WIDTH_DP = 12f;
    static final float LOCK_LINE_HEIGHT_DP = 2f;
    static final float LOCK_LINE_BOTTOM_DP = 5f;
    /** An App button's icon, dp. */
    static final float APP_ICON_DP = 28f;

    private DockButtonLook() {}

    /** What a button is drawn as. */
    enum Face {
        /** Its legend: a key's display name, a typed text, or its own label. */
        LEGEND,
        /** A tool action's glyph, as the Dock's tools draw it. */
        TOOL_GLYPH,
        /** Any other launcher action's icon, drawn at the tool glyph's size. */
        ACTION_ICON,
        /** An app's icon. */
        APP_ICON
    }

    /** A legend's size. */
    enum Size {
        SYMBOL,
        WORD,
        TEXT
    }

    /** The state a button is drawn in. */
    enum State {
        REST,
        PRESSED,
        /** A mode the button turned on (Fit panes, Auto tile), as a lit tool is. */
        ON,
        /** A modifier armed for the next key. */
        ARMED,
        /** A modifier locked on. */
        LOCKED
    }

    /** Where a plate's fill comes from. */
    enum Plate {
        NONE,
        /** The Dock's ink at {@link #PRESSED_PLATE}. */
        INK_FAINT,
        /** The accent at {@link #ARMED_PLATE}, a lit tool's. */
        ACCENT_WASH,
        /** The accent at {@link #ARMED_PLATE}, with its outline. */
        ACCENT_FAINT,
        /** The accent, whole. */
        ACCENT
    }

    /** Where a legend's ink comes from. */
    enum Ink {
        /** The Dock's primary ink. */
        INK,
        /** The Dock's ink at {@link #DIM_INK}. */
        DIM,
        /** The accent's light tone. */
        ACCENT,
        /** A dark ink that reads on the accent. */
        ON_ACCENT
    }

    /** The face {@code button} is drawn with: its own label always wins. */
    @NonNull
    static Face face(@NonNull DockButton button) {
        if (button.label() != null && !button.label().isEmpty()) return Face.LEGEND;
        DockAct tap = button.tap();
        if (tap.kind() == DockAct.Kind.APP) return Face.APP_ICON;
        if (toolOf(tap) != null || tap.kind() == DockAct.Kind.TEXT_FIELD) return Face.TOOL_GLYPH;
        if (tap.kind() == DockAct.Kind.ACTION && DockActionFace.icon(tap) != 0) return Face.ACTION_ICON;
        return Face.LEGEND;
    }

    /**
     * What a tool's cell draws for {@code button} instead of the tool's glyph: its Label, which is its
     * face. Null when it has none, and the cell keeps the glyph. The tool cell keeps every gesture.
     */
    @Nullable
    static String toolCellLabel(@NonNull DockButton button) {
        String label = button.label();
        return label == null || label.isEmpty() ? null : label;
    }

    /**
     * The tool whose glyph {@code act} draws: a tool action, and the Text field the keyboard's
     * glyph (it opens a line typed with the phone's keyboard). Null for anything else.
     */
    @Nullable
    static ControlBarTool toolOf(@NonNull DockAct act) {
        if (act.kind() == DockAct.Kind.TEXT_FIELD) return ControlBarTool.KEYBOARD;
        if (act.kind() != DockAct.Kind.ACTION) return null;
        return ControlBarToolOrder.tool(act.value());
    }

    /** The legend of {@code button}: its label, else what its tap says ({@link #legend(DockAct)}). */
    @NonNull
    static String legend(@NonNull DockButton button) {
        String label = button.label();
        if (label != null && !label.isEmpty()) return label;
        return legend(button.tap());
    }

    /**
     * The legend {@code button} draws: {@link #legend(DockButton)}, and for an action with no icon
     * and no label its registry title (empty when the registry does not know it).
     */
    @NonNull
    static String legend(@NonNull Context context, @NonNull DockButton button) {
        String text = legend(button);
        if (!text.isEmpty() || face(button) != Face.LEGEND || button.tap().kind() != DockAct.Kind.ACTION) return text;
        String name = DockActionFace.name(context, button.tap().value());
        return name == null ? "" : name;
    }

    /**
     * What {@code act} says on a key cap: a key or modifier by its extra-keys display name (arrows
     * as arrows), each part of a combination so, joined by {@code +}; a typed text as itself; an
     * app by its package's last part; the Text field empty (its glyph). A launcher action has no
     * short name here and its id never reaches the screen, so it says nothing: it draws its icon
     * ({@link DockActionFace#icon}) or, with none, its title ({@link #legend(Context, DockButton)}).
     */
    @NonNull
    static String legend(@NonNull DockAct act) {
        switch (act.kind()) {
            case KEY:
            case MODIFIER:
                return keyLegend(act.value());
            case KEYS: {
                StringBuilder out = new StringBuilder();
                for (String part : act.parts()) {
                    if (out.length() > 0) out.append(' ');
                    out.append(keyLegend(part));
                }
                return out.toString();
            }
            case TEXT:
                return act.value();
            case APP: {
                String pkg = act.packageName();
                int dot = pkg.lastIndexOf('.');
                return dot >= 0 && dot < pkg.length() - 1 ? pkg.substring(dot + 1) : pkg;
            }
            default:
                return "";
        }
    }

    /**
     * A key's legend: each part of a {@code +} combination by its display name, a letter in it
     * upper case ({@code ctrl+c} is Ctrl+C).
     */
    @NonNull
    static String keyLegend(@NonNull String value) {
        if (value.length() <= 1 || value.indexOf('+') <= 0 || value.endsWith("+")) return keyName(value);
        StringBuilder out = new StringBuilder();
        for (String part : value.split("\\+")) {
            if (out.length() > 0) out.append('+');
            out.append(part.length() == 1 ? part.toUpperCase(Locale.ROOT) : keyName(part));
        }
        return out.toString();
    }

    /**
     * One key's display name, as the design boards write it: an alias resolved ({@code escape} is
     * Esc), an arrow as its arrow glyph, a word in title case (Esc, Tab, Enter, Bksp, PgUp, F5),
     * never an icon in a word's place nor all capitals. A character stands as itself.
     */
    @NonNull
    static String keyName(@NonNull String key) {
        if (key.length() == 1) return key;
        String upper = key.toUpperCase(Locale.ROOT);
        String alias = ExtraKeysConstants.CONTROL_CHARS_ALIASES.get(upper);
        if (alias != null) upper = alias;
        if (upper.length() == 1) return upper;
        String arrow = ExtraKeysConstants.EXTRA_KEY_DISPLAY_MAPS.CLASSIC_ARROWS_DISPLAY.get(upper);
        if (arrow != null) return arrow;
        switch (upper) {
            case "PGUP": return "PgUp";
            case "PGDN": return "PgDn";
            default: return titleCase(upper);
        }
    }

    /** {@code word} with its first letter upper case and the rest lower ({@code ESC} is Esc). */
    @NonNull
    private static String titleCase(@NonNull String word) {
        return word.substring(0, 1).toUpperCase(Locale.ROOT) + word.substring(1).toLowerCase(Locale.ROOT);
    }

    /** The size of a legend: a typed text's in the monospace, one character's, or a word's. */
    @NonNull
    static Size size(@NonNull DockButton button, @NonNull String legend) {
        boolean labelled = button.label() != null && !button.label().isEmpty();
        if (!labelled && button.tap().kind() == DockAct.Kind.TEXT) return Size.TEXT;
        return legend.codePointCount(0, legend.length()) <= 1 ? Size.SYMBOL : Size.WORD;
    }

    /** A legend size in sp. */
    static float sp(@NonNull Size size) {
        switch (size) {
            case SYMBOL: return SYMBOL_SP;
            case TEXT: return TEXT_SP;
            default: return WORD_SP;
        }
    }

    /**
     * The icon (a drawable resource) the second key draws small in the corner instead of text: any
     * action with one. 0 for none, and for an action without an icon, which draws nothing there.
     */
    @DrawableRes
    static int upIcon(@NonNull DockButton button) {
        DockAct up = button.up();
        return up == null || up.kind() != DockAct.Kind.ACTION ? 0 : DockActionFace.icon(up);
    }

    /**
     * The second key's legend as drawn: {@link #upLegend(DockButton)}, and for an action with a
     * title and no icon its title (null when it has neither).
     */
    @Nullable
    static String upLegend(@NonNull Context context, @NonNull DockButton button) {
        DockAct up = button.up();
        if (up != null && up.kind() == DockAct.Kind.ACTION && DockActionFace.icon(up) == 0) {
            return DockActionFace.name(context, up.value());
        }
        return upLegend(button);
    }

    /**
     * The second key's legend, or null when the button has no swipe-up act, or its act is an action
     * (drawn as {@link #upIcon}, or nothing).
     */
    @Nullable
    static String upLegend(@NonNull DockButton button) {
        DockAct up = button.up();
        if (up == null || up.kind() == DockAct.Kind.ACTION) return null;
        String legend = legend(up);
        return legend.isEmpty() ? null : legend;
    }

    /** The state a button stands in: a modifier's own state (armed, locked), else at rest. */
    @NonNull
    static State state(@NonNull DockButton button, @Nullable State modifier) {
        if (button.tap().kind() != DockAct.Kind.MODIFIER || modifier == null) return State.REST;
        return modifier;
    }

    /** The plate {@code state} paints: none at rest. */
    @NonNull
    static Plate plate(@NonNull State state) {
        switch (state) {
            case PRESSED: return Plate.INK_FAINT;
            case ON: return Plate.ACCENT_WASH;
            case ARMED: return Plate.ACCENT_FAINT;
            case LOCKED: return Plate.ACCENT;
            default: return Plate.NONE;
        }
    }

    /**
     * The legend's ink in {@code state}: a dimmed button (nothing to act on) is the dim ink at rest;
     * a mode that is on and an armed modifier the accent's light tone; a locked one dark on its accent
     * plate.
     */
    @NonNull
    static Ink ink(@NonNull State state, boolean dimmed) {
        switch (state) {
            case ON:
            case ARMED: return Ink.ACCENT;
            case LOCKED: return Ink.ON_ACCENT;
            default: return dimmed ? Ink.DIM : Ink.INK;
        }
    }

    /** Whether {@code state} draws the lock's underline. */
    static boolean underline(@NonNull State state) {
        return state == State.LOCKED;
    }

    /**
     * Whether {@code button} is dimmed: it acts on a pane and no pane would take it
     * ({@link DockButtonRows#keysHaveTarget}).
     */
    static boolean dimmed(@NonNull DockButton button, boolean keyTarget) {
        return button.needsTerminal() && !keyTarget;
    }

    /**
     * Whether {@code button} looks dimmed: {@link #dimmed(DockButton, boolean)}, or it goes to the
     * display and none is open ({@code displayOpen} false). Go to Display still takes its tap, which
     * says no display is open.
     */
    static boolean looksDimmed(@NonNull DockButton button, boolean keyTarget, boolean displayOpen) {
        return dimmed(button, keyTarget) || (!displayOpen && goesToDisplay(button));
    }

    /** Whether {@code button}'s tap is Go to Display. */
    static boolean goesToDisplay(@NonNull DockButton button) {
        return button.tap().kind() == DockAct.Kind.ACTION
            && LauncherToolRegistry.TOOL_WALL_DISPLAY.equals(
                com.termux.shared.termux.tools.ToolAliases.canonical(button.tap().value()));
    }

    /** The index of a modifier's name in {@link DockAct#MODIFIERS}, or -1. */
    static int modifierIndex(@NonNull DockButton button) {
        if (button.tap().kind() != DockAct.Kind.MODIFIER) return -1;
        return DockAct.MODIFIERS.indexOf(button.tap().value());
    }
}
