package com.termux.app.chrome;

import android.graphics.Color;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

/**
 * Android's status icons, dark or white so that they read on what stands under them: the launcher's
 * own ground there (the wallpaper under a Workspace's tint), the Docked top bar over it, or whatever
 * covers both now.
 */
public final class StatusIcons {

    /** What can cover the launcher under the status bar; of those that do, the last one here is on top. */
    public enum Cover { EDIT_MODE, SETUP, WALLPAPER_PICKER }

    /** Draws the icons dark or white. */
    public interface Window {
        void dark(boolean dark);
    }

    /** White icons stay as long as they stand out this much, as a glyph has to. */
    private static final double WHITE_READS = 3d;

    @NonNull private final Window mWindow;
    private final int[] mCovers = new int[Cover.values().length];
    @ColorInt private int mGround;
    /** The ink that reads on the top bar behind the icons; 0 where none stands there. */
    @ColorInt private int mBarInk;
    /** The bar is out of sight, though it stands. */
    private boolean mBarAway;
    /** The app drawer's dim over the ground. */
    @ColorInt private int mDim;
    /** Null until told once: a rebuilt activity's window keeps the colour of the one before. */
    @Nullable private Boolean mDark;

    public StatusIcons(@NonNull Window window) {
        mWindow = window;
    }

    /** The colour {@code cover} lays under the icons; 0 once it is gone. */
    public void cover(@NonNull Cover cover, @ColorInt int ground) {
        mCovers[cover.ordinal()] = ground;
        apply();
    }

    /** The launcher's own ground under the icons; one that cannot be read (transparent) changes nothing. */
    public void ground(@ColorInt int ground) {
        if (Color.alpha(ground) == 0) return;
        mGround = ground;
        apply();
    }

    /** The ink the top bar chose to read on itself, while it stands behind the icons: they match it. 0 for no bar. */
    public void onBar(@ColorInt int ink) {
        mBarInk = ink;
        apply();
    }

    /** Overview put the bar away, and the ground shows under the icons again; or gave it back. */
    public void barAway(boolean away) {
        mBarAway = away;
        apply();
    }

    /** What dims the launcher's own ground, at rest; 0 for nothing. */
    public void dim(@ColorInt int dim) {
        mDim = dim;
        apply();
    }

    private void apply() {
        int ground = mBarInk == 0 || mBarAway ? mGround
            : ColorUtils.calculateLuminance(mBarInk) < 0.5d ? Color.WHITE : Color.BLACK;
        int on = ground == 0 ? 0 : ColorUtils.compositeColors(mDim, ColorUtils.setAlphaComponent(ground, 255));
        for (int cover : mCovers) if (cover != 0) on = cover;
        boolean dark = on != 0 && darkOn(on);
        if (mDark != null && mDark == dark) return;
        mDark = dark;
        mWindow.dark(dark);
    }

    static boolean darkOn(@ColorInt int ground) {
        return ColorUtils.calculateContrast(Color.WHITE, ColorUtils.setAlphaComponent(ground, 255)) < WHITE_READS;
    }
}
