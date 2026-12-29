package com.termux.app.editmode;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.look.TrmxLookIds;
import com.termux.app.look.TrmxProperty;
import com.termux.app.look.TrmxSurface;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The one list of the controls edit mode holds, and the card each lives on. Settings search lists
 * them ({@code EditModeSearch}), a hit opens edit mode on the card, and Copy as config on a hit
 * uses {@link Control#id}. The card builders in {@link EditModeController} place the same
 * settings; {@code EditModeControlsTest} reads their source and fails when a builder places a
 * slider this list does not put on that card.
 */
public final class EditModeControls {

    private EditModeControls() { }

    /** One control: the setting a card row changes, its card, its title and its registry id. */
    public static final class Control {
        @NonNull public final EditSession.Setting setting;
        @NonNull public final EditModeController.Card card;
        /** The settings registry id (what Copy as config and terl.conf name); null when it has none. */
        @Nullable public final String id;
        /** The title a search hit shows. */
        public final int titleRes;
        /** A second card that places the same row (the keyboard's Opacity and Blur on Docked wear the Dock's). */
        @Nullable public EditModeController.Card alsoOn;

        Control(@NonNull EditSession.Setting setting, @NonNull EditModeController.Card card,
                @Nullable String id, int titleRes) {
            this.setting = setting;
            this.card = card;
            this.id = id;
            this.titleRes = titleRes;
        }
    }

    private static final List<Control> ALL = build();

    @NonNull
    private static List<Control> build() {
        List<Control> list = new ArrayList<>();
        EditModeController.Card kb = EditModeController.Card.KEYBOARD;
        EditModeController.Card global = EditModeController.Card.GLOBAL;
        EditModeController.Card wall = EditModeController.Card.WALLPAPER;
        EditModeController.Card home = EditModeController.Card.HOME;
        EditModeController.Card bar = EditModeController.Card.BAR;
        EditModeController.Card win = EditModeController.Card.WINDOWS;
        // Own Opacity and Blur of the three surfaces that may hold them.
        own(list, TrmxSurface.KEYBOARD, kb, R.string.edit_mode_keyboard_opacity, R.string.edit_mode_keyboard_blur);
        // The keyboard's sizes and its extra-keys row. Height has no config line: it is the layout's,
        // one per orientation.
        list.add(new Control(EditSession.Setting.keyedNumber(EditSession.Keyed.KEYBOARD_HEIGHT), kb,
            null, R.string.edit_mode_keyboard_height));
        list.add(new Control(EditSession.Setting.keyedNumber(EditSession.Keyed.KEY_SPACING), kb,
            com.termux.app.settings.KeySpacingAdapter.ID, R.string.edit_mode_key_spacing));
        list.add(new Control(EditSession.Setting.keyedNumber(EditSession.Keyed.KEY_CORNERS), kb,
            "keyboard.key_corners", R.string.edit_mode_key_corners));
        list.add(new Control(EditSession.Setting.keyedChoice(EditSession.Keyed.KEYBOARD_FORM), kb,
            null, R.string.edit_mode_keyboard_form));
        list.add(new Control(EditSession.Setting.keyedNumber(EditSession.Keyed.KEYBOARD_BOTTOM_PADDING), kb,
            null, R.string.editor_row_bottom_padding));
        list.add(new Control(EditSession.Setting.keyedNumber(EditSession.Keyed.KEYBOARD_WIDTH), kb,
            null, R.string.appearance_row_keyboard_width));
        list.add(new Control(EditSession.Setting.keyedNumber(EditSession.Keyed.KEYBOARD_FLOAT_HEIGHT), kb,
            null, R.string.appearance_row_keyboard_float_height));
        own(list, TrmxSurface.CONTROL_BAR, bar, R.string.edit_mode_bar_opacity, R.string.edit_mode_bar_blur);
        // On Docked the keyboard wears the bar's Opacity and Blur, and its card shows the bar's rows.
        list.get(list.size() - 2).alsoOn = kb;
        list.get(list.size() - 1).alsoOn = kb;
        own(list, TrmxSurface.WINDOWS, win, R.string.edit_mode_windows_opacity, R.string.edit_mode_windows_blur);
        // Global.
        list.add(new Control(EditSession.Setting.LOOK, global, TrmxLookIds.LOOK, R.string.edit_mode_look));
        list.add(new Control(EditSession.Setting.custom(TrmxProperty.OPACITY), global,
            TrmxLookIds.ofCustom(TrmxProperty.OPACITY), R.string.edit_mode_custom_opacity));
        list.add(new Control(EditSession.Setting.custom(TrmxProperty.BLUR), global,
            TrmxLookIds.ofCustom(TrmxProperty.BLUR), R.string.edit_mode_custom_blur));
        list.add(new Control(EditSession.Setting.CUSTOM_TINT, global, TrmxLookIds.CUSTOM_TINT,
            R.string.edit_mode_custom_tint));
        list.add(new Control(EditSession.Setting.CORNERS, global, TrmxLookIds.CORNERS, R.string.edit_mode_corners));
        // The one Margin (#499): every card's air from the screen edge and the gap between panes, under Shape.
        list.add(new Control(EditSession.Setting.keyedNumber(EditSession.Keyed.MARGIN), global,
            "windows.gap", R.string.edit_mode_margin));
        // Full screen: Android's bars hidden, under Shape after Margin.
        list.add(new Control(EditSession.Setting.keyedNumber(EditSession.Keyed.FULL_SCREEN), global,
            null, R.string.edit_mode_full_screen));
        list.add(new Control(EditSession.Setting.TINT, global, TrmxLookIds.TINT, R.string.edit_mode_tint));
        list.add(new Control(EditSession.Setting.DEPTH, global, "look.depth", R.string.edit_mode_depth));
        list.add(new Control(EditSession.Setting.SHINE, global, "look.shine", R.string.edit_mode_shine));
        list.add(new Control(EditSession.Setting.EDGE_WIDTH, global, TrmxLookIds.EDGE_WIDTH, R.string.edit_mode_edge_width));
        list.add(new Control(EditSession.Setting.GRAIN, global, TrmxLookIds.FILM_GRAIN, R.string.edit_mode_grain));
        // Reading (#500): Contrast, the one reading control for every surface.
        list.add(new Control(EditSession.Setting.keyedChoice(EditSession.Keyed.CONTRAST), global,
            "terminal.contrast", R.string.edit_mode_contrast));
        // Reading: Adaptive legibility, then Thicker glass behind text, after Contrast.
        list.add(new Control(EditSession.Setting.keyedNumber(EditSession.Keyed.ADAPTIVE_LEGIBILITY), global,
            "terminal.adaptive_legibility", R.string.edit_mode_adaptive_legibility));
        list.add(new Control(EditSession.Setting.READABLE_GLASS, global, null, R.string.edit_mode_readable_glass));
        // Colour: Theme, Colours from wallpaper and the terminals' colour scheme.
        list.add(new Control(EditSession.Setting.THEME, global, null, R.string.edit_mode_theme));
        list.add(new Control(EditSession.Setting.COLOURS, global, null, R.string.edit_mode_colours_from_wallpaper));
        list.add(new Control(EditSession.Setting.keyedChoice(EditSession.Keyed.SCHEME), global,
            com.termux.app.settings.TerminalColoursAdapter.ID, R.string.edit_mode_colour_scheme));
        // Wallpaper.
        list.add(new Control(EditSession.Setting.DRIFT, wall, null, R.string.edit_mode_drift));
        // Home.
        list.add(new Control(EditSession.Setting.COLUMNS, home, null, R.string.edit_mode_columns));
        list.add(new Control(EditSession.Setting.ROWS, home, null, R.string.edit_mode_rows));
        list.add(new Control(EditSession.Setting.keyedChoice(EditSession.Keyed.LABELS_SHOWN), home,
            "home.labels", R.string.edit_mode_labels));
        list.add(new Control(EditSession.Setting.keyedChoice(EditSession.Keyed.ICON_SIZE), home,
            null, R.string.edit_mode_icon_size));
        list.add(new Control(EditSession.Setting.keyedChoice(EditSession.Keyed.MONOCHROME), home,
            null, R.string.edit_mode_monochrome));
        list.add(new Control(EditSession.Setting.ICON_PACK, home, null, R.string.edit_mode_icon_pack));
        list.add(new Control(EditSession.Setting.AZ_EDGE, home, null, R.string.edit_mode_az));
        list.add(new Control(EditSession.Setting.HOME_DIM, home, null, R.string.edit_mode_dim));
        // Dock (the control bar's card).
        list.add(new Control(EditSession.Setting.keyedChoice(EditSession.Keyed.DOCK_FORM), bar,
            "dock.style", R.string.dock_things_form));
        list.add(new Control(EditSession.Setting.BAR_RAIL, bar, "bar.rail_side", R.string.edit_mode_rail_side));
        list.add(new Control(EditSession.Setting.BAR_RAIL_SIZE, bar, "bar.rail_size", R.string.edit_mode_rail_size));
        list.add(new Control(EditSession.Setting.BAR_APPS, bar, "bar.apps_per_page", R.string.edit_mode_apps_per_page));
        list.add(new Control(EditSession.Setting.BAR_ICON_SIZE, bar, "bar.app_icon_size", R.string.edit_mode_icon_size));
        list.add(new Control(EditSession.Setting.BAR_GAP, bar, "bar.app_gap", R.string.edit_mode_dock_icon_spacing));
        // Workspace: the Look tab (its Opacity and Blur are listed with the surfaces' own above),
        // the Shape tab, then the Terminal tab. The rim is always drawn: Rim colour has no switch
        // (its alpha is the opacity).
        list.add(new Control(EditSession.Setting.keyedChoice(EditSession.Keyed.RIM_COLOUR), win,
            "windows.rim_colour", R.string.edit_mode_rim_colour));
        list.add(new Control(EditSession.Setting.DIM, win, null, R.string.edit_mode_dim));
        list.add(new Control(EditSession.Setting.keyedNumber(EditSession.Keyed.UNFOCUSED_DIM), win,
            "windows.unfocused_dim", R.string.edit_mode_unfocused_dim));
        list.add(new Control(EditSession.Setting.keyedNumber(EditSession.Keyed.PANE_CORNERS), win,
            "windows.corners", R.string.edit_mode_corners));
        list.add(new Control(EditSession.Setting.keyedNumber(EditSession.Keyed.TILE_GAP), win,
            "windows.tile_gap", R.string.edit_mode_gap));
        list.add(new Control(EditSession.Setting.keyedChoice(EditSession.Keyed.TITLE_BAR), win,
            "windows.title_bar", R.string.edit_mode_title_bar));
        list.add(new Control(EditSession.Setting.keyedChoice(EditSession.Keyed.FRAME_SINGLE_PANE), win,
            "windows.frame_single_pane", R.string.edit_mode_frame_single_terminal));
        list.add(new Control(EditSession.Setting.keyedChoice(EditSession.Keyed.FRAME_SINGLE_DISPLAY), win,
            "windows.frame_single_display", R.string.edit_mode_frame_single_display));
        list.add(new Control(EditSession.Setting.keyedChoice(EditSession.Keyed.WORKSPACES_PLACE), win,
            "workspaces.place", R.string.edit_mode_workspaces_place));
        list.add(new Control(EditSession.Setting.keyedNumber(EditSession.Keyed.FOLD_TABS), win,
            "windows.keyboard", R.string.edit_mode_fold_tabs));
        list.add(new Control(EditSession.Setting.keyedChoice(EditSession.Keyed.FONT), win, null,
            R.string.edit_mode_font));
        list.add(new Control(EditSession.Setting.keyedChoice(EditSession.Keyed.CURSOR_TRAIL), win, null,
            R.string.edit_mode_cursor_trail));
        // The row shows dp; its config line is the registry's, in px (as terl.conf has always had it).
        list.add(new Control(EditSession.Setting.keyedNumber(EditSession.Keyed.FONT_SIZE), win,
            com.termux.shared.termux.settings.registry.FontSizeSettingsAdapter.FONT_SIZE,
            R.string.edit_mode_font_size));
        list.add(new Control(EditSession.Setting.keyedChoice(EditSession.Keyed.CURSOR_STYLE), win,
            "terminal.cursor_style", R.string.edit_mode_cursor));
        list.add(new Control(EditSession.Setting.keyedChoice(EditSession.Keyed.CURSOR_BLINK), win,
            "terminal.cursor_blink", R.string.edit_mode_cursor_animation));
        list.add(new Control(EditSession.Setting.keyedChoice(EditSession.Keyed.EFFECT), win,
            "terminal.effect", R.string.edit_mode_effect));
        list.add(new Control(EditSession.Setting.keyedChoice(EditSession.Keyed.CONTROL_STYLE), win,
            "terminal.control_style", R.string.edit_mode_control_style));
        list.add(new Control(EditSession.Setting.keyedNumber(EditSession.Keyed.EFFECT_STRENGTH), win,
            "terminal.effect_strength", R.string.edit_mode_effect_strength));
        list.add(new Control(EditSession.Setting.keyedNumber(EditSession.Keyed.EFFECT_CURVE), win,
            "terminal.effect_curve", R.string.edit_mode_effect_curve));
        list.add(new Control(EditSession.Setting.keyedNumber(EditSession.Keyed.EFFECT_ASSISTANT), win,
            "terminal.effect_assistant", R.string.edit_mode_effect_assistant));
        // The Look tab's Effects, folded away until asked for.
        list.add(new Control(EditSession.Setting.keyedNumber(EditSession.Keyed.SCREEN_EVENTS), win,
            "terminal.screen_events", R.string.edit_mode_screen_events));
        list.add(new Control(EditSession.Setting.keyedNumber(EditSession.Keyed.COMPOSITE), win,
            "terminal.effect_composite", R.string.edit_mode_composite));
        list.add(new Control(EditSession.Setting.keyedNumber(EditSession.Keyed.IDLE_ANIMATIONS), win,
            "motion.idle_animations", R.string.edit_mode_idle_animations));
        list.add(new Control(EditSession.Setting.keyedChoice(EditSession.Keyed.IDLE_TEAR_RATE), win,
            "motion.idle_tear_rate", R.string.edit_mode_glitch_rate));
        // The Display tab: the Display's scale, then its touch and keyboard.
        list.add(new Control(EditSession.Setting.keyedNumber(EditSession.Keyed.DISPLAY_SCALE), win, null,
            R.string.edit_mode_display_scale));
        list.add(new Control(EditSession.Setting.keyedChoice(EditSession.Keyed.TOUCH_MODE), win, null,
            R.string.settings_x11_touch_mode_title));
        list.add(new Control(EditSession.Setting.keyedNumber(EditSession.Keyed.DISPLAY_ANDROID_KEYBOARD), win,
            null, R.string.settings_x11_android_keyboard_title));
        list.add(new Control(EditSession.Setting.keyedNumber(EditSession.Keyed.DISPLAY_AUTO_KEYBOARD), win,
            null, R.string.settings_x11_keyboard_follows_text_title));
        return Collections.unmodifiableList(list);
    }

    private static void own(@NonNull List<Control> list, @NonNull TrmxSurface surface,
                            @NonNull EditModeController.Card card, int opacityTitle, int blurTitle) {
        list.add(new Control(EditSession.Setting.own(surface, TrmxProperty.OPACITY), card,
            TrmxLookIds.of(surface, TrmxProperty.OPACITY), opacityTitle));
        list.add(new Control(EditSession.Setting.own(surface, TrmxProperty.BLUR), card,
            TrmxLookIds.of(surface, TrmxProperty.BLUR), blurTitle));
    }

    /** Every control edit mode holds. */
    @NonNull
    public static List<Control> all() {
        return ALL;
    }

    /** The control for {@code setting}; null for a setting no row changes. */
    @Nullable
    public static Control of(@NonNull EditSession.Setting setting) {
        for (Control control : ALL) if (control.setting.equals(setting)) return control;
        return null;
    }

    /** The control whose setting reads {@code name} as text ({@link EditSession.Setting#encode}); null for none. */
    @Nullable
    static Control named(@NonNull String name) {
        for (Control control : ALL) if (control.setting.encode().equals(name)) return control;
        return null;
    }

    /**
     * The registry id of the control a card row titled {@code titleRes} changes (a row's label: Tint,
     * Rim colour, Contrast…); null for a title no control has, or one with no id.
     */
    @Nullable
    public static String idOfTitle(int titleRes) {
        for (Control control : ALL) if (control.titleRes == titleRes) return control.id;
        return null;
    }

    /** The title of the control whose registry id is {@code id}; 0 for any other id. */
    public static int titleOf(@NonNull String id) {
        for (Control control : ALL) if (id.equals(control.id)) return control.titleRes;
        return 0;
    }

    /** The card holding the control whose registry id is {@code id}; null for any other id. */
    @Nullable
    public static EditModeController.Card cardOf(@NonNull String id) {
        for (Control control : ALL) if (id.equals(control.id)) return control.card;
        return null;
    }
}
