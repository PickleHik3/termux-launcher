package com.termux.app.place;

import android.content.Context;

import androidx.annotation.NonNull;

import com.termux.app.page.PageKind;

/**
 * What a crossing moves ({@link Crossing}'s adapter), and the last values it wrote, so a frame that
 * repeats one touches no view: the accessory stack's translation, its rows' sink into the
 * keyboard, the status content's travel alpha, the status bar's ride, the travel cover the pane
 * controller holds for the window in front, and the keyboard brought up for a slide. Only
 * views are written here; every decision is the crossing's.
 *
 * <p>The activity gives it what only the activity has through its {@link Host}: the window's
 * views, the travel's shares it keeps for its own layout passes, the pane and wall controllers,
 * and the keyboard.
 */
public final class CrossingViews implements Crossing.Stack, Crossing.Cover,
        Crossing.Keyboard {

    /** What only the activity can give the adapter. */
    public interface Host {
        /**
         * The accessory stack drawn {@code dockPx} lower, of which {@code keyboardPx} is the
         * keyboard's: the travel's shares kept, and the stack's translation applied.
         */
        void translateStack(float dockPx, float keyboardPx);
        /** The travel cover the pane controller holds for the window in front. */
        void coverWindowInFront(int px);
        /** The in-app keyboard brought up below the screen for {@code target}'s half, quietly. */
        void preRollKeyboard(@NonNull PageKind target);
        /** The stack's one writer of transforms: the sink, the cut and the slide go through it. */
        @NonNull com.termux.app.StackRenderer stackRenderer();
    }

    @NonNull private final Host mHost;
    /** The sink the stack's rows are handed the renderer, reused by every frame. */
    private final StackScene.Motion mSinkMotion = new StackScene.Motion();

    /** @param context the window the adapter moves views of */
    public CrossingViews(@NonNull Context context, @NonNull Host host) {
        mHost = host;
    }

    @Override
    public void translate(float dockPx, float keyboardPx) {
        mHost.translateStack(dockPx, keyboardPx);
    }

    @Override
    public void cover(int px) {
        mHost.coverWindowInFront(px);
    }

    @Override
    public void preRoll(@NonNull PageKind target) {
        mHost.preRollKeyboard(target);
    }

    /**
     * The dock's rows drawn {@code sinkPx} lower than they are laid out, each layer cut at its
     * own laid-out bottom, which is the keyboard's top: the rows go into the keyboard's edge
     * rather than across it, while the keyboard stays where its own travel puts it. Over the
     * seam only, with a keyboard in the stack; 0 puts every layer back.
     */
    @Override
    public void sink(float sinkPx) {
        mSinkMotion.sink(sinkPx);
        applyLayerSink(mSinkMotion);
    }

    /**
     * The dock's layers drawn lower than they are laid out, each cut at its own laid-out bottom
     * less a hidden part ({@link StackScene.Motion#layerSink}): handed to the stack's renderer,
     * the only writer of those transforms, which writes what changed.
     */
    private void applyLayerSink(@NonNull StackScene.Motion motion) {
        mHost.stackRenderer().setSink(motion.rowsSinkPx, motion.rowsCutPx, motion.sheetSinkPx,
            motion.sheetCutPx);
    }

    @Override
    public void sides(boolean fromHome, boolean toHome, float progress) {
        mHost.stackRenderer().setEnds(fromHome, toHome, progress);
    }

    @Override
    public void sides(boolean fromHome, boolean toHome, float progress, int leavesDirection) {
        mHost.stackRenderer().setEnds(fromHome, toHome, progress, leavesDirection);
    }

    @Override
    public void endSides() {
        mHost.stackRenderer().clearEnds();
    }
}
