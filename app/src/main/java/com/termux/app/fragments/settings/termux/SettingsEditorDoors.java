package com.termux.app.fragments.settings.termux;

import android.app.ActivityOptions;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;

import com.termux.app.TermuxActivity;
import com.termux.app.fragments.settings.SettingsMotion;
import com.termux.app.fragments.settings.SettingsTransitions;
import com.termux.app.surfaces.AppearanceEditorEntry;
import com.termux.app.surfaces.EditorCard;
import com.termux.app.surfaces.EditorDoor;

/**
 * The Settings rows that open an editor over the live launcher rather than a page of rows: the
 * root's Appearance row, the Appearance rows at the top of Home, Terminal and Keyboard (each on its own object's card);
 * a search hit on a row the editor holds (SettingsTree's Appearance door) opens it too. The launcher
 * comes forward growing out of the row that opened it (the window's scale-up from the row's
 * bounds: the container transform's equivalent across two activities), or at once under reduced
 * motion. Every one of these marks its Intent {@code EXTRA_APPEARANCE_FROM_SETTINGS}, so closing
 * the editor comes back to Settings.
 */
public final class SettingsEditorDoors {

    private SettingsEditorDoors() {}

    /**
     * The Intent that opens the Appearance editor on {@code card} (null: at rest), marked as coming
     * from Settings and naming {@code door}, whose line the launcher logs. Every Settings door into
     * the editor is built here.
     */
    @NonNull
    public static Intent editorIntent(@NonNull Context context, @Nullable EditorCard card,
                                      @NonNull EditorDoor door) {
        return AppearanceEditorEntry.intent(context, card, true, door);
    }

    /**
     * The card that holds a searchable Settings row the editor owns (SettingsTree's Appearance
     * door), by the row's key. Home's rows (icon and label size, folders, widget numerals, page
     * indicator, wallpaper scrolling, widgets on glass) are the Home card's; the status bar's
     * switches and clock the Status bar card's; the terminal's effects and panes the
     * Terminal card's; the floating and split keyboard sizes the Keyboard card's. Every other row
     * the editor holds (theme, wallpaper, colours, icons, full screen), and any key not listed,
     * is Global's.
     */
    @NonNull
    public static EditorCard cardForSearchKey(@Nullable String key) {
        if (key == null) return EditorCard.APPEARANCE;
        if (isHomeOnlyKey(key)) return EditorCard.HOME;
        switch (key) {
            case "top_pane_clock_am_pm":
            case "status_widget_cpu":
            case "status_widget_gpu":
            case "status_widget_font_toggle":
            case "status_row_order":
            case "status_widget_ram":
            case "status_widget_battery":
            case "status_widget_media":
            case "status_widget_weather":
            case "status_widget_weather_fahrenheit":
                return EditorCard.STATUS;
            case "terminal_cursor_trail_style":
            case "terminal_retro_effect":
            case "terminal_retro_strength":
            case "terminal_retro_curve":
            case "terminal_screen_events":
            case "terminal_retro_composite":
            case "split_pane_controls":
            case "pane_dwindle_default":
            case "pane_focus_grows":
                return EditorCard.TERMINAL;
            case "in_app_keyboard_floating_width":
            case "in_app_keyboard_floating_height":
            case "in_app_keyboard_split_gap":
                return EditorCard.KEYBOARD;
            default:
                return EditorCard.APPEARANCE;
        }
    }

    /**
     * Whether {@code key} is a row of the Home card, which Use as Terminal only takes away: a
     * search that hides Home's section hides these hits too.
     */
    public static boolean isHomeOnlyKey(@NonNull String key) {
        switch (key) {
            case "widgets_on_glass":
            case "app_launcher_home_icon_scale":
            case "app_launcher_home_label_size":
            case "app_launcher_home_label_two_lines":
            case "app_launcher_home_label_shadow":
            case "app_launcher_home_folder_density":
            case "app_launcher_builtin_widget_style":
            case "app_launcher_home_page_indicator":
            case "wallpaper_parallax":
                return true;
            default:
                return false;
        }
    }

    /**
     * Opens the editor from {@code row} on {@code page}, on the card {@code door} opens (the door
     * table, {@link EditorDoor#cardFor}).
     */
    public static void openEditor(@NonNull PreferenceFragmentCompat page, @NonNull Preference row,
                                  @NonNull EditorDoor door) {
        Context context = page.getContext();
        if (context == null) return;
        open(page, row, editorIntent(context, door.cardFor(null, null), door));
    }

    /** The Intent that opens Edit pages over Home, marked as coming from Settings. */
    @NonNull
    public static Intent homePagesEditorIntent(@NonNull Context context) {
        Intent intent = new Intent(context, TermuxActivity.class);
        intent.putExtra(TermuxActivity.EXTRA_HOME_PAGES_EDITOR, true);
        intent.putExtra(TermuxActivity.EXTRA_APPEARANCE_FROM_SETTINGS, true);
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return intent;
    }

    /**
     * The Intent that opens edit mode over the live desktop on the card {@code card} names
     * ({@link com.termux.app.editmode.EditModeDoor#EXTRA_CARD}): a Settings search hit on a look.
     */
    @NonNull
    public static Intent editModeIntent(@NonNull Context context, @NonNull String card) {
        Intent intent = new Intent(context, TermuxActivity.class);
        intent.putExtra(com.termux.app.editmode.EditModeDoor.EXTRA_CARD, card);
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return intent;
    }

    /**
     * The Intent that opens the Dock editor over the live desktop (ADR 0051). It carries the
     * keys-editor extra: with the Trmx desktop on, the launcher answers that door with the Dock
     * editor, as it does every other way into the old extra-keys editor.
     */
    @NonNull
    public static Intent dockEditorIntent(@NonNull Context context) {
        Intent intent = new Intent(context, TermuxActivity.class);
        intent.putExtra(TermuxActivity.EXTRA_EDIT_EXTRA_KEYS, true);
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return intent;
    }

    /** Setup's pages over the launcher, with the choices as they stand. */
    @NonNull
    public static Intent rerunSetupIntent(@NonNull Context context) {
        return new Intent(context, TermuxActivity.class)
            .putExtra(TermuxActivity.EXTRA_RERUN_SETUP, true)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    }

    /** Starts {@code intent} from {@code row} on {@code page}, growing out of the row. */
    public static void open(@NonNull PreferenceFragmentCompat page, @NonNull Preference row,
                            @NonNull Intent intent) {
        Context context = page.getContext();
        if (context == null) return;
        page.startActivity(intent, growFrom(context, SettingsTransitions.rowView(page, row)));
    }

    /** The scale-up from {@code row}'s bounds, or null (the system's own motion) when it cannot or should not. */
    @Nullable
    static Bundle growFrom(@NonNull Context context, @Nullable View row) {
        if (row == null || row.getWidth() == 0 || SettingsMotion.isInstant(context)) return null;
        return ActivityOptions.makeScaleUpAnimation(row, 0, 0, row.getWidth(), row.getHeight()).toBundle();
    }
}
