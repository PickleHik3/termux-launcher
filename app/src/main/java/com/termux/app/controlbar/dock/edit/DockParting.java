package com.termux.app.controlbar.dock.edit;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Where the things on a page of a Dock row stand once one more is let go among them: those whose
 * middle is before the carried one's make way towards the line's start, the others towards its end,
 * each no further than it must, and one that stands in nobody's way does not move. Where the line is
 * too full for that, a thing that may give up width (the Apps item) gives what is missing. Pure:
 * lines and units in, places out; {@link DockEdit} turns them into a layout.
 */
final class DockParting {

    /** A thing that stands on the page as one piece: an item, or a group with all that is on it. */
    static final class Body {
        final int line;
        final int height;
        /** Where it stands, and once placed where it goes. */
        int first;
        int width;
        /** The least width it may be narrowed to; its own width when it never gives any. */
        final int least;

        Body(int line, int height, int first, int width, int least) {
            this.line = line;
            this.height = height;
            this.first = first;
            this.width = width;
            this.least = Math.min(width, least);
        }

        int end() {
            return first + width;
        }

        boolean sharesLine(@NonNull Body other) {
            return line < other.line + other.height && other.line < line + height;
        }

        /** Twice its middle, so halves stay whole numbers. */
        int middle() {
            return 2 * first + width;
        }
    }

    private DockParting() {}

    /** The others take sides by where the carried one came from, not round a unit. */
    static final int BY_SOURCE = -1;

    /**
     * Places {@code carried} with its first unit as near {@code want} as the others allow, between
     * units {@code from} and {@code to}, and moves (or narrows) {@code others} to suit. {@code source}
     * is where it was lifted from on these lines, or -1 for one from elsewhere: with {@code pivot}
     * {@link #BY_SOURCE} it passes a neighbour once the edge it leads with is past that one's middle,
     * so a wide thing passes a narrow one at the line's end too. Otherwise the others part round
     * {@code pivot} (twice a unit, as {@link Body#middle}). False, with nothing changed, when there is
     * no room.
     */
    static boolean place(@NonNull List<Body> others, @NonNull Body carried, int want, int pivot, int source,
                         int from, int to) {
        want = Math.max(from, Math.min(Math.max(from, to - carried.width), want));
        List<Body> before = new ArrayList<>();
        List<Body> after = new ArrayList<>();
        for (Body body : others) {
            boolean first;
            if (pivot != BY_SOURCE) first = body.middle() < pivot;
            else if (body.first < source) first = body.middle() <= 2 * want;
            else first = body.middle() < 2 * (want + carried.width);
            (first ? before : after).add(body);
        }
        Collections.sort(before, (a, b) -> Integer.compare(a.middle(), b.middle()));
        Collections.sort(after, (a, b) -> Integer.compare(a.middle(), b.middle()));

        int missing = earliest(before, carried, from) - latest(after, carried, to);
        Body giver = null;
        if (missing > 0) {
            giver = giver(before, after, carried, missing, from, to);
            if (giver == null) return false;
            giver.width -= missing;
            // It gives the side the carried one stands on.
            if (after.contains(giver)) giver.first += missing;
        }
        int earliest = earliest(before, carried, from);
        int latest = latest(after, carried, to);

        // The free room between the neighbours as they stand.
        int left = from;
        for (Body body : before) if (body.sharesLine(carried)) left = Math.max(left, body.end());
        int right = to;
        for (Body body : after) if (body.sharesLine(carried)) right = Math.min(right, body.first);
        int at;
        if (right - left >= carried.width) {
            at = Math.max(left, Math.min(right - carried.width, want));
            // Let go over a neighbour it passed, it takes that one's place: the neighbour goes to the
            // room it left. Only short of half its own width does it stand beside a neighbour that stays.
            int half = carried.width / 2;
            if (source >= 0 && source < want && want < left - half && left - carried.width >= earliest) {
                at = left - carried.width;
            } else if (source > want && want > right - half && right <= latest) {
                at = right;
            }
        } else if (source >= 0) {
            at = source < want ? right - carried.width : left;
        } else {
            at = Math.abs(right - carried.width - want) < Math.abs(left - want) ? right - carried.width : left;
        }
        carried.first = Math.max(earliest, Math.min(latest, at));

        List<Body> moved = new ArrayList<>();
        moved.add(carried);
        for (Body body : after) {
            int first = body.first;
            for (Body by : moved) if (by.sharesLine(body)) first = Math.max(first, by.end());
            if (first == body.first) continue;
            body.first = first;
            moved.add(body);
        }
        moved.clear();
        moved.add(carried);
        for (int i = before.size() - 1; i >= 0; i--) {
            Body body = before.get(i);
            int end = body.end();
            for (Body by : moved) if (by.sharesLine(body)) end = Math.min(end, by.first);
            if (end == body.end()) continue;
            body.first = end - body.width;
            moved.add(body);
        }
        return true;
    }

    /** The one thing that can give {@code missing} units and make room by it, or null: the others first. */
    @Nullable
    private static Body giver(@NonNull List<Body> before, @NonNull List<Body> after, @NonNull Body carried,
                              int missing, int from, int to) {
        List<Body> all = new ArrayList<>(before);
        all.addAll(after);
        all.add(carried);
        for (Body body : all) {
            if (body.width - missing < body.least) continue;
            body.width -= missing;
            boolean fits = earliest(before, carried, from) <= latest(after, carried, to);
            body.width += missing;
            if (fits) return body;
        }
        return null;
    }

    /** The first unit {@code carried} could start on with all of {@code before} packed to {@code from}. */
    private static int earliest(@NonNull List<Body> before, @NonNull Body carried, int from) {
        int[] ends = new int[before.size()];
        int most = from;
        for (int i = 0; i < ends.length; i++) {
            Body body = before.get(i);
            int first = from;
            for (int j = 0; j < i; j++) if (before.get(j).sharesLine(body)) first = Math.max(first, ends[j]);
            ends[i] = first + body.width;
            if (body.sharesLine(carried)) most = Math.max(most, ends[i]);
        }
        return most;
    }

    /** The last unit {@code carried} could start on with all of {@code after} packed to {@code to}. */
    private static int latest(@NonNull List<Body> after, @NonNull Body carried, int to) {
        int[] firsts = new int[after.size()];
        int least = to;
        for (int i = firsts.length - 1; i >= 0; i--) {
            Body body = after.get(i);
            int end = to;
            for (int j = i + 1; j < firsts.length; j++) if (after.get(j).sharesLine(body)) end = Math.min(end, firsts[j]);
            firsts[i] = end - body.width;
            if (body.sharesLine(carried)) least = Math.min(least, firsts[i]);
        }
        return least - carried.width;
    }
}
