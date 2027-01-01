package com.termux.app.chrome;

import androidx.annotation.Nullable;

/**
 * Where a Layered photo tells glass's shared frame which composed picture the row's rest wants
 * ({@link WallpaperBlurCache} outside tests; ticket 473). Main thread.
 */
public interface CompositionSink {

    /** The row moves: glass keeps the frame it has, and a re-cut in flight is dropped. */
    void holdComposition();

    /**
     * The row rests where the layers stand as {@code key} says
     * ({@link com.termux.app.wall.LayeredGlassFrame#FLAT} where they register, or with no layers);
     * {@code composer} draws them.
     */
    void wantComposition(long key, @Nullable WallpaperBlurCache.Composer composer);

    /**
     * The layers themselves changed (a new subject or front): every frame cut from the old ones
     * is let go, and glass keeps the one on screen only until its re-cut lands.
     */
    void layersChanged();

    /**
     * Each frame the row moves, after {@link #holdComposition}: the layers stand as {@code now}
     * says, with {@code behind} of the widget behind the subject there (0 to 1). Glass glides toward
     * the kept frame of the rest they head for, so it lands on it as the row does.
     */
    void glide(long now, float behind);
}
