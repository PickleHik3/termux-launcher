package com.termux.app.look;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The setting ids of Trmx's look model, for the settings registry and terl.conf (ADR 0041):
 * {@code look} (the Look), {@code look.corners}, {@code look.tint}, {@code look.film_grain}, {@code
 * look.edge_width}, {@code look.custom.<property>}, {@code look.custom.tint} and, for a surface that accepts one, {@code look.<surface>.<property>} (an own value; {@code follow} clears it).
 */
public final class TrmxLookIds {

    private TrmxLookIds() { }

    public static final String LOOK = "look";
    public static final String CORNERS = "look.corners";
    public static final String TINT = "look.tint";
    /** Grain, one of Blur's stops, or following Blur. Not {@code look.grain}: an older file's held a percentage. */
    public static final String FILM_GRAIN = "look.film_grain";
    public static final String EDGE_WIDTH = "look.edge_width";
    /** Custom's Tint amount, in percent (#497). Not a {@link TrmxProperty}: no surface owns a Tint. */
    public static final String CUSTOM_TINT = "look.custom.tint";

    @NonNull
    public static String of(@NonNull TrmxSurface surface, @NonNull TrmxProperty property) {
        return "look." + surface.slug + "." + property.slug;
    }

    @NonNull
    public static String ofCustom(@NonNull TrmxProperty property) {
        return "look.custom." + property.slug;
    }

    /** The surface and property an own-value id names, or null for any other id. */
    @Nullable
    public static TrmxLookStore.OwnValue parseOwn(@NonNull String id) {
        String[] parts = id.split("\\.");
        if (parts.length != 3 || !parts[0].equals("look")) return null;
        TrmxSurface surface = TrmxSurface.ofSlug(parts[1]);
        TrmxProperty property = TrmxProperty.ofSlug(parts[2]);
        if (surface == null || property == null || !surface.acceptsOwn) return null;
        return new TrmxLookStore.OwnValue(surface, property, 0);
    }

    /** The property a Custom id names, or null. */
    @Nullable
    public static TrmxProperty parseCustom(@NonNull String id) {
        if (!id.startsWith("look.custom.")) return null;
        return TrmxProperty.ofSlug(id.substring("look.custom.".length()));
    }
}
