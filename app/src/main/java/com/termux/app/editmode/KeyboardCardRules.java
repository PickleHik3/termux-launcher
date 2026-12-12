package com.termux.app.editmode;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.place.PlaceLayout.KeyboardForm;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

/**
 * What the Keyboard card's Size section shows for each form, and the range each row holds its
 * value in. Pure: the card only draws the answer, and the ranges are the stored settings' own, so
 * a value the card writes is one the keyboard accepts for that form.
 *
 * <p>Bottom padding is the air under the last key row, 0 to 48 dp, and it stands on top of the
 * navigation inset the Docked keyboard already keeps under its keys (the host adds the two once,
 * {@code ChromePolicy.keyboardChinBottomPaddingPx} plus the foot), so the inset is never counted
 * twice.
 */
public final class KeyboardCardRules {

    public static final int BOTTOM_PADDING_MIN_DP = TERMUX_APP.MIN_IN_APP_KEYBOARD_BOTTOM_PADDING;
    public static final int BOTTOM_PADDING_MAX_DP = TERMUX_APP.MAX_IN_APP_KEYBOARD_BOTTOM_PADDING;
    public static final int WIDTH_MIN_PERCENT =
        Math.round(TERMUX_APP.MIN_IN_APP_KEYBOARD_FLOATING_WIDTH_SCALE * 100f);
    public static final int WIDTH_MAX_PERCENT =
        Math.round(TERMUX_APP.MAX_IN_APP_KEYBOARD_FLOATING_WIDTH_SCALE * 100f);
    public static final int FLOATING_HEIGHT_MIN_PERCENT =
        Math.round(TERMUX_APP.MIN_IN_APP_KEYBOARD_FLOATING_HEIGHT_SCALE * 100f);
    public static final int FLOATING_HEIGHT_MAX_PERCENT =
        Math.round(TERMUX_APP.MAX_IN_APP_KEYBOARD_FLOATING_HEIGHT_SCALE * 100f);
    public static final int SPLIT_GAP_MIN_PERCENT =
        Math.round(TERMUX_APP.MIN_IN_APP_KEYBOARD_SPLIT_GAP_FRACTION * 100f);
    public static final int SPLIT_GAP_MAX_PERCENT =
        Math.round(TERMUX_APP.MAX_IN_APP_KEYBOARD_SPLIT_GAP_FRACTION * 100f);

    private KeyboardCardRules() {}

    /** The forms in the order the Form row offers them; Split is not offered. */
    @NonNull private static final KeyboardForm[] FORMS =
        {KeyboardForm.DOCKED, KeyboardForm.FLOATING};

    @NonNull
    public static KeyboardForm[] forms() {
        return FORMS.clone();
    }

    /**
     * The form the keyboard wears: the stored form (Docked when none). A stored Split, which the
     * Form row does not offer, is worn as Docked and never rewritten.
     */
    @NonNull
    public static KeyboardForm worn(@Nullable KeyboardForm stored) {
        if (stored == null || stored == KeyboardForm.SPLIT) return KeyboardForm.DOCKED;
        return stored;
    }

    /** Width and Floating height stand only for the Floating form. */
    public static boolean showsFloatingRows(@Nullable KeyboardForm form) {
        return form == KeyboardForm.FLOATING;
    }

    /**
     * Whether the card's Opacity and Blur show and write the Control bar's values: while the Dock's
     * Form ({@code dockForm}, as {@link EditSession.Keyed#DOCK_FORM} holds it) is Docked and the
     * keyboard stands in the stack, it wears the bar's look ({@code DockedSheet.keyboardLook}), so
     * its own values would change nothing. Floating, a floating keyboard or an unknown Form: its own.
     */
    public static boolean wearsBarLook(@Nullable Object dockForm, @Nullable KeyboardForm worn) {
        return com.termux.app.controlbar.DockedSheet.keyboardLook(
            EditSession.Keyed.DOCK_DOCKED.equals(dockForm), worn == KeyboardForm.FLOATING)
            == com.termux.app.look.TrmxSurface.CONTROL_BAR;
    }

    /** Split gap stands only for the Split form. */
    public static boolean showsSplitGap(@Nullable KeyboardForm form) {
        return form == KeyboardForm.SPLIT;
    }

    public static int bottomPaddingDp(int dp) {
        return clamp(dp, BOTTOM_PADDING_MIN_DP, BOTTOM_PADDING_MAX_DP);
    }

    public static int widthPercent(int percent) {
        return clamp(percent, WIDTH_MIN_PERCENT, WIDTH_MAX_PERCENT);
    }

    public static int floatingHeightPercent(int percent) {
        return clamp(percent, FLOATING_HEIGHT_MIN_PERCENT, FLOATING_HEIGHT_MAX_PERCENT);
    }

    public static int splitGapPercent(int percent) {
        return clamp(percent, SPLIT_GAP_MIN_PERCENT, SPLIT_GAP_MAX_PERCENT);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
