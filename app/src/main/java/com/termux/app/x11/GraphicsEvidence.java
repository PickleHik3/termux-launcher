package com.termux.app.x11;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * What this phone has shown about its graphics drivers, and so what Automatic may draw Linux apps
 * with ({@link #automatic}): a driver that passed the graphics test here, else the one the phone
 * already used before the launcher asked for a test ({@link #carried}), else software. A driver
 * that only fits the chip by name is never used on that alone. Read by {@link GraphicsGuard} for
 * every launch; pure.
 *
 * <p>{@link #best} is the same rule as {@code pick_winner} in {@code termux-x11-gpu-setup}, which
 * keeps only the winner's packages: change both together.
 */
public final class GraphicsEvidence {

    /** Nothing tested, nothing carried over: a new phone. */
    static final GraphicsEvidence NONE = new GraphicsEvidence(null, false, null, 0L, Collections.emptySet(), 0L);

    /** A driver counts as faster only at this many times software's score. */
    static final int TIMES_SOFTWARE = 2;

    /** This phone's last test, or null: never run here. */
    @Nullable public final X11GpuProfileStore.Results results;
    /** Linux apps open in windows, so a driver must have worked in one too. */
    public final boolean windows;
    /** The driver Linux apps already used when the launcher began to ask for a test, or null. */
    @Nullable final String carried;
    /** When {@link #carried} was noted: only a test after it overrules it. */
    final long carriedAt;
    /** The drivers that froze this phone. */
    @NonNull final Set<String> froze;
    /** When the phone last froze, or 0: a test from before it only says what was in use until then. */
    final long frozeAt;

    public GraphicsEvidence(@Nullable X11GpuProfileStore.Results results, boolean windows, @Nullable String carried,
                     long carriedAt, @NonNull Set<String> froze, long frozeAt) {
        this.results = results;
        this.windows = windows;
        this.carried = carried;
        this.carriedAt = carriedAt;
        this.froze = Collections.unmodifiableSet(new HashSet<>(froze));
        this.frozeAt = frozeAt;
    }

    /** What Automatic draws with now: always something installed, software when nothing has shown it works. */
    @NonNull
    public X11GpuProbe.Recommendation automatic(@NonNull X11GpuProbe.Result gpu) {
        X11GpuProbe.Recommendation driver = driver(gpu, true);
        return driver == null ? gpu.software() : driver;
    }

    /** The driver Automatic would use were its packages there, or null for software: what set-up must not leave out. */
    @Nullable
    X11GpuProbe.Profile wanted(@NonNull X11GpuProbe.Result gpu) {
        X11GpuProbe.Recommendation driver = driver(gpu, false);
        return driver == null ? null : driver.profile;
    }

    @Nullable
    private X11GpuProbe.Recommendation driver(@NonNull X11GpuProbe.Result gpu, boolean installed) {
        if (gpu.knownFreeze) return null;
        boolean tested = results != null && (carried == null || results.timestamp > carriedAt);
        if (tested) {
            X11GpuProbe.Recommendation best = best(gpu, installed);
            // The driver in use froze the phone: software, not the next one, until a test has run since.
            if (best != null) return froze.contains(best.profile.id) ? null : best;
        }
        X11GpuProbe.Recommendation before = carried == null ? null : find(gpu, carried);
        if (before == null || !usable(before, installed) || (tested && failed(carried))) return null;
        return before;
    }

    /**
     * The best driver that passed. Steady frames at the screen's own rate are the aim, and a higher
     * score past that is worth nothing, so in this order: the first in the launcher's order whose
     * frames reach the screen in step with it and without a copy (windows only); the first that
     * keeps up with the screen's refresh rate; the fastest, when none does. Null when none passed.
     */
    @Nullable
    private X11GpuProbe.Recommendation best(@NonNull X11GpuProbe.Result gpu, boolean installed) {
        X11GpuProbe.Recommendation keepsUp = null;
        X11GpuProbe.Recommendation fastest = null;
        int score = 0;
        for (X11GpuProbe.Recommendation r : gpu.ranked) {
            if (r.profile == X11GpuProbe.Profile.SOFTWARE || (installed && !r.installed)) continue;
            if (froze.contains(r.profile.id) && results.timestamp > frozeAt) continue;
            if (!passed(r.profile.id)) continue;
            if (windows && results.provenForBattery(r.profile.id)) return r;
            int own = frames(r.profile.id);
            if (keepsUp == null && results.refreshRate > 0 && own >= results.refreshRate) keepsUp = r;
            if (fastest == null || own > score) {
                fastest = r;
                score = own;
            }
        }
        return keepsUp != null ? keepsUp : fastest;
    }

    /** The frames a second a driver that passed drew where Linux apps open. */
    private int frames(@NonNull String profile) {
        X11GpuProfileStore.Score own = results.get(profile);
        return windows ? own.window.score : own.score;
    }

    private boolean usable(@NonNull X11GpuProbe.Recommendation r, boolean installed) {
        return r.profile != X11GpuProbe.Profile.SOFTWARE && (r.installed || !installed)
            && !froze.contains(r.profile.id);
    }

    /** Whether the test has run since the last freeze, in the windows too when Linux apps open in them. */
    public boolean tested() {
        return results != null && results.timestamp > frozeAt && results.triedWhere(windows);
    }

    /**
     * Whether {@code profile} passed the last test: it finished on the graphics chip, clearly
     * faster than software, and did so in a window too when Linux apps open in them. One not tried
     * in a window yet has not passed: its first window is where a driver has frozen a phone (#162).
     */
    public boolean passed(@NonNull String profile) {
        X11GpuProfileStore.Score own = results == null ? null : results.get(profile);
        X11GpuProfileStore.Score software = results == null ? null : results.get(X11GpuProbe.Profile.SOFTWARE.id);
        if (own == null || software == null || !finished(software) || !faster(own, software)) return false;
        if (!windows) return true;
        if (own.window == null || !finished(software.window) || !faster(own.window, software.window)) return false;
        return own.xWindow == null || !finished(software.xWindow) || faster(own.xWindow, software.xWindow);
    }

    /** Whether the last test tried {@code profile} and it did not pass; not tried says nothing. */
    private boolean failed(@NonNull String profile) {
        X11GpuProfileStore.Score own = results == null ? null : results.get(profile);
        if (!tried(own) || passed(profile)) return false;
        X11GpuProfileStore.Score software = results.get(X11GpuProbe.Profile.SOFTWARE.id);
        // Good enough off-screen, and its windows were not tried or had nothing to be compared with.
        return !windows || software == null || !faster(own, software)
            || (tried(own.window) && finished(software.window));
    }

    private static boolean tried(@Nullable X11GpuProfileStore.Score score) {
        return score != null && score.outcome != X11GpuProfileStore.Outcome.SKIPPED
            && score.outcome != X11GpuProfileStore.Outcome.UNAVAILABLE;
    }

    private static boolean finished(@Nullable X11GpuProfileStore.Score score) {
        return score != null && score.outcome == X11GpuProfileStore.Outcome.OK && score.score > 0;
    }

    private static boolean faster(@NonNull X11GpuProfileStore.Score own, @NonNull X11GpuProfileStore.Score software) {
        return finished(own) && own.score >= software.score * TIMES_SOFTWARE;
    }

    @Nullable
    private static X11GpuProbe.Recommendation find(@NonNull X11GpuProbe.Result gpu, @NonNull String id) {
        X11GpuProbe.Profile profile = X11GpuProbe.Profile.of(id);
        return profile == null ? null : gpu.find(profile);
    }

    /**
     * What Linux apps drew with before the launcher asked for a test: the {@code pick} made by hand
     * where it was installed, else what Automatic took then, the best-ranked installed driver; null for software. Read once,
     * on the first start after the update ({@link GraphicsGuard}).
     */
    @Nullable
    static String usedBefore(@NonNull X11GpuProbe.Result gpu, @NonNull String pick) {
        X11GpuProbe.Profile picked = X11GpuProbe.Profile.of(pick);
        if (picked != null) {
            X11GpuProbe.Recommendation r = gpu.find(picked);
            return r == null || !r.installed || picked == X11GpuProbe.Profile.SOFTWARE ? null : picked.id;
        }
        if (gpu.knownFreeze) return null;
        for (X11GpuProbe.Recommendation r : gpu.ranked) {
            if (r.installed && r.profile != X11GpuProbe.Profile.SOFTWARE) return r.profile.id;
        }
        return null;
    }
}
