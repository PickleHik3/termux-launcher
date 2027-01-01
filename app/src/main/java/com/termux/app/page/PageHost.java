package com.termux.app.page;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.window.FramePipeline;

/** What a page may ask of its host; never the activity. */
public interface PageHost {

    /** One of the page's text fields took or lost focus: the host brings the right keyboard up for it. */
    void fieldFocusChanged(boolean focused);

    /** Lowers the launcher's keyboard when it is up; false when it was not. A page's Back asks it. */
    default boolean lowerKeyboard() { return false; }

    /**
     * A field that raised the launcher's keyboard ended (lost focus, its window lost focus or
     * went): the host lowers it only if a field raised it and nobody claimed it since (whoever
     * raised it lowers it). False when it stayed.
     */
    default boolean fieldLetKeyboardGo() { return lowerKeyboard(); }

    /**
     * Whether the user's keyboard is up: the launcher's, or the phone's. A page asks before
     * raising it, to know whether it did.
     */
    default boolean keyboardUp() { return false; }

    /** Whether the launcher's own keyboard is at this point of the screen. */
    default boolean onKeyboard(float rawX, float rawY) { return false; }

    /** Whether the launcher's own keyboard is the user's keyboard, rather than the phone's. */
    default boolean launcherKeyboard() { return false; }

    /**
     * Shows the phone's keyboard for {@code view}, which has taken focus and serves its input
     * connection. The window's system-IME Hold is taken first, so the keyboard's insets move the
     * layout.
     */
    default void showPhoneKeyboard(@NonNull View view) { }

    /** Hides the phone's keyboard a page showed for {@code view}. */
    default void hidePhoneKeyboard(@NonNull View view) { }

    /**
     * This window's frame pipeline, which the Assistant's chat moves its bubbles on; null when the
     * host has none, and they then stand where they are laid.
     */
    @Nullable default FramePipeline frames() { return null; }

    /**
     * A new set of glass slabs for a page's own glass, declared to the glass service through the
     * page ({@link Page#declareGlass}); null when the host has no glass service, and the page's
     * glass then draws the stored frame.
     */
    @Nullable default com.termux.app.chrome.DeclaredSlabs glassSlabs() { return null; }

    /**
     * Whether a text field in a Linux app or a pane's program raises the keyboard when it takes focus (the "keyboard
     * pops up" setting), read at each field focus so a change applies from the next one.
     */
    default boolean fieldsRaiseKeyboard() { return true; }

    /** The page's place in the Dock; null when the host has none, and the page keeps its field at its foot. */
    @Nullable default PageDock dock() { return null; }

    /** The terminal effect as the Assistant's page wears it; {@link com.termux.app.chrome.PageEffect#NONE} for none. */
    @NonNull default com.termux.app.chrome.PageEffect effect() { return com.termux.app.chrome.PageEffect.NONE; }

    /** A host that does nothing. */
    PageHost NONE = focused -> { };

    /**
     * The page lays {@code colour} over the wallpaper from one end of the screen to the other: the keyboard, the bar over
     * it and Android's status icons stand on that. Transparent: it stands on Home's ground, as a card does.
     */
    default void ground(@androidx.annotation.ColorInt int colour) { }

    /**
     * What a terminal's window would lay over its glass at {@code onScreen}, for a page that looks like one; in
     * {@code surface} and {@code onSurface} where the terminals' own colours are no match for the theme. Null where
     * there are no windows.
     */
    @Nullable
    default com.termux.app.tiling.desktop.WindowGround windowGround(@NonNull android.graphics.Rect onScreen,
            @androidx.annotation.ColorInt int surface, @androidx.annotation.ColorInt int onSurface) { return null; }
}
