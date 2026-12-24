package com.termux.app.place;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.chrome.MotionLog;
import com.termux.app.page.PageKind;
import com.termux.app.wall.PageRef;

/**
 * One slide of Home's wall between Home and the AI page, from its first moving frame to the
 * landing. It holds both pages' arrangements as they were when it began, so nothing on screen reads
 * a layout that changes under the slide; a store that moved meanwhile is the landing's to apply
 * ({@link #land}). What moves with it is the docked keyboard, which rides out or in with the page
 * that has it up, and the inks over each page's ground ({@link #inkShare}).
 *
 * <p>Pure but for {@link Keyboard}. A frame builds nothing.
 */
public final class PageSlide {

    /** The docked keyboard, as a slide moves it. */
    public interface Keyboard {
        /** Drawn {@code px} below its layout. */
        void translate(float px);

        /**
         * The pages the slide runs between, the wall's progress between them (0 the page it began
         * on) and the way that page slides out ({@link KeyboardRide#LEAVES_LEFT} or its opposite).
         */
        void sides(boolean fromHome, boolean toHome, float progress, int leavesDirection);

        /** The slide is over: the page in front is drawn at its rest. */
        void endSides();
    }

    /** A page of a slide, as it read it when it began. */
    public static final class End {
        @NonNull final PageRef page;
        @NonNull final ResolvedArrangement arrangement;

        public End(@NonNull PageRef page, @NonNull ResolvedArrangement arrangement) {
            this.page = page;
            this.arrangement = arrangement;
        }
    }

    /** The steps the inks move through across a slide: what follows them is set at most this often. */
    public static final int INK_STEPS = 32;

    @NonNull private final Keyboard mKeyboard;
    /** The page the slide began on and the one it reached; null while none runs. */
    @Nullable private End mHere;
    @Nullable private End mThere;
    private int mRevision;

    public PageSlide(@NonNull Keyboard keyboard) {
        mKeyboard = keyboard;
    }

    /** The slide begins on the first frame that shows {@code there}. */
    public void begin(@NonNull End here, @NonNull End there, int revision) {
        if (MotionLog.enabled) {
            MotionLog.log("crossing-begin", "revision=" + revision);
            com.termux.app.window.CrossingWindow.shared().open(android.os.SystemClock.uptimeMillis());
        }
        mHere = here;
        mThere = there;
        mRevision = revision;
    }

    /** Whether a slide has begun and not yet landed. */
    public boolean running() {
        return mHere != null;
    }

    /** The page the slide goes toward; null while none runs. */
    @Nullable
    public PageKind toward() {
        return mThere == null ? null : mThere.page.kind;
    }

    /**
     * One frame of the keyboard: with its page across the screen, and as far below its layout as
     * {@code reveal} leaves of it.
     *
     * @param reveal     how much of the keyboard shows, 0 to 1
     * @param keyboardPx its height as laid out, 0 while none is there
     * @return how far below its layout it is drawn
     */
    public float frame(@NonNull WallFrame frame, float reveal, int keyboardPx) {
        End here = mHere;
        End there = mThere;
        if (here != null && there != null) {
            mKeyboard.sides(here.page.isHome(), there.page.isHome(), frame.leaving(here.page.kind),
                frame.leavesDirection(here.page.kind));
        }
        float down = KeyboardScene.keyboardTranslationPx(reveal, keyboardPx);
        mKeyboard.translate(down);
        return down;
    }

    /**
     * How far the inks have gone from the page the slide began on to the other's, 0 to 1 on
     * {@link SeamFade}'s curve and in {@link #INK_STEPS} steps; NaN while none runs.
     */
    public float inkShare(@NonNull WallFrame frame) {
        if (mHere == null) return Float.NaN;
        return Math.round(SeamFade.share(frame.leaving(mHere.page.kind)) * INK_STEPS)
            / (float) INK_STEPS;
    }

    /** The arrangement on screen: held from the slide's begin, else {@code committed}. */
    @NonNull
    public ResolvedArrangement arrangement(@NonNull ResolvedArrangement committed) {
        return mHere == null ? committed : mHere.arrangement;
    }

    /** {@code page}'s arrangement as the slide holds it; null where the store answers. */
    @Nullable
    public ResolvedArrangement heldArrangement(@NonNull PageRef page) {
        End here = mHere;
        End there = mThere;
        if (here == null || there == null) return null;
        if (standsFor(here, page)) return here.arrangement;
        if (standsFor(there, page)) return there.arrangement;
        if (here.page.kind == page.kind) return here.arrangement;
        return there.page.kind == page.kind ? there.arrangement : null;
    }

    private static boolean standsFor(@NonNull End end, @NonNull PageRef page) {
        return end.page.equals(page) || end.arrangement.page().equals(page);
    }

    /**
     * The page the slide began on, where it is of {@code kind}: Home's pager can bring another Home
     * page in front meanwhile, and what is on screen still stands in the first one.
     */
    @Nullable
    public PageRef heldPage(@NonNull PageKind kind) {
        return mHere == null || mHere.page.kind != kind ? null : mHere.page;
    }

    /**
     * The wall landed: the keyboard is drawn at the front page's rest and everything held lets go.
     *
     * @param revision the store's revision now
     * @return whether the store moved under the slide, which the landing lays out
     */
    public boolean land(int revision) {
        boolean storeMoved = mHere != null && revision != mRevision;
        if (MotionLog.enabled) MotionLog.log("land", "revision=" + revision);
        mHere = null;
        mThere = null;
        mRevision = 0;
        mKeyboard.translate(0f);
        mKeyboard.endSides();
        return storeMoved;
    }
}
