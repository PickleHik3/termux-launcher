package com.termux.app.assistant.phone;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

import com.termux.privileged.PrivilegedPolicyStore;

import java.util.Collections;
import java.util.Set;
import java.util.TreeSet;

/**
 * Whether Phone control is on, and the apps the user closed to it. In a file of its own and no launcher setting: what
 * can change those, {@code launcherctl} and the Assistant's own tool among them, must not switch this on.
 */
public final class PhoneSettings {
    private static final String FILE = "assistant_phone", ON = "on", CLOSED = "closed";

    private final Context app;
    private final SharedPreferences store;

    public PhoneSettings(@NonNull Context context) {
        app = context.getApplicationContext();
        store = context.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public boolean isOn() {
        return store.getBoolean(ON, false);
    }

    public void setOn(boolean on) {
        store.edit().putBoolean(ON, on).apply();
        PrivilegedPolicyStore.setLaneNeeded(app, on);
    }

    /** The packages the user closed. */
    @NonNull
    public Set<String> closed() {
        return new TreeSet<>(store.getStringSet(CLOSED, Collections.emptySet()));
    }

    public void setClosed(@NonNull Set<String> packages) {
        store.edit().putStringSet(CLOSED, new TreeSet<>(packages)).apply();
    }
}
