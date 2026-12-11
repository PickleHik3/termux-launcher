package com.termux.app.tiling;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Where every place stands, by one rule whatever the placement (the developer, 2026-12-12, spec
 * windows-and-workspaces): a Workspace's windows go across, Workspaces go down, one under
 * another. Home's pages make the top line, the AI page before the first when it is on. Workspaces
 * placed Below Home start the next line, one a line; placed Beside Home, Workspace 1 ends Home's
 * line and the rest stand below it, one a line.
 *
 * <p>Pure. Overview draws its lines from it. The desktop's slides and steps come from
 * {@link StackAxis}, which answers by level; {@code PlaceMapTest} holds the two to the same lines,
 * so what a person sees in Overview is where a swipe or a key takes them.
 */
public final class PlaceMap {

    /** What stands at a stop. */
    public enum Kind { AI_PAGE, HOME_PAGE, WORKSPACE }

    /** One stop on a line: the AI page, a Home page, or a Workspace (its windows go across inside it). */
    public static final class Stop {
        @NonNull public final Kind kind;
        /** A Home page's index from 0; -1 for the others. */
        public final int page;
        /** A Workspace's number from 1; 0 for the others. */
        public final int number;

        private Stop(@NonNull Kind kind, int page, int number) {
            this.kind = kind;
            this.page = page;
            this.number = number;
        }

        /** The place it is: a Home page or a Workspace; null for the AI page, which is no place of its own. */
        @Nullable
        public Place place() {
            switch (kind) {
                case HOME_PAGE: return Place.home(page);
                case WORKSPACE: return Place.workspace(number);
                default: return null;
            }
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Stop)) return false;
            Stop other = (Stop) o;
            return kind == other.kind && page == other.page && number == other.number;
        }

        @Override
        public int hashCode() {
            return (kind.hashCode() * 31 + page) * 31 + number;
        }

        @NonNull
        @Override
        public String toString() {
            return kind == Kind.AI_PAGE ? "AI" : kind == Kind.HOME_PAGE ? "H" + page : "W" + number;
        }
    }

    @NonNull private final List<List<Stop>> mLines;

    private PlaceMap(@NonNull List<List<Stop>> lines) {
        mLines = lines;
    }

    /**
     * The map of {@code homePages} Home pages (none when there is no Home), {@code workspaces}
     * Workspaces numbered from 1, the AI page when {@code aiPage} and there is a Home, placed by
     * {@code axis}.
     */
    @NonNull
    public static PlaceMap of(int homePages, int workspaces, boolean aiPage, @NonNull StackAxis axis) {
        List<List<Stop>> lines = new ArrayList<>();
        List<Stop> home = new ArrayList<>();
        if (homePages > 0) {
            if (aiPage) home.add(new Stop(Kind.AI_PAGE, -1, 0));
            for (int page = 0; page < homePages; page++) home.add(new Stop(Kind.HOME_PAGE, page, 0));
        }
        int number = 1;
        if (axis.sideways() && !home.isEmpty() && workspaces >= 1) {
            home.add(new Stop(Kind.WORKSPACE, -1, 1));
            number = 2;
        }
        if (!home.isEmpty()) lines.add(Collections.unmodifiableList(home));
        for (; number <= workspaces; number++) {
            lines.add(Collections.singletonList(new Stop(Kind.WORKSPACE, -1, number)));
        }
        return new PlaceMap(Collections.unmodifiableList(lines));
    }

    /** The lines, top to bottom, each left to right. */
    @NonNull
    public List<List<Stop>> lines() {
        return mLines;
    }

    /** The line {@code place} stands on (any Home page: Home's line), or -1 for none. */
    public int lineOf(@NonNull Place place) {
        for (int line = 0; line < mLines.size(); line++) {
            for (Stop stop : mLines.get(line)) {
                if (place.isHome() ? stop.kind == Kind.HOME_PAGE : stop.kind == Kind.WORKSPACE
                        && stop.number == place.workspaceNumber()) {
                    return line;
                }
            }
        }
        return -1;
    }

    /** Whether {@code a} and {@code b} stand on one line, a swipe across apart. */
    public boolean shareLine(@NonNull Place a, @NonNull Place b) {
        int line = lineOf(a);
        return line >= 0 && line == lineOf(b);
    }
}
