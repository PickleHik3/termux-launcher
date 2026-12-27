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
     * This window's frame pipeline, which the Assistant's face runs its frames on; null when the
     * host has none, and the face then never moves.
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

    /**
     * Draws a shell of the terminal service in {@code slot}, at the slot's size; false when another
     * place shows it, or there is nothing to draw it with yet.
     */
    default boolean showShell(@NonNull com.termux.terminal.TerminalSession shell,
                              @NonNull com.termux.app.terminal.HostedFloatSlot slot) { return false; }

    /** Takes the shell out of {@code slot}; it keeps running. */
    default void hideShell(@NonNull com.termux.terminal.TerminalSession shell,
                           @NonNull com.termux.app.terminal.HostedFloatSlot slot) { }

    /** Goes to the Workspace that has the shell, or gives it a pane in one; false when it cannot. */
    default boolean openShellInWorkspace(@NonNull com.termux.terminal.TerminalSession shell) { return false; }

    /** A host that does nothing. */
    PageHost NONE = focused -> { };
}
