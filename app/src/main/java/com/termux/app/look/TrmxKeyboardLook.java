package com.termux.app.look;

import androidx.annotation.NonNull;

/**
 * Who the in-app keyboard is for its glass ({@link #wearer}, ADR 0063) and what it wears
 * ({@link #worn}), plus what is the keyboard's own: its keys' corners and the hue its tint mixes.
 */
public final class TrmxKeyboardLook {

    /**
     * Whose Opacity and Blur the keyboard wears: its own Keyboard look, or the control bar's while
     * it is part of Docked's one sheet ({@code DockedSheet#keyboardLook}). Read each time.
     */
    public interface Wears {
        @NonNull TrmxSurface surface();
    }

    @NonNull private final Wears mWears;
    @NonNull private final java.util.function.BooleanSupplier mFloating;
    @NonNull private final TrmxLookStore mStore;

    public TrmxKeyboardLook(@NonNull TrmxLookStore store) {
        this(() -> TrmxSurface.KEYBOARD, () -> false, store);
    }

    /**
     * {@code floating} says whether the keyboard is a Floating card now: one over the windows, so
     * raised ({@link TrmxGlass.Stand#OVER}); Docked it stands beside them as the bar does.
     */
    public TrmxKeyboardLook(@NonNull Wears wears, @NonNull java.util.function.BooleanSupplier floating,
                            @NonNull TrmxLookStore store) {
        mWears = wears;
        mFloating = floating;
        mStore = store;
    }

    /**
     * Who the keyboard is now: the Dock while it is part of Docked's one sheet, a raised card while
     * Floating, else base chrome beside the windows.
     */
    @NonNull
    public Wearer wearer() {
        if (mWears.surface() == TrmxSurface.CONTROL_BAR) return Wearer.DOCK;
        return mFloating.getAsBoolean() ? Wearer.FLOATING_KEYBOARD : Wearer.DOCKED_KEYBOARD;
    }

    /** The glass the keyboard wears now: its wearer's whole answer ({@link TrmxLookStore#wear}). */
    @NonNull
    public TrmxGlass.Worn worn() {
        return mStore.wear(wearer());
    }

    /**
     * How solid the keyboard's plastic is under a CRT, percent ({@link com.termux.app.chrome.RetroCase#keyboardBed}):
     * the Opacity its card in edit mode shows, its own or in Docked's one sheet the bar's, where the person set
     * it; else whole. A Look or Global never thins it.
     */
    public int plasticPercent() {
        return plasticPercent(mWears.surface(), mStore);
    }

    /** {@link #plasticPercent()} for a keyboard whose card shows {@code surface}'s Opacity. */
    public static int plasticPercent(@NonNull TrmxSurface surface, @NonNull TrmxLookStore look) {
        return look.holdsOwn(surface, TrmxProperty.OPACITY) ? look.value(surface, TrmxProperty.OPACITY) : 100;
    }

    /**
     * The keys' corner radius in dp: their own value {@code ownDp} from the Keyboard card, or, while
     * it is negative, {@link #keyCornerRadiusDp()} (Global's Corners).
     */
    public float keyCornerRadiusDp(int ownDp) {
        return ownDp >= 0 ? Math.min(com.termux.shared.termux.settings.preferences
            .TermuxPreferenceConstants.TERMUX_APP.MAX_IN_APP_KEYBOARD_KEY_CORNER_RADIUS_DP, ownDp)
            : keyCornerRadiusDp();
    }

    /**
     * The keys' corner radius in dp while they follow Global's Corners: the default key radius at
     * the default corners, in the same proportion as the corners move, held to the keys' own
     * ceiling (a square look gives square keys, the roundest look keys as round as keys go).
     */
    public float keyCornerRadiusDp() {
        float share = com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP
            .DEFAULT_IN_APP_KEYBOARD_KEY_CORNER_RADIUS_DP / StoredTrmxLookStore.DEFAULT_CORNER_DP;
        return Math.min(com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP
            .MAX_IN_APP_KEYBOARD_KEY_CORNER_RADIUS_DP, Math.max(0, mStore.cornerRadiusDp()) * share);
    }

    /**
     * The accent the keyboard's glass tint mixes in: Global's Tint colour (Auto mixes none,
     * {@code worn().tintAmountPercent}, so the stored hue stands in for it unseen).
     */
    @NonNull
    public String tintHue(@NonNull String stored) {
        String tint = mStore.tint();
        return TrmxLookStore.TINT_AUTO.equals(tint) ? stored : tint;
    }
}
