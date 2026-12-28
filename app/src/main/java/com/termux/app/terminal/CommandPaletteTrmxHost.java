package com.termux.app.terminal;

import android.graphics.Rect;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.AppOpen;
import com.termux.app.launcher.model.LauncherAppEntry;

/**
 * What the palette asks of the place it opens over: the desktop and its control bar. How an app opens there, what is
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

    /**
     * The apps ({@code AppRef#stableId}) one tap away where the palette opens: in the Dock in front,
     * and on Home's pages with Home in front. The most-used tiles offer the others first.
     */
    @NonNull
    default java.util.Set<String> appsInReach() {
        return java.util.Collections.emptySet();
    }

    /** Opens edit mode (#442). */
    default void openEditMode() { }

    /** Opens the drawer sheet (All apps). */
    default void openDrawer() { }

    /**
     * The kind of window in front: the terminal's own actions are offered over a terminal pane
     * ({@link CommandPaletteDoor#offersTerminalRows}).
     */
    @NonNull
    default CommandPaletteDoor.Front front() {
        return CommandPaletteDoor.Front.OTHER;
    }

    /** The control bar's row on screen; false when it is not shown. */
    default boolean barOnScreen(@NonNull Rect out) {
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

    /** The palette opened ({@code true}) or began to shut: the Dock lights its search for it. */
    default void paletteShown(boolean shown) { }

    /**
     * What the palette's words are solved on where its card rests, whose raised glass is clear; null to solve them on the glass's tint ({@link CommandPaletteView#setInkGround}).
     */
    @Nullable
    default CommandPaletteView.InkGround inkGround() {
        return null;
    }

    /** The equipment a CRT dresses the chrome as, which the palette's card is a piece of; null for a host without one. */
    @Nullable
    default com.termux.app.chrome.RetroCaseSkin retroCase() {
        return null;
    }

    /** The glass the palette wears, or null before the look is up (then the keyboard's). */
    @Nullable
    default Material material() {
        return null;
    }

    /**
     * The look a sheet wears, the Dock's own values, else Global's (ADR 0031 section 2): the tint's
     * colour and alpha at the sheets' floor, the blur of what is beneath it, and Global's Corners.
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
