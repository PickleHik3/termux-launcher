package com.termux.app.look;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The surfaces of Trmx's look model. Only the control bar, the keyboard and panes may hold an
 * own value. The sheets (search, drawer, Workspace list, Overview, menus, notices) hold none: they
 * open from the Dock and stand beside it, so they wear the Dock's ({@link #valuesFrom}). The Home
 * widgets always wear the Look.
 */
public enum TrmxSurface {
    CONTROL_BAR("control-bar", true),
    KEYBOARD("keyboard", true),
    WINDOWS("windows", true),
    SHEETS("sheets", false),
    HOME_WIDGETS("home-widgets", false);

    /** The name in preference keys and setting ids. */
    @NonNull public final String slug;
    /** Whether this surface may hold its own Opacity and Blur. */
    public final boolean acceptsOwn;

    TrmxSurface(@NonNull String slug, boolean acceptsOwn) {
        this.slug = slug;
        this.acceptsOwn = acceptsOwn;
    }

    /**
     * The surface whose own Opacity and Blur this one wears where that holds them, else Global's:
     * itself, the Dock for the sheets, null for one that only ever wears the Look.
     */
    @Nullable
    public TrmxSurface valuesFrom() {
        if (this == SHEETS) return CONTROL_BAR;
        return acceptsOwn ? this : null;
    }

    @Nullable
    static TrmxSurface ofSlug(@NonNull String slug) {
        for (TrmxSurface surface : values()) if (surface.slug.equals(slug)) return surface;
        return null;
    }
}
