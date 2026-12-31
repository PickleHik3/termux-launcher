package com.termux.app.chrome;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.view.animation.LinearInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.wall.SettleSpring;
import com.termux.app.wall.WallMap;

/**
 * Keeps the wallpaper on the part that the place in front shows ({@link WallMap}). A place that slides takes the
 * picture along with it ({@link #follow}); one that comes in front without a slide, or whose number changed
 * because another was closed, has the picture glide there ({@link #glide}). The one writer of
 * {@link WallpaperParallax}, which every surface that shows the wallpaper reads.
 */
public final class WallpaperPan {

    /** Where the user is, and what shows the wallpaper. */
    public interface Host {
        /** The column in front ({@link WallMap#column}), between two while a place slides. */
        float column();

        /** The row in front ({@link WallMap#row}). */
        float row();

        /** How many pages Home has: when that changes, the pages after it have another number. */
        int homePages();

        /** The picture's frame, with how far it goes on past the screen. */
        @NonNull WallpaperFrame frame();

        int widthPx();

        int heightPx();

        /** Whether the phone is to hold still: a glide lands at once. */
        boolean reducedMotion();

        /** The phone's animation speed, for the glide's spring ({@code AnimationSpeed#springTime}). */
        float springTime();

        /**
         * The place in front stands at {@code column} and {@code row}, and the picture as {@link WallpaperParallax}
         * says: for a wallpaper that draws itself. Called on every frame of a slide, whether or not the picture
         * moved to the side ({@code across}).
         */
        void placed(float column, float row, boolean across);

        /** The picture moved: whatever shows it draws again. {@code pagesReaimed}: the pages have been told. */
        void redraw(boolean pagesReaimed);
    }

    @NonNull private final WallpaperParallax mParallax;
    @NonNull private final Host mHost;
    /** The picture stays where it stands: the activity is going away. */
    private boolean mHeld;
    private int mHomePages = -1;
    /** The glide that is under way, how far it had to go, px, and the share still to go. */
    @Nullable private ValueAnimator mGlide;
    private float mGapPx;
    private float mLeft;

    public WallpaperPan(@NonNull WallpaperParallax parallax, @NonNull Host host) {
        mParallax = parallax;
        mHost = host;
    }

    /** Puts the picture where the place in front stands now. Runs on every frame of a slide: allocates nothing. */
    public void follow(boolean pagesReaimed) {
        if (mHeld) return;
        int homePages = mHost.homePages();
        boolean renumbered = mHomePages >= 0 && homePages != mHomePages;
        mHomePages = homePages;
        if (renumbered) glide();
        else put(pagesReaimed);
    }

    private void put(boolean pagesReaimed) {
        float column = mHost.column();
        float row = mHost.row();
        WallpaperFrame frame = mHost.frame();
        float across = acrossPx(frame, column);
        // The place is read on every frame, so a swipe during a glide takes the picture along.
        if (mGlide != null) {
            across = Math.max(-frame.panLeftPx(), Math.min(frame.sparePx(), across + mGapPx * mLeft));
        }
        boolean sideways = mParallax.setOffsetPx(across);
        boolean down = mParallax.setOffsetYPx(WallMap.downPx(row, mHost.heightPx(), frame.panDownPx()));
        mHost.placed(column, row, sideways);
        if (sideways || down) mHost.redraw(pagesReaimed);
    }

    private float acrossPx(@NonNull WallpaperFrame frame, float column) {
        return WallMap.acrossPx(column, mHost.widthPx(), frame.panLeftPx(), frame.sparePx());
    }

    /** How far to the side the picture stands where {@code column} is at rest, px. */
    public float restPx(float column) {
        return acrossPx(mHost.frame(), column);
    }

    /**
     * The place in front has another spot than it had, with no slide that showed it: the picture goes there by
     * itself, on a page's spring over the way a slide would have gone.
     */
    public void glide() {
        if (mHeld) return;
        stop();
        float gapPx = mParallax.offsetPx() - acrossPx(mHost.frame(), mHost.column());
        float travelPx = gapPx / WallMap.COLUMN_SCREENS;
        if (mHost.reducedMotion() || Math.abs(travelPx) <= SettleSpring.PAGE_REST_PX) {
            put(false);
            return;
        }
        SettleSpring spring = SettleSpring.page(travelPx, 0f, mHost.springTime());
        long durationMs = spring.durationMs(SettleSpring.PAGE_REST_PX);
        ValueAnimator glide = ValueAnimator.ofFloat(0f, 1f);
        glide.setDuration(durationMs);
        glide.setInterpolator(new LinearInterpolator());
        glide.addUpdateListener(animation -> {
            if (mGlide != animation) return;
            mLeft = share(spring.displacementAt(animation.getAnimatedFraction() * durationMs / 1000f) / travelPx);
            put(false);
        });
        glide.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                if (mGlide != animation) return;
                mGlide = null;
                put(false);
            }
        });
        mGapPx = gapPx;
        mLeft = 1f;
        mGlide = glide;
        glide.start();
    }

    private static float share(float left) {
        return Math.max(0f, Math.min(1f, left));
    }

    /** Whether the picture stands still on a place's own part: no slide and no glide under way. */
    public boolean atRest() {
        if (mHeld || mGlide != null) return false;
        return whole(mHost.column()) && whole(mHost.row());
    }

    private static boolean whole(float place) {
        return Math.abs(place - Math.round(place)) < 1e-3f;
    }

    /** Leaves the picture where it stands for good, a glide included, so that its animator lets the activity go. */
    public void hold() {
        stop();
        mHeld = true;
    }

    private void stop() {
        ValueAnimator glide = mGlide;
        mGlide = null;
        if (glide != null) glide.cancel();
    }
}
