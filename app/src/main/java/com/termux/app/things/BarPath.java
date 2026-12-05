package com.termux.app.things;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The selection as the bar names it: the path down to the newest selected thing
 * ({@code Home 1 › Clock}). A tap on a parent's name selects that parent; a tap on the last name
 * opens the list of everything. With nothing selected the bar names the place in front. Pure.
 */
public final class BarPath {

    /** One name in the path. */
    public static final class Segment {
        /** The thing a tap selects; for the last segment, the thing it names (null: the place is unknown). */
        @Nullable public final String thingId;
        @NonNull public final String label;
        /** The last name: a tap on it opens the list instead of selecting. */
        public final boolean last;

        public Segment(@Nullable String thingId, @NonNull String label, boolean last) {
            this.thingId = thingId;
            this.label = label;
            this.last = last;
        }

        @NonNull @Override public String toString() {
            return label;
        }
    }

    /** Words the path needs from the screen. */
    public interface Words {
        /** The last name when {@code count} things are selected ("2 selected"). */
        @NonNull String several(int count);
    }

    private BarPath() { }

    /**
     * The path for {@code selection}: its newest thing's path, the last name reading
     * {@link Words#several} when more than one is selected. With nothing selected (or a selection
     * no provider knows) one name: {@code place}, the page in front, or {@code fallback} without one.
     */
    @NonNull
    public static List<Segment> of(@NonNull ThingRegistry registry, @NonNull Selection selection,
                                   @Nullable String place, @NonNull String fallback,
                                   @NonNull Words words) {
        List<Thing> path = registry.path(selection.primary());
        if (path.isEmpty()) {
            Thing front = registry.find(place);
            return Collections.singletonList(new Segment(front == null ? null : front.id,
                front == null ? fallback : front.label, true));
        }
        ArrayList<Segment> segments = new ArrayList<>();
        for (int i = 0; i < path.size(); i++) {
            Thing thing = path.get(i);
            boolean last = i == path.size() - 1;
            String label = last && selection.size() > 1 ? words.several(selection.size()) : thing.label;
            segments.add(new Segment(thing.id, label, last));
        }
        return segments;
    }

    /** The path as one line, the names joined by {@code separator}: what a screen reader says. */
    @NonNull
    public static String spoken(@NonNull List<Segment> segments, @NonNull String separator) {
        StringBuilder text = new StringBuilder();
        for (Segment segment : segments) {
            if (text.length() > 0) text.append(separator);
            text.append(segment.label);
        }
        return text.toString();
    }
}
