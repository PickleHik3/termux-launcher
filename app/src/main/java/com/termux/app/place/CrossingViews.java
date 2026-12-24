package com.termux.app.place;


import androidx.annotation.NonNull;

import com.termux.app.page.PageKind;

/**
 * What a crossing moves ({@link Crossing}'s adapter): the docked keyboard's travel and ride, the
 * travel cover the pane controller holds for the window in front, and the keyboard brought up for a
 * slide. Only views are written here; every decision is the crossing's.
 */
public final class CrossingViews implements Crossing.Stack, Crossing.Cover,
        Crossing.Keyboard {

    /** What only the activity can give the adapter. */
    public interface Host {
        /** The keyboard's container drawn {@code px} below its layout: the share kept, and applied. */
        void translateKeyboard(float px);
        /** The travel cover the pane controller holds for the window in front. */
        void coverWindowInFront(int px);
        /** The in-app keyboard brought up below the screen for {@code target}'s half, quietly. */
        void preRollKeyboard(@NonNull PageKind target);
        /** The one writer of where the keyboard is drawn. */
        @NonNull com.termux.app.KeyboardRenderer keyboardRenderer();
    }

    @NonNull private final Host mHost;

    public CrossingViews(@NonNull Host host) {
        mHost = host;
    }

    @Override
    public void translate(float px) {
        mHost.translateKeyboard(px);
    }

    @Override
    public void cover(int px) {
        mHost.coverWindowInFront(px);
    }

    @Override
    public void preRoll(@NonNull PageKind target) {
        mHost.preRollKeyboard(target);
    }

    @Override
    public void sides(boolean fromHome, boolean toHome, float progress, int leavesDirection) {
        mHost.keyboardRenderer().setEnds(fromHome, toHome, progress, leavesDirection);
    }

    @Override
    public void endSides() {
        mHost.keyboardRenderer().clearEnds();
    }
}
