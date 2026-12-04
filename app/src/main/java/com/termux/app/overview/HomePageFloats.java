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

    /** What moves a window to a place and hides it ({@code TilingDesktop#moveWindow}, {@code #setWindowMinimised}). */
    public interface Mover {
        boolean moveWindow(long windowId, @NonNull Place place);

        boolean setWindowMinimised(long windowId, boolean minimised);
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

    /** The ids of the minimised floating windows on Home page {@code page}, a subset of {@link #on}. */
    @NonNull
    public static long[] hiddenOn(@NonNull TilingStack stack, int page) {
        List<TilingWindow> floats = stack.homeFloats(page);
        int count = 0;
        for (TilingWindow window : floats) if (window.isMinimised()) count++;
        if (count == 0) return NONE;
        long[] ids = new long[count];
        int next = 0;
        for (TilingWindow window : floats) if (window.isMinimised()) ids[next++] = window.id();
        return ids;
    }

    /**
     * Moves each of {@code ids} that is still a float on another Home page back onto page
     * {@code page}, hiding again those of {@code hidden} that were; a window closed or sent to a
     * Workspace since stays where it is. {@code stack} is read after the page is back.
     */
    public static void putBack(@NonNull TilingStack stack, @NonNull Mover mover, @NonNull long[] ids,
                               @NonNull long[] hidden, int page) {
        for (long id : ids) {
            Place at = stack.placeOf(id);
            if (at == null || !at.isHome() || at.homePage() == page) continue;
            if (!mover.moveWindow(id, Place.home(page))) continue;
            for (long h : hidden) if (h == id) mover.setWindowMinimised(id, true);
        }
    }
}
