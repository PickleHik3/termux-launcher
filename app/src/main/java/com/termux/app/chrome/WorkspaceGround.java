package com.termux.app.chrome;

import androidx.annotation.NonNull;

/**
 * The Workspaces' ground: the Wallpaper tint, black over the wallpaper behind a Workspace's panes
 * so a terminal reads over any wallpaper, and never over Home's (the developer, 2026-12-12). It
 * darkens the wallpaper only: no glass draws it ({@link GroundStripView#drawUnder} leaves it out),
 * so the panes' own glass and tint stay what the Windows look says.
 *
 * <p>It moves as the stack does. Inside the Workspaces' view the tint stands where the Workspace
 * stands, its soft seam on the Workspace's leading edge ({@link GroundBands}, as two wall pages'
 * grounds meet), so Home keeps its full brightness while it is in sight. Where no Workspace ever
 * stands (behind the Dock and the bars) it fades in with the same share. Pure:
 * {@link GroundStripView} draws what it says.
 */
public final class WorkspaceGround {

    private WorkspaceGround() {}

    /**
     * How far the stack at {@code position} stands from Home toward Workspace 1: 0 on Home (and
     * the AI page beside it), 1 on any Workspace.
     */
    public static float share(float position) {
        if (!(position > 0f)) return 0f;
        return Math.min(1f, position);
    }

    /** The tint where no Workspace stands, at {@code share} of its strength. */
    public static int outside(int color, float share) {
        return GlassGround.faded(color, Math.round(Math.max(0f, Math.min(1f, share)) * 255f));
    }

    /**
     * Fills {@code into} with the tint along the stack's axis across the Workspaces' view, {@code
     * extentPx} long from its start: clear on Home's side, {@code color} on the Workspace's, the
     * seam {@code featherPx} wide on the Workspace's leading edge, which stands at {@code (1 -
     * share) * extentPx}. At rest it is one band. Allocates nothing.
     *
     * @param grounds a two-slot scratch array the bands are cut from
     */
    public static void bands(@NonNull GroundBands into, @NonNull int[] grounds, int color, float share,
                             float extentPx, float featherPx) {
        grounds[0] = 0;
        grounds[1] = color;
        into.set(grounds, 2, 0, extentPx, -share * extentPx, featherPx);
    }

    /** {@code top} laid over {@code under}, both ARGB: what the ink stands on where both are drawn. */
    public static int over(int top, int under) {
        int ta = top >>> 24;
        if (ta == 0) return under;
        if (ta == 255) return top;
        int ua = under >>> 24;
        float t = ta / 255f;
        float u = ua / 255f * (1f - t);
        float a = t + u;
        if (a <= 0f) return 0;
        int r = Math.round((((top >> 16) & 0xFF) * t + ((under >> 16) & 0xFF) * u) / a);
        int g = Math.round((((top >> 8) & 0xFF) * t + ((under >> 8) & 0xFF) * u) / a);
        int b = Math.round(((top & 0xFF) * t + (under & 0xFF) * u) / a);
        return (Math.round(a * 255f) << 24) | (r << 16) | (g << 8) | b;
    }
}
