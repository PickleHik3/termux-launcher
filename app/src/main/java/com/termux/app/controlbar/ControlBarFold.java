package com.termux.app.controlbar;

/**
 * Home's dock folding its top row away over the keyboard (calm bar, "Keyboard up"), pure. As the
 * launcher's keyboard comes up, the top row (the place chip, the page dots, status) collapses and
 * fades; the app row under it does not change at all. The fold is the keyboard's own reveal: the
 * one number the bar's ride reads off the stack's translation on every frame
 * ({@link ControlBarLayout#ride}), so the fold and the ride never part.
 *
 * <p>Only transforms move during the fold: the outline's height and the top row's alpha. The
 * view's bounds take the two rows' height when the fold leaves its form's end and their form's
 * own once it lands there ({@link #boundsPx}), one layout each way.</p>
 */
public final class ControlBarFold {

    private ControlBarFold() {}

    /**
     * The fold at its rest: 1 (folded) while something is being typed in the bar's one row, 0 with
     * both rows shown. A form's own end ({@link ControlBarForm#ONE_ROW} is folded).
     */
    public static float settled(boolean typing) {
        return typing ? 1f : 0f;
    }

    /**
     * How far the top row has folded away, 0 (shown) to 1 (folded), on the frame the stack is drawn
     * {@code stackTranslationPx} down from where it is laid out.
     *
     * @param launcherUp whether the launcher's keyboard is up (or going up)
     * @param otherTyping whether the one row stands for anything else (the phone's keyboard, the
     *                    palette): it has no reveal of the launcher's to ride, so it is folded
     * @param downLaidOutPx the keyboard's keys' height while it stands laid out but down, else 0
     * @param keysPx the keyboard's keys' height, up or down; 0 or less for none
     * @param stackTranslationPx the stack's translation on this frame: the down keyboard's share at
     *                           its down rest ({@code keysPx}), 0 at its up rest
     */
    public static float fraction(boolean launcherUp, boolean otherTyping, int downLaidOutPx,
                                 int keysPx, float stackTranslationPx) {
        if (otherTyping) return 1f;
        if (keysPx <= 0) return settled(launcherUp);
        // Down and not laid out, the keyboard is not drawn at all: nothing has folded.
        if (!launcherUp && downLaidOutPx <= 0) return 0f;
        return 1f - clamp01(stackTranslationPx / keysPx);
    }

    /** The outline's height at {@code fold}: from both rows' {@code twoRowsPx} to the app row's. */
    public static float heightPx(float twoRowsPx, float appRowPx, float fold) {
        return twoRowsPx + (appRowPx - twoRowsPx) * clamp01(fold);
    }

    /** The top row's alpha at {@code fold}: it fades as its height collapses. */
    public static float topRowAlpha(float fold) {
        return 1f - clamp01(fold);
    }

    /**
     * The bounds the view is laid out at, px: its form's own ({@code formPx}) once the fold stands
     * at that form's end, both rows' while it is anywhere else, so the drawn outline never leaves
     * them and no layout runs per frame.
     *
     * @param typing whether the form is the one row ({@link #settled})
     */
    public static float boundsPx(float twoRowsPx, float formPx, float fold, boolean typing) {
        return fold == settled(typing) ? formPx : Math.max(twoRowsPx, formPx);
    }

    private static float clamp01(float value) {
        if (!(value > 0f)) return 0f;
        return Math.min(1f, value);
    }
}
