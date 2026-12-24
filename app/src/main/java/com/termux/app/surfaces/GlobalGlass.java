package com.termux.app.surfaces;

import androidx.annotation.NonNull;

import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.SurfaceSlot;

/**
 * The shared glass (layout editor v2, DECISIONS items 13 and 14; the Appearance card's All
 * surfaces strip): Blur, Opacity, Grain and Tint written as Global's values, Frost writing blur
 * and grain together. The terminal's Background (its panes' Opacity and Blur, its Wallpaper dim)
 * is never Global's and no write here reaches it (ADR 0031 §4). Own stays (appearance-one-look spec §1): the status bar's, the dock's and
 * the keyboard's own values are left as they are, and only their reset arrows put them back on
 * Global.
 *
 * <p>No views and no {@code Context}: the rule is held by a test against real preferences.</p>
 */
final class GlobalGlass {

    private GlobalGlass() {}

    /**
     * The surfaces whose own Opacity and Blur (with its Grain) a Global write leaves (ADR 0031
     * §2). Their Tint is no longer theirs to own, so a Global Tint still puts them back on it.
     */
    static boolean ownsStay(@NonNull SurfaceSlot slot) {
        return slot == SurfaceSlot.STATUS || slot == SurfaceSlot.DOCK
            || slot == SurfaceSlot.KEYBOARD;
    }

}
