package com.termux.app.chrome.scene;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * What edit mode's Wallpaper card is trying on the live screen, held in memory only: the scene
 * plays it in place of the stored choice, and a video plays from its staging folder. Nothing here
 * touches the stored choice or the stored video, so a process that dies mid-visit comes back on
 * what the user confirmed. One owner at a time (the card's host); only the owner changes or ends it.
 */
public final class ScenePreview {

    private ScenePreview() {}

    private static final class Entry {
        @NonNull final Object owner;
        @NonNull final WallpaperMotion motion;
        @Nullable final File videoDir;

        Entry(@NonNull Object owner, @NonNull WallpaperMotion motion, @Nullable File videoDir) {
            this.owner = owner;
            this.motion = motion;
            this.videoDir = videoDir;
        }
    }

    /** Written on main (and by {@link #retarget} on the host's worker); read from any thread. */
    @Nullable private static volatile Entry sEntry;
    private static final List<Runnable> LISTENERS = new ArrayList<>();

    /** Plays {@code motion} in place of the stored choice; a video from {@code videoDir}. */
    @MainThread
    public static void show(@NonNull Object owner, @NonNull WallpaperMotion motion, @Nullable File videoDir) {
        sEntry = new Entry(owner, motion, motion.kind == WallpaperMotion.Kind.VIDEO ? videoDir : null);
        notifyListeners();
    }

    /** The stored choice plays again, when {@code owner} holds the preview. */
    @MainThread
    public static void clear(@NonNull Object owner) {
        Entry e = sEntry;
        if (e == null || e.owner != owner) return;
        sEntry = null;
        notifyListeners();
    }

    /**
     * The previewed video's folder moved (Done promoted it): readers follow it without a refresh,
     * so the scene never looks for the files where they were. Any thread.
     */
    public static void retarget(@NonNull Object owner, @NonNull File videoDir) {
        Entry e = sEntry;
        if (e == null || e.owner != owner || e.videoDir == null) return;
        sEntry = new Entry(owner, e.motion, videoDir);
    }

    /** The previewed choice, or null when the stored one plays. */
    @Nullable
    public static WallpaperMotion motion() {
        Entry e = sEntry;
        return e == null ? null : e.motion;
    }

    /** The previewed video's folder, or null when no video is previewed. */
    @Nullable
    public static File videoDir() {
        Entry e = sEntry;
        return e == null ? null : e.videoDir;
    }

    /** Whether {@code owner} holds the preview. */
    public static boolean ownedBy(@NonNull Object owner) {
        Entry e = sEntry;
        return e != null && e.owner == owner;
    }

    /** {@code listener} runs on main after every {@link #show} and {@link #clear}. */
    @MainThread
    public static void addListener(@NonNull Runnable listener) {
        if (!LISTENERS.contains(listener)) LISTENERS.add(listener);
    }

    @MainThread
    public static void removeListener(@NonNull Runnable listener) {
        LISTENERS.remove(listener);
    }

    private static void notifyListeners() {
        for (Runnable r : new ArrayList<>(LISTENERS)) r.run();
    }
}
