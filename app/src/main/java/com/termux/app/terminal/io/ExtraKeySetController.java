package com.termux.app.terminal.io;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.app.launcher.home.HomePageTransition;
import com.termux.app.page.PageKind;
import com.termux.app.terminal.extrakeys.ExtraKeyModifiers;
import com.termux.app.terminal.extrakeys.ExtraKeysBarView;
import com.termux.app.terminal.extrakeys.ExtraKeysPageView;
import com.termux.app.terminal.extrakeys.ExtraKeysRidePose;
import com.termux.shared.termux.extrakeys.ExtraKeyButton;
import com.termux.shared.termux.extrakeys.ExtraKeysInfo;
import com.termux.shared.termux.extrakeys.SpecialButton;
import com.termux.shared.termux.settings.properties.TermuxPropertyConstants;

import java.util.HashSet;
import java.util.Set;

/**
 * The one owner of which keys the bar and the edge column show: it follows the target the keys go
 * to, resolves that target's set, and hands it to the bar and the edge page.
 */
public final class ExtraKeySetController {

    public interface Host {
        @NonNull PageKind settledPlace();

        boolean homeFloatFocused();

        boolean homeFloatIsDisplay();

        /** The stored value of a property line as written, or null when absent. */
        @Nullable String rawLine(@NonNull String key);

        /** One page of keys from its value; {@code fallback} is the value a bad row falls back to. */
        @Nullable ExtraKeysInfo parsePage(@NonNull String value, @NonNull String fallback, int page);

        @Nullable ExtraKeysBarView bar();

        /** The column or top page when attached and shown, else null. */
        @Nullable ExtraKeysPageView edgePage();

        /** The bar is attached, visible, shown and laid out. */
        boolean barShown();

        @NonNull ExtraKeyModifiers modifiers();

        /** The edge page's rows or scale changed: the activity sizes the column once. */
        void onEdgeKeysChanged();
    }

    @NonNull private final Host mHost;
    @Nullable private ExtraKeysTarget mTarget;
    @Nullable private ExtraKeySetResolver.Resolved mResolved;
    @NonNull private ExtraKeysInfo[] mPages = new ExtraKeysInfo[0];
    private float mScale = 1f;
    private int mEdgeRows = -1;
    private float mEdgeScale = -1f;
    @Nullable private ExtraKeysBarView.Transition mLastTransition;

    // ---- A set riding in with a page slide (ride) ----
    /** The arriving page the slide was last read toward; null between slides. */
    @Nullable private PageKind mRideKind;
    private boolean mRideFromRight;
    /** What the riding row shows; null while no row rides. */
    @Nullable private ExtraKeysTarget mRideTarget;
    @Nullable private ExtraKeySetResolver.Resolved mRideResolved;
    @Nullable private ExtraKeysInfo[] mRidePages;
    private final ExtraKeysRidePose mRidePose = new ExtraKeysRidePose();

    public ExtraKeySetController(@NonNull Host host) {
        mHost = host;
    }

    /** The last applied pages: one entry (null if it failed to parse) or two once applied. */
    @NonNull
    public ExtraKeysInfo[] pages() {
        return mPages;
    }

    public float scale() {
        return mScale;
    }

    @Nullable
    public ExtraKeysTarget target() {
        return mTarget;
    }

    /** Where the extra keys go for the place and float focus as they are now, applied or not. */
    @NonNull
    public ExtraKeysTarget targetNow() {
        return ExtraKeySetResolver.targetFor(mHost.settledPlace(), mHost.homeFloatFocused(),
            mHost.homeFloatIsDisplay());
    }

    @Nullable
    public ExtraKeySetResolver.Resolved resolved() {
        return mResolved;
    }

    @VisibleForTesting
    @Nullable
    ExtraKeysBarView.Transition lastTransition() {
        return mLastTransition;
    }

    /** The properties were read again: the same target applies afresh, without motion. */
    public void reload() {
        mTarget = null;
        mResolved = null;
        refresh(false);
    }

    /**
     * The keys follow the settled place. A set that already rode in with the slide that landed
     * there ({@link #ride}) is applied as it stands ({@link ExtraKeysBarView.Transition#CARRIED});
     * a riding row whose slide came back, or that the place no longer asks for, goes.
     */
    public void refresh(boolean allowMotion) {
        ExtraKeysTarget target = ExtraKeySetResolver.targetFor(mHost.settledPlace(),
            mHost.homeFloatFocused(), mHost.homeFloatIsDisplay());
        ExtraKeySetResolver.Resolved resolved = ExtraKeySetResolver.resolve(target, mHost::rawLine);
        boolean first = mTarget == null;
        ExtraKeysBarView bar = mHost.bar();
        ExtraKeysInfo[] carriedPages = !first && target != mTarget && target == mRideTarget
            && resolved.equals(mRideResolved) && bar != null && bar.riding() ? mRidePages : null;
        // The settle answers the slide: the ride is read again from the next slide's first frame.
        mRideKind = null;
        mRideTarget = null;
        mRideResolved = null;
        mRidePages = null;
        if (carriedPages == null && bar != null) bar.dropRide();
        if (!first && target == mTarget && resolved.equals(mResolved)) return;
        boolean targetChanged = !first && target != mTarget;
        if (targetChanged) mHost.modifiers().clear();

        ExtraKeysInfo[] pages = carriedPages != null ? carriedPages : pagesOf(resolved);
        ExtraKeysInfo page1 = pages[0];

        ExtraKeysBarView.Transition transition = !targetChanged ? ExtraKeysBarView.Transition.RELOAD
            : carriedPages != null ? ExtraKeysBarView.Transition.CARRIED
            : allowMotion && mHost.barShown() ? ExtraKeysBarView.Transition.MORPH
            : ExtraKeysBarView.Transition.SWAP;

        if (!targetChanged) mHost.modifiers().clearAbsent(modifierKeysIn(pages));

        mTarget = target;
        mResolved = resolved;
        mPages = pages;
        mScale = resolved.scale;
        mLastTransition = transition;

        if (bar != null) bar.setKeySet(pages, resolved.scale, transition);
        ExtraKeysPageView edge = mHost.edgePage();
        if (edge != null) {
            if (transition == ExtraKeysBarView.Transition.MORPH) edge.morphTo(page1, null);
            else edge.setKeys(page1);
            int rows = page1 == null || page1.getMatrix() == null ? 0 : page1.getMatrix().length;
            boolean changed = rows != mEdgeRows || Float.compare(resolved.scale, mEdgeScale) != 0;
            mEdgeRows = rows;
            mEdgeScale = resolved.scale;
            if (changed) mHost.onEdgeKeysChanged();
        }
    }

    /** {@code resolved}'s pages, parsed: page one (null if it failed), and page two when it has keys. */
    @NonNull
    private ExtraKeysInfo[] pagesOf(@NonNull ExtraKeySetResolver.Resolved resolved) {
        ExtraKeysInfo page1 = mHost.parsePage(resolved.page1,
            TermuxPropertyConstants.DEFAULT_IVALUE_EXTRA_KEYS, 0);
        ExtraKeysInfo page2 = null;
        if (resolved.page2 != null) {
            ExtraKeysInfo parsed = mHost.parsePage(resolved.page2,
                TermuxPropertyConstants.DEFAULT_IVALUE_EXTRA_KEYS2, 1);
            if (parsed != null && parsed.getMatrix() != null && parsed.getMatrix().length > 0) page2 = parsed;
        }
        return page2 == null ? new ExtraKeysInfo[] {page1} : new ExtraKeysInfo[] {page1, page2};
    }

    // ---- Riding with a page slide ----

    /**
     * One frame of the wall between {@code from} (the page on the left) and {@code toward} (the
     * page on the right), {@code fraction} of the way from one to the other, on a wall
     * {@code wallWidthPx} wide under Settings' {@code transition}. Where one end is the settled
     * place and the other a page whose keys differ, neither on Home, the arriving page's keys
     * ride in with it: a row is built once, the first frame the slide reaches that page, and
     * every frame only poses the two rows ({@link ExtraKeysRidePose}). A frame at rest on either
     * end keeps the row, at its rest or out of sight, for the settle to apply or drop
     * ({@link #refresh}). Home's crossings are not ridden: the bar's lane slides with its side.
     */
    public void ride(@NonNull PageKind from, @NonNull PageKind toward, float fraction,
                     int wallWidthPx, @NonNull HomePageTransition transition) {
        ExtraKeysBarView bar = mHost.bar();
        PageKind settled = mHost.settledPlace();
        if (bar == null || settled == PageKind.HOME) return;
        PageKind arriving;
        float share;
        boolean fromRight;
        if (from != toward && from == settled && toward != PageKind.HOME) {
            arriving = toward;
            share = fraction;
            fromRight = true;
        } else if (from != toward && toward == settled && from != PageKind.HOME) {
            arriving = from;
            share = 1f - fraction;
            fromRight = false;
        } else if (from == toward && mRideKind != null && bar.riding()
                && (from == settled || from == mRideKind)) {
            // At rest on one end before the settle: the slide's last frame.
            arriving = mRideKind;
            share = from == settled ? 0f : 1f;
            fromRight = mRideFromRight;
        } else {
            return;
        }
        if (arriving != mRideKind) {
            mRideKind = arriving;
            beginRide(bar, arriving);
        }
        mRideFromRight = fromRight;
        if (!bar.riding()) return;
        mRidePose.at(transition, settled, arriving, share, fromRight, wallWidthPx);
        bar.ride(mRidePose.leavingTx, mRidePose.leavingAlpha, mRidePose.arrivingTx,
            mRidePose.arrivingAlpha);
        if (com.termux.app.chrome.MotionLog.enabled) {
            com.termux.app.chrome.MotionLog.log("xkeys-ride", "from=" + mTarget
                + " to=" + mRideTarget + " progress=" + share
                + " leavingTx=" + mRidePose.leavingTx + " leavingAlpha=" + mRidePose.leavingAlpha
                + " arrivingTx=" + mRidePose.arrivingTx
                + " arrivingAlpha=" + mRidePose.arrivingAlpha + " barW=" + bar.getWidth());
        }
    }

    /** The pose of the last ridden frame, for the motion log. */
    @NonNull
    public ExtraKeysRidePose ridePose() {
        return mRidePose;
    }

    /** The target the riding row's keys go to; null while none rides. */
    @Nullable
    public ExtraKeysTarget rideTarget() {
        return mRideTarget;
    }

    /** A row of {@code arriving}'s keys beside the bar's, where its set differs from the one on show. */
    private void beginRide(@NonNull ExtraKeysBarView bar, @NonNull PageKind arriving) {
        mRideTarget = null;
        mRideResolved = null;
        mRidePages = null;
        bar.dropRide();
        if (mTarget == null || mResolved == null || !mHost.barShown()) return;
        ExtraKeysTarget target = ExtraKeySetResolver.targetFor(arriving, mHost.homeFloatFocused(),
            mHost.homeFloatIsDisplay());
        if (target == mTarget) return;
        ExtraKeySetResolver.Resolved resolved = ExtraKeySetResolver.resolve(target, mHost::rawLine);
        // The same keys under another target change nothing on screen: nothing rides.
        if (sameKeys(resolved, mResolved)) return;
        ExtraKeysInfo[] pages = pagesOf(resolved);
        if (!bar.beginRide(pages[0], resolved.scale)) return;
        mRideTarget = target;
        mRideResolved = resolved;
        mRidePages = pages;
    }

    private static boolean sameKeys(@NonNull ExtraKeySetResolver.Resolved a,
                                    @NonNull ExtraKeySetResolver.Resolved b) {
        return a.page1.equals(b.page1) && java.util.Objects.equals(a.page2, b.page2)
            && Float.compare(a.scale, b.scale) == 0;
    }

    /** The modifiers that have a key, or a popup key, on any of {@code pages}. */
    @NonNull
    private static Set<SpecialButton> modifierKeysIn(@NonNull ExtraKeysInfo[] pages) {
        Set<SpecialButton> present = new HashSet<>();
        for (ExtraKeysInfo page : pages) {
            if (page == null || page.getMatrix() == null) continue;
            for (ExtraKeyButton[] row : page.getMatrix()) {
                for (ExtraKeyButton key : row) {
                    for (ExtraKeyButton k = key; k != null; k = k.getPopup()) {
                        if (k.isMacro() || k.getKey() == null) continue;
                        SpecialButton button = SpecialButton.valueOf(k.getKey());
                        if (button != null) present.add(button);
                    }
                }
            }
        }
        return present;
    }
}
