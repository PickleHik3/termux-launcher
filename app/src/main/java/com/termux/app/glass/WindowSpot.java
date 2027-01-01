package com.termux.app.glass;

import android.graphics.Rect;

import androidx.annotation.NonNull;

/**
 * Where a window stands once its place is in front and nothing moves: its box on the screen, and the place's spot
 * on the map, which says what part of the wallpaper lies there ({@link com.termux.app.wall.WallMap}). A window's
 * ground is read at this spot, so it is the same before, during and after the slide that brings the window in.
 */
public final class WindowSpot {

    /** The {@link #level} of the Assistant's page, which looks like a window and is in no Workspace. */
    public static final int ASSISTANT = -1;

    @NonNull public final Rect onScreen;
    /** 0 Home, {@link #ASSISTANT}, else the Workspace's number. */
    public final int level;
    /** The window's number in its row, or Home's page, from 0. */
    public final int column;

    public WindowSpot(@NonNull Rect onScreen, int level, int column) {
        this.onScreen = onScreen;
        this.level = level;
        this.column = column;
    }
}
