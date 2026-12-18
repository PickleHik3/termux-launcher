package com.termux.app.dock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.chrome.GlassRefraction;

/**
 * What the dock's slab asks of the glass: where its page dashes stand and which of the glass's
 * dock-surface features it wears. One value, so the geometry ({@link DockLayoutPolicy}), the glass
 * program ({@link GlassRefraction.Program#setDockSurface}) and the shelf under the slab each read
 * the part that is theirs.
 *
 * <p>{@link #PLAIN} is the dock exactly as it was, which a layout pass that names no surface
 * keeps. {@link #GLASS_TRAY} is the one design (project-docs/active/home-dock-styles-2026-10-20.md,
 * ADR 0057): one slab, equal air above and below the icons, the dashes floating just above the
 * slab. Every page's dock, Home's and the Terminal's alike, wears it.</p>
 *
 * <p>The Search field is no spec: it is a toggle the layout holds (#96), and the slab carries it
 * under the apps row. Nor is the Drawer tile (#97): the layout's toggle puts it in one of the apps
 * row's slots ({@link DrawerTilePolicy}), so the slab draws it as one more icon.</p>
 */
public final class DockSurfaceSpec {

    /**
     * The dock as it always was: dashes in the row's own air, the narrow rim, no shelf. What a
     * layout pass that names no surface gets; no Dock design draws it.
     */
    @NonNull public static final DockSurfaceSpec PLAIN =
        new DockSurfaceSpec("plain", false, 0f, 0f, false);

    /**
     * Home's Glass tray. Its glass numbers are the program's own constants, so the spec says only
     * that they are on.
     */
    @NonNull public static final DockSurfaceSpec GLASS_TRAY =
        new DockSurfaceSpec("glass_tray", true, GlassRefraction.SOFT_RIM_DP, 1f, true);

    /** A name for logs and tests. */
    @NonNull public final String name;
    /**
     * The page dashes stand above the slab with a small gap rather than in its top air, and the
     * air above the icons equals the air below them. Only where the dashes would stand over the
     * icons anyway: the apps row lying on the dock as the band next to the canvas.
     */
    public final boolean dashesAboveSlab;
    /** The soft rim band's width, dp; 0 keeps the narrow ring. */
    public final float softRimDp;
    /** How much of the lower shelf the slab wears, 0..1: the thicker lower edge and its lip. */
    public final float shelf;
    /** A soft contact shadow and a faint glow of light on the wallpaper under a floating slab. */
    public final boolean contactShadow;
    private DockSurfaceSpec(@NonNull String name, boolean dashesAboveSlab, float softRimDp,
                            float shelf, boolean contactShadow) {
        this.name = name;
        this.dashesAboveSlab = dashesAboveSlab;
        this.softRimDp = softRimDp;
        this.shelf = shelf;
        this.contactShadow = contactShadow;
    }

    /** The spec every dock draws with: the Glass tray's. */
    @NonNull
    public static DockSurfaceSpec forStyle(@Nullable DockStyle style) {
        return GLASS_TRAY;
    }

    /** Whether the glass program has anything of this spec's to draw. */
    public boolean wearsGlassFeatures() {
        return softRimDp > 0f || shelf > 0f;
    }

    @NonNull
    @Override
    public String toString() {
        return "DockSurfaceSpec{" + name + "}";
    }
}
