package com.termux.app.dock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;

/**
 * The <b>Drawer tile</b> (#97; once the Taskbar design's tile, spec "Taskbar"): a tile like the
 * apps', which opens the app drawer, held at the start, the middle or the end of the dock's apps
 * row, with any Dock design where the layout turns it on. The user moves it with a long-press and
 * a drag; where it lands is persisted per layout as one of {@link Position#value}.
 *
 * <p>The row holds the tile plus {@code apps} app tiles, in the user's own order and never
 * sorted: the tile only takes a slot, and the apps keep their order around it. Pure: the dock
 * asks which slot the tile takes and which app each other slot holds.</p>
 */
public final class DrawerTilePolicy {

    /** Where the tile stands in the row. */
    public enum Position {
        START("start"), MIDDLE("middle"), END("end");

        /** What is stored for it. */
        @NonNull public final String value;

        Position(@NonNull String value) {
            this.value = value;
        }
    }

    /** Where the tile stands until the user moves it. */
    @NonNull public static final Position DEFAULT = Position.START;

    private DrawerTilePolicy() {}

    /** The stored value read back; anything unknown, or nothing stored, is {@link #DEFAULT}. */
    @NonNull
    public static Position parse(@Nullable String stored) {
        if (stored == null) return DEFAULT;
        String value = stored.trim().toLowerCase(Locale.ROOT);
        for (Position position : Position.values()) {
            if (position.value.equals(value)) return position;
        }
        return DEFAULT;
    }

    // ------------------------------------------------------------------ Columns
    //
    // The tile is dragged to any column of the row now, like an app icon. A layout that never
    // moved it keeps one of the three anchors above, read as a column of the row it stands in
    // ({@link Place#columnIn}), so a first launch lays the row as it always did; a drop stores
    // the column itself.

    /**
     * Where a layout keeps its tile: one of the three anchors (a layout from before columns, or
     * never dragged), or a column of the row.
     */
    public static final class Place {
        /** The anchor, or null for a column. */
        @Nullable public final Position anchor;
        /** The column, or -1 for an anchor. */
        public final int column;

        private Place(@Nullable Position anchor, int column) {
            this.anchor = anchor;
            this.column = column;
        }

        @NonNull public static Place of(@NonNull Position anchor) {
            return new Place(anchor, -1);
        }

        @NonNull public static Place at(int column) {
            return new Place(null, Math.max(0, column));
        }

        @Override public boolean equals(Object o) {
            if (!(o instanceof Place)) return false;
            Place other = (Place) o;
            return anchor == other.anchor && column == other.column;
        }

        @Override public int hashCode() {
            return anchor != null ? anchor.hashCode() : 31 + column;
        }

        @NonNull @Override public String toString() {
            return persisted(this);
        }
    }

    /** Where the tile stands until the user moves it, as a {@link Place}. */
    @NonNull public static final Place DEFAULT_PLACE = Place.of(DEFAULT);

    /**
     * The stored value read back as a place: an anchor's value, or a column's decimal index;
     * anything else, or nothing stored, is {@link #DEFAULT_PLACE}.
     */
    @NonNull
    public static Place parsePlace(@Nullable String stored) {
        int column = storedColumn(stored);
        if (column >= 0) return Place.at(column);
        return Place.of(parse(stored));
    }

    /** The value to store for {@code place}. */
    @NonNull
    public static String persisted(@NonNull Place place) {
        return place.anchor != null ? place.anchor.value : Integer.toString(place.column);
    }

    /** Whether {@code stored} is a value {@link #parsePlace} reads (an anchor or a column). */
    public static boolean isPlaceValue(@Nullable String stored) {
        if (storedColumn(stored) >= 0) return true;
        if (stored == null) return false;
        String value = stored.trim().toLowerCase(Locale.ROOT);
        for (Position position : Position.values()) {
            if (position.value.equals(value)) return true;
        }
        return false;
    }

    private static int storedColumn(@Nullable String stored) {
        if (stored == null) return -1;
        String value = stored.trim();
        if (value.isEmpty() || value.length() > 4) return -1;
        for (int i = 0; i < value.length(); i++) {
            if (value.charAt(i) < '0' || value.charAt(i) > '9') return -1;
        }
        return Integer.parseInt(value);
    }

}
