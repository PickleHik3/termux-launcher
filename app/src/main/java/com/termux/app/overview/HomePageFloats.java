package com.termux.app.overview;

import androidx.annotation.NonNull;

import com.termux.app.tiling.Place;
import com.termux.app.tiling.TilingStack;
import com.termux.app.tiling.TilingWindow;

import java.util.List;

/**
 * The floating windows of a Home page that is removed and put back by Undo: removing the page
 * moves them to the last page left, so Undo moves the same windows back to the page it returns.
 */
public final class HomePageFloats {

    /** What moves a window to a place ({@code TilingDesktop#moveWindow}). */
    public interface Mover {
        boolean moveWindow(long windowId, @NonNull Place place);
    }

    private static final long[] NONE = new long[0];

    private HomePageFloats() {}

    /** The ids of the floating windows on Home page {@code page} of {@code stack}, in order. */
    @NonNull
    public static long[] on(@NonNull TilingStack stack, int page) {
        List<TilingWindow> floats = stack.homeFloats(page);
        if (floats.isEmpty()) return NONE;
        long[] ids = new long[floats.size()];
        for (int i = 0; i < ids.length; i++) ids[i] = floats.get(i).id();
        return ids;
    }

    /**
     * Moves each of {@code ids} that is still a float on another Home page back onto page
     * {@code page}; a window closed or sent to a Workspace since stays where it is. {@code stack}
     * is read after the page is back.
     */
    public static void putBack(@NonNull TilingStack stack, @NonNull Mover mover, @NonNull long[] ids, int page) {
        for (long id : ids) {
            Place at = stack.placeOf(id);
            if (at == null || !at.isHome() || at.homePage() == page) continue;
            mover.moveWindow(id, Place.home(page));
        }
    }
}
