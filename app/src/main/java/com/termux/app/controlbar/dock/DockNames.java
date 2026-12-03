package com.termux.app.controlbar.dock;

import androidx.annotation.NonNull;

import com.termux.app.terminal.io.ExtraKeyEligibility;
import com.termux.shared.termux.extrakeys.ExtraKeysConstants;

import java.util.Locale;

/**
 * What the device knows by name, for {@link DockLayoutText#parse}: a key is a name the terminal
 * sends ({@code esc}, {@code f5}) or one character, and an action is a tool the launcher
 * classifies ({@code wall.go}). A word that is neither stays a problem, so a button used before it
 * is defined is refused instead of being read as a key.
 */
public final class DockNames implements DockLayoutText.Names {

    @NonNull public static final DockNames INSTANCE = new DockNames();

    private DockNames() {}

    @Override
    public boolean isKey(@NonNull String name) {
        if (name.isEmpty()) return false;
        if (name.codePointCount(0, name.length()) == 1) return true;
        return ExtraKeysConstants.PRIMARY_KEY_CODES_FOR_STRINGS.containsKey(name.toUpperCase(Locale.ROOT));
    }

    @Override
    public boolean isAction(@NonNull String id) {
        return ExtraKeyEligibility.classifies(id);
    }
}
