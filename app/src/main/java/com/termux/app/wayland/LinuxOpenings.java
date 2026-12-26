package com.termux.app.wayland;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * Which place the user was in when they opened each Linux app. A window comes up seconds after its
 * tap, and an app that starts asks for its window again and again: a user who has gone elsewhere
 * by then is not taken to it. Places are told apart by how often the user has changed place
 * ({@code moves}), so going away and coming back counts as having gone. Pure; main thread.
 */
final class LinuxOpenings {

    /** How long after it opened a window belongs to its app's start, ms. */
    static final long OPENING_MS = 10_000L;
    /** How long a tap is remembered with no window of its app, ms: past it the app failed to start. */
    static final long WAIT_MS = 120_000L;

    private static final class Opening {
        @Nullable final String name;
        final long tappedAt;
        int moves;
        /** When its first window came up; -1 before that. */
        long firstAt = -1L;

        Opening(@Nullable String name, int moves, long tappedAt) {
            this.name = name;
            this.tappedAt = tappedAt;
            this.moves = moves;
        }
    }

    private final Map<String, Opening> openings = new HashMap<>();

    /** The user opened {@code app}, which starts now. */
    void opened(@NonNull String app, @Nullable String name, int moves, long nowMs) {
        openings.put(app, new Opening(name, moves, nowMs));
    }

    /** Whether any app is starting: a window whose app is not known yet may be its. */
    boolean any() {
        return !openings.isEmpty();
    }

    /**
     * A window of {@code app} came up: whether the user has gone elsewhere since they opened the
     * app. False for a window nobody opened from here, and for one the app opens later on.
     */
    boolean wentOn(@Nullable String app, int moves, long nowMs) {
        Opening opening = app == null ? null : openings.get(app);
        if (opening == null) return false;
        if (opening.firstAt < 0L && nowMs - opening.tappedAt < WAIT_MS) opening.firstAt = nowMs;
        if (opening.firstAt >= 0L && isOpening(opening.firstAt, nowMs)) return opening.moves != moves;
        openings.remove(app);
        return false;
    }

    /** The launcher took the user to a window that opened: they have not left the other apps they wait for. */
    void movedBy(int before, int now) {
        for (Opening opening : openings.values()) {
            if (opening.moves == before) opening.moves = now;
        }
    }

    /** What the entry the user tapped is called; null when it was not opened from here. */
    @Nullable
    String nameOf(@Nullable String app) {
        Opening opening = app == null ? null : openings.get(app);
        return opening == null ? null : opening.name;
    }

    /** Whether a window that came up at {@code openedMs} is still part of its app's start. */
    static boolean isOpening(long openedMs, long nowMs) {
        return nowMs - openedMs < OPENING_MS;
    }
}
