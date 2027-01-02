package com.termux.app.launcher.widget;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

/**
 * The widgets of other apps that a saved state of the launcher could put back on Home. Android forgets a widget once its host
 * ID is given back, so such an ID is kept for as long as a state names it.
 */
public final class WidgetsInStates {
    private static final String PREFS = "widgets_in_states", KEY = "ids";

    private WidgetsInStates() {
    }

    /** {@code ids} are all that the saved states name now. */
    public static void are(@NonNull Context context, @NonNull Collection<Integer> ids) {
        Set<String> named = new HashSet<>();
        for (int id : ids) named.add(String.valueOf(id));
        if (!named.equals(held(context))) prefs(context).edit().putStringSet(KEY, named).apply();
    }

    static boolean holds(@NonNull Context context, int id) {
        return held(context).contains(String.valueOf(id));
    }

    @NonNull
    private static Set<String> held(@NonNull Context context) {
        return prefs(context).getStringSet(KEY, java.util.Collections.emptySet());
    }

    @NonNull
    private static SharedPreferences prefs(@NonNull Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
