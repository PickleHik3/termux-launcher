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
        NOTHING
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
