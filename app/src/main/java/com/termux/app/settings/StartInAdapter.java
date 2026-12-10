package com.termux.app.settings;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.tiling.HomePlacePolicy;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;
import com.termux.shared.termux.settings.registry.SettingAdapter;
import com.termux.shared.termux.settings.registry.SettingDeclaration;
import com.termux.shared.termux.settings.registry.SettingRefresh;
import com.termux.shared.termux.settings.registry.SettingsRegistry;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Start in under Terl (ADR 0051 §6): Home or Workspace, where the launcher opens and where the
 * Home button goes ({@link HomePlacePolicy}). It keeps v1's key; a stored Display or Assistant,
 * which are windows under Terl, reads as Home and is left as stored until a choice is made.
 *
 * <p>It is registered whether Terl is on or not (the registry is built once per process and Terl
 * can be switched on later); while Terl is off the old launcher keeps its own Start in with its
 * pages, so a write here is refused instead of stored where nothing reads it.
 */
public final class StartInAdapter implements SettingAdapter {

    /** The id the registry lists it under. */
    public static final String ID = "home.start_in";

    /** Where Start in is kept; the device's is the app's preferences. */
    public interface Store {
        /** The stored word, or null when nothing is stored. */
        @Nullable
        String read();

        void write(@NonNull String value);

        /** Whether this Start in is the one in force: the Terl desktop is on. */
        default boolean applies() {
            return true;
        }
    }

    @NonNull
    public static final SettingDeclaration DECLARATION = SettingDeclaration.choice(ID,
        SettingDeclaration.Store.APP_PREFERENCES, TERMUX_APP.KEY_LAUNCHER_START_IN,
        Arrays.asList(TERMUX_APP.LAUNCHER_START_IN_HOME, TERMUX_APP.LAUNCHER_START_IN_TERMINAL),
        Arrays.asList(TERMUX_APP.LAUNCHER_START_IN_HOME, TERMUX_APP.LAUNCHER_START_IN_TERMINAL),
        TERMUX_APP.DEFAULT_LAUNCHER_START_IN, false, SettingRefresh.LISTENER)
        .described("Home", "Where the launcher opens and where the Home button takes you: a Home page or "
            + "Workspace 1. Chosen in Overview: hold its card and pick Set as home.")
        .saidAs("open on my terminal", "make the workspace my home screen",
            "home button should go to my terminal");

    @NonNull private final Store mStore;

    public StartInAdapter(@NonNull Store store) {
        mStore = store;
    }

    /** The device's Start in, over the app's preferences. */
    @NonNull
    public static Store over(@NonNull Context context) {
        return new Store() {
            @Nullable @Override public String read() {
                TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context);
                return prefs == null ? null : prefs.getLauncherStartIn();
            }

            @Override public void write(@NonNull String value) {
                TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context);
                if (prefs == null) return;
                prefs.setLauncherStartIn(value);
                // The user's own choice: the old launcher's is not carried over it afterwards.
                android.content.SharedPreferences store = prefs.getSharedPreferences();
                if (store != null) store.edit().putBoolean(HomePlacePolicy.KEY_START_IN_SETTLED, true).apply();
            }

            @Override public boolean applies() {
                TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context);
                return prefs != null && prefs.isTerlDesktopEnabled();
            }
        };
    }

    @Nullable
    @Override
    public SettingDeclaration declaration(@NonNull String id) {
        return ID.equals(id) ? DECLARATION : null;
    }

    @NonNull
    @Override
    public List<SettingDeclaration> declarations() {
        return Collections.singletonList(DECLARATION);
    }

    @NonNull
    @Override
    public String get(@NonNull SettingDeclaration declaration) {
        return HomePlacePolicy.StartIn.read(mStore.read()) == HomePlacePolicy.StartIn.WORKSPACE
            ? TERMUX_APP.LAUNCHER_START_IN_TERMINAL : TERMUX_APP.LAUNCHER_START_IN_HOME;
    }

    @Nullable
    @Override
    public SettingsRegistry.Refusal check(@NonNull SettingDeclaration declaration,
                                          @NonNull String value) {
        if (parse(value) == null) {
            return new SettingsRegistry.Refusal(
                ID + " is one of " + DECLARATION.allowed(), DECLARATION.allowed());
        }
        return mStore.applies() ? null : new SettingsRegistry.Refusal(
            ID + " applies with the Terl desktop on", DECLARATION.allowed());
    }

    @NonNull
    @Override
    public SettingsRegistry.Outcome set(@NonNull SettingDeclaration declaration,
                                        @NonNull String value) {
        SettingsRegistry.Refusal refusal = check(declaration, value);
        String next = parse(value);
        if (refusal != null || next == null) {
            return refusal != null ? refusal : new SettingsRegistry.Refusal(
                ID + " is one of " + DECLARATION.allowed(), DECLARATION.allowed());
        }
        String old = get(declaration);
        // Written even when it equals what was shown: the choice is then the user's own, which
        // the store marks, and a stored Display or Assistant becomes the word it read as.
        mStore.write(next);
        return new SettingsRegistry.Change(DECLARATION, old, next);
    }

    @Nullable
    private static String parse(@NonNull String value) {
        String word = value.trim().toLowerCase(Locale.ROOT);
        return DECLARATION.choices.contains(word) ? word : null;
    }
}
