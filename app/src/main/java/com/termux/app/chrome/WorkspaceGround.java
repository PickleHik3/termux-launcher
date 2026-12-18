package com.termux.app.chrome;

import android.graphics.Path;

import androidx.annotation.NonNull;

/**
 * The Workspaces' ground: the Wallpaper tint, black over the wallpaper around and between a
 * Workspace's windows, and never over Home's (the developer, 2026-12-12); Home has a tint of its
 * own, its pages' ground, which the stack's bands carry on Home's side of the edge once the stack
 * moves ({@link #pageAlpha}). A window is a hole in
 * it, so a pane shows the wallpaper as its own Opacity and Blur say, whatever the tint (what is
 * behind terminal text is the panes' Opacity's to decide). Base chrome in the Floating style (the
 * Dock, the top bar, the fold pills, the keyboard) is a hole in it too, so it matches the panes
 * beside it and its darkness is its own Opacity ({@link #chromeAlpha}); Docked, the joined frame is
 * the margin and keeps it (the developer, 2026-12-17). Raised glass (sheets, menus, Floats) shows
 * it through its glass as it shows the ground beneath it ({@link GroundStripView#drawUnder}), Live
 * or stored alike, and its ink reads it, whole, windows included: over a window it darkens evenly,
 * as its Live blur of the page reads, rather than showing the window as a sharp lighter shape.
 *
 * <p>It moves as the stack does. Inside the Workspaces' view the tint stands where the Workspace
 * stands, its soft seam on the Workspace's leading edge ({@link GroundBands}, as two wall pages'
 * grounds meet), and Home's own tint stands where Home does, so each keeps its own brightness
 * while it is in sight. Where no Workspace ever stands (behind the Dock and the bars) Home's turns
 * into the Workspace's with the same share. Pure:
 * {@link GroundStripView} draws what it says.
 */
public final class WorkspaceGround {

    /** Values per hole: left, top, right, bottom, corner radius, in screen px. */
    public static final int HOLE_STRIDE = 5;

    private WorkspaceGround() {}

    /** Whether the screen point ({@code x}, {@code y}) stands in hole {@code index} of {@code holes}. */
    public static boolean inHole(@NonNull float[] holes, int index, float x, float y) {
        int at = index * HOLE_STRIDE;
        float left = holes[at];
        float top = holes[at + 1];
        float right = holes[at + 2];
        float bottom = holes[at + 3];
        if (x < left || x >= right || y < top || y >= bottom) return false;
        float r = Math.min(holes[at + 4], Math.min(right - left, bottom - top) / 2f);
        if (r <= 0f) return true;
        // Only the corners' squares need the circle.
        float cx = x < left + r ? left + r : x > right - r ? right - r : x;
        float cy = y < top + r ? top + r : y > bottom - r ? bottom - r : y;
        float dx = x - cx;
        float dy = y - cy;
        return dx * dx + dy * dy <= r * r;
    }

    /**
     * Fills {@code into} with the rect {@code left..bottom} less the first {@code count} of
     * {@code holes}, overlapping windows (a float over a tile) cut out as one. {@code cover} and
     * {@code cut} are scratch paths; nothing else is allocated on the Java side.
     */
    public static void cutOut(@NonNull Path into, @NonNull Path cover, @NonNull Path cut, float left,
                              float top, float right, float bottom, @NonNull float[] holes, int count) {
        cover.rewind();
        cover.addRect(left, top, right, bottom, Path.Direction.CW);
        cut.rewind();
        cut.setFillType(Path.FillType.WINDING);
        for (int i = 0; i < count; i++) {
            int at = i * HOLE_STRIDE;
            float r = Math.min(holes[at + 4], Math.min(holes[at + 2] - holes[at], holes[at + 3] - holes[at + 1]) / 2f);
            cut.addRoundRect(holes[at], holes[at + 1], holes[at + 2], holes[at + 3], r, r,
                Path.Direction.CW);
        }
        if (!into.op(cover, cut, Path.Op.DIFFERENCE)) into.set(cover);
    }

    /** Fills {@code into} with holes {@code from} to {@code to} of {@code holes}, as one shape. */
    public static void outlines(@NonNull Path into, @NonNull float[] holes, int from, int to) {
        into.rewind();
        into.setFillType(Path.FillType.WINDING);
        for (int i = from; i < to; i++) {
            int at = i * HOLE_STRIDE;
            float r = Math.min(holes[at + 4], Math.min(holes[at + 2] - holes[at], holes[at + 3] - holes[at + 1]) / 2f);
            into.addRoundRect(holes[at], holes[at + 1], holes[at + 2], holes[at + 3], r, r,
                Path.Direction.CW);
        }
    }

    /**
     * How far the stack at {@code position} stands from Home toward Workspace 1: 0 on Home (and
     * the AI page beside it), 1 on any Workspace.
     */
    public static float share(float position) {
        if (!(position > 0f)) return 0f;
        return Math.min(1f, position);
    }

    /**
     * How much of the wall pages' own ground (Home's Wallpaper tint) the strip paints as pages
     * with the stack at {@code share}: all of it on Home, none once the stack moves. From then on
     * the stack's bands carry Home's tint on Home's side of the edge ({@link #bands}), so it moves
     * with Home and never lies under a Workspace's, whose windows stay holes down to the wallpaper.
     */
    public static int pageAlpha(float share) {
        return share > 0f ? 0 : 255;
    }

    /**
     * The alpha (0..255) base chrome's glass lays the Workspaces' tint at with the stack at {@code
     * share}, in the Floating style: whole on Home, where the tint is Home's own and the whole page
     * wears it, falling to none on a Workspace, where the chrome is a hole in the tint as the
     * windows are, so a swipe lands on what the chrome shows at rest.
     */
    public static int chromeAlpha(float share) {
        float s = Math.max(0f, Math.min(1f, share));
        return Math.round(255f * (1f - s));
    }

    /**
     * The tint where no Workspace stands with the stack at {@code share}: Home's {@code home}
     * turning into the Workspace's {@code color}, as the seam blends them.
     */
    public static int outside(int home, int color, float share) {
        return GroundBands.lerp(home, color, Math.max(0f, Math.min(1f, share)));
    }

    /**
     * Fills {@code into} with the tint along the stack's axis across the Workspaces' view, {@code
     * extentPx} long from its start: Home's own {@code home} on Home's side, {@code color} on the
     * Workspace's, the seam {@code featherPx} wide on the Workspace's leading edge, which stands at
     * {@code (1 - share) * extentPx}. At rest it is one band. Allocates nothing.
     *
     * @param grounds a two-slot scratch array the bands are cut from
     */
    public static void bands(@NonNull GroundBands into, @NonNull int[] grounds, int home, int color,
                             float share, float extentPx, float featherPx) {
        grounds[0] = home;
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
