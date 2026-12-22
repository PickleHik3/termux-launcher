package com.termux.app.setup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.DockSwipePolicy;
import com.termux.app.controlbar.JoystickSteps.Dir;
import com.termux.app.leader.Leader;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The moves setup lets people try, and what each does, pure. It answers as the launcher would with
 * the person's own swipe direction, leader and New pane key, and touches nothing real.
 */
final class GesturePractice {

    enum Exercise { PLACES, OVERVIEW, LEADER }

    /** Where the practice launcher stands: Home, or one of Workspace 1's two windows. */
    enum Place { HOME, FIRST, SECOND }

    /** The one thing to do next. */
    enum Move {
        SWIPE_UP, SWIPE_DOWN, SWIPE_LEFT, SWIPE_RIGHT, TAP_NUMBER, TAP_WINDOW,
        /** The leader's part: the swipe on Ctrl, or its keys. */
        LEADER,
        /** The key New pane is bound to, after the leader. */
        KEY,
        /** The exercise is passed. */
        NONE
    }

    private final boolean mHome;
    private final boolean mFollowsFinger;
    @NonNull private final Leader mLeader;
    @NonNull private final List<Exercise> mExercises;
    private int mAt;
    @NonNull private Place mPlace = Place.FIRST;
    private boolean mOverview;
    private boolean mArmed;
    private boolean mPassed;
    /** The leader's own keys tapped so far, for a leader that is not the Trmx key. */
    private final Set<String> mTapped = new LinkedHashSet<>();

    /**
     * @param home          the layout has a Home page
     * @param dockSwipes    swiping on the Dock moves; off, that exercise is left out
     * @param followsFinger the Dock's swipe direction
     * @param paneKey       New pane has a key after the leader; without one there is nothing to press
     * @param number        the Workspace number shows somewhere; hidden, Overview is left out
     */
    GesturePractice(boolean home, boolean dockSwipes, boolean followsFinger, @NonNull Leader leader,
                    boolean paneKey, boolean number) {
        mHome = home;
        mFollowsFinger = followsFinger;
        mLeader = leader;
        List<Exercise> exercises = new ArrayList<>();
        if (dockSwipes) exercises.add(Exercise.PLACES);
        if (number) exercises.add(Exercise.OVERVIEW);
        if (paneKey) exercises.add(Exercise.LEADER);
        mExercises = Collections.unmodifiableList(exercises);
        if (!exercises.isEmpty()) restart();
    }

    @NonNull List<Exercise> exercises() { return mExercises; }
    @NonNull Exercise exercise() { return mExercises.get(mAt); }
    int at() { return mAt; }
    boolean hasHome() { return mHome; }
    boolean isLast() { return mAt == mExercises.size() - 1; }
    @NonNull Place place() { return mPlace; }
    boolean overviewOpen() { return mOverview; }
    /** The leader was given and waits for its key. */
    boolean armed() { return mArmed; }
    /** A second pane stands beside the first, focused. */
    boolean split() { return mPassed && exercise() == Exercise.LEADER; }
    boolean passed() { return mPassed; }
    boolean isTapped(@NonNull String key) { return mTapped.contains(key); }

    /** The next exercise; false on the last. */
    boolean next() {
        if (isLast()) return false;
        mAt++;
        restart();
        return true;
    }

    /** The exercise up starts again. */
    final void restart() {
        mPlace = exercise() == Exercise.PLACES && mHome ? Place.HOME : Place.FIRST;
        mOverview = false;
        mPassed = false;
        disarm();
    }

    private void disarm() {
        mArmed = false;
        mTapped.clear();
    }

    /** A swipe on the Dock going {@code way}; true when it moved. */
    boolean swipe(@NonNull Dir way) {
        // Passed, it still answers: the way back is worth trying too.
        if (exercise() != Exercise.PLACES) return false;
        switch (DockSwipePolicy.step(way, mFollowsFinger)) {
            case DOWN: return mPlace == Place.HOME && go(Place.FIRST);
            case UP: return mHome && mPlace != Place.HOME && go(Place.HOME);
            case RIGHT: return mPlace == Place.FIRST && go(Place.SECOND);
            case LEFT: return mPlace == Place.SECOND && go(Place.FIRST);
            default: return false;
        }
    }

    /** Taps on the launcher's own marks go to their window, as the real Dock's do. */
    boolean tapPlace(@NonNull Place place) {
        if (exercise() != Exercise.PLACES || place == mPlace) return false;
        return go(place);
    }

    private boolean go(@NonNull Place place) {
        mPlace = place;
        if (place == Place.SECOND) mPassed = true;
        return true;
    }

    /** The Workspace's number was tapped. */
    boolean tapNumber() {
        if (mPassed || mOverview || exercise() != Exercise.OVERVIEW) return false;
        mOverview = true;
        return true;
    }

    /** A card in Overview was tapped: the launcher goes there. */
    boolean tapCard(@NonNull Place place) {
        if (!mOverview) return false;
        mOverview = false;
        mPlace = place;
        mPassed = true;
        return true;
    }

    /** The Trmx key: the swipe up-right on Ctrl, let go. */
    boolean swipeCtrl() {
        if (mPassed || exercise() != Exercise.LEADER || mLeader.kind != Leader.Kind.TRMX_KEY) return false;
        mArmed = true;
        return true;
    }

    /** The keys a leader of one's own is made of, in the order they are said; empty for the Trmx key. */
    @NonNull
    List<String> leaderKeys() {
        List<String> keys = new ArrayList<>();
        if (mLeader.kind == Leader.Kind.CTRL_ALT) Collections.addAll(keys, "ctrl", "alt");
        else if (mLeader.chord != null) Collections.addAll(keys, mLeader.chord.spec().split("\\+"));
        return keys;
    }

    /** The keys that give the leader by taps: its own, or Ctrl and Alt, which the Trmx key stands for. */
    @NonNull
    List<String> tapKeys() {
        List<String> keys = leaderKeys();
        return keys.isEmpty() ? Arrays.asList("ctrl", "alt") : keys;
    }

    /** One of {@link #tapKeys} was tapped; the leader is given once all are. */
    boolean tapKey(@NonNull String key) {
        List<String> keys = tapKeys();
        if (mPassed || exercise() != Exercise.LEADER || !keys.contains(key)) return false;
        mTapped.add(key);
        // The Trmx key swiped before stays given.
        mArmed |= mTapped.containsAll(keys);
        return true;
    }

    /** New pane's key: it does nothing before the leader, as in the launcher it would only type. */
    boolean pressPaneKey() {
        if (mPassed || !mArmed) return false;
        return openPane();
    }

    /** The Dock's New terminal, the tap that does the same. */
    boolean openPane() {
        if (mPassed || exercise() != Exercise.LEADER) return false;
        disarm();
        mPassed = true;
        return true;
    }

    /**
     * A stroke on a hardware keyboard, spelled as the bindings spell it. {@code paneKey} is New
     * pane's key after the leader. True when the exercise moved on.
     */
    boolean hardware(@Nullable String stroke, @NonNull String paneKey) {
        if (stroke == null || mPassed || exercise() != Exercise.LEADER) return false;
        if (mLeader.isPrefix()) {
            if (mArmed) return paneKey.equals(stroke) && openPane();
            mArmed = mLeader.chord != null && mLeader.chord.spec().equals(stroke);
            return mArmed;
        }
        return mLeader.physicalSequence(Leader.CANONICAL_PREFIX + paneKey).equals(stroke) && openPane();
    }

    /** What to do now. */
    @NonNull
    Move move() {
        if (mPassed) return Move.NONE;
        switch (exercise()) {
            case PLACES:
                if (mPlace == Place.HOME) return mFollowsFinger ? Move.SWIPE_UP : Move.SWIPE_DOWN;
                return mFollowsFinger ? Move.SWIPE_LEFT : Move.SWIPE_RIGHT;
            case OVERVIEW: return mOverview ? Move.TAP_WINDOW : Move.TAP_NUMBER;
            default: return mArmed ? Move.KEY : Move.LEADER;
        }
    }

    /** Makes {@link #move} happen (Show me). */
    void doMove() {
        switch (move()) {
            case SWIPE_UP: swipe(Dir.UP); break;
            case SWIPE_DOWN: swipe(Dir.DOWN); break;
            case SWIPE_LEFT: swipe(Dir.LEFT); break;
            case SWIPE_RIGHT: swipe(Dir.RIGHT); break;
            case TAP_NUMBER: tapNumber(); break;
            case TAP_WINDOW: tapCard(Place.SECOND); break;
            case LEADER:
                if (!swipeCtrl()) for (String key : leaderKeys()) tapKey(key);
                break;
            case KEY: pressPaneKey(); break;
            default: break;
        }
    }
}
