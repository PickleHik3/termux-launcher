package com.termux.app.chrome.wallpaper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Objects;

/**
 * What the Wallpaper card's Depth effects row shows, decided from the switch and the make as
 * {@link LayeredMaking} reads it: the switch, and one line under it: the download asked once,
 * the step running ("3 of 6", its name), or a failure with Try again. Pure; equal answers mean
 * nothing to redraw, so the row redraws on a step change, never on a percent.
 */
public final class DepthRow {

    /** The make's steps, download to save. */
    public static final int STEPS = LayeredMaking.Step.values().length - 1;

    /** The line under the switch. */
    public enum Line { NONE, ASK, STEP, FAILED }

    public final boolean on;
    /** The switch can be turned: there is a photo to make it from, or it is on already. */
    public final boolean enabled;
    @NonNull public final Line line;
    /** The step running, 1..{@link #STEPS}, in {@link Line#STEP}. */
    public final int stepNumber;
    @NonNull public final LayeredMaking.Step step;
    @Nullable public final LayeredMaking.Reason reason;
    /** What the download fetches, in {@link Line#ASK}. */
    public final long downloadBytes;

    private DepthRow(boolean on, boolean enabled, @NonNull Line line, int stepNumber,
                     @NonNull LayeredMaking.Step step, @Nullable LayeredMaking.Reason reason, long downloadBytes) {
        this.on = on;
        this.enabled = enabled;
        this.line = line;
        this.stepNumber = stepNumber;
        this.step = step;
        this.reason = reason;
        this.downloadBytes = downloadBytes;
    }

    /**
     * @param on       the draft's switch
     * @param hasPhoto the wallpaper is a photo Depth effects can be made from
     * @param making   the make started in this visit as {@link LayeredMaking#of} shows it, or null
     */
    @NonNull
    public static DepthRow of(boolean on, boolean hasPhoto, @Nullable LayeredMaking.Shown making) {
        boolean enabled = on || hasPhoto;
        if (making == null) return plain(on, enabled);
        switch (making.kind) {
            case ASK_DOWNLOAD:
                return new DepthRow(true, true, Line.ASK, 0, LayeredMaking.Step.DOWNLOAD, null,
                    making.downloadBytes);
            case DOWNLOADING:
            case MAKING:
                return new DepthRow(true, true, Line.STEP, numberOf(making.step), making.step, null, 0L);
            case FAILED:
                return new DepthRow(true, true, Line.FAILED, 0, making.step,
                    making.reason == null ? LayeredMaking.Reason.OTHER : making.reason, 0L);
            case READY:
                return plain(on, true);
            default:
                return plain(on, enabled);
        }
    }

    /** The step's place, 1..{@link #STEPS}; the start counts as the first. */
    static int numberOf(@NonNull LayeredMaking.Step step) {
        return Math.max(1, Math.min(STEPS, step.ordinal()));
    }

    @NonNull
    private static DepthRow plain(boolean on, boolean enabled) {
        return new DepthRow(on, enabled, Line.NONE, 0, LayeredMaking.Step.STARTING, null, 0L);
    }

    /** Running, asking or failed: the switch may not be turned until it ends or is stopped. */
    public boolean busy() {
        return line == Line.STEP;
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof DepthRow)) return false;
        DepthRow r = (DepthRow) o;
        return on == r.on && enabled == r.enabled && line == r.line && stepNumber == r.stepNumber
            && step == r.step && reason == r.reason && downloadBytes == r.downloadBytes;
    }

    @Override
    public int hashCode() {
        return Objects.hash(on, enabled, line, stepNumber, step, reason, downloadBytes);
    }
}
