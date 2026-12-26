package com.termux.app.setup;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.home.HomeGestures;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

/** Home's double tap as the first launch offers it: the screen off, or nothing. */
final class HomeSleep {

    private static final HomeGestures.Gesture TAP = HomeGestures.Gesture.DOUBLE_TAP;

    private HomeSleep() {}

    /** On in the draft, or in the launcher while the draft has no answer. */
    static boolean on(@NonNull Context context, @NonNull FlowPicks picks) {
        if (picks.doubleTapSleep != null) return picks.doubleTapSleep;
        SharedPreferences store = store(context);
        return store != null
            && HomeGestures.parse(TAP, store.getString(TAP.key, null)) == HomeGestures.Action.LOCK_SCREEN;
    }

    /** Stores the draft's answer when it is another than the one there is. */
    static void save(@NonNull Context context, @NonNull FlowPicks picks) {
        SharedPreferences store = store(context);
        Boolean wanted = picks.doubleTapSleep;
        if (store == null || wanted == null) return;
        picks.doubleTapSleep = null;
        boolean now = on(context, picks);
        picks.doubleTapSleep = wanted;
        // Whatever else the double tap does stays, unless this was asked for.
        if (wanted != now) store.edit().putString(TAP.key,
            (wanted ? HomeGestures.Action.LOCK_SCREEN : HomeGestures.Action.NONE).value).apply();
    }

    @Nullable
    private static SharedPreferences store(@NonNull Context context) {
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context);
        return prefs == null ? null : prefs.getSharedPreferences();
    }
}
