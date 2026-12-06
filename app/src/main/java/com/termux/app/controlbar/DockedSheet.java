package com.termux.app.controlbar;

import androidx.annotation.NonNull;

import com.termux.app.chrome.ChromeEdgeRule;
import com.termux.app.look.TerlSurface;

/**
 * Docked's one sheet (project-docs/active/docked-one-sheet-2026-12-06.md), pure: with the Docked
 * Form the palette, the bar and the in-app keyboard read as one sheet of glass, with a hairline
 * between the parts and only the topmost part's top edge rounded and rimmed. Floating, a rail and
 * a floating keyboard keep their own cards: none of this applies to them.
 */
public final class DockedSheet {

    private DockedSheet() {}

    /** Whether the bar is part of the sheet: Docked and in a row (a rail stands on a side). */
    public static boolean barJoins(boolean docked, boolean rail) {
        return docked && !rail;
    }

    /** Whether a hairline runs where the palette in the bar's glass meets the bar's row. */
    public static boolean paletteSeam(boolean docked, boolean rail, boolean paletteOpen) {
        return barJoins(docked, rail) && paletteOpen;
    }

    /**
     * Whether a hairline runs along the bar's bottom, where the launcher's keyboard stands under
     * it: only while that keyboard is up in the stack, never a floating one, never the phone's.
     */
    public static boolean keyboardSeam(boolean docked, boolean rail, boolean launcherKeyboardUp,
                                       boolean keyboardFloating) {
        return barJoins(docked, rail) && keyboardJoins(docked, keyboardFloating) && launcherKeyboardUp;
    }

    /** Whether the launcher's keyboard is part of the sheet: Docked and in the stack. */
    public static boolean keyboardJoins(boolean docked, boolean keyboardFloating) {
        return docked && !keyboardFloating;
    }

    /**
     * Whose Opacity and Blur the keyboard wears: the control bar's while it is part of the sheet,
     * so both halves are one material; its own Keyboard look otherwise.
     */
    @NonNull
    public static TerlSurface keyboardLook(boolean docked, boolean keyboardFloating) {
        return keyboardJoins(docked, keyboardFloating) ? TerlSurface.CONTROL_BAR : TerlSurface.KEYBOARD;
    }

    /**
     * The edges of the keyboard's glass that draw rim light ({@link ChromeEdgeRule} bits), from
     * the shape model's {@code modelRim}: in the sheet its top meets the bar, so it is plain there.
     */
    public static int keyboardRimEdges(boolean joins, int modelRim) {
        return joins ? modelRim & ~ChromeEdgeRule.TOP : modelRim;
    }
}
