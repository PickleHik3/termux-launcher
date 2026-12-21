package com.termux.app.glass;

import androidx.annotation.NonNull;

import com.termux.app.window.WindowLayer;

/**
 * Where a glass sits in the Glass service: the window layer it draws in while its view stands in
 * none, and its place in the Live budget. A wearer says its seat ({@code Wearer#seat}); the service
 * knows seats, not looks.
 */
public enum GlassSeat {
    /** The Dock and the keyboard: base chrome, first in the budget. */
    CHROME(WindowLayer.CHROME, GlassEntry.PRIORITY_DOCK),
    /** The sheets, the drawer and edit mode: raised over everything, first in the budget. */
    SHEETS(WindowLayer.SHEETS, GlassEntry.PRIORITY_DOCK),
    /** A Float: over the tiles and widgets. */
    FLOAT(WindowLayer.PAGES, GlassEntry.PRIORITY_FLOAT),
    /** A tiled window. */
    TILE(WindowLayer.PAGES, GlassEntry.PRIORITY_TILE),
    /** A Home widget's card and the AI page's: last in the budget. */
    WIDGET(WindowLayer.PAGES, GlassEntry.PRIORITY_WIDGET);

    /** The layer it draws in while its view stands in no layer host. */
    @NonNull public final WindowLayer layer;
    /** Its place in the Live budget ({@code GlassEntry.PRIORITY_*}). */
    public final int priority;

    GlassSeat(@NonNull WindowLayer layer, int priority) {
        this.layer = layer;
        this.priority = priority;
    }
}
