package com.termux.app.wall;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.page.PageKind;
import com.termux.app.terminal.PaneSurfaceStyle;

/**
 * What the Linux windows hear from the wall: the page in front, the size a new window opens at and
 * the look. {@link #NONE} for a build without Wayland Display. Main thread only.
 */
public interface WallLinux {

    /**
     * The page now in front (told on every landing): a Linux window drawn over a page hides when
     * another page comes in front.
     */
    default void setFrontPage(@NonNull PageKind kind, int pageId) { }

    /**
     * The size, in px, the view gets in the Terminal page's place (the Terminal page's own),
     * told whenever it changes, so a new Linux window can be told it before its first frame.
     */
    default void setPageSize(int width, int height) { }

    /** Dress the view from the surface style, as the panes beside it are. */
    default void applyStyle(@Nullable PaneSurfaceStyle style) { }

    WallLinux NONE = new WallLinux() { };
}
