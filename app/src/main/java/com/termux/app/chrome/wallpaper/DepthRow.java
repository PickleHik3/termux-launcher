package com.termux.app.chrome.wallpaper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.ai.MakeFailure;

import java.util.Objects;

/**
 * Where Depth effects stands for the photo on screen, decided from the draft and the make as
 * {@link LayeredMaking} reads it: what the Wallpaper card's row ends in ({@link #trail}) and what
 * the Depth card shows ({@link #line}: the download asked once, the step running, a failure).
 * Pure; equal answers mean nothing to redraw, so both redraw on a step change, never on a percent.
 */
public final class DepthRow {

    /** The make's steps, download to save. */
    public static final int STEPS = LayeredMaking.Step.values().length - 1;

    /** What the Depth card shows above its controls while nothing is made. */
    public enum Line { NONE, ASK, STEP, FAILED }

    /**
     * What the row ends in: nothing to make it from, ✦ to make it, the step while it is made, or ›
     * and the switch that shows or hides what is made.
     */
    public enum Trail { NEEDS_PHOTO, MAKE, MAKING, MADE }

    public final boolean on;
    /** The photo on screen has its layers made. */
    public final boolean made;
    /** The switch can be turned: there is a photo to make it from, or it is on already. */
    public final boolean enabled;
    @NonNull public final Line line;
    /** The step running, 1..{@link #STEPS}, in {@link Line#STEP}. */
    public final int stepNumber;
    @NonNull public final LayeredMaking.Step step;
    /** Why the make did not finish, on a {@link Line#FAILED} row. */
    @Nullable public final MakeFailure failure;
    /** What the download fetches, in {@link Line#ASK}. */
    public final long downloadBytes;

    private DepthRow(boolean on, boolean made, boolean enabled, @NonNull Line line, int stepNumber,
                     @NonNull LayeredMaking.Step step, @Nullable MakeFailure failure, long downloadBytes) {
        this.on = on;
        this.made = made;
        this.enabled = enabled;
        this.line = line;
        this.stepNumber = stepNumber;
        this.step = step;
        this.failure = failure;
        this.downloadBytes = downloadBytes;
    }

    /**
     * @param on        the draft's switch
     * @param made      the photo on screen has its layers made
     * @param hasPhoto  the wallpaper is a photo Depth effects can be made from
     * @param making    the make started in this visit as {@link LayeredMaking#of} shows it, or null
     * @param stepFloor the highest step number this make has shown: a model fetched on the way
     *                  reports the download step again, and the count does not go back for it
     */
    @NonNull
    public static DepthRow of(boolean on, boolean made, boolean hasPhoto, @Nullable LayeredMaking.Shown making,
                              int stepFloor) {
        boolean enabled = on || made || hasPhoto;
        if (making == null) return plain(on, made, enabled);
        switch (making.kind) {
            case ASK_DOWNLOAD:
                return new DepthRow(on, made, true, Line.ASK, 0, LayeredMaking.Step.DOWNLOAD, null,
                    making.downloadBytes);
            case DOWNLOADING:
            case MAKING:
                return new DepthRow(on, made, true, Line.STEP, Math.max(stepFloor, numberOf(making.step)),
                    making.step, null, 0L);
            case FAILED:
                return new DepthRow(on, made, true, Line.FAILED, 0, making.step,
                    making.failure == null ? MakeFailure.of(null) : making.failure, 0L);
            case READY:
                // Done, and being taken up: it reads as the last step until it is, so Make never
                // shows in between.
                if (made) return plain(on, true, true);
                return new DepthRow(on, false, true, Line.STEP, STEPS, LayeredMaking.Step.SAVE, null, 0L);
            default:
                return plain(on, made, enabled);
        }
    }

    /** The step's place, 1..{@link #STEPS}; the start counts as the first. */
    static int numberOf(@NonNull LayeredMaking.Step step) {
        return Math.max(1, Math.min(STEPS, step.ordinal()));
    }

    /** What the row ends in. */
    @NonNull
    public Trail trail() {
        if (line == Line.STEP) return Trail.MAKING;
        if (made) return Trail.MADE;
        return enabled ? Trail.MAKE : Trail.NEEDS_PHOTO;
    }

    /**
     * The make's share done, 0..1, for the Depth card's bar: the steps before this one, and
     * {@code percent} of this one.
     */
    public float share(int percent) {
        if (line != Line.STEP) return 0f;
        float within = Math.max(0, Math.min(100, percent)) / 100f;
        return Math.max(0f, Math.min(1f, (stepNumber - 1 + within) / STEPS));
    }

    @NonNull
    private static DepthRow plain(boolean on, boolean made, boolean enabled) {
        return new DepthRow(on, made, enabled, Line.NONE, 0, LayeredMaking.Step.STARTING, null, 0L);
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof DepthRow)) return false;
        DepthRow r = (DepthRow) o;
        return on == r.on && made == r.made && enabled == r.enabled && line == r.line && stepNumber == r.stepNumber
            && step == r.step && Objects.equals(failure, r.failure) && downloadBytes == r.downloadBytes;
    }

    @Override
    public int hashCode() {
        return Objects.hash(on, made, enabled, line, stepNumber, step, failure, downloadBytes);
    }
}
