package com.termux.app.chrome;

import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.AnimationSpeed;
import com.termux.app.chrome.HomeExitPolicy.Motion;
import com.termux.app.chrome.HomeExitPolicy.Step;

import java.util.ArrayList;

/**
 * What a home press does, carried out (ADR 0034, ADR 0056): {@link HomeExitPolicy} picks the step
 * and who moves the screen for it, read once when the press comes; this runs it through the
 * {@link Host}: ask first when a surface holds unsaved changes, then close what is open and settle
 * the page underneath.
 *
 * <p>On a press the system animates (a swipe home with gesture navigation) the launcher lands at
 * once: every surface closes now and a landing that changes the screen is held behind
 * {@link HomeLandingGate} (one frame with no pages, then the settle, then the new frame whole), so
 * the system fades in the final frame and nothing of the launcher's moves after it. On a press the
 * launcher animates (buttons) every open surface fades out as one {@link HomeExit} group at
 * General › Animation speed and the page settles at its end.
 *
 * <p>A press during the exit or the landing finishes it at once. Nothing here is per frame.
 */
public final class HomeExitController {

    /** The activity's side: the registry of open surfaces, motion preference and the page. */
    public interface Host {
        boolean anyOpen();

        boolean anyHoldsUnsavedChanges();

        /** The launcher was in front when the press came ({@code HomePress.goesHome()}). */
        boolean goesHome();

        boolean reducedMotion();

        /** General › Animation speed's multiplier; 0 is Off ({@link AnimationSpeed#multiplier}). */
        float animationSpeed();

        /** The window is shown (started), as the wall's landing reads it. */
        boolean launcherVisible();

        /** The system navigates by gestures, so it animates the window under the press itself. */
        boolean gestureNavigation();

        /** The press lands on a Home page and the wall is on another kind of page now. */
        boolean turnsToHomePage();

        /** The window's root the landing hides the layers of, or null for no hold. */
        @Nullable
        ViewGroup landingRoot();

        void askBeforeLeaving(@NonNull Runnable leave, @NonNull Runnable stay);

        /**
         * Starts the exit over the surfaces, {@code durationMs} long; adds the members' views to
         * {@code out}.
         */
        int beginExit(@NonNull java.util.List<View> out, long durationMs);

        /** Each member closes. */
        void endExit();

        /**
         * Every surface closes now. With a {@code motion} other than {@link Motion#LAUNCHER} what
         * the closing moves (the keyboard a surface raised) lands at once too.
         *
         * @return whether an open surface closed
         */
        boolean closeAllForHome(@NonNull Motion motion);

        /**
         * The page underneath settles for {@code step}. Runs at once for a step with nothing to
         * fade, after the hidden frame for a held landing, otherwise at the fade's end. With a
         * {@code motion} other than {@link Motion#LAUNCHER} nothing in it animates.
         */
        void settle(@NonNull Step step, @NonNull Motion motion);
    }

    @NonNull private final Host mHost;
    @NonNull private final HomeExit mExit;
    @NonNull private final HomeLandingGate mLanding;
    /** The views the exit runs over, reused. */
    @NonNull private final ArrayList<View> mViews = new ArrayList<>();

    public HomeExitController(@NonNull Host host, @NonNull HomeExit exit) {
        this(host, exit, new HomeLandingGate());
    }

    public HomeExitController(@NonNull Host host, @NonNull HomeExit exit,
                              @NonNull HomeLandingGate landing) {
        mHost = host;
        mExit = exit;
        mLanding = landing;
    }

    public boolean isRunning() {
        return mExit.isRunning() || mLanding.isRunning();
    }

    /**
     * The exit's end and a held landing's, at once, whichever way it is being asked for (a stop,
     * a rotation, Back).
     */
    public void finishNow() {
        mLanding.finishNow();
        mExit.finishNow();
    }

    /** The launcher pauses: a held landing settles and shows now. */
    public void onPause() {
        mLanding.finishNow();
    }

    /** A home press: the one step it takes now. */
    public void onHomePress() {
        // A press during the exit or a held landing finishes it at once.
        if (mLanding.isRunning()) {
            mLanding.finishNow();
            return;
        }
        if (mExit.isRunning()) {
            mExit.finishNow();
            return;
        }
        Step step = HomeExitPolicy.decide(
            mHost.anyOpen(), mHost.anyHoldsUnsavedChanges(), mHost.goesHome());
        if (step == Step.ASK) {
            mHost.askBeforeLeaving(
                () -> carryOut(HomeExitPolicy.afterAnswer(true), motionAfterAnswer()),
                () -> carryOut(HomeExitPolicy.afterAnswer(false), motionAfterAnswer()));
            return;
        }
        // Read once, now: the system's motion for this press is already running.
        carryOut(step, HomeExitPolicy.motion(mHost.launcherVisible(), mHost.gestureNavigation(),
            mHost.reducedMotion(), mHost.animationSpeed()));
    }

    @NonNull
    private Motion motionAfterAnswer() {
        return HomeExitPolicy.motionAfterAnswer(mHost.reducedMotion(), mHost.animationSpeed());
    }

    private void carryOut(@NonNull Step step, @NonNull Motion motion) {
        if (step == Step.NONE) return;
        // The members fade out as one group; every other overlay closes now. The page underneath
        // settles at the end, when each member has closed.
        if (HomeExitPolicy.fadesExit(step, motion)) {
            long durationMs = AnimationSpeed.scaleDuration(mHost.animationSpeed(), HomeExit.DURATION_MS);
            mViews.clear();
            if (mHost.beginExit(mViews, durationMs) > 0) {
                mExit.start(mViews, durationMs, () -> {
                    mHost.endExit();
                    mHost.settle(step, motion);
                });
                mViews.clear();
                return;
            }
            mViews.clear();
            mHost.settle(step, motion);
            return;
        }
        boolean closed = mHost.closeAllForHome(motion);
        boolean changesScreen = step == Step.GO_HOME ? mHost.turnsToHomePage() : closed;
        if (HomeExitPolicy.holdsLanding(step, changesScreen, mHost.launcherVisible(), motion)
            && mLanding.begin(mHost.landingRoot(), () -> mHost.settle(step, motion))) {
            return;
        }
        mHost.settle(step, motion);
    }
}
