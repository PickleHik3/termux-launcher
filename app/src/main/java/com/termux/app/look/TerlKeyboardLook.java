package com.termux.app.look;

import androidx.annotation.NonNull;

/**
 * The in-app keyboard's Opacity, Blur (with its grain), Tint colour and key corners: the keyboard
 * wears Terl's Keyboard look ({@link TerlLookStore#value}), its own value or Global's, painted as
 * its own material.
 *
 * <p>The keyboard's glass asks here once per number it draws.
 */
public final class TerlKeyboardLook {

    /**
     * Whose Opacity and Blur the keyboard wears: its own Keyboard look, or the control bar's while
     * it is part of Docked's one sheet ({@code DockedSheet#keyboardLook}). Read each time.
     */
    public interface Wears {
        @NonNull TerlSurface surface();
    }

    @NonNull private final Wears mWears;
    @NonNull private final TerlLookStore mStore;

    public TerlKeyboardLook(@NonNull TerlLookStore store) {
        this(() -> TerlSurface.KEYBOARD, store);
    }

    public TerlKeyboardLook(@NonNull Wears wears, @NonNull TerlLookStore store) {
        mWears = wears;
        mStore = store;
    }

    /** The surface whose Opacity and Blur the keyboard reads now. */
    @NonNull
    public TerlSurface surface() {
        return mWears.surface();
    }

    /**
     * The keyboard's blur radius in dp: a raised surface's ({@link TerlGlass#blurDp}), so a
     * Floating card over windows hides them and the Docked one matches the bar it joins.
     */
    public int blurDp() {
        return TerlGlass.blurDp(surface(), mStore, opacityPercent());
    }

    /** The keyboard's grain in percent: the Look's Blur stop's, which it moves with. */
    public int grainPercent() {
        return TerlBlurStops.grainPercent(mStore.value(surface(), TerlProperty.BLUR));
    }

    /**
     * The keyboard's tint opacity in percent: lifted toward the readable floor as far as the worn
     * Look lets it ({@link TerlLookStore#floorShare}).
     */
    public int opacityPercent() {
        return TerlGlass.readableOpacityPercent(surface(),
            mStore.value(surface(), TerlProperty.OPACITY), mStore.floorShare());
    }

    /**
     * The keys' corner radius in dp: the keys follow Global's Corners, the default key radius at
     * the default corners, in the same proportion as the corners move, held to the keys' own
     * ceiling (a square look gives square keys, the roundest look keys as round as keys go).
     */
    public float keyCornerRadiusDp() {
        float share = com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP
            .DEFAULT_IN_APP_KEYBOARD_KEY_CORNER_RADIUS_DP / StoredTerlLookStore.DEFAULT_CORNER_DP;
        return Math.min(com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP
            .MAX_IN_APP_KEYBOARD_KEY_CORNER_RADIUS_DP, Math.max(0, mStore.cornerRadiusDp()) * share);
    }

    /**
     * The accent the keyboard's glass tint mixes in: Global's Tint colour (Auto mixes none,
     * {@link #tintAmountPercent}, so the stored hue stands in for it unseen).
     */
    @NonNull
    public String tintHue(@NonNull String stored) {
        String tint = mStore.tint();
        return TerlLookStore.TINT_AUTO.equals(tint) ? stored : tint;
    }

    /** How much of that accent the keyboard's glass mixes in, in percent: Global's Tint. */
    public int tintAmountPercent() {
        return mStore.tintAmountPercent();
    }
}
