package com.termux.app.chrome.wallpaper;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.app.chrome.ManagedWallpaper;
import com.termux.app.chrome.WallpaperPictureReader;
import com.termux.app.chrome.WallpaperSourceFacts;
import com.termux.app.chrome.scene.ShaderStore;
import com.termux.app.chrome.scene.WallpaperMotion;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.io.File;

/**
 * The one answer to "what is on Home": its {@link Kind}, its picture, and the original kept for it.
 * A wallpaper set from outside the launcher (another app, the system picker) is {@link Kind#FOREIGN}
 * by the same check {@link WallpaperSourceFacts#managedOnScreen} makes (the stored managed id is the
 * system's current one, or the picture is the launcher's own), and a foreign wallpaper has no kept
 * original: the one on disk belongs to a photo that is no longer on Home, so it is never offered
 * rather than cleaned up behind someone's back.
 *
 * <p>The launcher's own sets go through here too ({@link #keepSet}, {@link #liveSet}, {@link #adopt},
 * {@link #clear}), so which original is kept is decided in one place. Sits under
 * {@link PendingWallpaper.Port}: the commit's transaction order is the port's. Reads are blocking
 * (the system id is a binder call): off the main thread.</p>
 */
public final class HomeWallpaper {

    /** What Home shows. */
    public enum Kind {
        /** A photo the launcher set (a managed photo, or its own app-only photo). */
        PHOTO,
        /** A Layered photo the launcher set. */
        LAYERED,
        /** A shader the launcher runs. */
        SHADER,
        /** A video the launcher plays. */
        VIDEO,
        /** Set outside the launcher: the launcher knows nothing of it but what Android says. */
        FOREIGN
    }

    /**
     * Why a photo is being set on Home, which decides whether it becomes the kept original (the
     * photo Depth effects is made from). Every route into {@link WallpaperSlots} names one.
     */
    public enum SetKind {
        /** A photo the user chose (launcherctl, a settings restore): the kept original. */
        CHOSEN_PHOTO(true),
        /** Edit mode's commit: it keeps its own original ({@link PendingWallpaper.Port#keepOriginal}). */
        EDIT_COMMIT(false),
        /** A Layered photo's set: the picture is made from the kept one. */
        LAYERED(false),
        /** A photo put back from the memory kept while a live wallpaper ran: the kept original again. */
        LIVE_RESTORE(true),
        /** Home's picture set again after a retired live wallpaper: it puts back what is already kept. */
        RETIRED_REAPPLY(false);

        private final boolean mKeeps;

        SetKind(boolean keeps) {
            mKeeps = keeps;
        }

        /** Whether a set of this kind that reached Home keeps its picture as the original. */
        public boolean keepsOriginal() {
            return mKeeps;
        }
    }

    /** What the platform and the launcher's stores say; a fake in tests. All blocking. */
    interface Port {
        /** The system wallpaper's id, or -1 when it cannot be read. */
        int systemWallpaperId();
        /** The id the launcher stored when it last set a managed photo (0 when none). */
        int storedWallpaperId();
        /** The managed copy is the launcher's own (never given to Android). */
        boolean appOnly();
        /** The managed exact copy is on disk. */
        boolean managedPresent();
        /** The active Layered photo's id; empty when none. */
        @NonNull String layeredId();
        /** The active motion choice. */
        @NonNull WallpaperMotion motion();
        /** The managed exact copy's file. */
        @NonNull File managedFile();
    }

    /** What is on Home right now, as one value. */
    public static final class Now {
        @NonNull public final Kind kind;
        /** The managed picture Home wears; null when it has none on disk. */
        @Nullable public final File picture;
        /** The original kept for the photo on Home; null when none, and always null when foreign. */
        @Nullable public final File original;
        /** {@link PhotoOriginals#identity} of {@link #original}; empty when none. */
        @NonNull public final String originalIdentity;

        Now(@NonNull Kind kind, @Nullable File picture, @Nullable File original, @NonNull String identity) {
            this.kind = kind;
            this.picture = picture;
            this.original = original;
            this.originalIdentity = identity;
        }
    }

    @NonNull private final PhotoOriginals mOriginals;
    @NonNull private final Port mPort;

    HomeWallpaper(@NonNull PhotoOriginals originals, @NonNull Port port) {
        mOriginals = originals;
        mPort = port;
    }

    @NonNull
    public static HomeWallpaper of(@NonNull Context context) {
        Context app = context.getApplicationContext();
        return new HomeWallpaper(PhotoOriginals.of(app), new AndroidPort(app));
    }

    /** Whether the wallpaper on Home was set outside the launcher. Blocking. */
    @WorkerThread
    public boolean isForeign() {
        int system = mPort.systemWallpaperId();
        // An id that cannot be read says nothing: the launcher's own photo is not called foreign for it.
        if (system < 0) return false;
        return !WallpaperSourceFacts.of(mPort.storedWallpaperId(), system, mPort.managedPresent(),
            0L, 0L, 0, 0, mPort.appOnly()).managedOnScreen();
    }

    /** What is on Home now. Blocking. */
    @WorkerThread
    @NonNull
    public Now now() {
        File exact = mPort.managedFile();
        File picture = mPort.managedPresent() ? exact : null;
        WallpaperMotion motion = mPort.motion();
        if (motion.kind == WallpaperMotion.Kind.VIDEO) return new Now(Kind.VIDEO, picture, null, "");
        if (motion.kind == WallpaperMotion.Kind.SHADER) return new Now(Kind.SHADER, picture, null, "");
        if (isForeign()) return new Now(Kind.FOREIGN, picture, null, "");
        Kind kind = mPort.layeredId().isEmpty() ? Kind.PHOTO : Kind.LAYERED;
        File original = mOriginals.current();
        return new Now(kind, picture, original, original == null ? "" : mOriginals.identity());
    }

    /** The photo Depth effects is made from: the kept original, none when Home is foreign. Blocking. */
    @WorkerThread
    @Nullable
    public File keptOriginal() {
        return isForeign() ? null : mOriginals.current();
    }

    /** {@link #keptOriginal}'s identity; empty when none. Blocking. */
    @WorkerThread
    @NonNull
    public String keptIdentity() {
        return isForeign() ? "" : mOriginals.identity();
    }

    /**
     * A photo the launcher set, of {@code kind}: when it reached Home ({@code home}) and the kind
     * keeps ({@link SetKind#keepsOriginal}) it becomes the kept original, so Depth effects is made
     * from the picture on screen. One that cannot be kept clears the old one rather than leave
     * another photo's. A Lock-only set changes nothing. Call after the set landed, under the same
     * hold of the wallpaper lock.
     */
    @WorkerThread
    public void keepSet(@NonNull SetKind kind, @NonNull File photo, boolean home) {
        if (!home || !kind.keepsOriginal()) return;
        WallpaperMutationLock.lock();
        try {
            if (!mOriginals.adopt(photo)) mOriginals.clear();
        } finally {
            WallpaperMutationLock.unlock();
        }
    }

    /** A live wallpaper (a scene) was set: Home is no photo's, so no original is kept. */
    @WorkerThread
    public void liveSet() {
        mOriginals.clear();
    }

    /** Edit mode's commit keeps the original of the picture it set ({@link PendingWallpaper.Port#keepOriginal}). */
    @WorkerThread
    public boolean adopt(@NonNull File original) {
        return mOriginals.adopt(original);
    }

    /** {@code original} is the kept one again, as the one it was: {@code identity} is what it had then, null where that is not known. */
    @WorkerThread
    public boolean adopt(@NonNull File original, @Nullable String identity) {
        return mOriginals.adopt(original, identity);
    }

    /** Edit mode's commit clears it ({@link PendingWallpaper.Port#clearOriginal}). */
    @WorkerThread
    public void clear() {
        mOriginals.clear();
    }

    /** The real port: WallpaperManager, the launcher's preferences and its managed file. */
    private static final class AndroidPort implements Port {
        @NonNull private final Context mApp;

        AndroidPort(@NonNull Context app) {
            mApp = app;
        }

        @Nullable
        private TermuxAppSharedPreferences prefs() {
            return TermuxAppSharedPreferences.build(mApp, false);
        }

        @Override public int systemWallpaperId() {
            return ManagedWallpaper.currentSystemWallpaperId(mApp);
        }

        @Override public int storedWallpaperId() {
            TermuxAppSharedPreferences prefs = prefs();
            return prefs == null ? 0 : prefs.getManagedWallpaperSystemId();
        }

        @Override public boolean appOnly() {
            TermuxAppSharedPreferences prefs = prefs();
            return prefs != null && prefs.isWallpaperAppOnly();
        }

        @Override public boolean managedPresent() {
            return managedFile().isFile();
        }

        @NonNull @Override public String layeredId() {
            TermuxAppSharedPreferences prefs = prefs();
            return prefs == null ? "" : LayeredPhotoWallpaper.activeId(prefs.getSharedPreferences());
        }

        @NonNull @Override public WallpaperMotion motion() {
            TermuxAppSharedPreferences prefs = prefs();
            return prefs == null ? WallpaperMotion.photo() : ShaderStore.readMotion(prefs.getSharedPreferences());
        }

        @NonNull @Override public File managedFile() {
            return WallpaperPictureReader.managedWallpaperExactFile(mApp);
        }
    }
}
