package com.termux.app.chrome;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.view.animation.LinearInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.wall.SettleSpring;
import com.termux.app.wall.WallMap;
import com.termux.app.window.FrameBeat;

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
         * says: for a wallpaper that draws itself. Called on every frame of a slide, also where the picture has
         * come to its edge and stands.
         */
        void placed(float column, float row);

        /**
         * The picture stands still on the part of the place in front, {@code acrossPx} and {@code downPx} along:
         * what stands on the screen can be judged on it. Also called where it stood there already.
         */
        void restsAt(float acrossPx, float downPx);

        /** The picture moved: whatever shows it draws again. {@code pagesReaimed}: the pages have been told. */
        void redraw(boolean pagesReaimed);
    }

    @NonNull private final WallpaperParallax mParallax;
    @NonNull private final Host mHost;
    /** The picture stays where it stands: the activity is going away. */
    private boolean mHeld;
    private int mHomePages = -1;
    /** Booked when Home's pages changed just now: until that frame the picture stands ({@link #follow}). */
    private final FrameBeat mRenumbered = new FrameBeat(frameMs -> glide());
    /** The column and the row the picture stands on. */
    private float mColumn;
    private float mRow;
    /** The glide that is under way, how many columns and rows it had to go, and the share still to go. */
    @Nullable private ValueAnimator mGlide;
    private float mGap;
    private float mRowGap;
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
        if (renumbered && !mRenumbered.isBooked()) {
            // In the middle of the change the place in front has its old number, or is about to slide in: the way the
            // picture has to go is read in the frame that first shows the new pages.
            stop();
            mRenumbered.book(0L, 0L);
        }
        if (!mRenumbered.isBooked()) put(pagesReaimed);
    }

    /** The launcher comes up, in a new window too, on the place it was left on: the picture stands there at once. */
    public void land() {
        if (mHeld) return;
        stop();
        mRenumbered.cancel();
        mHomePages = mHost.homePages();
        put(false);
    }

    private void put(boolean pagesReaimed) {
        // The place is read on every frame, so a swipe during a glide takes the picture along.
        float column = mHost.column() + (mGlide == null ? 0f : mGap * mLeft);
        float row = mHost.row() + (mGlide == null ? 0f : mRowGap * mLeft);
        mColumn = column;
        mRow = row;
        WallpaperFrame frame = mHost.frame();
        boolean sideways = mParallax.setOffsetPx(acrossPx(frame, column));
        boolean down = mParallax.setOffsetYPx(WallMap.downPx(row, mHost.heightPx(), frame.panDownPx()));
        mHost.placed(column, row);
        if (sideways || down) mHost.redraw(pagesReaimed);
        if (mGlide == null && whole(column) && whole(row))
            mHost.restsAt(mParallax.offsetPx(), mParallax.offsetYPx());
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
        if (mHeld || mRenumbered.isBooked()) return;
        stop();
        float gap = mColumn - mHost.column();
        float rowGap = mRow - mHost.row();
        // A column or a row is a screen for whoever swipes: the spring is the one a slide would have landed on.
        float travelPx = (float) Math.hypot(gap * mHost.widthPx(), rowGap * mHost.heightPx());
        if (mHost.reducedMotion() || travelPx <= SettleSpring.PAGE_REST_PX) {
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
        mGap = gap;
        mRowGap = rowGap;
        mLeft = 1f;
        mGlide = glide;
        glide.start();
    }

    private static float share(float left) {
        return Math.max(0f, Math.min(1f, left));
    }

    /** Whether the picture stands still on a place's own part: no slide and no glide under way. */
    public boolean atRest() {
        if (mHeld || mRenumbered.isBooked() || mGlide != null) return false;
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
