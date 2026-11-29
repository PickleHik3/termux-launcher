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
 * <p>Two pan rules live here, chosen by whether the wallpaper has a home view record. Without one
 * the wallpaper keeps the rule it always had ({@link WallParallax#offsetPx}: the whole spare is
 * spread over the row from its first page), so no wallpaper stored before the record existed
 * moves. With one the pan is anchored ({@link #anchoredPanPx}): Home page 1 rests on the home
 * view whatever sits to its left, the pages to its right spread the right reach and the pages to
 * its left the left reach.</p>
 */
public final class WallCanvas {

    /** The standard reach to the right of the home view, in screens: what SPAN_FACTOR implied. */
    public static final float STANDARD_REACH_RIGHT = WallParallax.SPAN_FACTOR - 1f;
    /**
     * The standard reach to the left, in screens, framed only when a page (the AI page) sits left
     * of Home page 1 at the time of framing.
     */
    public static final float STANDARD_REACH_LEFT = 0.25f;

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
     * {@code margin + 1 + margin} tall. A picture wide enough gets all of it at full height,
     * centred across; a narrower one keeps its full height and gives up reach, both sides alike;
     * one too narrow for the home view and its margins is zoomed until they fit, centred down, with
     * no reach. The picture is never stretched.</p>
     *
     * @param marginsFraction the margins as shares of the screen ({@link MarginRule}), or null
     */
    public static void defaultFraming(int pictureWidth, int pictureHeight, int screenWidth,
                                      int screenHeight, float reachLeftScreens,
                                      float reachRightScreens, @Nullable float[] marginsFraction,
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
        // In screen pixels.
        double canvasHeight = (mT + 1 + mB) * sh;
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
     * ({@link #STANDARD_REACH_LEFT}, {@link #STANDARD_REACH_RIGHT}), and what is past it is room
     * nobody uses. The rule's margins depend on the reach, so they are asked twice: once for a
     * canvas with no reach, then for the reach that leaves. A side with less room than its margin
     * keeps what it has.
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
        out.reach[TOP] = (int) Math.floor(Math.max(0, roomT - out.margin[TOP]));
        out.reach[BOTTOM] = (int) Math.floor(Math.max(0, roomB - out.margin[BOTTOM]));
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
     * How far the wallpaper frame reaches past the screen on each side, in screen pixels: the
     * sideways reach and the margins while the wallpaper pans, nothing while it does not (landscape,
     * parallax off: the home view alone, layers at rest).
     */
    public static void frameExtentsInto(@NonNull Layout layout, boolean panning,
                                        @NonNull int[] out) {
        if (!panning) {
            out[LEFT] = out[TOP] = out[RIGHT] = out[BOTTOM] = 0;
            return;
        }
        out[LEFT] = layout.reach[LEFT] + layout.margin[LEFT];
        out[TOP] = layout.margin[TOP];
        out[RIGHT] = layout.reach[RIGHT] + layout.margin[RIGHT];
        out[BOTTOM] = layout.margin[BOTTOM];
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

    /**
     * The wallpaper's pan for a row position, the one entry both rules go through: anchored on
     * Home page 1 for a wallpaper with a record, the old spread from the row's first page for one
     * without ({@code rightPx} is then the legacy spare and {@code leftPx} is ignored).
     */
    public static float panPx(boolean anchored, float rowPosition, int rowCount, int anchorIndex,
                              int leftPx, int rightPx) {
        if (!anchored) return WallParallax.offsetPx(rowPosition, rowCount, rightPx);
        return anchoredPanPx(rowPosition, rowCount, anchorIndex, leftPx, rightPx);
    }

    /**
     * The anchored pan: zero with Home page 1 ({@code anchorIndex}) at rest, so it always shows
     * the home view; the pages to its right spread {@code rightPx} evenly (the last rests at the
     * reach's end), the pages to its left spread {@code leftPx} (the first rests at its end) as a
     * negative pan. Continuous in the row's live position; a side with no reach or no pages does
     * not move. Past either end the picture holds.
     */
    public static float anchoredPanPx(float rowPosition, int rowCount, int anchorIndex, int leftPx,
                                      int rightPx) {
        int last = Math.max(1, rowCount) - 1;
        if (last <= 0 || Float.isNaN(rowPosition)) return 0f;
        int anchor = Math.max(0, Math.min(last, anchorIndex));
        float position = Math.max(0f, Math.min(last, rowPosition));
        if (position >= anchor) {
            if (rightPx <= 0 || anchor >= last) return 0f;
            return (position - anchor) / (last - anchor) * rightPx;
        }
        if (leftPx <= 0 || anchor <= 0) return 0f;
        return -(anchor - position) / anchor * leftPx;
    }

    /**
     * The pan while a hold settles ({@link WallParallax#settlingOffsetPx}), held inside the reach
     * on both sides; with no left reach it is the old rule exactly.
     */
    public static float settlingPanPx(float livePx, float gapPx, float remaining, int leftPx,
                                      int rightPx) {
        if (leftPx <= 0) return WallParallax.settlingOffsetPx(livePx, gapPx, remaining, rightPx);
        float left = Math.max(0f, Math.min(1f, remaining));
        return Math.max(-leftPx, Math.min(Math.max(0, rightPx), livePx + gapPx * left));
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
