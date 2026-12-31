package com.termux.app.wall;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * A managed wallpaper's canvas (ADR 0047): the home view, the screen-sized part Home page 1 shows
 * at rest, with reach around it on each side and, for a Layered photo, the margin its layers move
 * into. Pure and tested, beside {@link WallParallax}; nothing here knows about views or files.
 *
 * <p>Rectangles are {@code int[4]} or {@code float[4]} in {@link #LEFT}, {@link #TOP},
 * {@link #RIGHT}, {@link #BOTTOM} order. Picture rectangles are in the stored picture's pixels;
 * reach and margins are in screen pixels once the home view is scaled to the screen's height.
 *
 * <p>Which part of the canvas a place shows is {@link WallMap}'s.</p>
 */
public final class WallCanvas {

    /** The most reach to the right of the home view, in screens: the pages and windows after the first. */
    public static final float STANDARD_REACH_RIGHT = WallParallax.SPAN_FACTOR - 1f;
    /** The reach to the left, in screens: the Assistant's page, one column. */
    public static final float STANDARD_REACH_LEFT = WallMap.COLUMN_SCREENS;
    /**
     * The most reach below the home view, in screens: Home and four Workspaces under it ({@link WallMap#downPx}).
     * Home stands on the home view, so nothing above it is ever shown.
     */
    public static final float STANDARD_REACH_BELOW = 4 * WallMap.ROW_SCREENS;
    /**
     * The least reach to the right a photo that moves is given, in screens: two columns. With the room to the left
     * and below it says how large the picture stands ({@link #roomInto}); a wider picture has more.
     */
    public static final float ROOM_RIGHT = WallMap.STEPS_TO_EDGE * WallMap.COLUMN_SCREENS;
    /** The least reach below such a photo is given, in screens: two rows. */
    public static final float ROOM_BELOW = WallMap.STEPS_TO_EDGE * WallMap.ROW_SCREENS;
    /**
     * What such a photo keeps above its home view, in screens. No place shows it: it is as much as below, so that
     * Home stands on the middle of the picture, where its subject mostly is (the developer, 2026-12-31).
     */
    public static final float ROOM_ABOVE = ROOM_BELOW;

    public static final int LEFT = 0;
    public static final int TOP = 1;
    public static final int RIGHT = 2;
    public static final int BOTTOM = 3;

    private WallCanvas() {}

    /**
     * The margin a canvas keeps on each side beyond its reach, for a Layered photo's layers; as
     * shares of the screen's width (left, right) and height (top, bottom). A plain photo has none.
     */
    public interface MarginRule {
        /**
         * Writes the margins needed for a canvas with this much sideways reach (in screens) into
         * {@code out} in {@link #LEFT}..{@link #BOTTOM} order.
         */
        void marginsInto(float reachLeftScreens, float reachRightScreens, @NonNull float[] out);
    }

    // ---- Default framing ------------------------------------------------------------------------

    /**
     * The framing a picture opens on: the canvas (margins, reach, home view) as large as the
     * picture allows at the least zoom, written as the canvas's rectangle inside the picture
     * ({@code outCanvas}) and the home view's ({@code outHome}), both in picture pixels.
     *
     * <p>The canvas is {@code margin + reachLeft + 1 + reachRight + margin} screens wide and
     * {@code margin + 1 + reachBelow + margin} tall. A picture wide enough gets all of it at full height,
     * centred across; a narrower one keeps its full height and gives up sideways reach, both sides
     * alike; one too narrow for the home view and its margins is zoomed until they fit, centred
     * down, with no sideways reach. The reach below is always given: the zoom makes the room.
     * The picture is never stretched.</p>
     *
     * <p>{@code reachBelowScreens} is 0 for a video's centre cover, which opens on the fit it always had. What a
     * photo that moves needs at least beside its home view is {@link #roomInto}'s.</p>
     *
     * @param marginsFraction the margins as shares of the screen ({@link MarginRule}), or null
     */
    public static void defaultFraming(int pictureWidth, int pictureHeight, int screenWidth,
                                      int screenHeight, float reachLeftScreens,
                                      float reachRightScreens, float reachBelowScreens,
                                      @Nullable float[] marginsFraction,
                                      @NonNull int[] outCanvas, @NonNull int[] outHome) {
        double pw = Math.max(1, pictureWidth);
        double ph = Math.max(1, pictureHeight);
        double sw = Math.max(1, screenWidth);
        double sh = Math.max(1, screenHeight);
        double mL = margin(marginsFraction, LEFT);
        double mT = margin(marginsFraction, TOP);
        double mR = margin(marginsFraction, RIGHT);
        double mB = margin(marginsFraction, BOTTOM);
        double rL = Math.max(0f, reachLeftScreens);
        double rR = Math.max(0f, reachRightScreens);
        double rV = Math.max(0f, reachBelowScreens);
        // In screen pixels.
        double canvasHeight = (mT + 1 + rV + mB) * sh;
        double coreWidth = (mL + 1 + mR) * sw;
        double fullWidth = coreWidth + (rL + rR) * sw;
        double pictureAspect = pw / ph;
        double unit; // picture pixels per screen pixel
        double left;
        double top;
        double reachShare; // the share of the standard reach the picture gives
        if (pictureAspect >= fullWidth / canvasHeight) {
            unit = ph / canvasHeight;
            reachShare = 1;
            left = (pw - fullWidth * unit) / 2;
            top = 0;
        } else if (pictureAspect >= coreWidth / canvasHeight) {
            unit = ph / canvasHeight;
            double spare = pw / unit - coreWidth;
            reachShare = rL + rR <= 0 ? 0 : spare / ((rL + rR) * sw);
            left = 0;
            top = 0;
        } else {
            unit = pw / coreWidth;
            reachShare = 0;
            left = 0;
            top = (ph - canvasHeight * unit) / 2;
        }
        double givenLeft = rL * reachShare * sw;
        double givenRight = rR * reachShare * sw;
        double width = coreWidth + givenLeft + givenRight;
        outCanvas[LEFT] = clampRound(left, pictureWidth);
        outCanvas[TOP] = clampRound(top, pictureHeight);
        outCanvas[RIGHT] = clampRound(left + width * unit, pictureWidth);
        outCanvas[BOTTOM] = clampRound(top + canvasHeight * unit, pictureHeight);
        double homeLeft = left + (mL * sw + givenLeft) * unit;
        double homeTop = top + mT * sh * unit;
        outHome[LEFT] = clampRound(homeLeft, pictureWidth);
        outHome[TOP] = clampRound(homeTop, pictureHeight);
        outHome[RIGHT] = clampRound(homeLeft + sw * unit, pictureWidth);
        outHome[BOTTOM] = clampRound(homeTop + sh * unit, pictureHeight);
    }

    // ---- A framing's layout -----------------------------------------------------------------------

    /** What a framing gives on a screen: reach and margin per side, in screen pixels. Reused. */
    public static final class Layout {
        /** Reach on each side, {@link #LEFT}..{@link #BOTTOM}; sideways reach is what pans. */
        public final int[] reach = new int[4];
        /** The margin each side actually has, at most what the rule asked for. */
        public final int[] margin = new int[4];

        public void clear() {
            for (int i = 0; i < 4; i++) {
                reach[i] = 0;
                margin[i] = 0;
            }
        }
    }

    /**
     * The reach and margins a framing gives: the room around the home view on each side, scaled
     * to the screen, less the margin the rule asks for; sideways reach is held to the standard
     * ({@link #STANDARD_REACH_LEFT}, {@link #STANDARD_REACH_RIGHT}) and reach below to
     * {@link #STANDARD_REACH_BELOW}, and what is past it is room nobody uses. No reach above is
     * allowed: nothing stands above Home. The rule's margins depend on the reach, so they are asked
     * twice: once for a canvas with no reach, then for the reach that leaves. A side with less room
     * than its margin keeps what it has.
     *
     * @param home the home view in the picture's pixels
     * @param rule the layers' margins, or null for a plain photo
     */
    public static void layout(int pictureWidth, int pictureHeight, @NonNull int[] home,
                              int screenWidth, int screenHeight, @Nullable MarginRule rule,
                              @NonNull float[] scratch, @NonNull Layout out) {
        out.clear();
        int homeHeight = home[BOTTOM] - home[TOP];
        if (homeHeight <= 0 || home[RIGHT] <= home[LEFT] || screenWidth <= 0 || screenHeight <= 0) {
            return;
        }
        double toScreen = (double) screenHeight / homeHeight;
        double roomL = Math.max(0, home[LEFT]) * toScreen;
        double roomT = Math.max(0, home[TOP]) * toScreen;
        double roomR = Math.max(0, pictureWidth - home[RIGHT]) * toScreen;
        double roomB = Math.max(0, pictureHeight - home[BOTTOM]) * toScreen;
        double maxL = STANDARD_REACH_LEFT * screenWidth;
        double maxR = STANDARD_REACH_RIGHT * screenWidth;
        marginsPx(rule, 0f, 0f, screenWidth, screenHeight, scratch);
        double reachL = clamp(roomL - scratch[LEFT], 0, maxL);
        double reachR = clamp(roomR - scratch[RIGHT], 0, maxR);
        marginsPx(rule, (float) (reachL / screenWidth), (float) (reachR / screenWidth),
            screenWidth, screenHeight, scratch);
        reachL = clamp(roomL - scratch[LEFT], 0, maxL);
        reachR = clamp(roomR - scratch[RIGHT], 0, maxR);
        out.reach[LEFT] = (int) Math.round(reachL);
        out.reach[RIGHT] = (int) Math.round(reachR);
        out.margin[LEFT] = (int) Math.floor(Math.max(0, Math.min(scratch[LEFT], roomL - out.reach[LEFT])));
        out.margin[RIGHT] = (int) Math.floor(Math.max(0,
            Math.min(scratch[RIGHT], roomR - out.reach[RIGHT])));
        out.margin[TOP] = (int) Math.floor(Math.min(scratch[TOP], roomT));
        out.margin[BOTTOM] = (int) Math.floor(Math.min(scratch[BOTTOM], roomB));
        double maxV = STANDARD_REACH_BELOW * screenHeight;
        out.reach[TOP] = 0;
        out.reach[BOTTOM] = (int) Math.floor(clamp(roomB - out.margin[BOTTOM], 0, maxV));
    }

    private static void marginsPx(@Nullable MarginRule rule, float reachLeft, float reachRight,
                                  int screenWidth, int screenHeight, @NonNull float[] out) {
        if (rule == null) {
            out[LEFT] = out[TOP] = out[RIGHT] = out[BOTTOM] = 0f;
            return;
        }
        rule.marginsInto(reachLeft, reachRight, out);
        out[LEFT] = Math.max(0f, out[LEFT]) * screenWidth;
        out[RIGHT] = Math.max(0f, out[RIGHT]) * screenWidth;
        out[TOP] = Math.max(0f, out[TOP]) * screenHeight;
        out[BOTTOM] = Math.max(0f, out[BOTTOM]) * screenHeight;
    }

    /**
     * How far the wallpaper frame reaches past the screen on each side, in screen pixels: the reach and
     * the margins while the wallpaper moves, nothing while it does not (landscape, Parallax off: the
     * home view alone, layers at rest).
     */
    public static void frameExtentsInto(@NonNull Layout layout, boolean panning,
                                        @NonNull int[] out) {
        for (int side = LEFT; side <= BOTTOM; side++) {
            out[side] = panning ? layout.reach[side] + layout.margin[side] : 0;
        }
    }

    // ---- The room a photo that moves needs -----------------------------------------------------------

    /**
     * {@code home} with the room every place needs, written to {@code out}; returns whether it differs. The room
     * is a column to the left ({@link #STANDARD_REACH_LEFT}), two to the right ({@link #ROOM_RIGHT}) and two rows
     * below ({@link #ROOM_BELOW}), and what {@code rule} asks for around that, so a photo with layers keeps every
     * step whole. The home view shrinks, which shows the picture larger, only where the whole picture is too small
     * for the room, with as much above as below ({@link #ROOM_ABOVE}); its middle stays where it is as far as the
     * room lets it. One that has the room (within a pixel) is left as it is, whatever is above it. Pure; picture
     * pixels in and out.
     *
     * @param rule the layers' margins, or null for a plain photo
     */
    public static boolean roomInto(int pictureWidth, int pictureHeight, @NonNull int[] home,
                                   @Nullable MarginRule rule, @NonNull int[] out) {
        float[] margins = new float[4];
        if (rule != null) rule.marginsInto(STANDARD_REACH_LEFT, ROOM_RIGHT, margins);
        return fitInto(pictureWidth, pictureHeight, home, STANDARD_REACH_LEFT + margin(margins, LEFT),
            margin(margins, TOP), ROOM_RIGHT + margin(margins, RIGHT), ROOM_BELOW + margin(margins, BOTTOM),
            ROOM_ABOVE, out);
    }

    /**
     * {@code home} with the margins {@code rule} asks for around it and no other room, for a framing whose room is the
     * user's own: as {@link #roomInto}, and as little of it changes as the margins need. Without them the layers could
     * not follow a tilt.
     */
    public static boolean marginsInto(int pictureWidth, int pictureHeight, @NonNull int[] home,
                                      @NonNull MarginRule rule, @NonNull int[] out) {
        float width = Math.max(1, home[RIGHT] - home[LEFT]);
        float[] margins = new float[4];
        rule.marginsInto(Math.min(STANDARD_REACH_LEFT, home[LEFT] / width),
            Math.min(STANDARD_REACH_RIGHT, (pictureWidth - home[RIGHT]) / width), margins);
        return fitInto(pictureWidth, pictureHeight, home, margin(margins, LEFT), margin(margins, TOP),
            margin(margins, RIGHT), margin(margins, BOTTOM), 0, out);
    }

    /**
     * {@code home} moved, and shrunk only where the picture is too small, until each side has what it needs, in home
     * views; {@code above} is what a home view that has to shrink wants over it besides. False where nothing changes.
     */
    private static boolean fitInto(int pictureWidth, int pictureHeight, @NonNull int[] home, double needLeft,
                                   double needTop, double needRight, double needBelow, double above,
                                   @NonNull int[] out) {
        System.arraycopy(home, 0, out, 0, 4);
        int width = home[RIGHT] - home[LEFT];
        int height = home[BOTTOM] - home[TOP];
        if (width <= 0 || height <= 0 || pictureWidth <= 0 || pictureHeight <= 0) return false;
        if (home[LEFT] >= needLeft * width - 1 && home[TOP] >= needTop * height - 1
            && pictureWidth - home[RIGHT] >= needRight * width - 1
            && pictureHeight - home[BOTTOM] >= needBelow * height - 1) {
            return false;
        }
        double share = Math.min(1, Math.min(pictureWidth / ((needLeft + 1 + needRight) * width),
            pictureHeight / ((above + needTop + 1 + needBelow) * height)));
        int fittedWidth = (int) Math.floor(width * share);
        int fittedHeight = (int) Math.floor(height * share);
        if (fittedWidth <= 0 || fittedHeight <= 0) return false;
        double left = clamp((home[LEFT] + home[RIGHT] - fittedWidth) / 2.0, needLeft * fittedWidth,
            pictureWidth - (1 + needRight) * fittedWidth);
        double top = clamp((home[TOP] + home[BOTTOM] - fittedHeight) / 2.0, needTop * fittedHeight,
            pictureHeight - (1 + needBelow) * fittedHeight);
        out[LEFT] = clampRound(left, pictureWidth - fittedWidth);
        out[TOP] = clampRound(top, pictureHeight - fittedHeight);
        out[RIGHT] = out[LEFT] + fittedWidth;
        out[BOTTOM] = out[TOP] + fittedHeight;
        return !java.util.Arrays.equals(home, out);
    }

    /**
     * The home view a wallpaper with no record has shown on its row's first page: the left
     * screen of its legacy frame ({@link #legacyFrameSourceInto} over the legacy span), in picture
     * pixels.
     */
    public static void legacyHomeInto(int pictureWidth, int pictureHeight, int screenWidth,
                                      int screenHeight, @NonNull float[] scratch,
                                      @NonNull int[] out) {
        int sw = Math.max(1, screenWidth);
        int sh = Math.max(1, screenHeight);
        int span = Math.max(sw, WallParallax.spanPx(pictureWidth, pictureHeight, sw, sh));
        legacyFrameSourceInto(pictureWidth, pictureHeight, span, sh, scratch);
        float height = scratch[BOTTOM] - scratch[TOP];
        out[LEFT] = clampRound(scratch[LEFT], pictureWidth);
        out[TOP] = clampRound(scratch[TOP], pictureHeight);
        out[RIGHT] = clampRound(scratch[LEFT] + (double) height * sw / sh, pictureWidth);
        out[BOTTOM] = clampRound(scratch[BOTTOM], pictureHeight);
    }

    /**
     * The part of the picture the wallpaper frame is cut from, in picture pixels: the home view
     * grown by {@code extents} ({@link #frameExtentsInto}) at the home view's scale.
     */
    public static void frameSourceInto(@NonNull int[] home, int screenHeight,
                                       @NonNull int[] extents, @NonNull float[] out) {
        float toPicture = (float) (home[BOTTOM] - home[TOP]) / Math.max(1, screenHeight);
        out[LEFT] = home[LEFT] - extents[LEFT] * toPicture;
        out[TOP] = home[TOP] - extents[TOP] * toPicture;
        out[RIGHT] = home[RIGHT] + extents[RIGHT] * toPicture;
        out[BOTTOM] = home[BOTTOM] + extents[BOTTOM] * toPicture;
    }

    /**
     * The part of a wallpaper with no record its frame shows: the whole picture cover-scaled into
     * a frame {@code frameWidth} x {@code frameHeight} and centred, as it has always been drawn.
     */
    public static void legacyFrameSourceInto(int pictureWidth, int pictureHeight, int frameWidth,
                                             int frameHeight, @NonNull float[] out) {
        float pw = Math.max(1, pictureWidth);
        float ph = Math.max(1, pictureHeight);
        float scale = Math.max(Math.max(1, frameWidth) / pw, Math.max(1, frameHeight) / ph);
        float width = Math.max(1, frameWidth) / scale;
        float height = Math.max(1, frameHeight) / scale;
        out[LEFT] = (pw - width) / 2f;
        out[TOP] = (ph - height) / 2f;
        out[RIGHT] = out[LEFT] + width;
        out[BOTTOM] = out[TOP] + height;
    }

    // ---- The part the system gets ------------------------------------------------------------------

    /**
     * The part of the picture handed to the system for the home and lock screens: the home view
     * when the wallpaper has one ({@code home} not null), so unlocking does not shift the picture.
     * A wallpaper with no record keeps what it always got: the screen-sized centre, full height,
     * or the whole picture when it is not wider than the screen.
     */
    public static void systemPartInto(int pictureWidth, int pictureHeight, @Nullable int[] home,
                                      int portraitWidth, int portraitHeight, @NonNull int[] out) {
        if (home != null) {
            System.arraycopy(home, 0, out, 0, 4);
            return;
        }
        out[LEFT] = 0;
        out[TOP] = 0;
        out[RIGHT] = pictureWidth;
        out[BOTTOM] = pictureHeight;
        if (portraitWidth <= 0 || portraitHeight <= 0) return;
        int centreWidth = Math.round((float) pictureHeight * portraitWidth / portraitHeight);
        if (centreWidth <= 0 || centreWidth >= pictureWidth) return;
        int left = (pictureWidth - centreWidth) / 2;
        out[LEFT] = left;
        out[RIGHT] = left + centreWidth;
    }

    // ---- The pan --------------------------------------------------------------------------------

    /**
     * The sideways spare a wallpaper with no record pans over, from its stored size: today's rule
     * ({@link WallParallax#spanPx}), kept here so both rules have one home.
     */
    public static int legacySparePx(int pictureWidth, int pictureHeight, int screenWidth,
                                    int screenHeight) {
        return Math.max(0, WallParallax.spanPx(pictureWidth, pictureHeight, screenWidth,
            screenHeight) - Math.max(1, screenWidth));
    }

    private static double margin(@Nullable float[] fractions, int side) {
        return fractions == null ? 0 : Math.max(0f, fractions[side]);
    }

    private static double clamp(double value, double low, double high) {
        return Math.max(low, Math.min(high, value));
    }

    private static int clampRound(double value, int high) {
        return (int) Math.max(0, Math.min(high, Math.round(value)));
    }
}
