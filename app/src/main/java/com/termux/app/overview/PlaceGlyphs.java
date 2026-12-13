package com.termux.app.overview;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The glyphs along Overview's header for the places the user has not placed: the AI page and the
 * Display place. A glyph shows while its place is out of the layout and goes once it is placed;
 * hiding the place brings it back. A tap places it where it goes by default, a drag where it is let
 * go: the AI page anywhere on Home's row (it stands left of Home 1, ADR 0043), the Display place
 * between the places, as the row under the finger says.
 */
public final class PlaceGlyphs {

    /** A place the header can hold. */
    public enum Kind { AI_PAGE, DISPLAY }

    private PlaceGlyphs() {}

    /**
     * The glyphs the header shows, in order: the AI page's while it can be turned on here and is
     * off ({@code aiOffered}, {@code aiShows}), the Display place's while it can be added and there
     * is none ({@code displayEditable}, {@code hasDisplay}).
     */
    @NonNull
    public static List<Kind> shown(boolean aiOffered, boolean aiShows, boolean displayEditable,
                                   boolean hasDisplay) {
        List<Kind> kinds = new ArrayList<>(2);
        if (aiOffered && !aiShows) kinds.add(Kind.AI_PAGE);
        if (displayEditable && !hasDisplay) kinds.add(Kind.DISPLAY);
        return Collections.unmodifiableList(kinds);
    }

    /** Whether a glyph of {@code kind} let go over a row takes there: the AI page only on Home's. */
    public static boolean takes(@NonNull Kind kind, boolean homeRow) {
        return kind != Kind.AI_PAGE || homeRow;
    }

    /**
     * The number the Display place is added at, let go over a row: before Workspace 1 on Home's
     * row; before the row's Workspace in its first half, after it in its second. The stack puts a
     * number past the last Workspace just before the waiting one.
     */
    public static int displayNumber(boolean homeRow, int workspaceNumber, boolean secondHalf) {
        if (homeRow) return 1;
        return Math.max(1, secondHalf ? workspaceNumber + 1 : workspaceNumber);
    }

    /** Where a tap adds the Display place: after the last Workspace, before the waiting one. */
    public static final int DISPLAY_AT_END = Integer.MAX_VALUE;
}
