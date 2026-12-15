package com.termux.app.launcher.items;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A place a carried {@link Payload} can be put down (spec section 4.2): the dock (Trmx's deck, or
 * v1's row through an adapter that takes apps only). It replaces {@code DockDrop}.
 *
 * <p>A drag hovers ({@link #hover}) while it moves and ends in
 * {@code drop(p, landing(p, x, y))}; a screen reader's move ends in {@code drop(p, landingAt(p))}.
 * There is no second way to place a thing. What a target takes at all is
 * {@link ItemTargets#takes}; the rest flies back.
 */
public interface ItemTarget {

    /** Which target this is, for the table of what it takes ({@link ItemTargets#takes}). */
    @NonNull ItemTargets.Kind kind();

    /** Whether this target takes {@code p} now: the table allows it, and it is shown, not edited. */
    boolean accepts(@NonNull Payload p);

    /**
     * {@code p} is carried at ({@code rawX}, {@code rawY}) on screen: true while the target is
     * under it and takes it (a gap opens, a single app may arm a merge on an icon, a rest at an
     * end turns the page); false elsewhere, with any gap closed.
     */
    boolean hover(@NonNull Payload p, float rawX, float rawY);

    /** The carry went elsewhere or ended: the gap closes and the ends stop turning pages. */
    void leave();

    /**
     * Settles a release of {@code p} at ({@code rawX}, {@code rawY}): where it lands, the icons
     * standing where it leaves them, for {@link #drop} next. Null when it does not land here, with
     * the gap closed.
     */
    @Nullable Landing landing(@NonNull Payload p, float rawX, float rawY);

    /** Where {@code p} lands sent without a finger (a screen reader's move); null when nowhere. */
    @Nullable Landing landingAt(@NonNull Payload p);

    /**
     * Puts {@code p} down at {@code landing} through the one writer. {@link Dropped#REFUSED} when
     * nothing went, and the target has said why.
     */
    @NonNull Dropped drop(@NonNull Payload p, @NonNull Landing landing);

    /** Where a drop lands on a target. */
    final class Landing {
        /** How it lands. */
        public enum Kind {
            /** At slot {@link #index}, the rest moving along. */
            INSERT,
            /** Onto the item at slot {@link #index}: a folder with it, or into its folder. */
            MERGE,
            /** After the last item. */
            APPEND,
            /** At the point ({@link #rawX}, {@link #rawY}), for a target that settles it itself. */
            POINT
        }

        @NonNull public final Kind kind;
        public final int index;
        public final float rawX;
        public final float rawY;

        private Landing(@NonNull Kind kind, int index, float rawX, float rawY) {
            this.kind = kind;
            this.index = index;
            this.rawX = rawX;
            this.rawY = rawY;
        }

        @NonNull public static Landing insert(int index) {
            return new Landing(Kind.INSERT, index, 0f, 0f);
        }

        @NonNull public static Landing merge(int index) {
            return new Landing(Kind.MERGE, index, 0f, 0f);
        }

        @NonNull public static Landing append() {
            return new Landing(Kind.APPEND, -1, 0f, 0f);
        }

        @NonNull public static Landing at(float rawX, float rawY) {
            return new Landing(Kind.POINT, -1, rawX, rawY);
        }

        @Override public boolean equals(Object o) {
            if (!(o instanceof Landing)) return false;
            Landing other = (Landing) o;
            return kind == other.kind && index == other.index
                && Float.compare(rawX, other.rawX) == 0 && Float.compare(rawY, other.rawY) == 0;
        }

        @Override public int hashCode() {
            int hash = kind.hashCode() * 31 + index;
            hash = hash * 31 + Float.floatToIntBits(rawX);
            return hash * 31 + Float.floatToIntBits(rawY);
        }

        @NonNull @Override public String toString() {
            return "Landing{" + kind + " " + index + "}";
        }
    }

    /** What a drop did. */
    final class Dropped {
        /** The target's side of undoing a drop: gives back what it took. */
        public interface TakeBack {
            /** Gives it back; false when it could not (moved since), with nothing changed. */
            boolean takeBack();
        }

        @NonNull public static final Dropped REFUSED = new Dropped(false,
            Collections.<Payload>emptyList(), null);

        public final boolean taken;
        /** Of a stack, the items the target took, in pick order (the rest fly back); else empty. */
        @NonNull public final List<Payload> took;
        /** The target's side of the drop's Undo; null when the source owns the Undo alone. */
        @Nullable public final TakeBack takeBack;

        private Dropped(boolean taken, @NonNull List<Payload> took, @Nullable TakeBack takeBack) {
            this.taken = taken;
            this.took = took;
            this.takeBack = takeBack;
        }

        @NonNull public static Dropped taken(@Nullable TakeBack takeBack) {
            return new Dropped(true, Collections.<Payload>emptyList(), takeBack);
        }

        @NonNull public static Dropped of(boolean taken) {
            return taken ? taken(null) : REFUSED;
        }

        /** A stack drop: the target took {@code took}; the rest fly back. */
        @NonNull public static Dropped took(@NonNull List<Payload> took,
                                            @Nullable TakeBack takeBack) {
            return took.isEmpty() ? REFUSED : new Dropped(true,
                Collections.unmodifiableList(new ArrayList<>(took)), takeBack);
        }
    }
}
