package com.termux.app.controlbar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;

/**
 * A pin put on the App deck from somewhere else (the App menu's Pin): it grows into its slot the
 * way Android's own launcher brings in an icon it added for the user, and the pins already there
 * glide from where they stood to where the new pin left them, so the eye follows the change.
 *
 * <p>The deck is told which pin to expect before the store hears it; the next pins handed over
 * that hold it start the arrival. Pins that appear any other way (the catalogue loading, a drop,
 * the pin editor) just stand in their places.
 */
final class DeckArrival {

    /** How long the new pin grows: Launcher3's new-icon bounce. */
    static final long GROW_MS = com.termux.app.launcher.icon.NewIconBounce.GROW_MS;
    /** The bounce's overshoot tension: Launcher3's. */
    static final float OVERSHOOT_TENSION = com.termux.app.launcher.icon.NewIconBounce.TENSION;
    /** How long the pins already there take to reach their new places: the deck's page settle. */
    static final long GLIDE_MS = AppDeckLayout.PAGE_SETTLE_MS;
    /** An expectation not met by then is dropped (the pin was refused, or landed elsewhere). */
    static final long EXPECT_MS = 3000L;

    @Nullable private String mExpected;
    private long mExpectedAtMs;

    /** The pin growing in, by index; -1 when none. */
    private int mArriving = -1;
    /** Each pin's offset from its new place at the start, across then down, px; the view's to read. */
    @NonNull private float[] mFrom = new float[0];
    private int mCount;
    /** Whether the new pin grows (false: it only fades in, for reduced motion). */
    private boolean mGrows = true;

    /** The pin keyed {@code key} is about to be put on the deck. */
    void expect(@NonNull String key, long nowMs) {
        mExpected = key;
        mExpectedAtMs = nowMs;
    }

    /** Whether a pin is expected, stale or not: the deck reads where its pins stood only then. */
    boolean expecting() {
        return mExpected != null;
    }

    /**
     * The deck is handed {@code newKeys} (pins first, {@code newPins} of them), which stood as
     * {@code oldKeys} before. Returns the index of the expected pin when it has just arrived, and
     * -1 otherwise (it is not there, it was there already, or the expectation went stale).
     */
    int arrived(@NonNull List<String> oldKeys, @NonNull List<String> newKeys, int newPins, long nowMs) {
        String expected = mExpected;
        if (expected == null) return -1;
        if (nowMs - mExpectedAtMs > EXPECT_MS) {
            mExpected = null;
            return -1;
        }
        int at = -1;
        for (int i = 0; i < newPins && i < newKeys.size(); i++) {
            if (expected.equals(newKeys.get(i))) {
                at = i;
                break;
            }
        }
        if (at < 0) return -1;
        mExpected = null;
        return oldKeys.contains(expected) ? -1 : at;
    }

    /**
     * Starts the arrival of pin {@code arriving}: each other pin glides from where it stood before
     * ({@code oldXY}, across and down in the deck's strip, by {@code oldKeys}) to where it stands
     * now ({@code newXY}). A pin that changed page stands at once: a glide across pages would cross
     * the deck's edge.
     */
    void begin(int arriving, @NonNull List<String> oldKeys, @NonNull float[] oldXY, @NonNull int[] oldPage,
               @NonNull List<String> newKeys, @NonNull float[] newXY, @NonNull int[] newPage,
               int newPins, boolean grows) {
        mArriving = arriving;
        mGrows = grows;
        mCount = newPins;
        if (mFrom.length < 2 * newPins) mFrom = new float[2 * newPins];
        java.util.Arrays.fill(mFrom, 0f);
        // Reduced motion: the new pin fades in and the others stand in their new places at once.
        if (!grows) return;
        for (int i = 0; i < newPins; i++) {
            if (i == arriving) continue;
            int was = oldKeys.indexOf(newKeys.get(i));
            if (was < 0 || 2 * was + 1 >= oldXY.length || was >= oldPage.length) continue;
            if (oldPage[was] != newPage[i]) continue;
            mFrom[2 * i] = oldXY[2 * was] - newXY[2 * i];
            mFrom[2 * i + 1] = oldXY[2 * was + 1] - newXY[2 * i + 1];
        }
    }

    /** The arrival is over or dropped: every pin at rest. */
    void end() {
        mArriving = -1;
        mCount = 0;
    }

    boolean running() {
        return mArriving >= 0;
    }

    int arriving() {
        return mArriving;
    }

    int count() {
        return mCount;
    }

    /** Pin {@code index}'s offset from its place {@code elapsedMs} in, across ({@code down} false) or down. */
    float offset(int index, boolean down, long elapsedMs, @NonNull android.animation.TimeInterpolator ease) {
        if (index < 0 || index >= mCount || 2 * index + 1 >= mFrom.length) return 0f;
        float t = Math.min(1f, Math.max(0f, elapsedMs / (float) GLIDE_MS));
        return mFrom[2 * index + (down ? 1 : 0)] * (1f - ease.getInterpolation(t));
    }

    /** The new pin's scale {@code elapsedMs} in: from nothing, past full size and back. */
    float scale(long elapsedMs) {
        if (!mGrows) return 1f;
        return overshoot(fraction(elapsedMs));
    }

    /** The new pin's opacity {@code elapsedMs} in. */
    float alpha(long elapsedMs) {
        float f = fraction(elapsedMs);
        return mGrows ? Math.min(1f, overshoot(f)) : f;
    }

    /** Whether everything stands at rest {@code elapsedMs} in. */
    static boolean done(long elapsedMs) {
        return elapsedMs >= Math.max(GROW_MS, GLIDE_MS);
    }

    private static float fraction(long elapsedMs) {
        return Math.min(1f, Math.max(0f, elapsedMs / (float) GROW_MS));
    }

    /** Android's OvershootInterpolator at {@link #OVERSHOOT_TENSION}, kept here so tests read it. */
    static float overshoot(float t) {
        float s = t - 1f;
        return s * s * ((OVERSHOOT_TENSION + 1f) * s + OVERSHOOT_TENSION) + 1f;
    }

    /** A deck tile's identity across two hands of pins: its folder, its catalogue entry or its package. */
    @NonNull
    static String keyOf(@NonNull ControlBarView.PinnedApp app) {
        if (app.folderId != null) return "folder:" + app.folderId;
        if (app.entry != null) return app.entry.appRef.stableId();
        return app.packageName != null ? app.packageName : "label:" + app.label;
    }
}
