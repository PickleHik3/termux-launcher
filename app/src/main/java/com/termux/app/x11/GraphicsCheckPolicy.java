package com.termux.app.x11;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.wayland.LinuxDisplayBackend;

import java.util.List;
import java.util.Set;

/**
 * What the short graphics check at the end of "Set up Linux apps" decides: whether it can run at
 * all, and which way to set once it has proved some. Pure; the guide applies the answer.
 */
public final class GraphicsCheckPolicy {

    private GraphicsCheckPolicy() {}

    /** What the guide says about the check. */
    public enum Kind {
        /** A way proved itself and is now the pick. */
        PICKED,
        /** Wayland Display is not chosen: frames are copied, nothing to prove. */
        NEEDS_WAYLAND,
        /** The check could not run, or nothing proved itself: the pick is left alone. */
        NOTHING,
        /** The pick was chosen by hand: it stays, and nothing is said about it. */
        QUIET,
        /** A benchmark was cut short (the home screen left the front): its windows were not kept. */
        INTERRUPTED
    }

    public static final class Answer {
        @NonNull public final Kind kind;
        /** The profile id to pick; set only for {@link Kind#PICKED}. */
        @Nullable public final String profile;

        Answer(@NonNull Kind kind, @Nullable String profile) {
            this.kind = kind;
            this.profile = profile;
        }
    }

    /**
     * Whether the check is worth running now: Wayland Display chosen and the phone ready for it
     * ({@code ready} is {@code launcherctl x11 gpu --lent-ready}'s word: {@code ready}, or the
     * reason it is not).
     */
    public static boolean shouldRun(@NonNull LinuxDisplayBackend display, @Nullable String ready) {
        return display == LinuxDisplayBackend.WAYLAND && "ready".equals(ready);
    }

    /**
     * The best-ranked way that proved itself: the first of {@code ranked} (this phone's ways, best
     * first) in {@code proven}. Software is never a pick of this check. Null when none did.
     */
    @Nullable
    public static String bestProven(@NonNull List<String> ranked, @NonNull Set<String> proven) {
        for (String id : ranked) {
            if (X11GpuProbe.Profile.SOFTWARE.id.equals(id)) continue;
            if (proven.contains(id)) return id;
        }
        return null;
    }

    /**
     * {@code answer} as it applies to the user's current pick: only an automatic pick follows the
     * check, so a pick made by hand stays and the check says nothing. {@code auto} is the stored
     * value of "Automatic".
     */
    @NonNull
    public static Answer forPick(@NonNull Answer answer, @Nullable String pick, @NonNull String auto) {
        if (answer.kind == Kind.INTERRUPTED) return answer;
        if (pick != null && !pick.equals(auto)) return new Answer(Kind.QUIET, null);
        return answer;
    }

    /** Where a Graphics page benchmark stands: still running or waiting, ended well, or ended without a result. */
    public enum BenchmarkEnd { GOING, FINISHED, NOT_FINISHED }

    /**
     * Whether the benchmark is over. {@code held}: the run still has a benchmark running or in line.
     * Not held means it ended, or was dropped from the line before it ran (an install ahead of it
     * was stopped); only a last job that was the benchmark and ended DONE counts as finished. Pure.
     */
    @NonNull
    public static BenchmarkEnd benchmarkEnd(boolean held, boolean lastWasBenchmark, boolean lastDone) {
        if (held) return BenchmarkEnd.GOING;
        return lastWasBenchmark && lastDone ? BenchmarkEnd.FINISHED : BenchmarkEnd.NOT_FINISHED;
    }

    /**
     * What a Graphics page benchmark run on the home screen tells the user when it ends: that
     * graphics stay as they were (it failed or was stopped: {@code finished} false), that it was
     * interrupted (the script found the home screen left the front, so its window and battery
     * results were not kept), or what
     * {@link #decide} says. Pure.
     */
    @NonNull
    public static Answer afterBenchmark(boolean finished, boolean interrupted, @NonNull LinuxDisplayBackend display,
                                        @NonNull List<String> ranked, @NonNull Set<String> proven) {
        if (!finished) return new Answer(Kind.QUIET, null);
        if (interrupted) return new Answer(Kind.INTERRUPTED, null);
        return decide(display, ranked, proven);
    }

    /** The answer when the check could not run or failed: nothing proved, nothing changes. */
    @NonNull
    public static Answer nothing() {
        return new Answer(Kind.NOTHING, null);
    }

    /** How long a Done stays armed: a check that has not run by then is dropped, not run hours later. */
    public static final long ARM_WINDOW_MS = 30L * 60L * 1000L;

    /**
     * When the arm counts from: while an install or benchmark is still running the window starts
     * over, so a long one does not use it up before the check can run.
     */
    public static long armedAt(long armedAtMs, long nowMs, boolean installing) {
        return installing ? nowMs : armedAtMs;
    }

    /** Whether an arm made at {@code armedAtMs} has lapsed at {@code nowMs}. */
    public static boolean armLapsed(long armedAtMs, long nowMs) {
        return nowMs - armedAtMs > ARM_WINDOW_MS;
    }

    /** The answer once the check has run (or could not): what to say and what to pick. */
    @NonNull
    public static Answer decide(@NonNull LinuxDisplayBackend display, @NonNull List<String> ranked,
                                @NonNull Set<String> proven) {
        if (display != LinuxDisplayBackend.WAYLAND) return new Answer(Kind.NEEDS_WAYLAND, null);
        String best = bestProven(ranked, proven);
        return best == null ? new Answer(Kind.NOTHING, null) : new Answer(Kind.PICKED, best);
    }

    /** What the armed check does at a given moment. */
    public enum Next {
        /** Not armed, already running, or the home screen is not in front (it runs when it is). */
        NOTHING,
        /** Run it now. */
        RUN,
        /** The setup install is still going: look again shortly. */
        RETRY
    }

    /**
     * When the check armed by Done runs: only while the home screen is in front (its test window
     * draws there), once, and after the setup install has finished.
     */
    @NonNull
    public static Next next(boolean armed, boolean homeInFront, boolean running, boolean installRunning) {
        if (!armed || running || !homeInFront) return Next.NOTHING;
        return installRunning ? Next.RETRY : Next.RUN;
    }
}
