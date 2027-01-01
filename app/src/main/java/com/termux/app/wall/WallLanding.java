package com.termux.app.wall;

import androidx.annotation.NonNull;
import com.termux.app.page.PageKind;

/**
 * What the wall tells the activity about where it is going and where it came to rest. Main thread
 * only.
 */
public interface WallLanding {

    /** The row's pages, or the one in front, may have changed: heard before {@link #committed} and {@link #landed} too. */
    default void frontChanged() { }

    /** The wall committed to {@code page}, before the slide finishes. */
    default void committed(@NonNull PageKind page) { }

    /** The pages stand {@code offsetPx} from their rest: every frame of a slide, and 0 as it ends. */
    default void moved(float offsetPx) { }

    /** {@code page} came to rest on screen. */
    default void landed(@NonNull PageKind page) { }

    /** A landing that nobody hears, for a wall whose host has none. */
    WallLanding NONE = new WallLanding() { };
}
