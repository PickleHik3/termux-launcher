package com.termux.app.look;

import androidx.annotation.NonNull;

/**
 * The in-app keyboard's Opacity, Blur (with its grain), Tint colour and key corners while the Terl desktop is switched on: the keyboard wears
 * Terl's Keyboard look ({@link TerlLookStore#value}), its own value or Global's, painted as its own
 * material. Switched off, v1's numbers pass through untouched, so v1's look plumbing stays as it is.
 *
 * <p>The keyboard's glass asks here once per number it reads from v1's KEYBOARD slot, handing v1's
 * answer in.
 */
public final class TerlKeyboardLook {

    /** Whether the Terl desktop is on; read each time, so a switch takes effect at the next dress. */
    public interface Switch {
        boolean isOn();
    }

    /**
     * Whose Opacity and Blur the keyboard wears: its own Keyboard look, or the control bar's while
     * it is part of Docked's one sheet ({@code DockedSheet#keyboardLook}). Read each time.
     */
    public interface Wears {
        @NonNull TerlSurface surface();
    }

    @NonNull private final Switch mSwitch;
    @NonNull private final Wears mWears;
    @NonNull private final TerlLookStore mStore;

    public TerlKeyboardLook(@NonNull Switch terl, @NonNull TerlLookStore store) {
        this(terl, () -> TerlSurface.KEYBOARD, store);
    }

    public TerlKeyboardLook(@NonNull Switch terl, @NonNull Wears wears, @NonNull TerlLookStore store) {
        mSwitch = terl;
        mWears = wears;
        mStore = store;
    }

    /** The surface whose Opacity and Blur the keyboard reads now. */
    @NonNull
    public TerlSurface surface() {
        return mWears.surface();
    }

    /** Whether the keyboard wears Terl's look now. */
    public boolean worn() {
        return mSwitch.isOn();
    }

    /**
     * The keyboard's blur radius in dp: under Terl a raised surface's ({@link TerlGlass#blurDp}),
     * so a Floating card over windows hides them and the Docked one matches the bar it joins.
     */
    public int blurDp(int v1) {
        return worn() ? TerlGlass.blurDp(surface(), mStore, opacityPercent(0)) : v1;
    }

    /** The keyboard's grain in percent: under Terl the Look's Blur stop's, which it moves with. */
    public int grainPercent(int v1) {
        return worn() ? TerlBlurStops.grainPercent(mStore.value(surface(), TerlProperty.BLUR))
            : v1;
    }

    /**
     * The keyboard's tint opacity in percent: under Terl lifted toward the readable floor as far as
     * the worn Look lets it ({@link TerlLookStore#floorShare}).
     */
    public int opacityPercent(int v1) {
        return worn() ? TerlGlass.readableOpacityPercent(surface(),
            mStore.value(surface(), TerlProperty.OPACITY), mStore.floorShare()) : v1;
    }

    /**
     * Whether the keyboard's opacity is the dock's material. Under Terl it never is: there is no
     * dock, and the keyboard's Opacity (own or Global's) is painted as its own.
     */
    public boolean opacityFollowsDock(boolean v1) {
        return !worn() && v1;
    }

    /** The one alpha over the keyboard's finished stack, in percent: Terl fades the tint, not the stack. */
    public int stackAlphaPercent(int v1) {
        return worn() ? 100 : v1;
    }

    /**
     * The keys' corner radius in dp. Under Terl the keys follow Global's Corners: v1's key radius
     * at Terl's default corners, in the same proportion as the corners move, held to the keys' own
     * ceiling (a square look gives square keys, the roundest look keys as round as keys go).
     */
    public float keyCornerRadiusDp(float v1) {
        if (!worn()) return v1;
        float share = com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP
            .DEFAULT_IN_APP_KEYBOARD_KEY_CORNER_RADIUS_DP / StoredTerlLookStore.DEFAULT_CORNER_DP;
        return Math.min(com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP
            .MAX_IN_APP_KEYBOARD_KEY_CORNER_RADIUS_DP, Math.max(0, mStore.cornerRadiusDp()) * share);
    }

    /**
     * The accent the keyboard's glass tint mixes in: Global's Tint colour under Terl (Auto mixes
     * none, {@link #tintAmountPercent}, so v1's hue stands in for it unseen).
     */
    @NonNull
    public String tintHue(@NonNull String v1) {
        if (!worn()) return v1;
        String tint = mStore.tint();
        return TerlLookStore.TINT_AUTO.equals(tint) ? v1 : tint;
    }

    /** How much of that accent the keyboard's glass mixes in, in percent: Global's Tint under Terl. */
    public int tintAmountPercent(int v1) {
        return worn() ? mStore.tintAmountPercent() : v1;
    }
}
