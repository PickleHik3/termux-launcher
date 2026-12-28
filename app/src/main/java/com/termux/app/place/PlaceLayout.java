package com.termux.app.place;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;
import java.util.Objects;

/**
 * How one kind of page is laid out in one orientation, as the chrome reads it: the Style, the side
 * Home's letters stand on and the keyboard's type. {@link PlaceLayoutStore#layout} makes one.
 *
 * <p>Immutable and value-equal, so a caller can hold the last one it applied and compare.
 */
public final class PlaceLayout {

    /** A screen edge. Every element stands on one of them, or is put away. */
    public enum Edge {
        TOP, BOTTOM, LEFT, RIGHT;

        /** A column down one side of the screen rather than a row along the top or the bottom. */
        public boolean isOnSide() {
            return this == LEFT || this == RIGHT;
        }

        @NonNull
        public String storageValue() {
            return name().toLowerCase(Locale.ROOT);
        }

        @NonNull
        public static Edge parse(@Nullable String value, @NonNull Edge fallback) {
            if (value != null) {
                for (Edge edge : values()) {
                    if (edge.storageValue().equals(value)) return edge;
                }
            }
            return fallback;
        }
    }

    /**
     * The shape the on-screen keyboard takes on this place: the full-width row along the bottom it
     * has always been, or a narrower frame floating over the content. Not a keyboard
     * <em>layout</em>, which is how the keys are arranged. The split form of 1.x reads as Docked.
     */
    public enum KeyboardForm {
        /** Full width along the bottom edge. */
        DOCKED,
        /** A narrower frame the user can move, always over the content. */
        FLOATING;

        @NonNull
        public String storageValue() {
            return name().toLowerCase(Locale.ROOT);
        }

        /**
         * The type {@code delta} steps along the cycle — docked, floating, and round again.
         * A backward cycle key is the same call with {@code -1}.
         */
        @NonNull
        public KeyboardForm cycled(int delta) {
            KeyboardForm[] forms = values();
            int step = ((ordinal() + delta) % forms.length + forms.length) % forms.length;
            return forms[step];
        }

        @NonNull
        public static KeyboardForm parse(@Nullable String value, @NonNull KeyboardForm fallback) {
            if (value != null) {
                for (KeyboardForm form : values()) {
                    if (form.storageValue().equals(value)) return form;
                }
            }
            return fallback;
        }
    }

    @NonNull public final PlaceOrientation orientation;
    /** Whether it is a Home page's; every other page's otherwise. */
    public final boolean home;
    /** The Floating Style: each piece a rounded card with air around it. */
    public final boolean floating;
    /** The side Home's letters stand on, as a column or a pull tab; null when on none. */
    @Nullable public final Edge azEdge;
    /**
     * Whether they stand as a tab on the screen's edge that brings them out over the widgets while
     * it is held, taking no room.
     */
    public final boolean azTab;
    @NonNull public final KeyboardForm keyboardForm;
    /**
     * Whether the keyboard is part of the page: the palette's Keyboard on/off away from Home,
     * never on Home. Off, nothing but the user's own call raises it away from Home.
     */
    public final boolean keyboardShown;

    public PlaceLayout(@NonNull PlaceOrientation orientation, boolean home, boolean floating,
                       @Nullable Edge azEdge, boolean azTab,
                       @NonNull KeyboardForm keyboardForm, boolean keyboardShown) {
        this.orientation = orientation;
        this.home = home;
        this.floating = floating;
        this.azEdge = azEdge;
        this.azTab = azEdge != null && azTab;
        this.keyboardForm = keyboardForm;
        this.keyboardShown = keyboardShown;
    }

    /** Whether Home's letters stand as a column that takes its room from the page. */
    public boolean azColumnShown() {
        return azEdge != null && !azTab;
    }

    @Override
    public boolean equals(@Nullable Object other) {
        if (this == other) return true;
        if (!(other instanceof PlaceLayout)) return false;
        PlaceLayout that = (PlaceLayout) other;
        return orientation == that.orientation && home == that.home && floating == that.floating && azEdge == that.azEdge
            && azTab == that.azTab && keyboardForm == that.keyboardForm
            && keyboardShown == that.keyboardShown;
    }

    @Override
    public int hashCode() {
        return Objects.hash(orientation, home, floating, azEdge, azTab, keyboardForm, keyboardShown);
    }

    @NonNull
    @Override
    public String toString() {
        return "PlaceLayout{" + orientation + (home ? ", home" : ", page") + (floating ? ", floating" : ", docked")
            + ", az=" + azEdge + (azTab ? "(tab)" : "") + ", keyboard=" + keyboardForm
            + (keyboardShown ? "" : "(off)") + "}";
    }
}
