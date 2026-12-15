package com.termux.app.editmode;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.view.Window;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.chrome.LiveBlurSwitch;
import com.termux.shared.logger.Logger;

import java.util.function.Supplier;

/**
 * Joins {@link SliderPace} (what the phone has shown it can bear), {@link PaceProbe} (what an apply
 * cost) and a {@link SliderSettle} (which applies when): the slider's drag asks it live or settled
 * at each tick, and every apply is timed. The verdicts are one set for the process, seeded once
 * from the phone's RAM tier (the owner of "weak device" is {@link LiveBlurSwitch}), kept in memory
 * only. The probe is attached for the drag and, after the lift, until the lift's own apply has been
 * read (a bounded wait, {@link PaceProbe#ARM_LIMIT_MS}).
 */
public final class SliderPacing implements SliderSettle.Pacing {

    private static final String LOG_TAG = "EditPace";

    /** The setting a drag belongs to, as a number {@link SliderPace} tells apart. */
    public interface KeyOf {
        int of(@NonNull Object owner);
    }

    @Nullable private static SliderPace sShared;

    private final Supplier<SliderPace> mPace;
    private final Supplier<Window> mWindow;
    private final KeyOf mKeyOf;
    @androidx.annotation.VisibleForTesting
    final PaceProbe mProbe = new PaceProbe(this::sample);
    private boolean mActive;
    /** The drag lifted and its last apply may still be read. */
    private boolean mReading;
    private int mKey;
    @Nullable private SliderPace mDragPace;

    SliderPacing(@NonNull Supplier<SliderPace> pace, @NonNull Supplier<Window> window, @NonNull KeyOf keyOf) {
        mPace = pace;
        mWindow = window;
        mKeyOf = keyOf;
    }

    /** The pacing of a screen of {@code context}'s activity, with the process's verdicts. */
    @NonNull
    public static SliderPacing forContext(@NonNull Supplier<Context> context, @NonNull KeyOf keyOf) {
        return new SliderPacing(() -> shared(context.get()), () -> windowOf(context.get()), keyOf);
    }

    /** The process's verdicts, seeded on first use: a weak phone starts settled. */
    @NonNull
    private static synchronized SliderPace shared(@NonNull Context context) {
        if (sShared == null) sShared = new SliderPace(LiveBlurSwitch.weakDevice(context));
        return sShared;
    }

    /** Replaces the process's verdicts with fresh ones seeded {@code settled}; for tests. */
    @androidx.annotation.VisibleForTesting
    public static synchronized void seedForTest(boolean settled) {
        sShared = new SliderPace(settled);
    }

    /** The process's verdicts as the next drag will see them; for tests. */
    @androidx.annotation.VisibleForTesting
    static synchronized SliderPace sharedForTest() {
        return sShared;
    }

    /** Forgets the process's verdicts; for tests. */
    @androidx.annotation.VisibleForTesting
    public static synchronized void resetForTest() {
        sShared = null;
    }

    @Nullable
    private static Window windowOf(@Nullable Context context) {
        while (context instanceof ContextWrapper) {
            if (context instanceof Activity) return ((Activity) context).getWindow();
            context = ((ContextWrapper) context).getBaseContext();
        }
        return null;
    }

    @Override public void begin(@NonNull Object owner) {
        drop();
        mDragPace = mPace.get();
        mKey = mKeyOf.of(owner);
        mDragPace.begin(mKey);
        mActive = true;
        mProbe.attach(mWindow.get());
    }

    @Override public boolean settled() {
        SliderPace pace = mDragPace;
        return !mActive || pace == null || pace.settledNow(mKey);
    }

    @Override public void applied() {
        if (mActive) mProbe.armed(System.nanoTime());
    }

    @Override public void drop() {
        if (mActive) logDrag();
        mActive = false;
        mReading = false;
        mProbe.detach();
    }

    /**
     * The probe outlives the drag by the one read of the lift's apply ({@link PaceProbe#release}),
     * so the verdict hears it; every other exit ({@link #drop}, a new drag) detaches it at once.
     */
    @Override public void end() {
        if (!mActive) return;
        mActive = false;
        mReading = true;
        mProbe.release(System.nanoTime());
        logDrag();
    }

    private void logDrag() {
        SliderPace pace = mDragPace;
        if (pace != null && Logger.getLogLevel() >= Logger.LOG_LEVEL_DEBUG) {
            Logger.logDebug(LOG_TAG, "drag " + mKey + " ran " + (pace.settledNow(mKey) ? "settled" : "live")
                + ", " + pace.dragSamples(mKey) + " samples, worst " + pace.dragWorst(mKey)
                + " ms, next drag " + (pace.verdictSettled(mKey) ? "settled" : "live"));
        }
    }

    private void sample(long ms) {
        SliderPace pace = mDragPace;
        if (!(mActive || mReading) || pace == null) return;
        pace.sample(mKey, ms);
        if (mReading && Logger.getLogLevel() >= Logger.LOG_LEVEL_DEBUG) {
            // The drag's line was printed at the lift, before this read: say what it added.
            Logger.logDebug(LOG_TAG, "drag " + mKey + " lift read " + ms + " ms, next drag "
                + (pace.verdictSettled(mKey) ? "settled" : "live"));
        }
    }
}
