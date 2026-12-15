package com.termux.app.terminal.inappkeyboard;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Where {@link KeyboardOwner} keeps up or down across a launcher restart: one value in the
 * keyboard's own preferences file, written only when it changes. Runtime state, not a setting:
 * no settings page or backup reads it.
 */
public final class KeyboardOwnerPrefs implements KeyboardOwner.Store {

    /** The file, beside the app's own preferences. */
    static final String FILE = "keyboard_owner";
    /** {@link KeyboardOwner.Memory} by name. */
    static final String KEY_MEMORY = "memory";

    @NonNull private final SharedPreferences mPrefs;

    public KeyboardOwnerPrefs(@NonNull Context context) {
        mPrefs = context.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    @Nullable @Override
    public KeyboardOwner.Memory read() {
        String name = mPrefs.getString(KEY_MEMORY, null);
        if (name == null) return null;
        try {
            return KeyboardOwner.Memory.valueOf(name);
        } catch (IllegalArgumentException unknown) {
            return null;
        }
    }

    @Override
    public void write(@NonNull KeyboardOwner.Memory memory) {
        mPrefs.edit().putString(KEY_MEMORY, memory.name()).apply();
    }
}
