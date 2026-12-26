package com.termux.app.place;

import android.os.Build;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsAnimationCompat;
import androidx.core.view.WindowInsetsCompat;

import java.util.List;

/**
 * Feeds the system keyboard's animation into a {@link SystemImeRide} (Android 11 and later; below
 * it the compat library would emulate the callback with a listener that replaces the content's
 * own, so nothing is registered). Per frame it writes one number through {@link Host#writeRide}.
 *
 * <p>Android names an animation, lays the window out for its end, and reports its start from a
 * pre-draw of that frame, which the frame's own writers may have run before. So the first frame's
 * number is written as the layout answers ({@link #laidOut}).</p>
 */
public final class SystemImeAnimation {

    public interface Host {
        /** The ime bottom inset the layout last answered for. */
        int laidForImePx();

        /** The ride's offset for this frame, or 0 when it must not move the stack. */
        void writeRide(int offsetPx);

        /** True while the embedded keyboard suppresses the system keyboard. */
        boolean suppressed();
    }

    @NonNull private final View mContent;
    @NonNull private final SystemImeRide mRide;
    @NonNull private final Host mHost;
    /** The IME inset the layout answered before this animation: where it starts. */
    private int mStartImePx;
    /** Between Android naming an IME animation and reporting its start. */
    private boolean mPrepared;

    private SystemImeAnimation(@NonNull View content, @NonNull SystemImeRide ride, @NonNull Host host) {
        mContent = content;
        mRide = ride;
        mHost = host;
    }

    @NonNull
    public static SystemImeAnimation install(@NonNull View content, @NonNull SystemImeRide ride,
                                             @NonNull Host host) {
        SystemImeAnimation animation = new SystemImeAnimation(content, ride, host);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) animation.listen();
        return animation;
    }

    /**
     * The layout answers for another keyboard height ({@link Host#laidForImePx}): with an animation
     * about to begin, the stack is held where the keyboard starts from this frame on.
     *
     * @return whether it is held
     */
    public boolean laidOut() {
        if (!mPrepared) return false;
        hold();
        // An animation given up before its start reports no end: nothing may hold the stack then.
        mContent.post(() -> {
            if (!mPrepared) return;
            mPrepared = false;
            mRide.onAnimationEnd();
            mHost.writeRide(0);
        });
        return true;
    }

    /** Holds the stack where the IME starts, not where the layout stands for its end. */
    private void hold() {
        mRide.onAnimationStart(mHost.laidForImePx());
        mRide.onAnimationProgress(mStartImePx);
        write();
    }

    private void write() {
        mHost.writeRide(mRide.owns() && !mHost.suppressed() ? mRide.offsetPx() : 0);
    }

    private void listen() {
        ViewCompat.setWindowInsetsAnimationCallback(mContent,
            new WindowInsetsAnimationCompat.Callback(
                WindowInsetsAnimationCompat.Callback.DISPATCH_MODE_CONTINUE_ON_SUBTREE) {
                @Override
                public void onPrepare(@NonNull WindowInsetsAnimationCompat animation) {
                    if (!isIme(animation)) return;
                    mStartImePx = mHost.laidForImePx();
                    mPrepared = true;
                }

                @NonNull
                @Override
                public WindowInsetsAnimationCompat.BoundsCompat onStart(
                        @NonNull WindowInsetsAnimationCompat animation,
                        @NonNull WindowInsetsAnimationCompat.BoundsCompat bounds) {
                    if (isIme(animation)) {
                        // The end state's insets were dispatched before this, so the layout has
                        // answered for it already; its frame draws before any progress.
                        mPrepared = false;
                        mRide.onAnimationStart();
                        hold();
                    }
                    return bounds;
                }

                @NonNull
                @Override
                public WindowInsetsCompat onProgress(@NonNull WindowInsetsCompat insets,
                        @NonNull List<WindowInsetsAnimationCompat> running) {
                    if (!anyIme(running)) return insets;
                    Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
                    mRide.onAnimationProgress(ime.bottom);
                    write();
                    return insets;
                }

                @Override
                public void onEnd(@NonNull WindowInsetsAnimationCompat animation) {
                    if (!isIme(animation)) return;
                    mPrepared = false;
                    mRide.onAnimationEnd();
                    mHost.writeRide(0);
                }
            });
    }

    private static boolean isIme(@NonNull WindowInsetsAnimationCompat animation) {
        return (animation.getTypeMask() & WindowInsetsCompat.Type.ime()) != 0;
    }

    private static boolean anyIme(@NonNull List<WindowInsetsAnimationCompat> running) {
        for (int i = 0; i < running.size(); i++) if (isIme(running.get(i))) return true;
        return false;
    }
}
