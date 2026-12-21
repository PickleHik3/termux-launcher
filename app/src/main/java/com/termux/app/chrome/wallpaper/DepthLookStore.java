package com.termux.app.chrome.wallpaper;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.ai.LayeredStore;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import java.io.File;
import java.util.List;

/**
 * Where {@link DepthLook} is kept: one JSON value under {@link TERMUX_APP#KEY_WALLPAPER_DEPTH_LOOK}
 * in the launcher's preferences. The one reader and writer of that key.
 *
 * <p>Before the look moved to the launcher, each Layered photo's choices kept its own. The first
 * read on a worker ({@link #seeded}) takes the look of the Layered photo on the wallpaper (else the
 * newest one made) and stores it, so an upgrade keeps the clock the user had.</p>
 */
public final class DepthLookStore {

    private DepthLookStore() {}

    /** The stored look; {@link DepthLook#FIRST} while none is stored. Any thread; reads no file. */
    @NonNull
    public static DepthLook read(@Nullable SharedPreferences prefs) {
        DepthLook look = prefs == null ? null : DepthLook.parse(prefs.getString(TERMUX_APP.KEY_WALLPAPER_DEPTH_LOOK, null));
        return look != null ? look : DepthLook.FIRST;
    }

    /** Stores {@code look}; true when it was written. Worker thread: the write is a commit. */
    @WorkerThread
    public static boolean write(@Nullable SharedPreferences prefs, @NonNull DepthLook look) {
        if (prefs == null) return false;
        return prefs.edit().putString(TERMUX_APP.KEY_WALLPAPER_DEPTH_LOOK, look.toJson()).commit();
    }

    /**
     * The stored look, seeded first when none is: from the old per-photo values of the Layered
     * photo the wallpaper is drawn from, else of the newest made one, else {@link DepthLook#FIRST}.
     * Worker thread: it may read a choices file and commit.
     */
    @WorkerThread
    @NonNull
    public static DepthLook seeded(@NonNull Context app, @Nullable SharedPreferences prefs) {
        return seeded(LayeredStore.root(app), prefs);
    }

    /** {@link #seeded(Context, SharedPreferences)} over the Layered photos in {@code layeredRoot}. Worker thread. */
    @WorkerThread
    @NonNull
    public static DepthLook seeded(@NonNull File layeredRoot, @Nullable SharedPreferences prefs) {
        if (prefs == null) return DepthLook.FIRST;
        if (prefs.contains(TERMUX_APP.KEY_WALLPAPER_DEPTH_LOOK)) return read(prefs);
        DepthLook old = oldLook(layeredRoot, prefs.getString(TERMUX_APP.KEY_WALLPAPER_LAYERED_PHOTO, ""));
        DepthLook look = old != null ? old : DepthLook.FIRST;
        write(prefs, look);
        return look;
    }

    /** {@link #seeded(Context, SharedPreferences)} with the launcher's own preferences. Worker thread. */
    @WorkerThread
    @NonNull
    public static DepthLook seeded(@NonNull Context app) {
        return seeded(app, prefsOf(app));
    }

    /** {@link #write(SharedPreferences, DepthLook)} into the launcher's own preferences. Worker thread. */
    @WorkerThread
    public static boolean write(@NonNull Context app, @NonNull DepthLook look) {
        return write(prefsOf(app), look);
    }

    @Nullable
    private static SharedPreferences prefsOf(@NonNull Context app) {
        TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(app, false);
        return preferences == null ? null : preferences.getSharedPreferences();
    }

    /** The old per-photo look of {@code activeId} in {@code root}, else of the newest made photo; null for none. */
    @WorkerThread
    @Nullable
    static DepthLook oldLook(@NonNull File root, @Nullable String activeId) {
        String id = activeId == null ? "" : activeId.trim();
        if (!id.isEmpty()) {
            try {
                DepthLook look = DepthLook.ofOldChoices(LayeredStore.readChoicesJson(LayeredStore.dirIn(root, id)));
                if (look != null) return look;
            } catch (IllegalArgumentException ignored) {
                // Not a folder name: fall through to the newest.
            }
        }
        List<LayeredStore.Entry> made = LayeredStore.listIn(root);
        if (made.isEmpty()) return null;
        return DepthLook.ofOldChoices(LayeredStore.readChoicesJson(LayeredStore.dirIn(root, made.get(0).id)));
    }
}
