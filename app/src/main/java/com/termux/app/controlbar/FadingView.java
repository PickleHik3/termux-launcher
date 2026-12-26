package com.termux.app.controlbar;

import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.View;

import androidx.annotation.NonNull;

import com.termux.app.tiling.desktop.Fade;

/**
 * A view that comes and goes by a fade. Sent away it stands no longer, for whoever asks, and draws
 * on until its fade is over; then {@code away} runs once and it is invisible, never gone, so
 * neither end asks for a layout in the middle of the move it is part of. Before its parent is laid
 * out there is nothing to fade from: it is there, or not, at once.
 */
final class FadingView {

    @NonNull private final View mView;
    @NonNull private final Runnable mAway;
    @NonNull private final Runnable mMoved;
    @NonNull private final Fade mShown;
    private boolean mLeaving;

    /** {@code moved} runs at each step of the fade, {@code away} when the view has gone. */
    FadingView(@NonNull View view, @NonNull Runnable moved, @NonNull Runnable away) {
        mView = view;
        mMoved = moved;
        mAway = away;
        mShown = new Fade(view.getContext(), this::apply);
    }

    /** Whether the view stands: shown and not on its way out. */
    boolean stands() {
        return mView.getVisibility() == View.VISIBLE && !mLeaving;
    }

    /** Whether it still draws though it was sent away. */
    boolean leaving() {
        return mLeaving;
    }

    /** Brings the view, or sends it away; false when it already is. */
    boolean show(boolean shown) {
        return show(shown, false);
    }

    /** {@link #show(boolean)}, with no fade when {@code atOnce}. */
    boolean show(boolean shown, boolean atOnce) {
        if (stands() == shown) return false;
        boolean drawn = mView.getVisibility() == View.VISIBLE;
        mLeaving = !shown;
        if (shown && !drawn) mView.setVisibility(View.VISIBLE);
        if (!atOnce && mView.isAttachedToWindow() && mView.getParent() instanceof View
            && ((View) mView.getParent()).isLaidOut()) {
            if (shown && !drawn) mShown.set(0f);
            else if (!drawn || mShown.now() == 0f) mShown.set(1f);
            mShown.to(shown ? 1f : 0f);
        } else {
            mShown.set(shown ? 1f : 0f);
            apply();
        }
        return true;
    }

    /**
     * Takes {@code view}'s glass off. A view whose background goes from none to one, or back, is
     * laid out again with the whole window; from one to an empty one it is only drawn.
     */
    static void wearNothing(@NonNull View view) {
        if (view.getBackground() != null) view.setBackground(new ColorDrawable(Color.TRANSPARENT));
    }

    private void apply() {
        float now = mShown.now();
        if (mLeaving && now == 0f) {
            mLeaving = false;
            mView.setVisibility(View.INVISIBLE);
            mView.setAlpha(1f);
            mAway.run();
            return;
        }
        if (!mLeaving && mView.getVisibility() != View.VISIBLE) return;
        mView.setAlpha(now);
        mMoved.run();
    }
}
