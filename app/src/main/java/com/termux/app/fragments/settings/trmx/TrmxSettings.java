package com.termux.app.fragments.settings.trmx;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Build;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.preference.Preference;

import com.termux.R;
import com.termux.app.editmode.EditModeControls;
import com.termux.app.fragments.settings.StatusActionPreference;
import com.termux.app.settings.LauncherSettings;
import com.termux.app.settings.LauncherSettingsAdapters;
import com.termux.app.settings.UseAsAdapter;
import com.termux.app.terminal.TerminalActionDispatcher;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;
import com.termux.shared.termux.settings.registry.SettingDeclaration;
import com.termux.shared.termux.settings.registry.SettingDeclarations;
import com.termux.shared.termux.settings.registry.SettingsApplier;
import com.termux.shared.termux.settings.registry.SettingsFile;
import com.termux.shared.termux.settings.registry.SettingsRegistry;

/**
 * Trmx's Settings on the device: whether they are on, the registry and applier every row saves
 * through, what this phone shows, how a value reads on screen, and the two things every setting
 * row offers besides its own control: Reset and Copy as config.
 */
public final class TrmxSettings {

    private TrmxSettings() {}

    /**
     * Trmx's Settings is one page at a time on every screen: on a wide screen the root list that
     * would stand beside the page ({@code list}) and the line between them step aside.
     */
    public static void keepOnePane(@NonNull android.view.View list) {
        android.view.ViewParent parent = list.getParent();
        if (!(parent instanceof android.view.ViewGroup)) {
            list.setVisibility(android.view.View.GONE);
            return;
        }
        android.view.ViewGroup row = (android.view.ViewGroup) parent;
        for (int i = 0; i < row.getChildCount(); i++) {
            android.view.View child = row.getChildAt(i);
            if (child.getId() != R.id.settings) child.setVisibility(android.view.View.GONE);
        }
    }

    /** The app's one registry, with the device's adapters. */
    @NonNull
    public static SettingsRegistry registry(@NonNull Context context) {
        return LauncherSettings.registry(context, c -> LauncherSettingsAdapters.forDevice(c,
            () -> TerminalActionDispatcher.getInstance().redressChrome()));
    }

    @NonNull
    static SettingsApplier applier() {
        return LauncherSettings.applier();
    }

    /** Whether this build and phone show what {@code need} asks for. */
    static boolean has(@NonNull Context context, @NonNull TrmxSettingsTree.Need need) {
        switch (need) {
            case X11_SERVER: return com.termux.app.x11.X11ServerSupport.isAvailable(context);
            case WAYLAND: return com.termux.app.wayland.WaylandSupport.available();
            case TERMINAL_ENGINE: return com.termux.terminal.TerminalEngine.isAvailable();
            case GLASS_EFFECTS:
                return com.termux.app.chrome.FancierGlassPolicy.offered(android.os.Build.VERSION.SDK_INT);
            default: return true;
        }
    }

    /** Whether a group is offered here: Linux apps only in a build with the X server. */
    static boolean shows(@NonNull Context context, @NonNull TrmxSettingsTree.Group group) {
        return has(context, group.need);
    }

    /** Whether the setting row for {@code id} is shown on this phone. */
    static boolean shows(@NonNull Context context, @NonNull String id) {
        TrmxSettingsTree.Item item = TrmxSettingsTree.setting(id);
        return item != null && shows(context, item.group) && has(context, item.need);
    }

    /** Whether Use as is Terminal only, so Home's rows give way to one line. */
    public static boolean homeIsOff(@NonNull Context context) {
        return TERMUX_APP.USE_AS_TERMINAL.equals(registry(context).get(UseAsAdapter.ID));
    }

    /**
     * The line that stands where a row would do nothing while Home is off: "Home is off", and Change,
     * which turns Home on and then runs {@code changed}. No row goes grey for it.
     */
    @NonNull
    public static Preference homeOffLine(@NonNull Context context, @NonNull String key,
                                         @NonNull Runnable changed) {
        StatusActionPreference line = new StatusActionPreference(context, null);
        line.setKey(key);
        line.setPersistent(false);
        line.setState(context.getString(R.string.trmx_settings_home_off),
            context.getString(R.string.trmx_settings_home_off_change), StatusActionPreference.Tone.NEUTRAL);
        line.setOnPreferenceClickListener(row -> {
            SettingsRegistry.Change change = registry(context).set(UseAsAdapter.ID, TERMUX_APP.USE_AS_HOME).change();
            if (change != null) applier().apply(change);
            changed.run();
            return true;
        });
        return line;
    }

    /** {@code value} of {@code id} as its row shows it: a choice's label, On or Off, a number. */
    @NonNull
    static String label(@NonNull Context context, @NonNull SettingDeclaration declaration,
                        @NonNull String value) {
        switch (declaration.kind) {
            case BOOLEAN:
                return context.getString(Boolean.parseBoolean(value) ? R.string.trmx_settings_on
                    : R.string.trmx_settings_off);
            case CHOICE: {
                CharSequence[] labels = labels(context, declaration);
                int index = declaration.choices.indexOf(value);
                return index >= 0 && index < labels.length ? labels[index].toString() : value;
            }
            default:
                return value;
        }
    }

    /** The name on {@code id}'s row, in the app's language; {@code otherwise} for a setting with no row. */
    @NonNull
    public static String nameOf(@NonNull Context context, @NonNull String id, @NonNull String otherwise) {
        int name = TrmxSettingWords.nameOf(id);
        return name == 0 ? otherwise : context.getString(name);
    }

    /**
     * The name Settings search finds {@code id} by: its row's, else its control's in edit mode; 0
     * for a setting neither has, which only {@code launcherctl config} reaches.
     */
    @StringRes
    public static int foundAs(@NonNull String id) {
        int name = TrmxSettingWords.nameOf(id);
        return name != 0 ? name : EditModeControls.titleOf(id);
    }

    /** {@link #label} for the setting {@code id}; {@code otherwise} when there is no such setting. */
    @NonNull
    public static String valueOf(@NonNull Context context, @NonNull String id, @NonNull String value,
                                 @NonNull String otherwise) {
        SettingDeclaration declaration = registry(context).declaration(id);
        return declaration == null ? otherwise : label(context, declaration, value);
    }

    /** A choice's labels in its order: the row's own, else its names with a capital. */
    @NonNull
    static CharSequence[] labels(@NonNull Context context, @NonNull SettingDeclaration declaration) {
        // Which presets there are depends on the phone.
        if (declaration.id.equals(com.termux.app.settings.EffectsPresetAdapter.ID))
            return com.termux.app.settings.EffectsWords.labels(context, declaration.choices);
        TrmxSettingsTree.Item item = TrmxSettingsTree.setting(declaration.id);
        if (item != null && item.labelsRes != 0) {
            CharSequence[] labels = context.getResources().getTextArray(item.labelsRes);
            if (labels.length == declaration.choices.size()) return labels;
        }
        CharSequence[] labels = new CharSequence[declaration.choices.size()];
        for (int i = 0; i < labels.length; i++) {
            String name = declaration.choices.get(i).replace('_', ' ');
            labels[i] = name.isEmpty() ? name : Character.toUpperCase(name.charAt(0)) + name.substring(1);
        }
        return labels;
    }

    /** Puts {@code id} back on its default and refreshes the launcher; says so, or why not. */
    static boolean reset(@NonNull Context context, @NonNull String id) {
        SettingsRegistry registry = registry(context);
        SettingsRegistry.Outcome outcome = TrmxChanged.reset(registry, id);
        SettingsRegistry.Refusal refusal = outcome.refusal();
        if (refusal != null) {
            Toast.makeText(context, refusal.reason, Toast.LENGTH_SHORT).show();
            return false;
        }
        SettingsRegistry.Change change = outcome.change();
        if (change != null) {
            applier().apply(change);
            Toast.makeText(context, context.getString(R.string.trmx_settings_reset_done,
                TrmxSettingWords.name(context, change.declaration),
                label(context, change.declaration, change.newValue)),
                Toast.LENGTH_SHORT).show();
        }
        return true;
    }

    /** The row's terl.conf line, or null for a setting the file does not carry. */
    @Nullable
    static String configLine(@NonNull Context context, @NonNull String id) {
        return SettingsFile.line(registry(context), id);
    }

    /** Puts the row's terl.conf line on the clipboard (Settings' rows, and edit mode's cards' rows). */
    public static void copyAsConfig(@NonNull Context context, @NonNull String id) {
        String line = configLine(context, id);
        if (line == null) return;
        // Edit mode's Cursor animation row is the blink and the animation.
        if (id.equals(SettingDeclarations.TERMINAL_CURSOR_BLINK.id))
            line += "\n" + configLine(context, SettingDeclarations.TERMINAL_CURSOR_ANIMATION.id);
        ClipboardManager clipboard = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null) return;
        clipboard.setPrimaryClip(ClipData.newPlainText("terl.conf", line));
        // Android 13 shows its own note of what was copied.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(context, context.getString(R.string.trmx_settings_copied, line),
                Toast.LENGTH_SHORT).show();
        }
    }
}
