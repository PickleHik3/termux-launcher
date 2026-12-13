package com.termux.app.terminal;

import android.graphics.Rect;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.AppOpen;
import com.termux.app.launcher.model.LauncherAppEntry;

/**
 * What the palette asks of the place it opens over: the Trmx desktop and its control bar, or, with
 * Trmx off, v1's wall (no bar: the palette stands on its own glass). How an app opens there, what is
 * in front, where the bar stands, the keyboard it types on and the glass it wears; the place's own
 * rows ask {@link CommandPalettePlaceHost}. Every method
 * defaults to doing nothing, so the palette builds and tests without the activity; the activity
 * installs a real one with {@link TerminalCommandPaletteController#setTrmxHost}.
 */
public interface CommandPaletteTrmxHost extends CommandPalettePlaceHost {

    /** The host that does nothing. */
    CommandPaletteTrmxHost NONE = new CommandPaletteTrmxHost() { };

    /** Whether a window of {@code entry} is open on the desktop. */
    default boolean windowOpen(@NonNull AppOpen.Target target, @NonNull LauncherAppEntry entry) {
        return false;
    }

    /** Opens {@code entry} as the desktop opens an app ({@link AppOpen}): its open window, if any. */
    default void open(@NonNull LauncherAppEntry entry) { }

    /** Opens edit mode (#442). */
    default void openEditMode() { }

    /** Opens the drawer sheet (All apps). */
    default void openDrawer() { }

    /** Whether the Trmx desktop is on; off, Home is v1's wall ({@link CommandPalettePlaceRows}). */
    default boolean desktopOn() {
        return false;
    }

    /**
     * The kind of window in front: the terminal's own actions are offered over a terminal pane
     * ({@link CommandPaletteDoor#offersTerminalRows}).
     */
    @NonNull
    default CommandPaletteDoor.Front front() {
        return CommandPaletteDoor.Front.OTHER;
    }

    /**
     * The control bar's row on screen (its bounds without the palette's part above it); false when
     * it is not shown.
     */
    default boolean barOnScreen(@NonNull Rect out) {
        return false;
    }

    /** Whether the bar holds the palette in its own glass (a row does; a rail does not). */
    default boolean barHoldsPalette() {
        return false;
    }

    /**
     * The Dock's own glass for {@code anchor}, the view a palette standing apart from the Dock
     * (beside a rail) wears it on, cut to {@code radiusPx}: the palette is the Dock's extension,
     * so it wears what the Dock wears in every Look. Null where there is none (off Trmx).
     */
    @Nullable
    default android.graphics.drawable.Drawable dockGlass(@NonNull android.view.View anchor,
                                                         float radiusPx) {
        return null;
    }

    /** Lets go of the glass {@link #dockGlass} gave {@code anchor}. */
    default void releaseDockGlass(@NonNull android.view.View anchor) { }

    /** Asks the bar's morph for a palette {@code px} tall above its row; 0 shuts it. */
    default void setBarPalette(float px) { }

    /** The palette's part of the bar's outline drawn on this frame, px. */
    default float barPaletteDrawnPx() {
        return 0f;
    }

    /** The bar's corner radius, px: the outline the palette's content must sit inside. */
    default float barCornerPx() {
        return 0f;
    }

    /** Whether the bar's outline is morphing on this frame. */
    default boolean barMorphing() {
        return false;
    }

    /**
     * Raises a keyboard to type into the palette when none is up.
     *
     * @return whether one was raised, which {@link #lowerKeyboard} then puts away with the palette
     */
    default boolean raiseKeyboard() {
        return false;
    }

    /** Puts away the keyboard {@link #raiseKeyboard} raised. */
    default void lowerKeyboard() { }

    /** The glass the palette wears under Trmx, or null for v1's (the keyboard's). */
    @Nullable
    default Material material() {
        return null;
    }

    /**
     * Global's look as a sheet wears it (ADR 0031 section 2): the tint's colour and alpha at the
     * sheets' floor, the blur of what is beneath it, and Global's Corners.
     */
    final class Material {
        @ColorInt public final int tintColor;
        public final int tintAlpha;
        public final int blurDp;
        public final float cornerRadiusPx;

        public Material(@ColorInt int tintColor, int tintAlpha, int blurDp, float cornerRadiusPx) {
            this.tintColor = tintColor;
            this.tintAlpha = tintAlpha;
            this.blurDp = blurDp;
            this.cornerRadiusPx = cornerRadiusPx;
        }
    }
}
