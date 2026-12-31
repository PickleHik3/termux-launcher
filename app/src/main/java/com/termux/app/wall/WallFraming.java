package com.termux.app.wall;

import androidx.annotation.NonNull;

/**
 * The framing step's state and geometry (ADR 0047): where the home view sits in a photo while the
 * user moves and zooms the photo under the dotted overlay, the reach that framing gives on each
 * side, where the overlay's cell and lines fall in a view, and the picture and home view record
 * that Apply stores. Pure and tested beside {@link WallCanvas}; the framing view only applies the
 * answers.
 *
 * <p>The framing is held as the home view's top-left corner in the photo's pixels and its scale,
 * {@code unit}, in photo pixels per screen pixel; the home view is always {@code screenWidth x
 * screenHeight} screen pixels, so its aspect is the screen's. Every change is clamped so the home
 * view stays inside the photo: no part of it is ever empty.</p>
 *
 * <p>The caller says how much reach there is at most to each side, in screens: {@link WallCanvas#STANDARD_REACH_LEFT}
 * and {@link WallCanvas#STANDARD_REACH_RIGHT}. The reach a framing gives is what the photo offers beyond the home view
 * up to that, so it shortens as the photo runs out.</p>
 *
 * <p>A photo framing holds the room every place needs ({@link WallCanvas#roomInto}): the least zoom and the drag leave
 * that much of the photo beside and below the home view, so what is framed is what Home shows. A video's centre cover
 * does not hold it (it opens on the fit it always had) and gives what a move leaves, and with Parallax off nothing
 * needs it.</p>
 */
public final class WallFraming {

    /** How far in the user may zoom, from the least zoom (the home view as large as the photo allows). */
    public static final float MAX_ZOOM = 5f;

    private int mPhotoWidth = 1;
    private int mPhotoHeight = 1;
    private int mScreenWidth = 1;
    private int mScreenHeight = 1;
    private float mStandardLeft;
    private float mStandardRight;
    /** Whether the drag and the least zoom keep the room every place needs in the photo. */
    private boolean mHoldsRoom = true;
    /** Whether the wallpaper moves with the places at all: Parallax. */
    private boolean mMoves = true;
    private float mHomeLeft;
    private float mHomeTop;
    private float mUnit = 1f;
    private final int[] mCanvas = new int[4];
    private final int[] mHome = new int[4];
    /** True while a video's framing is still the centre cover it opened on: no reach yet. */
    private boolean mReachHeld;

    /**
     * Opens on the default framing ({@link WallCanvas#defaultFraming}) for a photo {@code photoWidth
     * x photoHeight} (upright), a screen {@code screenWidth x screenHeight}, and the standard reach
     * on each side in screens.
     */
    public void reset(int photoWidth, int photoHeight, int screenWidth, int screenHeight,
                      float standardLeftScreens, float standardRightScreens) {
        mPhotoWidth = Math.max(1, photoWidth);
        mPhotoHeight = Math.max(1, photoHeight);
        mScreenWidth = Math.max(1, screenWidth);
        mScreenHeight = Math.max(1, screenHeight);
        mStandardLeft = Math.max(0f, standardLeftScreens);
        mStandardRight = Math.max(0f, standardRightScreens);
        mHoldsRoom = true;
        // The room it holds always, the reach past it as far as the photo goes; the rest of the photo to both sides.
        float left = held(WallCanvas.LEFT), right = held(WallCanvas.RIGHT);
        WallCanvas.defaultFraming(mPhotoWidth, mPhotoHeight, mScreenWidth, mScreenHeight, mStandardLeft - left,
            mStandardRight - right, 0f, new float[] {left, 0f, right, held(WallCanvas.BOTTOM)}, mCanvas, mHome);
        float unit = (float) (mHome[WallCanvas.BOTTOM] - mHome[WallCanvas.TOP]) / mScreenHeight;
        setClamped(mHome[WallCanvas.LEFT], mHome[WallCanvas.TOP], unit);
        mReachHeld = false;
    }

    /**
     * As {@link #reset(int, int, int, int, float, float)}, but when {@code openOnCover} the framing
     * opens on the centre cover (the home view as large as the picture allows, centred, which is
     * how a video has always been drawn) and gives no reach until the user moves or zooms it: the
     * overlay opens on the fit as it is today, and a framing left alone changes nothing
     * ({@link #reachHeld}). The standard reach is kept, so a move shows what the picture offers.
     */
    public void reset(int photoWidth, int photoHeight, int screenWidth, int screenHeight,
                      float standardLeftScreens, float standardRightScreens, boolean openOnCover) {
        if (!openOnCover) {
            reset(photoWidth, photoHeight, screenWidth, screenHeight, standardLeftScreens,
                standardRightScreens);
            return;
        }
        mPhotoWidth = Math.max(1, photoWidth);
        mPhotoHeight = Math.max(1, photoHeight);
        mScreenWidth = Math.max(1, screenWidth);
        mScreenHeight = Math.max(1, screenHeight);
        mStandardLeft = Math.max(0f, standardLeftScreens);
        mStandardRight = Math.max(0f, standardRightScreens);
        mHoldsRoom = false;
        WallCanvas.defaultFraming(mPhotoWidth, mPhotoHeight, mScreenWidth, mScreenHeight, 0f, 0f,
            0f, null, mCanvas, mHome);
        float unit = (float) (mHome[WallCanvas.BOTTOM] - mHome[WallCanvas.TOP]) / mScreenHeight;
        setClamped(mHome[WallCanvas.LEFT], mHome[WallCanvas.TOP], unit);
        mReachHeld = true;
    }

    /**
     * A copy of this framing for Apply to store, opened the way the preview opened
     * ({@code openOnCover}: a video holds no reserved reach) so the stored home view is exactly the
     * one the preview showed.
     */
    @NonNull
    public WallFraming snapshot(int screenWidth, int screenHeight, float standardLeftScreens,
                                float standardRightScreens, boolean openOnCover) {
        WallFraming copy = new WallFraming();
        copy.mMoves = mMoves;
        copy.reset(mPhotoWidth, mPhotoHeight, screenWidth, screenHeight, standardLeftScreens,
            standardRightScreens, openOnCover);
        copy.set(mHomeLeft, mHomeTop, mUnit);
        return copy;
    }

    /**
     * True while the framing is the centre cover a video opened on and has not been moved or
     * zoomed: it gives no reach, and Apply has nothing to store (the video keeps its fit).
     */
    public boolean reachHeld() {
        return mReachHeld;
    }

    /** Moves the framing to a home view at {@code homeLeft, homeTop} at {@code unit}, clamped. */
    public void set(float homeLeft, float homeTop, float unit) {
        float wasLeft = mHomeLeft, wasTop = mHomeTop, wasUnit = mUnit;
        setClamped(homeLeft, homeTop, unit);
        if (mHomeLeft != wasLeft || mHomeTop != wasTop || mUnit != wasUnit) mReachHeld = false;
    }

    private void setClamped(float homeLeft, float homeTop, float unit) {
        mUnit = clamp(Float.isNaN(unit) ? maxUnit() : unit, minUnit(), maxUnit());
        mHomeLeft = Float.isNaN(homeLeft) ? 0f : homeLeft;
        mHomeTop = Float.isNaN(homeTop) ? 0f : homeTop;
        clampHome();
    }

    public float homeLeft() {
        return mHomeLeft;
    }

    public float homeTop() {
        return mHomeTop;
    }

    /** Photo pixels per screen pixel. */
    public float unit() {
        return mUnit;
    }

    public int photoWidth() {
        return mPhotoWidth;
    }

    public int photoHeight() {
        return mPhotoHeight;
    }

    /** The least zoom: the home view as large as the photo allows, with the room it holds. */
    public float maxUnit() {
        return Math.min(mPhotoWidth / (mScreenWidth * (1f + held(WallCanvas.LEFT) + held(WallCanvas.RIGHT))),
            mPhotoHeight / (mScreenHeight * (1f + held(WallCanvas.BOTTOM))));
    }

    /** Whether the wallpaper moves with the places (Parallax): only then the photo needs room. Set before {@link #reset}. */
    public void setMoves(boolean moves) {
        mMoves = moves;
    }

    /** The room on {@code side} that the drag and zoom keep in the photo, in screens. */
    private float held(int side) {
        if (!mHoldsRoom || !mMoves) return 0f;
        switch (side) {
            case WallCanvas.LEFT: return WallCanvas.STANDARD_REACH_LEFT;
            case WallCanvas.RIGHT: return WallCanvas.ROOM_RIGHT;
            case WallCanvas.BOTTOM: return WallCanvas.STANDARD_REACH_BELOW;
            default: return 0f;
        }
    }

    /** The most zoom: {@link #MAX_ZOOM} times the least. */
    public float minUnit() {
        return maxUnit() / MAX_ZOOM;
    }

    // ---- Gestures -----------------------------------------------------------------------------

    /** The photo moves by {@code dx, dy} screen pixels under the overlay; clamped. */
    public void dragBy(float dxScreen, float dyScreen) {
        if (dxScreen != 0f || dyScreen != 0f) mReachHeld = false;
        mHomeLeft -= dxScreen * mUnit;
        mHomeTop -= dyScreen * mUnit;
        clampHome();
    }

    /**
     * The photo zooms by {@code factor} (above 1 zooms in) about a point {@code focusX, focusY}
     * screen pixels from the home view's top-left, which stays put unless a clamp moves it.
     */
    public void zoomBy(float factor, float focusX, float focusY) {
        if (!(factor > 0f)) return;
        if (factor != 1f) mReachHeld = false;
        float photoX = mHomeLeft + focusX * mUnit;
        float photoY = mHomeTop + focusY * mUnit;
        mUnit = clamp(mUnit / factor, minUnit(), maxUnit());
        mHomeLeft = photoX - focusX * mUnit;
        mHomeTop = photoY - focusY * mUnit;
        clampHome();
    }

    private void clampHome() {
        float width = mScreenWidth * mUnit;
        float height = mScreenHeight * mUnit;
        float left = held(WallCanvas.LEFT) * width;
        mHomeLeft = clamp(mHomeLeft, left, Math.max(left, mPhotoWidth - width * (1f + held(WallCanvas.RIGHT))));
        mHomeTop = clamp(mHomeTop, 0f, Math.max(0f, mPhotoHeight - height * (1f + held(WallCanvas.BOTTOM))));
    }

    // ---- Reach --------------------------------------------------------------------------------

    /**
     * The reach this framing gives on {@code side}, in whole screen pixels: what the photo offers
     * beyond the home view, up to the standard ({@link WallCanvas#STANDARD_REACH_BELOW} below;
     * none above, the drift never goes up).
     */
    public int reachPx(int side) {
        if (mReachHeld) return 0;
        float room;
        float standard;
        if (side == WallCanvas.LEFT) {
            room = mHomeLeft / mUnit;
            standard = mStandardLeft;
        } else if (side == WallCanvas.RIGHT) {
            room = (mPhotoWidth - mHomeLeft) / mUnit - mScreenWidth;
            standard = mStandardRight;
        } else {
            if (side == WallCanvas.TOP) return 0;
            room = (mPhotoHeight - mHomeTop) / mUnit - mScreenHeight;
            int standardPx = Math.round(WallCanvas.STANDARD_REACH_BELOW * mScreenHeight);
            return Math.max(0, Math.min(standardPx, Math.round(room)));
        }
        int standardPx = Math.round(standard * mScreenWidth);
        return Math.max(0, Math.min(standardPx, Math.round(room)));
    }

    // ---- The overlay in a view ----------------------------------------------------------------

    /** Where the overlay falls in a view, in view pixels. Reused. */
    public static final class Overlay {
        /** View pixels per screen pixel. */
        public float scale;
        /** The centre cell, the home view: {@link WallCanvas#LEFT}..{@link WallCanvas#BOTTOM}. */
        public final float[] cell = new float[4];
        /** The part kept, the home view grown by the reach; outside it the photo is dimmed. */
        public final float[] kept = new float[4];
    }

    /**
     * The overlay for a view {@code viewWidth x viewHeight} with {@code insetPx} kept clear at each
     * edge. Framing ({@code preview} false): the cell is scaled so the whole standard reach fits
     * beside, above and below it, and sits where that span is centred. Preview: the cell alone, as
     * large as the view allows, centred, so the home view is seen full size.
     */
    public void overlayInto(int viewWidth, int viewHeight, int insetPx, boolean preview,
                            @NonNull Overlay out) {
        float w = Math.max(1, viewWidth - 2 * (preview ? 0 : insetPx));
        float h = Math.max(1, viewHeight - 2 * (preview ? 0 : insetPx));
        float left = preview ? 0f : mStandardLeft;
        float right = preview ? 0f : mStandardRight;
        float vertical = preview ? 0f : WallCanvas.STANDARD_REACH_BELOW;
        float span = (left + 1f + right) * mScreenWidth;
        float scale = Math.min(w / span, h / ((1f + vertical) * mScreenHeight));
        float spanLeft = (viewWidth - span * scale) / 2f;
        out.scale = scale;
        out.cell[WallCanvas.LEFT] = spanLeft + left * mScreenWidth * scale;
        out.cell[WallCanvas.TOP] = (viewHeight - (1f + vertical) * mScreenHeight * scale) / 2f;
        out.cell[WallCanvas.RIGHT] = out.cell[WallCanvas.LEFT] + mScreenWidth * scale;
        out.cell[WallCanvas.BOTTOM] = out.cell[WallCanvas.TOP] + mScreenHeight * scale;
        int reachLeft = preview ? 0 : reachPx(WallCanvas.LEFT);
        int reachRight = preview ? 0 : reachPx(WallCanvas.RIGHT);
        int reachTop = preview ? 0 : reachPx(WallCanvas.TOP);
        int reachBottom = preview ? 0 : reachPx(WallCanvas.BOTTOM);
        out.kept[WallCanvas.LEFT] = out.cell[WallCanvas.LEFT] - reachLeft * scale;
        out.kept[WallCanvas.TOP] = out.cell[WallCanvas.TOP] - reachTop * scale;
        out.kept[WallCanvas.RIGHT] = out.cell[WallCanvas.RIGHT] + reachRight * scale;
        out.kept[WallCanvas.BOTTOM] = out.cell[WallCanvas.BOTTOM] + reachBottom * scale;
    }

    /**
     * The photo-to-view transform under {@code overlay}, as {@code {scale, translateX,
     * translateY}}: view = photo * scale + translate.
     */
    public void photoToViewInto(@NonNull Overlay overlay, @NonNull float[] out) {
        float scale = overlay.scale / mUnit;
        out[0] = scale;
        out[1] = overlay.cell[WallCanvas.LEFT] - mHomeLeft * scale;
        out[2] = overlay.cell[WallCanvas.TOP] - mHomeTop * scale;
    }

    // ---- What Apply stores --------------------------------------------------------------------

    /**
     * The stored picture's size, {@code {width, height}}: the home view and its reach at the
     * screen's own scale, so it is never more than the standard span wide and tall.
     */
    public void storedSizeInto(@NonNull int[] out) {
        out[0] = reachPx(WallCanvas.LEFT) + mScreenWidth + reachPx(WallCanvas.RIGHT);
        out[1] = reachPx(WallCanvas.TOP) + mScreenHeight + reachPx(WallCanvas.BOTTOM);
    }

    /** The home view inside the stored picture, in its pixels. */
    public void storedHomeInto(@NonNull int[] out) {
        int left = reachPx(WallCanvas.LEFT);
        int top = reachPx(WallCanvas.TOP);
        out[WallCanvas.LEFT] = left;
        out[WallCanvas.TOP] = top;
        out[WallCanvas.RIGHT] = left + mScreenWidth;
        out[WallCanvas.BOTTOM] = top + mScreenHeight;
    }

    /** The part of the photo the stored picture is cut from, in the photo's pixels. */
    public void sourceInto(@NonNull float[] out) {
        out[WallCanvas.LEFT] = mHomeLeft - reachPx(WallCanvas.LEFT) * mUnit;
        out[WallCanvas.TOP] = mHomeTop - reachPx(WallCanvas.TOP) * mUnit;
        out[WallCanvas.RIGHT] = mHomeLeft + (mScreenWidth + reachPx(WallCanvas.RIGHT)) * mUnit;
        out[WallCanvas.BOTTOM] = mHomeTop + (mScreenHeight + reachPx(WallCanvas.BOTTOM)) * mUnit;
    }

    /**
     * The home view in the photo's pixels: what a Layered photo keeps of the framing, since its
     * photo is stored whole and framed again from this rectangle without a new make.
     */
    public void homeRectInto(@NonNull float[] out) {
        out[WallCanvas.LEFT] = mHomeLeft;
        out[WallCanvas.TOP] = mHomeTop;
        out[WallCanvas.RIGHT] = mHomeLeft + mScreenWidth * mUnit;
        out[WallCanvas.BOTTOM] = mHomeTop + mScreenHeight * mUnit;
    }

    /**
     * The canvas a stored home view is cut with, in the photo's pixels: the home view {@code home}
     * grown by its reach on each side but the top, plus {@code marginsFraction} (shares of the screen,
     * {@link WallCanvas.MarginRule}; null for none), at the home view's own scale (its height is
     * one screen), and held inside the photo. A side the photo runs out on gets what is there.
     */
    public static void canvasAroundHomeInto(@NonNull int[] home, int photoWidth, int photoHeight,
                                            int screenWidth, int screenHeight,
                                            float reachLeftScreens, float reachRightScreens,
                                            float reachBelowScreens,
                                            @androidx.annotation.Nullable float[] marginsFraction,
                                            @NonNull int[] outCanvas) {
        double unit = (double) Math.max(1, home[WallCanvas.BOTTOM] - home[WallCanvas.TOP])
            / Math.max(1, screenHeight);
        double sw = Math.max(1, screenWidth) * unit;
        double sh = Math.max(1, screenHeight) * unit;
        double mL = marginsFraction == null ? 0 : marginsFraction[WallCanvas.LEFT];
        double mT = marginsFraction == null ? 0 : marginsFraction[WallCanvas.TOP];
        double mR = marginsFraction == null ? 0 : marginsFraction[WallCanvas.RIGHT];
        double mB = marginsFraction == null ? 0 : marginsFraction[WallCanvas.BOTTOM];
        double left = home[WallCanvas.LEFT] - (Math.max(0f, reachLeftScreens) + mL) * sw;
        double right = home[WallCanvas.RIGHT] + (Math.max(0f, reachRightScreens) + mR) * sw;
        double top = home[WallCanvas.TOP] - mT * sh;
        double bottom = home[WallCanvas.BOTTOM] + (Math.max(0f, reachBelowScreens) + mB) * sh;
        outCanvas[WallCanvas.LEFT] = (int) Math.max(0, Math.round(left));
        outCanvas[WallCanvas.TOP] = (int) Math.max(0, Math.round(top));
        outCanvas[WallCanvas.RIGHT] = (int) Math.min(photoWidth, Math.round(right));
        outCanvas[WallCanvas.BOTTOM] = (int) Math.min(photoHeight, Math.round(bottom));
    }

    // ---- Decoding -----------------------------------------------------------------------------

    /**
     * The power-of-two sample that decodes a {@code width x height} picture to no more than
     * {@code maxPixels}, so the framing never holds the full-size photo.
     */
    public static int sampleSize(int width, int height, long maxPixels) {
        long pixels = (long) Math.max(1, width) * Math.max(1, height);
        long cap = Math.max(1, maxPixels);
        int sample = 1;
        while (pixels / ((long) sample * sample) > cap) sample *= 2;
        return sample;
    }

    /**
     * Maps a rectangle in an upright picture back to the raw pixels it was decoded from, for a
     * picture stored {@code rotation} degrees clockwise from upright (EXIF orientation 0, 90, 180,
     * 270): {@code rawWidth x rawHeight} are the stored, unrotated dimensions.
     */
    public static void uprightToRawInto(@NonNull float[] upright, int rawWidth, int rawHeight,
                                        int rotation, @NonNull float[] out) {
        float l = upright[WallCanvas.LEFT];
        float t = upright[WallCanvas.TOP];
        float r = upright[WallCanvas.RIGHT];
        float b = upright[WallCanvas.BOTTOM];
        switch (((rotation % 360) + 360) % 360) {
            case 90: // upright (x, y) shows raw (y, rawHeight - x)
                set(out, t, rawHeight - r, b, rawHeight - l);
                break;
            case 180:
                set(out, rawWidth - r, rawHeight - b, rawWidth - l, rawHeight - t);
                break;
            case 270: // upright (x, y) shows raw (rawWidth - y, x)
                set(out, rawWidth - b, l, rawWidth - t, r);
                break;
            default:
                set(out, l, t, r, b);
                break;
        }
    }

    private static void set(float[] out, float l, float t, float r, float b) {
        out[WallCanvas.LEFT] = l;
        out[WallCanvas.TOP] = t;
        out[WallCanvas.RIGHT] = r;
        out[WallCanvas.BOTTOM] = b;
    }

    private static float clamp(float value, float low, float high) {
        return Math.max(low, Math.min(high, value));
    }
}
