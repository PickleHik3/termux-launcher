package com.termux.app.look;

import androidx.annotation.NonNull;

/**
 * Where a glass is worn, for deciding what it wears (ADR 0063): ask the look store
 * ({@link TrmxLookStore#wear}) and take the whole answer. A wearer is finer than a
 * {@link TrmxSurface}: a Float and a tiled window both read the Windows surface's values, but the
 * Float stands over the content and so wears raised glass.
 */
public enum Wearer {
    /** A window tiled on a Workspace, the bare window and Display and Linux windows: the content. */
    TILED_WINDOW(TrmxSurface.WINDOWS, TrmxGlass.Stand.BESIDE, Floors.AS_LOOK),
    /** A Float, a Workspace's or Home's: the windows' glass, raised over the tiles and widgets. */
    FLOAT(TrmxSurface.WINDOWS, TrmxGlass.Stand.OVER, Floors.AS_LOOK),
    /** A Home widget's card and the AI page's: the content. */
    HOME_WIDGET(TrmxSurface.HOME_WIDGETS, TrmxGlass.Stand.BESIDE, Floors.AS_LOOK),
    /**
     * The Dock and what wears its glass: the top bar, the strip behind Android's status bar, a
     * keyboard joined into the Docked style's one sheet. Base chrome.
     */
    DOCK(TrmxSurface.CONTROL_BAR, TrmxGlass.Stand.BESIDE, Floors.AS_LOOK),
    /** The in-app keyboard while Docked: base chrome. */
    DOCKED_KEYBOARD(TrmxSurface.KEYBOARD, TrmxGlass.Stand.BESIDE, Floors.AS_LOOK),
    /** The in-app keyboard while a Floating card: raised over the windows. */
    FLOATING_KEYBOARD(TrmxSurface.KEYBOARD, TrmxGlass.Stand.OVER, Floors.AS_LOOK),
    /**
     * Sheets, menus, popups, cards, the command palette, the Marks title capsule: raised glass
     * at the sheets' floor as far as the worn Look lets it lift.
     */
    SHEET(TrmxSurface.SHEETS, TrmxGlass.Stand.OVER, Floors.AS_LOOK),
    /**
     * The app drawer: a sheet carrying text over busy content, floored in Blur as well as Opacity
     * as far as the worn Look lets it, and standing on the stored wallpaper frame, never Live.
     */
    DRAWER(TrmxSurface.SHEETS, TrmxGlass.Stand.OVER, Floors.FLOORED),
    /** Edit mode's own glass: the drawer's floors worn whole in every Look, on the stored frame. */
    EDIT_MODE(TrmxSurface.SHEETS, TrmxGlass.Stand.OVER, Floors.WHOLE);

    /** How far a wearer's floors lift. */
    enum Floors {
        /** The surface's Opacity floor, as far as the worn Look lets it ({@link TrmxLookStore#floorShare}). */
        AS_LOOK,
        /** The sheets' Opacity floor and the floor Blur, as far as the worn Look lets them. */
        FLOORED,
        /** The sheets' Opacity floor and the floor Blur, whole whatever the Look or switch. */
        WHOLE
    }

    /** The surface whose own values, else Global's, this wearer reads. */
    @NonNull public final TrmxSurface surface;
    /** Its tier: beside the content (the content and base chrome) or over it (raised). */
    @NonNull public final TrmxGlass.Stand stand;
    @NonNull final Floors floors;

    Wearer(@NonNull TrmxSurface surface, @NonNull TrmxGlass.Stand stand, @NonNull Floors floors) {
        this.surface = surface;
        this.stand = stand;
        this.floors = floors;
    }

    /** Where its glass sits in the Glass service: its fallback layer and its place in the Live budget. */
    @NonNull
    public com.termux.app.glass.GlassSeat seat() {
        switch (this) {
            case FLOAT:
                return com.termux.app.glass.GlassSeat.FLOAT;
            case TILED_WINDOW:
                return com.termux.app.glass.GlassSeat.TILE;
            case HOME_WIDGET:
                return com.termux.app.glass.GlassSeat.WIDGET;
            default:
                return surface == TrmxSurface.SHEETS ? com.termux.app.glass.GlassSeat.SHEETS
                    : com.termux.app.glass.GlassSeat.CHROME;
        }
    }

    /** Whether it stands on the stored wallpaper frame, never a Live picture: the floored sheets. */
    public boolean standsOnFrame() {
        return floors != Floors.AS_LOOK;
    }
}
