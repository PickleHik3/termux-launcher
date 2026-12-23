package com.termux.app.controlbar;

import androidx.annotation.NonNull;

import com.termux.app.chrome.ChromeEdgeRule;
import com.termux.app.look.TrmxSurface;

/**
 * Docked's one sheet (project-docs/active/docked-one-sheet-2026-12-06.md), pure: with the Docked
 * Form the palette, the bar and the in-app keyboard read as one sheet of glass, with a hairline
 * between the parts and only the topmost part's top edge rounded and rimmed. Floating and a
 * floating keyboard keep their own cards. A rail stands beside the sheet, square only where it
 * meets the keyboard's end ({@link #barSquaresKeyboardTop}).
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
     * it: while any of that keyboard is drawn under the bar in the stack ({@code keyboardReveal}
     * above 0, the reveal {@link ControlBarFold#fraction} reads off the stack's translation for the
     * fold and the ride), through a show and through a fall alike. Never a floating keyboard,
     * never the phone's.
     */
    public static boolean keyboardSeam(boolean docked, boolean rail, boolean keyboardFloating,
                                       float keyboardReveal) {
        return keyboardSeam(docked, rail, keyboardFloating, keyboardReveal, false);
    }

    /** {@link #keyboardSeam(boolean, boolean, boolean, float)} with the sheet's answer. */
    public static boolean keyboardSeam(boolean docked, boolean rail, boolean keyboardFloating,
                                       float keyboardReveal, boolean sheetBehind) {
        return !sheetBehind && barJoins(docked, rail) && keyboardJoins(docked, keyboardFloating)
            && keyboardReveal > 0f;
    }

    /**
     * The launcher keyboard's reveal on a frame the stack is drawn {@code stackTranslationPx} down,
     * 0 (none of it drawn) to 1: the fold's own number ({@link ControlBarFold#fraction}) without the
     * other typing that folds the bar with no keyboard under it.
     */
    public static float keyboardReveal(boolean launcherUp, int downLaidOutPx, int keysPx,
                                       float stackTranslationPx) {
        return ControlBarFold.fraction(launcherUp, false, downLaidOutPx, keysPx, stackTranslationPx);
    }

    /**
     * Whether the bar's own glass is the sheet behind the launcher's keyboard (option B of
     * project-docs/active/docked-one-sheet-2026-12-06.md): the bar's card runs on to the screen's
     * edge behind the keyboard, its grip band and the peek card, which paint no glass of their own,
     * so the three read as one picture whose top rides with the bar and whose bottom never moves.
     * Needs the bar shown in the sheet ({@link #barJoins}), the keyboard in the stack wearing plain
     * glass ({@code keyboardOnSheet}: not floating, not frosting a display behind it), no rows drawn
     * in the stack (they wear glass of their own) and Android 13, which cuts a view to the card's
     * outline (a path). Both the bar and the keyboard's dressing ask this one question.
     */
    public static boolean sheetBehindKeyboard(boolean docked, boolean rail, boolean barShown,
                                              boolean keyboardOnSheet, boolean rowsDrawn,
                                              int sdkInt) {
        return barJoins(docked, rail) && barShown && keyboardOnSheet && !rowsDrawn
            && sdkInt >= PATH_OUTLINE_SDK;
    }

    /** Android 13 (API 33): the first that cuts a view to a path outline. */
    public static final int PATH_OUTLINE_SDK = 33;

    /** Whether the launcher's keyboard is part of the sheet: Docked and in the stack. */
    public static boolean keyboardJoins(boolean docked, boolean keyboardFloating) {
        return docked && !keyboardFloating;
    }

    /**
     * Whether one of the keyboard's top corners is square because the Docked bar stands on it:
     * the row across its whole top, or a rail whose outer edge meets that end of the keyboard
     * ({@code railMeetsEnd}: a rail pushed in by a camera cutout stands off it). The bar is
     * square there, so a round keyboard corner under it would leave a wedge of wallpaper. Needs
     * the bar shown and the keyboard in the stack.
     */
    public static boolean barSquaresKeyboardTop(boolean docked, boolean rail,
                                                boolean keyboardFloating, boolean barShown,
                                                boolean railMeetsEnd) {
        if (!barShown || !keyboardJoins(docked, keyboardFloating)) return false;
        return !rail || railMeetsEnd;
    }

    /**
     * Whether a rail's outer edge meets the keyboard's {@code left} (else right) end, in window
     * px: within a pixel, so rounding never splits a flush rail from its keyboard, or in by less
     * than the keyboard's corner there ({@code keysCornerPx}), as the room round a camera stands
     * it: the rail's square end would hang over the curve. Further in it stands on the flat top.
     */
    public static boolean railMeetsKeyboardEnd(boolean left, int railLeft, int railWidth,
                                               int keysLeft, int keysWidth, float keysCornerPx) {
        int in = left ? railLeft - keysLeft : keysLeft + keysWidth - railLeft - railWidth;
        return in >= -1 && in <= Math.max(1f, keysCornerPx);
    }

    /**
     * Whose Opacity and Blur the keyboard wears: the control bar's while it is part of the sheet,
     * so both halves are one material; its own Keyboard look otherwise.
     */
    @NonNull
    public static TrmxSurface keyboardLook(boolean docked, boolean keyboardFloating) {
        return keyboardJoins(docked, keyboardFloating) ? TrmxSurface.CONTROL_BAR : TrmxSurface.KEYBOARD;
    }

    /**
     * The edges of the keyboard's glass that draw rim light ({@link ChromeEdgeRule} bits), from
     * the shape model's {@code modelRim}: in the sheet its top meets the bar, so it is plain there.
     */
    public static int keyboardRimEdges(boolean joins, int modelRim) {
        return joins ? modelRim & ~ChromeEdgeRule.TOP : modelRim;
    }
}
