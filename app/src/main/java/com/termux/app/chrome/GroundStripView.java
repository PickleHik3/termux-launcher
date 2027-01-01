package com.termux.app.chrome;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.Region;
import android.graphics.RenderNode;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import com.termux.app.page.PlaceSide;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * The wall's ground strip (page-chrome spec C): between the wallpaper and the pane wall, it paints
 * each wall page's own ground (the dim, and on the Terminal page the canvas tint when it is not
 * glass), with a soft seam that travels with the page edge during a slide. The bands come from
 * {@link GroundBands}; this view only draws them, and answers {@link #groundUnder} from the same
 * bands so what the ink measures is what is drawn. Allocates nothing in {@link #onDraw}.
 *
 * <p>The strip is painted over the window's whole rect ({@link #setCover}), as the root's
 * background used to be, and the first and last band run out to its sides.
 *
 * <p>Its band under any point of a page is that page's ground and moves as the page does, so live
 * glass riding a page carries the strip in its local layer while the wall moves
 * ({@link LiveBackdrop.WallGround}).
 *
 * <p>The bands are Home's Wallpaper tint while the stack rests on Home; once it moves the stack's
 * bands carry it on Home's side of the Workspace's edge ({@link WorkspaceGround#pageAlpha}), so it
 * travels with Home and never lies under a Workspace's.
 *
 * <p>Over the bands it draws the Workspaces' Wallpaper tint ({@link WorkspaceGround}): where the
 * Workspace stands as the stack moves, with each window a hole in it ({@link #setStackHoles}),
 * followed before each drawn frame while the tint is in sight ({@link #followHoles}). Base chrome
 * in the Floating style is a hole too ({@link #setChromeCard}): the strip leaves its cards out, so
 * a Live picture of one records no tint, and a stored one lays none ({@link #drawUnder} for
 * chrome, {@link WorkspaceGround#chromeAlpha}). Other glass that draws the ground takes the tint
 * whole, and so does its ink's reading ({@link #groundUnder}); what stands inside a window reads it
 * as drawn ({@link #groundAsDrawn}).
 *
 * <p>While a bare window stands in front, the tint is that window's own ground, and under it the
 * strip draws the window's own glass ({@link #setBareGlass}), so the screen around the window
 * (behind Android's bars, under and around the Dock and the keyboard) wears what the window wears,
 * and every glass over it sees through it as it sees through the tint (spec bare-window-glass
 * 2026-12-17). A split window's glass and ground lie under the Floating chrome cards only
 * ({@link #setChromeSeesWindow}), so the chrome reads the same bare or split while the margins
 * keep the tint (the developer, 2026-12-18).
 */
public final class GroundStripView extends View implements LiveBackdrop.WallGround {

    /** The seam's width, 24 dp. */
    private static final float FEATHER_DP = 24f;
    private static final int MAX_STOPS = 8;

    private final GroundBands mBands = new GroundBands();
    private final int[] mGrounds = new int[MAX_STOPS];
    private int mStops;
    private int mCurrent;
    private float mStride;
    private float mOffsetPx;
    private final float mFeatherPx;
    @NonNull private final Paint mPaint = new Paint();
    @NonNull private final Rect mCover = new Rect();
    @NonNull private final int[] mOwn = new int[2];
    @NonNull private final int[] mWallAt = new int[2];
    @Nullable private View mWall;
    /** Glass that draws these bands over its own frame ({@link GroundUnderGlass}, #283). */
    /**
     * Every Trmx chrome glass on the stored route draws the ground (the bars, the keyboard, the
     * Dock's pills and cards, the sheets), so there is room for all of them with some to spare.
     */
    private static final int MAX_RIDERS = 32;
    @NonNull private final GroundUnderGlass[] mRiders = new GroundUnderGlass[MAX_RIDERS];
    /** The bands the riders last drew, so a frame that moves nothing they show redraws none. */
    private final GroundBands mRidden = new GroundBands();
    @NonNull private final Paint mGlassPaint = new Paint();
    @NonNull private final int[] mGlassAt = new int[2];
    /** Where the windows stand on screen, which the tint leaves out ({@link #setStackHoles}). */
    public interface Holes {
        /**
         * Writes each window's rounded outline on screen ({@link WorkspaceGround#HOLE_STRIDE}
         * values: left, top, right, bottom, radius, in px, and how much of the ground stands in it)
         * up to {@code into}'s room; returns how many. Allocates nothing.
         */
        int outlines(@NonNull float[] into);

        /**
         * Where the lone window in front ends, px on screen, as it stands at rest: a swipe between
         * places does not move it. NaN with none.
         */
        default float loneBottom() {
            return Float.NaN;
        }

        /**
         * Writes how the first {@code count} windows of the last {@link #outlines} dissolve at their
         * sides ({@link WorkspaceGround#FADE_STRIDE} values each), so the tint comes in as they go:
         * what is left at the edge is the margin's own ground. Allocates nothing.
         */
        default void fades(@NonNull float[] into, int count) {
            java.util.Arrays.fill(into, 0, count * WorkspaceGround.FADE_STRIDE, 0f);
        }
    }

    private static final int MAX_HOLES = 24;
    @NonNull private final float[] mFadeScratch = new float[MAX_HOLES * WorkspaceGround.FADE_STRIDE];
    /** The windows' dissolving sides, in the order of {@link #mHoleNow}. */
    @NonNull private final float[] mFadeNow = new float[MAX_HOLES * WorkspaceGround.FADE_STRIDE];
    @NonNull private final float[] mReachScratch = new float[4];
    @NonNull private final float[] mRadiiScratch = new float[8];
    @NonNull private final com.termux.app.tiling.PushedEdgeFade mFade = new com.termux.app.tiling.PushedEdgeFade();
    /** Takes what its layer holds away from what is under it. */
    @NonNull private final Paint mTakePaint = takePaint();
    /** Base chrome cards that can stand as holes at once: the Dock, the top bar, the pills, the keyboard. */
    private static final int MAX_CHROME = 16;
    @Nullable private Holes mHoles;
    @NonNull private final float[] mHoleScratch = new float[MAX_HOLES * WorkspaceGround.HOLE_STRIDE];
    /** This frame's holes before they are compared: the windows', then the chrome cards'. */
    @NonNull private final float[] mCutScratch =
        new float[(MAX_HOLES + MAX_CHROME) * WorkspaceGround.HOLE_STRIDE];
    /** The holes the tint is cut by now: {@link #mWindowHoleCount} windows', then the chrome cards'. */
    @NonNull private final float[] mHoleNow =
        new float[(MAX_HOLES + MAX_CHROME) * WorkspaceGround.HOLE_STRIDE];
    private int mHoleCount;
    private int mWindowHoleCount;
    /** {@link #setChromeCard}: the cards and their corner radii, px; a free slot is null. */
    @NonNull private final View[] mChrome = new View[MAX_CHROME];
    @NonNull private final float[] mChromeRadius = new float[MAX_CHROME];
    @NonNull private final int[] mChromeAt = new int[2];
    @NonNull private final Rect mChromeClip = new Rect();
    /** Each hole's outline on screen, a rounded rect alone: the windows', then the chrome cards'. */
    @NonNull private final Path[] mHolePaths = newPaths(MAX_HOLES + MAX_CHROME);
    /** The screen the strip covers, in screen px: the windows are cut out of it. */
    @NonNull private final Rect mTintPathCover = new Rect();
    private boolean mTintPathStale = true;
    @NonNull private final Paint mTintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** The Workspaces' view, whose bounds the tint travels in ({@link WorkspaceGround}). */
    @Nullable private View mStack;
    /** The Wallpaper tint at full strength; transparent for none. */
    private int mStackColor;
    /** {@link #setStackBare}. */
    private float mStackBare;
    /** How far the stack stands from Home toward a Workspace, 0 to 1. */
    private float mStackShare;
    /** Where the Workspace comes from, seen from Home's row. */
    @NonNull private PlaceSide mStackSide = PlaceSide.BELOW;
    private final GroundBands mStackBands = new GroundBands();
    @NonNull private final int[] mStackGrounds = new int[2];
    @NonNull private final int[] mStackAt = new int[2];
    /** {@link #setBareGlass}: the bare window's glass, aimed at this view; null for none. */
    @Nullable private Drawable mBareGlass;
    private int mBareGlassBlurDp;
    /** Set for one {@link #drawUnder} into a glass whose frame bends: the bare glass lays its tint alone. */
    private boolean mBareGlassAsTint;
    /** {@link #setBareGlassAlpha}: how much of the bare glass shows, 0..255. */
    private int mBareGlassAlpha = 255;
    /** The bare glass's parts' alphas, laid in a layer part way through a seam, a share or a fade. */
    @NonNull private final Paint mMaskPaint = new Paint();
    /** Erases a window from the tint's layer ({@link #MAX_CLIPPED_HOLES}). */
    @NonNull private final Paint mErasePaint = erasePaint();
    /** Draws the bare glass into the parts' alphas: kept only where a part stands, at its alpha. */
    @NonNull private final Paint mGlassInPaint = new Paint();

    {
        mMaskPaint.setColor(0xFF000000);
        mGlassInPaint.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_IN));
    }

    /** {@link #setBareGlass}'s ink: the tint the bare glass lays, as the ink reads it. */
    private int mBareGlassInk;
    /** How much of the bare glass shows along the stack's axis: none on Home's side, all on the Workspace's. */
    private final GroundBands mBareBands = new GroundBands();
    @NonNull private final int[] mBareGrounds = new int[2];
    @NonNull private final int[] mBareAt = new int[2];

    public GroundStripView(@NonNull Context context) {
        this(context, null);
    }

    public GroundStripView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setWillNotDraw(false);
        mPaint.setStyle(Paint.Style.FILL);
        mGlassPaint.setStyle(Paint.Style.FILL);
        mTintPaint.setStyle(Paint.Style.FILL);
        mFeatherPx = FEATHER_DP * context.getResources().getDisplayMetrics().density;
    }

    /** The view whose left edge is the bands' origin: the pane wall, one page wide. */
    public void setWall(@Nullable View wall) {
        mWall = wall;
    }

    /** The screen rect to paint (the window's); empty paints this view's bounds. */
    public void setCover(@NonNull Rect screenRect) {
        if (mCover.equals(screenRect)) return;
        mCover.set(screenRect);
        invalidate();
        // Android asks for gatherTransparentRegion at a layout only.
        if (isLaidOut()) requestLayout();
    }

    /**
     * Over a moving wallpaper, which is a surface behind the window, Android shows nothing of the window where no view
     * says it draws, and a view says so for its own bounds. The strip paints the whole cover, past them: behind the
     * status bar's icons a bare window's glass was cut off in a hard line.
     */
    @Override
    public boolean gatherTransparentRegion(@Nullable Region region) {
        boolean opaque = super.gatherTransparentRegion(region);
        if (region == null || mCover.isEmpty()) return opaque;
        int[] at = new int[2];
        getLocationOnScreen(at);
        int screenX = at[0], screenY = at[1];
        getLocationInWindow(at);
        region.op(mCover.left - screenX + at[0], mCover.top - screenY + at[1], mCover.right - screenX + at[0],
            mCover.bottom - screenY + at[1], Region.Op.DIFFERENCE);
        return opaque;
    }

    /** Sets every stop's ground, in wall order, and the one the wall rests on. */
    public void setGrounds(@NonNull int[] grounds, int count, int current) {
        mStops = Math.max(0, Math.min(MAX_STOPS, count));
        System.arraycopy(grounds, 0, mGrounds, 0, mStops);
        mCurrent = current;
        recompute();
    }

    /** Where the wall is: one page's width and the signed offset from the current page's rest. */
    public void setPosition(int current, float stridePx, float offsetPx) {
        if (current == mCurrent && stridePx == mStride && offsetPx == mOffsetPx) return;
        mCurrent = current;
        mStride = stridePx;
        mOffsetPx = offsetPx;
        recompute();
    }

    /** The Workspaces' view: the tint stands where its Workspace stands inside it. */
    public void setStack(@Nullable View stack) {
        if (mStack == stack) return;
        mStack = stack;
        stackChanged();
    }

    /** Where the windows stand, which the tint leaves out; null for none. */
    public void setStackHoles(@Nullable Holes holes) {
        if (mHoles == holes) return;
        mHoles = holes;
        mHoleCount = 0;
        mWindowHoleCount = 0;
        mTintPathStale = true;
        followHoles();
    }

    /**
     * Whether {@code card}, a base chrome glass of corner radius {@code radiusPx}, is a hole in the
     * Workspaces' tint ({@code hole}: the Floating style's Dock, top bar, fold pills and keyboard);
     * false takes it out. Followed with the windows while it is shown and attached; past
     * {@link #MAX_CHROME} cards a new one is not a hole.
     */
    public void setChromeCard(@NonNull View card, float radiusPx, boolean hole) {
        int at = -1;
        int free = -1;
        for (int i = 0; i < MAX_CHROME; i++) {
            if (mChrome[i] == card) at = i;
            else if (free < 0 && (mChrome[i] == null || !mChrome[i].isAttachedToWindow())) free = i;
        }
        if (!hole) {
            if (at < 0) return;
            mChrome[at] = null;
        } else {
            if (at < 0) at = free;
            if (at < 0) return;
            if (mChrome[at] == card && mChromeRadius[at] == radiusPx) return;
            mChrome[at] = card;
            mChromeRadius[at] = Math.max(0f, radiusPx);
        }
        followHoles();
    }

    /**
     * A chrome card whose glass covers only part of it: across, the top bar split round the camera
     * wears a card each side, and the gap keeps the tint; down, a Dock changing rows is drawn
     * shorter than it is laid out until it lands. Read on every followed frame.
     */
    public interface GlassSpan {
        /** Where its glass starts across it, px; -1 for the whole card. */
        int glassFromPx();

        /** Where its glass ends across it, px; -1 for the whole card. */
        int glassToPx();

        /**
         * How far below its top its glass starts, px; below 0 where it carries on a card over it, whose
         * round shape the two make together.
         */
        default int glassTopPx() {
            return 0;
        }

        /** How far past its bottom it goes on in a card under it, px. */
        default int glassPastPx() {
            return 0;
        }
    }

    /** Whether any chrome card is a hole ({@link #setChromeCard}). */
    private boolean hasChromeCards() {
        for (View card : mChrome) {
            if (card != null) return true;
        }
        return false;
    }

    /**
     * Writes each shown chrome card's outline on screen into {@code into} from hole {@code from};
     * returns how many. Drops a card that left its window. Allocates nothing.
     */
    private int chromeOutlines(@NonNull float[] into, int from) {
        int n = 0;
        for (int i = 0; i < MAX_CHROME; i++) {
            View card = mChrome[i];
            if (card == null) continue;
            if (!card.isAttachedToWindow()) {
                mChrome[i] = null;
                continue;
            }
            int w = card.getWidth();
            int h = card.getHeight();
            if (!card.isShown() || card.getAlpha() <= 0f || w <= 0 || h <= 0) continue;
            float bottom = com.termux.app.controlbar.KeyboardDrawn.shownBottomPx(card, mChromeClip);
            if (bottom <= 0f) continue;
            card.getLocationOnScreen(mChromeAt);
            int at = (from + n) * WorkspaceGround.HOLE_STRIDE;
            int left = 0;
            int right = w;
            int top = 0;
            if (card instanceof GlassSpan) {
                top = Math.min(h, ((GlassSpan) card).glassTopPx());
                bottom += ((GlassSpan) card).glassPastPx();
                int fromPx = ((GlassSpan) card).glassFromPx();
                int toPx = ((GlassSpan) card).glassToPx();
                if (fromPx >= 0 && toPx > fromPx) {
                    left = Math.min(w, fromPx);
                    right = Math.min(w, toPx);
                }
            }
            into[at] = mChromeAt[0] + left * card.getScaleX();
            into[at + 1] = mChromeAt[1] + top * card.getScaleY();
            into[at + 2] = mChromeAt[0] + right * card.getScaleX();
            into[at + 3] = mChromeAt[1] + Math.max(top, bottom) * card.getScaleY();
            into[at + 4] = mChromeRadius[i];
            into[at + 5] = 0f;
            n++;
        }
        return n;
    }

    /** The Wallpaper tint at full strength (ARGB), drawn around a Workspace's windows only; 0 for none. */
    public void setStackGround(int color) {
        if (mStackColor == color) return;
        mStackColor = color;
        stackChanged();
    }

    /**
     * Whether the ground is a bare window's own, run on to the screen's edges: the bars across the
     * top then show it whole, as the window does, not lighter.
     */
    public void setStackBare(boolean bare) {
        setStackBareAmount(bare ? 1f : 0f);
    }

    /** {@link #setStackBare} part way (0..1): a window turning bare or framed fades the bars with it. */
    public void setStackBareAmount(float amount) {
        float clamped = Math.max(0f, Math.min(1f, amount));
        if (mStackBare == clamped) return;
        mStackBare = clamped;
        stackChanged();
    }

    /**
     * The glass of the bare window in front ({@code glass}, at {@code blurDp} of Blur, aimed at this
     * view: its origin is this view's), drawn under the tint wherever the Workspace stands, the
     * windows cut out; null takes it away. It holds no pixels of its own (the panes' stored frame).
     * {@code ink} is the tint the glass itself lays (ARGB, its Opacity as alpha; 0 for none): what
     * the chrome's ink reads there under the tint.
     */
    public void setBareGlass(@Nullable Drawable glass, int blurDp, int ink) {
        mBareGlassInk = glass == null ? 0 : ink;
        if (mBareGlass == glass && mBareGlassBlurDp == blurDp) return;
        if (mBareGlass != null) mBareGlass.setCallback(null);
        boolean was = tintInSight();
        mBareGlass = glass;
        mBareGlassBlurDp = blurDp;
        if (glass != null) glass.setCallback(this);
        if (was != tintInSight()) followHoles();
        stackChanged();
    }

    private float mBareCurve;
    /** The curve's rect on screen, and the same in the glass's own px. */
    @NonNull private final float[] mBareCurveRect = new float[4];
    @NonNull private final float[] mBareCurveOwn = new float[4];

    /**
     * The bare window's picture is curved by {@code bend} over {@code rect} on screen, 0 for a flat
     * one: its glass here is curved by the same map, so the two meet with no seam. It bends as far
     * as the window stands bare ({@link #setStackBareAmount}), so the bend comes and goes with it.
     */
    public void setBareCurve(float bend, @NonNull float[] rect) {
        if (bend == mBareCurve && (bend == 0f || java.util.Arrays.equals(rect, mBareCurveRect))) return;
        mBareCurve = bend;
        System.arraycopy(rect, 0, mBareCurveRect, 0, 4);
        stackChanged();
    }

    /** {@link #setChromeSeesWindow}. */
    private boolean mChromeSeesWindow;
    private int mWindowGround;

    /**
     * Whether the Floating style's chrome cards ({@link #setChromeCard}) stand on the front
     * window's glass ({@link #setBareGlass}, drawn whole there whatever {@link #setBareGlassAlpha}
     * says) and its {@code ground} (ARGB) where the Workspace stands, bare or split alike: a split
     * window's chrome reads as it did over the bare one (the developer, 2026-12-18), while the
     * margins keep the Wallpaper tint.
     */
    public void setChromeSeesWindow(boolean on, int ground) {
        int worn = on ? ground : 0;
        if (on == mChromeSeesWindow && worn == mWindowGround) return;
        boolean was = tintInSight();
        mChromeSeesWindow = on;
        mWindowGround = worn;
        if (was != tintInSight()) followHoles();
        stackChanged();
    }

    /** {@link #setChromeSeesWindow} as it stands. */
    public boolean chromeSeesWindow() {
        return mChromeSeesWindow;
    }

    /**
     * What the Floating chrome's ink reads where the Workspace stands, at rest, while it stands on
     * the front window ({@link #setChromeSeesWindow}): that window's ground over its glass's tint;
     * 0 otherwise. It keys the ink's answers beside {@link #inkGround}.
     */
    public int chromeInkGround() {
        return mChromeSeesWindow ? WorkspaceGround.over(mWindowGround, bareGlassInk(255)) : 0;
    }

    /**
     * Whether a glass sees the front window's glass where the Workspace stands: around a bare
     * window every glass does; a split window's only the Floating chrome cards ({@code chromeCard}).
     */
    public boolean windowGlassReaches(boolean chromeCard) {
        return mBareGlass != null && (mBareGlassAlpha > 0 || (chromeCard && mChromeSeesWindow));
    }

    /** The bare window's glass Blur, dp, as {@link #setBareGlass} set it; 0 without one. */
    public int bareGlassBlurDp() {
        return mBareGlass == null ? 0 : mBareGlassBlurDp;
    }

    /** {@link #setBareGlassAlpha} as it stands. */
    public int bareGlassAlpha() {
        return mBareGlassAlpha;
    }

    /** How much of the bare glass shows (0..255): a window turning bare or framed fades it. */
    public void setBareGlassAlpha(int alpha) {
        int clamped = Math.max(0, Math.min(255, alpha));
        if (clamped == mBareGlassAlpha) return;
        mBareGlassAlpha = clamped;
        if (mBareGlass != null) stackChanged();
    }

    @Override
    protected boolean verifyDrawable(@NonNull Drawable who) {
        return who == mBareGlass || super.verifyDrawable(who);
    }

    /** The bare glass moved its picture (a frame crossfading in): this view and its riders redraw. */
    @Override
    public void invalidateDrawable(@NonNull Drawable who) {
        if (who == mBareGlass) {
            stackChanged();
            return;
        }
        super.invalidateDrawable(who);
    }

    /**
     * The alpha base chrome's glass lays the tint at ({@link WorkspaceGround#chromeAlpha}): none on
     * a Workspace; whole for a bare window's, which runs on under the chrome as the window wears it.
     */
    private int chromeTintAlpha() {
        int framed = WorkspaceGround.chromeAlpha(mStackShare);
        return Math.round(framed + (255 - framed) * mStackBare);
    }

    @Nullable
    @Override
    public View stack() {
        return mStack;
    }

    /** The colour the screen takes under a bare window ({@link #setBelow}), and how much of it; 0 for none. */
    private int mBelow;
    private int mBelowEdge;
    private float mBelowShare;
    private int mBelowInk;
    @NonNull private final Paint mBelowEdgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final android.graphics.Outline mBelowOutline = new android.graphics.Outline();
    @NonNull private final Rect mBelowCard = new Rect();
    /** Where the window ends on screen ({@link Holes#loneBottom}), px: the colour stands from here down. NaN before any is told. */
    private float mBelowTop = Float.NaN;
    /** The share of the colour where the window stood before it made room, down to {@link #mBelowWholeTo}. */
    private float mBelowLeft;
    /** {@link #mBelowTop} is the edge of the window in front now. */
    private boolean mBelowOfFront;
    /** The lowest it ended since the colour came in sight. */
    private float mBelowWholeTo = Float.NaN;
    /** What the colour leaves of the screen at its left and right, px ({@link #setBelowSides}). */
    private int mBelowSideLeft;
    private int mBelowSideRight;

    /**
     * Keeps {@link #setBelow}'s colour out of {@code left} and {@code right} px at the screen's
     * sides: the navigation bar's column on a phone turned sideways, whose buttons stand on the
     * wallpaper beside the window too and wear one ink.
     */
    public void setBelowSides(int left, int right) {
        if (left == mBelowSideLeft && right == mBelowSideRight) return;
        mBelowSideLeft = left;
        mBelowSideRight = right;
        if (belowInSight()) stackChanged();
    }

    /**
     * Fills the screen under the bare window in front, to the screen's bottom edge, with
     * {@code color} at {@code share} (0..1): the keyboard typing into a Linux app's window stands
     * on that window's own colour. The glass standing there draws it too, with a hairline in
     * {@code edge} round a card ({@link #edgeBelow}). Nothing under windows side by side, which
     * the wallpaper shows between. What the window leaves as it makes room for the keyboard wears
     * it at {@code left}: whole at once as the colour comes. {@code ink} is the colour what stands
     * on it takes its ink from, 0 while that is the glass still.
     */
    public void setBelow(int color, int edge, float share, float left, int ink) {
        float held = (color >>> 24) == 0 ? 0f : Math.max(0f, Math.min(1f, share));
        left = (color >>> 24) == 0 ? 0f : left;
        mBelowInk = ink;
        if (color == mBelow && edge == mBelowEdge && held == mBelowShare && left == mBelowLeft) return;
        boolean was = belowInSight();
        mBelow = color;
        mBelowEdge = edge;
        mBelowShare = held;
        mBelowLeft = left;
        if (!was && !belowInSight()) return;
        followHoles();
        if (!was) mBelowWholeTo = mBelowTop;
        stackChanged();
    }

    /**
     * The colour what stands under the bare window takes its ink from ({@link #setBelow}); 0 for
     * none, or while no bare window is in front.
     */
    public int below() {
        return mStackBare >= 0.5f && mStackShare >= 0.5f ? mBelowInk : 0;
    }

    /** Whether the colour covers all of {@code view}, whole: nothing the view draws under it shows. */
    public boolean belowHides(@NonNull View view) {
        if (below() == 0 || belowAlpha() < 255 || !view.isShown()) return false;
        view.getLocationOnScreen(mGlassAt);
        // The window's edge is a fraction of a px, the view's place a whole one.
        return mGlassAt[1] + 0.5f >= mBelowTop && mGlassAt[0] >= mBelowSideLeft
            && mGlassAt[0] + view.getWidth() <= getRootView().getWidth() - mBelowSideRight;
    }

    /** {@link #below} where it reaches {@code screenRect}, the window ending above its middle; else 0. */
    public int belowAt(@NonNull Rect screenRect) {
        return screenRect.exactCenterY() >= mBelowTop ? below() : 0;
    }

    /** What {@code read} answers with no colour under the window: for chrome that does not stand there. */
    public int readWithoutBelow(@NonNull java.util.function.IntSupplier read) {
        int ink = mBelowInk;
        mBelowInk = 0;
        try {
            return read.getAsInt();
        } finally {
            mBelowInk = ink;
        }
    }

    /**
     * The hairline round {@code card}, a rounded glass standing wholly under the window: its own
     * rim is in the picture that colour covers. Allocates nothing.
     */
    void edgeBelow(@NonNull Canvas canvas, @NonNull View card, int alpha) {
        if (!belowInSight() || !card.getClipToOutline() || card.getOutlineProvider() == null) return;
        card.getLocationOnScreen(mGlassAt);
        if (!(mGlassAt[1] >= mBelowTop)) return;
        mBelowOutline.setEmpty();
        card.getOutlineProvider().getOutline(card, mBelowOutline);
        float radius = mBelowOutline.getRadius();
        if (!(radius > 0f) || !mBelowOutline.getRect(mBelowCard)) return;
        float width = getResources().getDisplayMetrics().density;
        float in = width / 2f;
        mBelowEdgePaint.setStyle(Paint.Style.STROKE);
        mBelowEdgePaint.setStrokeWidth(width);
        mBelowEdgePaint.setColor(GlassGround.faded(mBelowEdge, belowAlpha() * alpha / 255));
        canvas.drawRoundRect(mBelowCard.left + in, mBelowCard.top + in, mBelowCard.right - in,
            mBelowCard.bottom - in, radius - in, radius - in, mBelowEdgePaint);
    }

    /** Fills the rect of {@code canvas}, whose origin is {@code at} on screen, where {@link #setBelow}'s colour stands. */
    private void drawBelow(@NonNull Canvas canvas, float left, float top, float right, float bottom,
                           @NonNull int[] at, int alpha, @NonNull Paint paint) {
        int screenTop = at[1];
        float from = Math.max(top, mBelowTop - screenTop);
        left = Math.max(left, mBelowSideLeft - at[0]);
        right = Math.min(right, getRootView().getWidth() - mBelowSideRight - at[0]);
        if (!(from < bottom) || !(left < right)) return;
        float wholeTo = Math.max(from, Math.min(bottom, mBelowWholeTo - screenTop));
        if (wholeTo > from) {
            float whole = 255f * mBelowLeft * mStackBare * Math.max(0f, Math.min(1f, mStackShare));
            paint.setColor(GlassGround.faded(mBelow, Math.round(whole) * alpha / 255));
            canvas.drawRect(left, from, right, wholeTo, paint);
        }
        if (wholeTo < bottom) {
            paint.setColor(GlassGround.faded(mBelow, belowAlpha() * alpha / 255));
            canvas.drawRect(left, wholeTo, right, bottom, paint);
        }
    }

    /**
     * {@link #setBelow}'s colour alone over {@code glass}, for one whose Live picture holds the
     * strip already: that picture is frosted, which turns a pale colour white.
     */
    void drawBelowOn(@NonNull Canvas canvas, @NonNull View glass, @NonNull Rect bounds, int alpha) {
        if (!belowInSight()) return;
        glass.getLocationOnScreen(mGlassAt);
        drawBelow(canvas, bounds.left, bounds.top, bounds.right, bounds.bottom, mGlassAt, alpha, mGlassPaint);
    }

    private int belowAlpha() {
        return Math.round(255f * mBelowShare * mStackBare * Math.max(0f, Math.min(1f, mStackShare)));
    }

    private boolean belowInSight() {
        return mStack != null && Math.max(mBelowShare, mBelowLeft) * mStackBare * mStackShare > 0f;
    }

    /** Chrome pictures' recordings of the stack, kept at the share as it moves. */
    @NonNull private final Set<RenderNode> mWeighed =
        Collections.newSetFromMap(new WeakHashMap<>());

    @RequiresApi(Build.VERSION_CODES.Q)
    @Override
    public void weigh(@NonNull RenderNode node) {
        mWeighed.add(node);
    }

    /** The Wallpaper tint at full strength, as {@link #setStackGround} set it. */
    public int stackGround() {
        return mStackColor;
    }

    /**
     * What the chrome's ink reads where the Workspace stands, at rest: the tint over the tint a
     * bare window's glass lays. It keys the ink's answers, so they are worked out again when either moves.
     */
    public int inkGround() {
        return WorkspaceGround.over(mStackColor, bareGlassInk());
    }

    /** How far the bars lay the ground as a bare window's ({@link #setStackBareAmount}), 0..1. */
    public float stackBareAmount() {
        return mStackBare;
    }

    /**
     * Where the stack stands ({@code 0} Home, {@code 1} Workspace 1, on down), and the side the Workspace
     * comes from. Per frame of a slide: redraws only while the tint moves.
     */
    public void setStackPosition(float position, @NonNull PlaceSide side) {
        float share = WorkspaceGround.share(position);
        if (share == mStackShare && side == mStackSide) return;
        boolean was = tintInSight();
        boolean pagesTurn = mStack != null && (share > 0f) != (mStackShare > 0f) && pagesTinted();
        mStackShare = share;
        mStackSide = side;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            float alpha = Math.max(0f, Math.min(1f, share));
            for (RenderNode node : mWeighed) node.setAlpha(alpha);
        }
        if (was || tintInSight() || pagesTurn) {
            followHoles();
            stackChanged();
        }
    }

    /** From where the Dock covers its whole width on this frame, in the stack's coordinates; NaN before it is known. */
    private float mDockCoverPx = Float.NaN;

    /**
     * The Dock covers its whole width from {@code coverPx} of the stack on this frame: between Home
     * and Workspace 1 the Workspace's tint reaches that line, as its page does
     * ({@link com.termux.app.tiling.SlideFloor#reachPx}). Redraws only while that moves the tint.
     */
    public void setDockCover(float coverPx) {
        if (Float.compare(coverPx, mDockCoverPx) == 0) return;
        View stack = mStack;
        float before = stack == null ? 0f : stackReach(stack);
        mDockCoverPx = coverPx;
        if (stack == null || stackReach(stack) == before || !tintInSight()) return;
        followHoles();
        stackChanged();
    }

    /** How far down the stack's tint reaches from its top, px. */
    private float stackReach(@NonNull View stack) {
        return com.termux.app.tiling.SlideFloor.reachPx(mStackShare, stack.getHeight(), mDockCoverPx);
    }

    /**
     * How far over the stack's view a Workspace's ground goes, px: to the top of what the strip paints, so
     * that on a step up or down what shows over the view, behind Android's icons, comes in and goes out with
     * the Workspace's edge too. Finds {@link #mStackAt}.
     */
    private float groundOver(@NonNull View stack) {
        stack.getLocationOnScreen(mStackAt);
        getLocationOnScreen(mBareAt);
        return Math.max(0, mStackAt[1] - (mCover.isEmpty() ? mBareAt[1] : mCover.top));
    }

    /**
     * How much of the bands shows (0..255): whole on Home, none once the stack moves and its bands
     * carry Home's tint ({@link WorkspaceGround#pageAlpha}); whole without a Workspaces' view.
     */
    public int pageAlpha() {
        return mStack == null ? 255 : WorkspaceGround.pageAlpha(mStackShare);
    }

    /** Whether any stop's ground paints anything. */
    private boolean pagesTinted() {
        for (int i = 0; i < mStops; i++) {
            if ((mGrounds[i] >>> 24) != 0) return true;
        }
        return false;
    }

    /** How far the stack stands from Home toward a Workspace, 0 to 1. */
    @Override
    public float stackShare() {
        return mStackShare;
    }

    /**
     * Whether the stack's bands paint anything: the stack has left Home, and the Workspace's tint
     * or, short of a Workspace, Home's own shows.
     */
    private boolean tintInSight() {
        if (mStack == null || !(mStackShare > 0f)) return false;
        return (mStackColor >>> 24) != 0 || mBareGlass != null
            || (mChromeSeesWindow && (mWindowGround >>> 24) != 0)
            || (mStackShare < 1f && (homeGround() >>> 24) != 0);
    }

    /** Home's own ground: the wall's resting page's, which the stack's bands carry once it moves. */
    private int homeGround() {
        if (mStops <= 0) return 0;
        return mGrounds[Math.max(0, Math.min(mStops - 1, mCurrent))];
    }

    /** The tint moved or changed: this view and the glass that draws it redraw. */
    private void stackChanged() {
        invalidate();
        for (GroundUnderGlass rider : mRiders) {
            if (rider != null) rider.redraw();
        }
    }

    /**
     * Whether the holes must follow the windows on every drawn frame ({@link #followHoles}): the
     * tint is in sight and windows are told.
     */
    public boolean followsHoles() {
        return (tintInSight() || belowInSight()) && (mHoles != null || hasChromeCards());
    }

    /**
     * Asks where the windows stand and redraws when one moved, resized or went: before every drawn
     * frame while {@link #followsHoles} (the frame pipeline's Workspace ground step). Nothing while
     * the tint is out of sight; otherwise a walk of the windows and a compare, no allocation.
     */
    public void followHoles() {
        Holes holes = mHoles;
        if (!tintInSight() && !belowInSight()) return;
        if (holes == null && !hasChromeCards()) {
            // The last hole went: the tint closes over where it stood.
            if (mHoleCount == 0) return;
            mHoleCount = 0;
            mWindowHoleCount = 0;
            mTintPathStale = true;
            invalidate();
            return;
        }
        float lone = holes == null ? Float.NaN : holes.loneBottom();
        boolean belowMoved = !Float.isNaN(lone) && lone != mBelowTop;
        if (belowMoved) mBelowTop = lone;
        // Another window in front than the one the edge was of leaves nothing of its own yet.
        if (!Float.isNaN(lone)) mBelowWholeTo = mBelowOfFront ? Math.max(mBelowWholeTo, lone) : lone;
        mBelowOfFront = !Float.isNaN(lone);
        // The glass under the window draws that colour too, from the same edge.
        if (belowMoved && belowInSight()) stackChanged();
        int windows = holes == null ? 0 : Math.max(0, Math.min(MAX_HOLES, holes.outlines(mHoleScratch)));
        System.arraycopy(mHoleScratch, 0, mCutScratch, 0, windows * WorkspaceGround.HOLE_STRIDE);
        int count = windows + chromeOutlines(mCutScratch, windows);
        int values = count * WorkspaceGround.HOLE_STRIDE;
        boolean same = count == mHoleCount && windows == mWindowHoleCount;
        for (int i = 0; same && i < values; i++) same = mCutScratch[i] == mHoleNow[i];
        int fades = windows * WorkspaceGround.FADE_STRIDE;
        if (windows > 0) holes.fades(mFadeScratch, windows);
        for (int i = 0; same && i < fades; i++) same = mFadeScratch[i] == mFadeNow[i];
        if (same) return;
        System.arraycopy(mFadeScratch, 0, mFadeNow, 0, fades);
        System.arraycopy(mCutScratch, 0, mHoleNow, 0, values);
        mHoleCount = count;
        mWindowHoleCount = windows;
        mTintPathStale = true;
        invalidate();
    }

    private void recompute() {
        mBands.set(mGrounds, mStops, mCurrent, mStride, mOffsetPx, mFeatherPx);
        invalidate();
        // Prototype #283: the glass over the strip draws the bands too, so it redraws when they
        // move. Equal grounds give one band that never moves: a crossing between them costs none.
        if (!mBands.sameAs(mRidden)) {
            mRidden.copyFrom(mBands);
            for (GroundUnderGlass rider : mRiders) {
                if (rider != null) rider.redraw();
            }
        }
    }

    /**
     * {@code glass} draws the ground under it ({@link #drawUnder}) and is redrawn when the bands
     * move. Idempotent. When every slot is taken, one whose glass left its window (a stack that
     * was dressed again) gives its place; past that the glass is not redrawn by the strip.
     */
    public void addRider(@NonNull GroundUnderGlass glass) {
        int free = -1;
        for (int i = 0; i < MAX_RIDERS; i++) {
            if (mRiders[i] == glass) return;
            if (free < 0 && mRiders[i] == null) free = i;
        }
        // One stack ground per view: a stack built again for the same view takes the old one's
        // place, which no longer draws.
        View bound = glass.boundHost();
        for (int i = 0; i < MAX_RIDERS && bound != null; i++) {
            if (mRiders[i] != null && mRiders[i].boundHost() == bound) {
                mRiders[i] = glass;
                return;
            }
        }
        if (free < 0) {
            for (int i = 0; i < MAX_RIDERS && free < 0; i++) {
                if (!mRiders[i].live()) free = i;
            }
        }
        if (free >= 0) mRiders[free] = glass;
    }

    public void removeRider(@NonNull GroundUnderGlass glass) {
        for (int i = 0; i < MAX_RIDERS; i++) {
            if (mRiders[i] == glass) mRiders[i] = null;
        }
    }

    /**
     * Draws the bands into {@code glass}'s canvas over the rect {@code left..bottom} (the glass's
     * own px), each where it stands on screen, at {@code alpha} of its own, so the glass shows the
     * ground of the page beneath it. Allocates nothing.
     *
     * @return the rect's left edge in the wall's px (for the diagnostic), NaN when nothing drew
     */
    public float drawUnder(@NonNull Canvas canvas, @NonNull View glass, float left, float top,
                           float right, float bottom, int alpha) {
        return drawUnder(canvas, glass, left, top, right, bottom, alpha, false);
    }

    /**
     * {@link #drawUnder} for a glass that is base chrome in the Floating style when {@code chrome}:
     * it lays none of a Workspace's tint ({@link WorkspaceGround#chromeAlpha}).
     */
    public float drawUnder(@NonNull Canvas canvas, @NonNull View glass, float left, float top,
                           float right, float bottom, int alpha, boolean chrome) {
        return drawUnder(canvas, glass, left, top, right, bottom, alpha, chrome, 0);
    }

    /**
     * {@link #drawUnder} for a glass whose own frost is {@code ownBlurDp}: under a bare window's
     * glass that is no blurrier, it draws the window's glass first, so it sees through the window
     * and its own tint adds on top; a blurrier glass keeps its own frost under the window's ground.
     */
    public float drawUnder(@NonNull Canvas canvas, @NonNull View glass, float left, float top,
                           float right, float bottom, int alpha, boolean chrome, int ownBlurDp) {
        return drawUnder(canvas, glass, left, top, right, bottom, alpha, chrome, ownBlurDp, -1);
    }

    /**
     * {@link #drawUnder} for a glass whose own frame bends ({@code bendingFrameBlurDp}, the Blur
     * that frame is taken at; -1 for none): the frame draws the glass's bend, edge and rim, and
     * this is laid over it. Where the frame is no clearer than the bare window's glass it already
     * holds that picture, so the window's glass is laid as its tint alone and the bend shows; a
     * clearer frame still takes the picture, or it would read as a sharp hole.
     */
    public float drawUnder(@NonNull Canvas canvas, @NonNull View glass, float left, float top,
                           float right, float bottom, int alpha, boolean chrome, int ownBlurDp,
                           int bendingFrameBlurDp) {
        int count = mBands.count();
        if (!groundInSight()) return Float.NaN;
        glass.getLocationOnScreen(mGlassAt);
        float glassLeftInWall = mGlassAt[0] + left - wallLeftOnScreen();
        float width = right - left;
        int pages = pageAlpha();
        for (int i = 0; i < count; i++) {
            int color = GlassGround.faded(GlassGround.faded(mBands.color(i), pages), alpha);
            if ((color >>> 24) == 0) continue;
            float x0 = GlassGround.spanLeft(mBands, i, glassLeftInWall, width);
            float x1 = GlassGround.spanRight(mBands, i, glassLeftInWall, width);
            if (x1 <= x0) continue;
            mGlassPaint.setColor(color);
            canvas.drawRect(left + x0, top, left + x1, bottom, mGlassPaint);
        }
        // The Wallpaper tint as it stands under this glass, whole: the windows are holes only in the
        // strip itself. A glass over a window (the palette grown from the bar, a sheet, a Floating
        // keyboard) darkens evenly, as its Live blur of the page reads, rather than showing each
        // window beneath as a sharp lighter shape. Panes draw no ground, so they never show it.
        if (tintInSight()) {
            canvas.save();
            canvas.clipRect(left, top, right, bottom);
            boolean onWindow = chrome && mChromeSeesWindow;
            int tintAlpha = !chrome ? alpha : onWindow ? alpha : alpha * chromeTintAlpha() / 255;
            boolean seesGlass = ownBlurDp <= mBareGlassBlurDp;
            mBareGlassAsTint = seesGlass && bendingFrameBlurDp >= mBareGlassBlurDp;
            drawTint(canvas, mGlassAt[0], mGlassAt[1], mGlassAt[0] + left, mGlassAt[1] + top,
                mGlassAt[0] + right, mGlassAt[1] + bottom, onWindow ? mWindowGround : mStackColor,
                tintAlpha, false, seesGlass ? alpha * (onWindow ? 255 : mBareGlassAlpha) / 255 : 0,
                chrome);
            mBareGlassAsTint = false;
            canvas.restore();
        }
        if (belowInSight()) drawBelow(canvas, left, top, right, bottom, mGlassAt, alpha, mGlassPaint);
        return glassLeftInWall;
    }

    /** Whether the strip is showing and has a ground for a glass to draw ({@link #drawUnder}). */
    boolean groundInSight() {
        return getVisibility() == View.VISIBLE
            && (mBands.count() > 0 || tintInSight() || belowInSight());
    }

    /**
     * Whether the strip paints more than one colour: a seam travels while the wall moves (two
     * stops' grounds differ), or the stack's bands are in sight. Live glass then draws it with the
     * pages, never over a frozen pages layer it would cover.
     */
    @Override
    public boolean groundsDiffer() {
        if (tintInSight() || belowInSight()) return true;
        for (int i = 1; i < mStops; i++) {
            if (mGrounds[i] != mGrounds[0]) return true;
        }
        return false;
    }

    /**
     * The one colour the strip paints over the window while {@link #groundsDiffer} is false:
     * Home's tint on Home, nothing once the stack has left it. Live glass carries it in its ground
     * layer, under the pages, so Home's swipes keep their frozen pages layer.
     */
    @Override
    public int evenGround() {
        if (getVisibility() != View.VISIBLE) return 0;
        return GlassGround.faded(homeGround(), pageAlpha());
    }

    /**
     * The ground a glass at {@code screenRect} shows ({@link #drawUnder}): the colour at its
     * centre, as {@link GroundBands} documents, the Wallpaper tint whole. Transparent before the
     * strip has a position.
     */
    public int groundUnder(@NonNull Rect screenRect) {
        return groundUnder(screenRect, false, false, 0);
    }

    /**
     * {@link #groundUnder} as a glass blurred at {@code glassBlurDp} shows it: a bare window's
     * glass, and the tint it lays, only when that glass is no blurrier ({@link #drawUnder}).
     */
    public int groundUnder(@NonNull Rect screenRect, int glassBlurDp) {
        return groundUnder(screenRect, false, false, glassBlurDp);
    }

    /** {@link #chromeGroundUnder} as a chrome glass blurred at {@code glassBlurDp} shows it. */
    public int chromeGroundUnder(@NonNull Rect screenRect, int glassBlurDp) {
        return groundUnder(screenRect, false, true, glassBlurDp);
    }

    /** The same under the keyboard's own glass, which {@link #setBelow}'s colour is laid over, not under. */
    public int keyboardGroundUnder(@NonNull Rect screenRect, int glassBlurDp, boolean chrome) {
        return readWithoutBelow(() -> groundUnder(screenRect, false, chrome, glassBlurDp));
    }

    /** {@link #groundUnder} for base chrome in the Floating style, whose glass lays no Workspace tint. */
    public int chromeGroundUnder(@NonNull Rect screenRect) {
        return groundUnder(screenRect, false, true, 0);
    }

    /**
     * The ground as the strip itself draws it under {@code screenRect}, each window a hole in the
     * tint: what a pane's own floor and veil, or text drawn straight on the wallpaper, stand on.
     */
    public int groundAsDrawn(@NonNull Rect screenRect) {
        return groundUnder(screenRect, true, false, 0);
    }

    private int groundUnder(@NonNull Rect screenRect, boolean holes, boolean chrome, int glassBlurDp) {
        float wallLeft = wallLeftOnScreen();
        int band = mBands.count() == 0 ? 0 : GlassGround.faded(
            mBands.groundUnder(screenRect.left - wallLeft, screenRect.right - wallLeft), pageAlpha());
        boolean onWindow = chrome && mChromeSeesWindow;
        int tint = stackGroundAt(screenRect.exactCenterX(), screenRect.exactCenterY(), holes,
            glassBlurDp <= mBareGlassBlurDp, onWindow ? mWindowGround : mStackColor,
            onWindow ? 255 : mBareGlassAlpha);
        if (chrome && !onWindow) tint = GlassGround.faded(tint, chromeTintAlpha());
        int ground = WorkspaceGround.over(tint, band);
        // Read as it will stand, not at the fade's share: the ink is chosen once, for the rest.
        int below = belowAt(screenRect);
        return below != 0 ? WorkspaceGround.over(below, ground) : ground;
    }

    /**
     * The Workspaces' tint at a screen point: as {@link #onDraw} draws it, the windows cut out,
     * with {@code holes}; as {@link #drawUnder} draws it into a glass, whole, without.
     */
    private int stackGroundAt(float screenX, float screenY, boolean holes, boolean seesGlass,
                              int color, int glassAlpha) {
        View stack = mStack;
        if (stack == null || !tintInSight()) return 0;
        stack.getLocationOnScreen(mStackAt);
        for (int i = 0; holes && i < mHoleCount; i++) {
            if (WorkspaceGround.inHole(mHoleNow, i, screenX, screenY)) return 0;
        }
        float x = screenX - mStackAt[0];
        float y = screenY - mStackAt[1];
        int tint;
        float over = groundOver(stack);
        if (x < 0f || x >= stack.getWidth() || !stackSideways() && (y < -over || y >= stackReach(stack))) {
            tint = WorkspaceGround.outside(homeGround(), color, mStackShare);
        } else {
            float extent = stackBands(stack, color);
            tint = extent <= 0f ? 0 : GlassGround.groundAt(mStackBands, stackSideways() ? x : y + over);
        }
        return seesGlass ? WorkspaceGround.over(tint, bareGlassInk(glassAlpha)) : tint;
    }

    /**
     * The tint the bare window's glass lays, as far as it shows (its fade, and the Workspace's
     * share of the screen): what the ink reads under the tint. Read at rest, never per frame.
     */
    private int bareGlassInk() {
        return bareGlassInk(mBareGlassAlpha);
    }

    /** {@link #bareGlassInk()} with the glass showing at {@code glassAlpha}. */
    private int bareGlassInk(int glassAlpha) {
        if (mBareGlass == null || (mBareGlassInk >>> 24) == 0) return 0;
        float share = Math.max(0f, Math.min(1f, mStackShare));
        return GlassGround.faded(mBareGlassInk, Math.round(glassAlpha * share));
    }

    /** The ground the chrome cards stand on where the Workspace stands: the window's, or the tint. */
    private int chromeColor() {
        return mChromeSeesWindow ? mWindowGround : mStackColor;
    }

    /** How much of the window's glass shows under a chrome card laying {@code chrome} of its ground. */
    private int chromeGlassAlpha(int chrome) {
        return mChromeSeesWindow ? 255 : mBareGlassAlpha * chrome / 255;
    }

    private boolean stackSideways() {
        return mStackSide == PlaceSide.RIGHT;
    }

    /** {@link #stackBands(View)} with {@code color} where the Workspace stands. */
    private float stackBands(@NonNull View stack, int color) {
        float extent = stackSideways() ? stack.getWidth() : groundOver(stack) + stackReach(stack);
        if (extent > 0f) {
            WorkspaceGround.bands(mStackBands, mStackGrounds, homeGround(), color,
                mStackSide == PlaceSide.ABOVE, mStackShare, extent, mFeatherPx);
        }
        return extent;
    }

    private float wallLeftOnScreen() {
        View wall = mWall;
        if (wall == null) return 0f;
        wall.getLocationOnScreen(mWallAt);
        return mWallAt[0];
    }

    /** How a glass that stands over the ground shows a bare window's glass there ({@link #drawUnder}). */
    enum Shown {
        /** As this view draws it. */
        PICTURE,
        /** The tint it lays alone: the glass's own frame holds that picture already. */
        TINT,
        /** None of it: a blurrier glass keeps its own frost. */
        NONE
    }

    /** How far a window may reach under a glass that ends at its edge, dp: their edges meet on the way, a px apart. */
    private static final float MEETS_DP = 4f;

    /**
     * How a glass at {@code glass}, blurred at {@code blurDp}, whose frame bends, shows a bare
     * window's glass: what {@link #drawUnder} lays into one on the stored frame. A glass over a
     * window as well as the ground round it takes the picture, which is one with the window's. One
     * that stands below where the lone window ends at rest (the Dock, the keyboard) never does: a
     * window sliding past under it would change its colour at once, and back.
     */
    @NonNull
    Shown shown(@NonNull View glass, int blurDp) {
        if (mBareGlass == null || blurDp < mBareGlassBlurDp) return Shown.PICTURE;
        glass.getLocationOnScreen(mGlassAt);
        float meets = MEETS_DP * getResources().getDisplayMetrics().density;
        Shown ground = blurDp == mBareGlassBlurDp ? Shown.TINT : Shown.NONE;
        if (mGlassAt[1] >= mBelowTop - meets) return ground;
        for (int i = 0; i < mWindowHoleCount; i++) {
            int at = i * WorkspaceGround.HOLE_STRIDE;
            if (mHoleNow[at] < mGlassAt[0] + glass.getWidth() - meets
                && mHoleNow[at + 2] > mGlassAt[0] + meets
                && mHoleNow[at + 1] < mGlassAt[1] + glass.getHeight() - meets
                && mHoleNow[at + 3] > mGlassAt[1] + meets) return Shown.PICTURE;
        }
        return ground;
    }

    /** This view as {@link Shown#TINT} and {@link Shown#NONE} have it, for the Live pictures over it; made when one asks. */
    @Nullable private RenderNode mShownTint;
    @Nullable private RenderNode mShownNone;

    @Nullable
    @RequiresApi(Build.VERSION_CODES.Q)
    @Override
    public RenderNode shownTo(@NonNull View glass, float blurRadiusPx) {
        Shown shown = shown(glass, Math.round(blurRadiusPx / getResources().getDisplayMetrics().density));
        if (shown == Shown.PICTURE) return null;
        RenderNode node = shown == Shown.TINT ? mShownTint : mShownNone;
        if (node == null) {
            node = new RenderNode("GroundStrip.shown");
            // The strip draws its cover, which reaches past its own bounds.
            node.setClipToBounds(false);
            if (shown == Shown.TINT) mShownTint = node;
            else mShownNone = node;
        }
        if (!node.hasDisplayList()) recordShown(node, shown);
        return node;
    }

    /** {@link #overWindows}; made when a picture asks. */
    @Nullable private RenderNode mOverWindows;

    @Nullable
    @RequiresApi(Build.VERSION_CODES.Q)
    @Override
    public RenderNode overWindows() {
        if (mOverWindows == null) {
            mOverWindows = new RenderNode("GroundStrip.overWindows");
            mOverWindows.setClipToBounds(false);
        }
        if (!mOverWindows.hasDisplayList()) recordOverWindows(mOverWindows);
        return mOverWindows;
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private void recordOverWindows(@NonNull RenderNode node) {
        node.setPosition(0, 0, getWidth(), getHeight());
        android.graphics.RecordingCanvas canvas = node.beginRecording(getWidth(), getHeight());
        try {
            drawOverWindows(canvas);
        } finally {
            node.endRecording();
        }
    }

    /**
     * The Workspaces' tint inside each hole it is cut by, the windows ({@link #setStackHoles}) and the chrome's cards
     * ({@link #setChromeCard}), as a glass over them shows it ({@link #drawUnder}): what is left of it where a window
     * that fades or a card already stands on a share. Round a bare window the tint is that window's own ground, which
     * the window wears itself.
     */
    void drawOverWindows(@NonNull Canvas canvas) {
        if (getVisibility() != VISIBLE || !tintInSight() || (mStackColor >>> 24) == 0) return;
        getLocationOnScreen(mOwn);
        boolean covered = !mCover.isEmpty();
        float left = covered ? mCover.left : mOwn[0];
        float top = covered ? mCover.top : mOwn[1];
        float right = covered ? mCover.right : mOwn[0] + getWidth();
        float bottom = covered ? mCover.bottom : mOwn[1] + getHeight();
        float tint = (mStackColor >>> 24) / 255f * (1f - mStackBare);
        for (int i = 0; i < mHoleCount; i++) {
            float laid = laidIn(i);
            // Over the share already there, so that the two together are the whole tint.
            int alpha = laid >= 1f ? 0
                : Math.round(255f * (1f - mStackBare) * (1f - laid) / (1f - tint * laid));
            if (alpha <= 0) continue;
            tintPath();
            canvas.save();
            canvas.translate(-mOwn[0], -mOwn[1]);
            canvas.clipPath(mHolePaths[i]);
            // Where two overlap it is one place, and the tint is laid there once: a card's, as it lies over the
            // windows, else a whole window's, in which one that fades leaves nothing.
            for (int j = 0; j < mHoleCount; j++) {
                if (j == i) continue;
                boolean jCard = j >= mWindowHoleCount, iCard = i >= mWindowHoleCount;
                boolean jFades = !jCard && laidIn(j) > 0f, iFades = !iCard && laid > 0f;
                if (jCard != iCard ? jCard : jFades != iFades ? iFades : j < i) canvas.clipOutPath(mHolePaths[j]);
            }
            // Where a window dissolves the tint is in already, by as much as the window has gone.
            boolean fades = dissolves(i);
            if (fades) {
                int at = i * WorkspaceGround.HOLE_STRIDE;
                canvas.saveLayer(mHoleNow[at], mHoleNow[at + 1], mHoleNow[at + 2], mHoleNow[at + 3], null);
            }
            canvas.translate(mOwn[0], mOwn[1]);
            drawTint(canvas, mOwn[0], mOwn[1], left, top, right, bottom, mStackColor, alpha, false, 0);
            canvas.translate(-mOwn[0], -mOwn[1]);
            if (fades) {
                eraseSides(canvas, i);
                canvas.restore();
            }
            canvas.restore();
        }
    }

    /** Whether hole {@code i} is a window with a side that dissolves ({@link Holes#fades}). */
    private boolean dissolves(int i) {
        if (i >= mWindowHoleCount) return false;
        int at = i * WorkspaceGround.FADE_STRIDE + 4;
        return mFadeNow[at] > 0f || mFadeNow[at + 1] > 0f || mFadeNow[at + 2] > 0f || mFadeNow[at + 3] > 0f;
    }

    /** Takes what {@code canvas} (in screen px) holds away as window {@code i} dissolves, on the window's own curve. */
    private void eraseSides(@NonNull Canvas canvas, int i) {
        int at = i * WorkspaceGround.FADE_STRIDE;
        System.arraycopy(mFadeNow, at + 4, mReachScratch, 0, 4);
        mFade.erase(canvas, mReachScratch, mFadeNow[at], mFadeNow[at + 1], mFadeNow[at + 2], mFadeNow[at + 3]);
    }

    /**
     * The ground coming in where window {@code i} dissolves, by as much as the window has gone, so its
     * edge ends in the same ground as the margin beside it. A band a side, each less those before it,
     * so a corner two fades share is laid once; only a band's own size is drawn into a layer.
     */
    private void drawDissolving(@NonNull Canvas canvas, int i, float left, float top, float right, float bottom,
                                int glassAlpha) {
        float laid = laidIn(i);
        if (laid >= 1f) return;
        float tint = (mStackColor >>> 24) / 255f;
        int alpha = Math.round(255f * (1f - laid) / (1f - tint * laid));
        int hole = i * WorkspaceGround.HOLE_STRIDE;
        int fade = i * WorkspaceGround.FADE_STRIDE;
        // What no band has taken yet.
        float l = mHoleNow[hole];
        float t = mHoleNow[hole + 1];
        float r = mHoleNow[hole + 2];
        float b = mHoleNow[hole + 3];
        for (int side = 0; side < 4 && l < r && t < b; side++) {
            float reach = mFadeNow[fade + 4 + side];
            if (reach <= 0f) continue;
            float edge = mFadeNow[fade + side];
            float bandLeft = l;
            float bandTop = t;
            float bandRight = r;
            float bandBottom = b;
            // On whole pixels, so two bands meet without a seam.
            switch (side) {
                case 0: l = bandRight = Math.min(r, Math.round(edge + reach)); break;
                case 1: t = bandBottom = Math.min(b, Math.round(edge + reach)); break;
                case 2: r = bandLeft = Math.max(l, Math.round(edge - reach)); break;
                default: b = bandTop = Math.max(t, Math.round(edge - reach)); break;
            }
            if (bandLeft >= bandRight || bandTop >= bandBottom) continue;
            int save = canvas.save();
            canvas.translate(-mOwn[0], -mOwn[1]);
            canvas.clipRect(bandLeft, bandTop, bandRight, bandBottom);
            for (int j = 0; j < mHoleCount; j++) {
                int at = j * WorkspaceGround.HOLE_STRIDE;
                if (j != i && mHoleNow[at] < bandRight && mHoleNow[at + 2] > bandLeft
                    && mHoleNow[at + 1] < bandBottom && mHoleNow[at + 3] > bandTop) canvas.clipOutPath(mHolePaths[j]);
            }
            canvas.saveLayer(bandLeft, bandTop, bandRight, bandBottom, null);
            canvas.translate(mOwn[0], mOwn[1]);
            drawTint(canvas, mOwn[0], mOwn[1], left, top, right, bottom, mStackColor, alpha, false, glassAlpha);
            canvas.translate(-mOwn[0], -mOwn[1]);
            canvas.saveLayer(bandLeft, bandTop, bandRight, bandBottom, mTakePaint);
            canvas.drawColor(0xFF000000);
            eraseSides(canvas, i);
            canvas.restoreToCount(save);
        }
    }

    /** How much of the Workspaces' tint this view itself lays in hole {@code i}, 0 to 1. */
    private float laidIn(int i) {
        if (i < mWindowHoleCount) return mHoleNow[i * WorkspaceGround.HOLE_STRIDE + 5];
        return mChromeSeesWindow ? 0f : chromeTintAlpha() / 255f;
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private void recordAgain(@Nullable RenderNode node, @NonNull Shown shown) {
        if (node != null && node.hasDisplayList()) recordShown(node, shown);
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private void recordShown(@NonNull RenderNode node, @NonNull Shown shown) {
        node.setPosition(0, 0, getWidth(), getHeight());
        android.graphics.RecordingCanvas canvas = node.beginRecording(getWidth(), getHeight());
        try {
            drawAs(canvas, shown);
        } finally {
            node.endRecording();
        }
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        drawAs(canvas, Shown.PICTURE);
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return;
        // The Live pictures hold these: they move with the view, not recorded again themselves. One no
        // picture holds has lost its list, and is recorded when the next asks (shownTo).
        recordAgain(mShownTint, Shown.TINT);
        recordAgain(mShownNone, Shown.NONE);
        if (mOverWindows != null && mOverWindows.hasDisplayList()) recordOverWindows(mOverWindows);
    }

    /** Draws the strip with a bare window's glass as {@code shown} has it. */
    void drawAs(@NonNull Canvas canvas, @NonNull Shown shown) {
        mBareGlassAsTint = shown == Shown.TINT;
        try {
            drawStrip(canvas, shown == Shown.PICTURE
                || shown == Shown.TINT && (mBareGlassInk >>> 24) != 0);
        } finally {
            mBareGlassAsTint = false;
        }
    }

    private void drawStrip(@NonNull Canvas canvas, boolean bareGlass) {
        int count = mBands.count();
        getLocationOnScreen(mOwn);
        float wallLeft = wallLeftOnScreen() - mOwn[0];
        boolean covered = !mCover.isEmpty();
        float left = covered ? mCover.left - mOwn[0] : 0f;
        float right = covered ? mCover.right - mOwn[0] : getWidth();
        float top = covered ? mCover.top - mOwn[1] : 0f;
        float bottom = covered ? mCover.bottom - mOwn[1] : getHeight();
        int pages = pageAlpha();
        for (int i = 0; i < count; i++) {
            int color = GlassGround.faded(mBands.color(i), pages);
            if ((color >>> 24) == 0) continue;
            float x0 = wallLeft + mBands.start(i);
            float x1 = wallLeft + mBands.end(i);
            if (i == 0) x0 = Math.min(left, x0);
            if (i == count - 1) x1 = Math.max(right, x1);
            mPaint.setColor(color);
            canvas.drawRect(x0, top, x1, bottom, mPaint);
        }
        if (tintInSight()) {
            drawTint(canvas, mOwn[0], mOwn[1], left + mOwn[0], top + mOwn[1], right + mOwn[0],
                bottom + mOwn[1], mStackColor, 255, true, bareGlass ? mBareGlassAlpha : 0);
            // A window that fades: the ground comes in behind it.
            for (int i = 0; i < mWindowHoleCount; i++) {
                float shown = mHoleNow[i * WorkspaceGround.HOLE_STRIDE + 5];
                if (shown <= 0f) continue;
                tintPath();
                canvas.save();
                canvas.translate(-mOwn[0], -mOwn[1]);
                canvas.clipPath(mHolePaths[i]);
                for (int j = 0; j < mHoleCount; j++) if (j != i) canvas.clipOutPath(mHolePaths[j]);
                canvas.translate(mOwn[0], mOwn[1]);
                drawTint(canvas, mOwn[0], mOwn[1], left + mOwn[0], top + mOwn[1], right + mOwn[0],
                    bottom + mOwn[1], mStackColor, Math.round(255f * shown), false,
                    bareGlass ? Math.round(mBareGlassAlpha * shown) : 0);
                canvas.restore();
            }
            for (int i = 0; i < mWindowHoleCount; i++) {
                if (!dissolves(i)) continue;
                tintPath();
                drawDissolving(canvas, i, left + mOwn[0], top + mOwn[1], right + mOwn[0], bottom + mOwn[1],
                    bareGlass ? mBareGlassAlpha : 0);
            }
            // The chrome cards are holes; part way from Home, or under a bare window's ground,
            // they still show the part their glass lays (chromeTintAlpha), as a stored one does.
            // Standing on the front window, they show its glass and ground where the Workspace does.
            int chrome = mChromeSeesWindow ? 255 : chromeTintAlpha();
            if (mHoleCount > mWindowHoleCount && chrome > 0) {
                tintPath();
                // A card at a time: the cards apart in one clip would be drawn into a mask the
                // size of them all, on the CPU, every frame the wallpaper moves. Each leaves out
                // the cards before it, so where cards overlap the ground is laid once.
                for (int i = mWindowHoleCount; i < mHoleCount; i++) {
                    canvas.save();
                    canvas.translate(-mOwn[0], -mOwn[1]);
                    canvas.clipPath(mHolePaths[i]);
                    for (int j = mWindowHoleCount; j < i; j++) canvas.clipOutPath(mHolePaths[j]);
                    canvas.translate(mOwn[0], mOwn[1]);
                    drawTint(canvas, mOwn[0], mOwn[1], left + mOwn[0], top + mOwn[1], right + mOwn[0],
                        bottom + mOwn[1], chromeColor(), chrome, false,
                        bareGlass ? chromeGlassAlpha(chrome) : 0, true);
                    canvas.restore();
                }
            }
        }
        if (belowInSight()) drawBelow(canvas, left, top, right, bottom, mOwn, 255, mPaint);
    }

    /**
     * The Wallpaper tint ({@link WorkspaceGround}) over the screen rect {@code coverLeft..}, drawn
     * into {@code canvas} whose origin stands at ({@code originX}, {@code originY}) on screen, at
     * {@code alpha} of its own: inside the Workspaces' view and over it, and under it on a step
     * sideways, Home's where Home stands and the Workspace's where the Workspace stands, outside that
     * one turning into the other by the share,
     * the windows cut out when {@code holes}. Under it, a bare window's glass at {@code glassAlpha}
     * (0 for none) where the Workspace stands. Allocates nothing.
     */
    private void drawTint(@NonNull Canvas canvas, float originX, float originY, float coverLeft,
                          float coverTop, float coverRight, float coverBottom, int color, int alpha,
                          boolean holes, int glassAlpha) {
        drawTint(canvas, originX, originY, coverLeft, coverTop, coverRight, coverBottom, color, alpha,
            holes, glassAlpha, false);
    }

    /**
     * {@link #drawTint}, or with {@code asOutside} for base chrome: the chrome stays while the
     * stack moves, so it wears the tint as where no Workspace stands, Home's turning into the
     * Workspace's by the share, and the bare window's glass at the share, whatever part of a
     * Workspace passes beneath it. A slide's slow end, the last strip of a Workspace behind the
     * Dock, no longer keeps the Dock dark after the rest of the screen is Home (the developer,
     * 2026-12-20). At rest it is what the bands give: the share is whole on a Workspace.
     */
    private void drawTint(@NonNull Canvas canvas, float originX, float originY, float coverLeft,
                          float coverTop, float coverRight, float coverBottom, int color, int alpha,
                          boolean holes, int glassAlpha, boolean asOutside) {
        View stack = mStack;
        if (stack == null) return;
        float extent = stackBands(stack, color);
        if (extent <= 0f) return;
        if (holes && holesCrossing(stack) > MAX_CLIPPED_HOLES) {
            // More windows than the GPU clips by itself: the tint whole in one layer, then the
            // windows erased from it, rather than a clip it would draw into a mask on the CPU.
            tintPath();
            canvas.save();
            canvas.translate(-originX, -originY);
            int layer = canvas.saveLayer(coverLeft, coverTop, coverRight, coverBottom, null);
            canvas.translate(originX, originY);
            drawTint(canvas, originX, originY, coverLeft, coverTop, coverRight, coverBottom, color,
                alpha, false, glassAlpha, asOutside);
            canvas.translate(-originX, -originY);
            for (int i = 0; i < mHoleCount; i++) canvas.drawPath(mHolePaths[i], mErasePaint);
            canvas.restoreToCount(layer);
            canvas.restore();
            return;
        }
        if (asOutside) {
            float share = Math.max(0f, Math.min(1f, mStackShare));
            getLocationOnScreen(mBareAt);
            canvas.save();
            canvas.translate(-originX, -originY);
            int glass = Math.round(glassAlpha * share);
            if (mBareGlass != null && glass > 0) {
                int layer = glass < 255 ? canvas.saveLayerAlpha(coverLeft, coverTop, coverRight,
                    coverBottom, glass) : canvas.save();
                glassRect(canvas, coverLeft, coverTop, coverRight, coverBottom, holes);
                canvas.restoreToCount(layer);
            }
            int outside = GlassGround.faded(WorkspaceGround.outside(homeGround(), color, share), alpha);
            if ((outside >>> 24) != 0) tintRect(canvas, coverLeft, coverTop, coverRight, coverBottom, outside, holes);
            canvas.restore();
            return;
        }
        float over = groundOver(stack);
        float sy0 = mStackAt[1] - over;
        float sx0 = mStackAt[0];
        float sx1 = sx0 + stack.getWidth();
        float sy1 = mStackAt[1] + stackReach(stack);
        if (stackSideways()) {
            // What lies over and under its view comes in with the Workspace, along the same seam.
            sy0 = Math.min(sy0, coverTop);
            sy1 = Math.max(sy1, coverBottom);
        }
        canvas.save();
        canvas.translate(-originX, -originY);
        if (mBareGlass != null && glassAlpha > 0) {
            drawBareGlass(canvas, extent, sx0, sy0, sx1, sy1, coverLeft, coverTop, coverRight,
                coverBottom, glassAlpha, holes);
        }
        int outside = GlassGround.faded(
            WorkspaceGround.outside(homeGround(), color, mStackShare), alpha);
        if ((outside >>> 24) != 0) {
            if (sy0 > coverTop) tintRect(canvas, coverLeft, coverTop, coverRight, sy0, outside, holes);
            if (sy1 < coverBottom) tintRect(canvas, coverLeft, sy1, coverRight, coverBottom, outside, holes);
            if (sx0 > coverLeft) tintRect(canvas, coverLeft, sy0, sx0, sy1, outside, holes);
            if (sx1 < coverRight) tintRect(canvas, sx1, sy0, coverRight, sy1, outside, holes);
        }
        for (int i = 0; i < mStackBands.count(); i++) {
            int band = GlassGround.faded(mStackBands.color(i), alpha);
            if ((band >>> 24) == 0) continue;
            float a = mStackBands.start(i);
            float b = mStackBands.end(i);
            if (stackSideways()) tintRect(canvas, sx0 + a, sy0, sx0 + b, sy1, band, holes);
            else tintRect(canvas, sx0, sy0 + a, sx1, sy0 + b, band, holes);
        }
        canvas.restore();
    }

    /**
     * The bare window's glass under the tint, in screen px ({@code canvas} is): where the Workspace
     * stands in the stack's view, by the same seam as the tint, and outside the view by the share,
     * at {@code alpha} of its own. At rest every part shows whole or not at all, each drawn in its
     * clip; part way (a seam, a share, a fade) a part that shows in part takes a layer of its own
     * size, and the seam's steps one between them: a layer the size of the screen cost a phone's
     * GPU more than all the rest of a slide's frame (pong, 12-23). Allocates nothing.
     */
    private void drawBareGlass(@NonNull Canvas canvas, float extent, float sx0, float sy0, float sx1,
                               float sy1, float coverLeft, float coverTop, float coverRight,
                               float coverBottom, int alpha, boolean holes) {
        getLocationOnScreen(mBareAt);
        int outside = Math.round(alpha * Math.max(0f, Math.min(1f, mStackShare)));
        WorkspaceGround.bands(mBareBands, mBareGrounds, 0, 0xFF000000, mStackSide == PlaceSide.ABOVE,
            mStackShare, extent, mFeatherPx);
        boolean whole = outside == 0 || outside == 255;
        for (int i = 0; whole && i < mBareBands.count(); i++) {
            int a = bareBandAlpha(i, alpha);
            whole = a == 0 || a == 255;
        }
        if (whole) {
            if (outside > 0) {
                if (sy0 > coverTop) glassRect(canvas, coverLeft, coverTop, coverRight, sy0, holes);
                if (sy1 < coverBottom) glassRect(canvas, coverLeft, sy1, coverRight, coverBottom, holes);
                if (sx0 > coverLeft) glassRect(canvas, coverLeft, sy0, sx0, sy1, holes);
                if (sx1 < coverRight) glassRect(canvas, sx1, sy0, coverRight, sy1, holes);
            }
            for (int i = 0; i < mBareBands.count(); i++) {
                if ((mBareBands.color(i) >>> 24) * alpha / 255 == 0) continue;
                float from = mBareBands.start(i);
                float to = mBareBands.end(i);
                if (stackSideways()) glassRect(canvas, sx0 + from, sy0, sx0 + to, sy1, holes);
                else glassRect(canvas, sx0, sy0 + from, sx1, sy0 + to, holes);
            }
            return;
        }
        if (sy0 > coverTop) glassPart(canvas, coverLeft, coverTop, coverRight, sy0, outside, holes);
        if (sy1 < coverBottom) glassPart(canvas, coverLeft, sy1, coverRight, coverBottom, outside, holes);
        if (sx0 > coverLeft) glassPart(canvas, coverLeft, sy0, sx0, sy1, outside, holes);
        if (sx1 < coverRight) glassPart(canvas, sx1, sy0, coverRight, sy1, outside, holes);
        int count = mBareBands.count();
        for (int i = 0; i < count; ) {
            int end = i + 1;
            // The seam's feather is many thin steps, one after the other.
            if (bareBandAlpha(i, alpha) % 255 != 0) {
                while (end < count && bareBandAlpha(end, alpha) % 255 != 0) end++;
            }
            float from = mBareBands.start(i);
            float to = mBareBands.end(end - 1);
            float left = stackSideways() ? sx0 + from : sx0;
            float top = stackSideways() ? sy0 : sy0 + from;
            float right = stackSideways() ? sx0 + to : sx1;
            float bottom = stackSideways() ? sy1 : sy0 + to;
            if (end - i == 1) {
                glassPart(canvas, left, top, right, bottom, bareBandAlpha(i, alpha), holes);
            } else {
                glassSteps(canvas, left, top, right, bottom, i, end, sx0, sy0, alpha, holes);
            }
            i = end;
        }
    }

    /** How much of the bare glass shows in its band {@code i}, at {@code alpha} of its own. */
    private int bareBandAlpha(int i, int alpha) {
        return (mBareBands.color(i) >>> 24) * alpha / 255;
    }

    /** One screen rect of the bare glass at {@code alpha}, in a layer of its size unless it is whole. */
    private void glassPart(@NonNull Canvas canvas, float left, float top, float right, float bottom,
                           int alpha, boolean holes) {
        if (alpha <= 0 || right <= left || bottom <= top) return;
        // Past the GPU's own clips the windows are erased from a layer ({@link #MAX_CLIPPED_HOLES}).
        boolean erase = holes && mHoleCount > MAX_CLIPPED_HOLES;
        if (alpha >= 255 && !erase) {
            glassRect(canvas, left, top, right, bottom, holes);
            return;
        }
        int layer = canvas.saveLayerAlpha(left, top, right, bottom, alpha);
        glassRect(canvas, left, top, right, bottom, holes && !erase);
        if (erase) eraseHoles(canvas);
        canvas.restoreToCount(layer);
    }

    /** The bare glass over bands {@code from} to {@code to}, each at its own alpha: the glass drawn once. */
    private void glassSteps(@NonNull Canvas canvas, float left, float top, float right, float bottom,
                            int from, int to, float sx0, float sy0, int alpha, boolean holes) {
        boolean erase = holes && mHoleCount > MAX_CLIPPED_HOLES;
        int save = canvas.save();
        canvas.clipRect(left, top, right, bottom);
        if (holes && mHoleCount > 0 && !erase) clipOutHoles(canvas);
        // The steps' alphas first; then the glass, kept only there.
        canvas.saveLayer(left, top, right, bottom, null);
        for (int i = from; i < to; i++) {
            float a = mBareBands.start(i);
            float b = mBareBands.end(i);
            if (stackSideways()) maskRect(canvas, sx0 + a, top, sx0 + b, bottom, bareBandAlpha(i, alpha));
            else maskRect(canvas, left, sy0 + a, right, sy0 + b, bareBandAlpha(i, alpha));
        }
        int glassLayer = canvas.saveLayer(left, top, right, bottom, mGlassInPaint);
        drawGlass(canvas);
        canvas.restoreToCount(glassLayer);
        if (erase) eraseHoles(canvas);
        canvas.restoreToCount(save);
    }

    /** Takes the windows out of the layer being drawn. */
    private void eraseHoles(@NonNull Canvas canvas) {
        tintPath();
        for (int i = 0; i < mHoleCount; i++) canvas.drawPath(mHolePaths[i], mErasePaint);
    }

    /** One part's alpha in the mask layer. */
    private void maskRect(@NonNull Canvas canvas, float left, float top, float right, float bottom, int alpha) {
        if (right <= left || bottom <= top) return;
        mMaskPaint.setAlpha(alpha);
        canvas.drawRect(left, top, right, bottom, mMaskPaint);
    }

    /** One screen rect of the bare glass, whole, the windows cut out when {@code holes}. */
    private void glassRect(@NonNull Canvas canvas, float left, float top, float right, float bottom,
                           boolean holes) {
        if (mBareGlass == null || right <= left || bottom <= top) return;
        int save = canvas.save();
        canvas.clipRect(left, top, right, bottom);
        if (holes && mHoleCount > 0) clipOutHoles(canvas);
        drawGlass(canvas);
        canvas.restoreToCount(save);
    }

    /**
     * The glass, aimed at this view: its origin drawn at this view's place on screen. Its bounds
     * are the whole cover, set only when that moves; the caller's clips cut it.
     */
    private void drawGlass(@NonNull Canvas canvas) {
        Drawable glass = mBareGlass;
        if (glass == null) return;
        if (mBareGlassAsTint) {
            // In the parts' clips and layers, as the picture would be: its tint alone.
            if ((mBareGlassInk >>> 24) != 0) canvas.drawColor(mBareGlassInk);
            return;
        }
        int save = canvas.save();
        canvas.translate(mBareAt[0], mBareAt[1]);
        int l = mCover.isEmpty() ? 0 : Math.min(0, mCover.left - mBareAt[0]);
        int t = mCover.isEmpty() ? 0 : Math.min(0, mCover.top - mBareAt[1]);
        int r = mCover.isEmpty() ? getWidth() : Math.max(getWidth(), mCover.right - mBareAt[0]);
        int b = mCover.isEmpty() ? getHeight() : Math.max(getHeight(), mCover.bottom - mBareAt[1]);
        Rect bounds = glass.getBounds();
        if (bounds.left != l || bounds.top != t || bounds.right != r || bounds.bottom != b)
            glass.setBounds(l, t, r, b);
        for (int i = 0; i < 4; i++) mBareCurveOwn[i] = mBareCurveRect[i] - mBareAt[i & 1];
        ScreenCurve.apply(glass, mBareCurve * mStackBare, mBareCurveOwn);
        glass.draw(canvas);
        canvas.restoreToCount(save);
    }

    /** One screen rect of the tint, the windows cut out of it when {@code holes}, edges smoothed. */
    private void tintRect(@NonNull Canvas canvas, float left, float top, float right, float bottom,
                          int color, boolean holes) {
        if (right <= left || bottom <= top) return;
        mTintPaint.setColor(color);
        if (!holes || mHoleCount == 0) {
            canvas.drawRect(left, top, right, bottom, mTintPaint);
            return;
        }
        canvas.save();
        canvas.clipRect(left, top, right, bottom);
        clipOutHoles(canvas);
        canvas.drawRect(left, top, right, bottom, mTintPaint);
        canvas.restore();
    }

    /**
     * Windows clipped out one by one at most; past it the GPU would draw the clip into a mask on
     * the CPU (pong 2026-12-20: six windows brought the screen-sized mask back), so the tint is
     * drawn whole into a layer and the windows erased from it.
     */
    private static final int MAX_CLIPPED_HOLES = 4;

    /**
     * The holes that cross {@code stack}'s place on screen, where the tint is clipped: the GPU
     * leaves out a clip that misses what is drawn, so only these count toward its budget.
     */
    private int holesCrossing(@NonNull View stack) {
        if (mHoleCount <= MAX_CLIPPED_HOLES) return mHoleCount;
        stack.getLocationOnScreen(mStackAt);
        float left = mStackAt[0];
        float top = mStackAt[1];
        float right = left + stack.getWidth();
        float bottom = top + stackReach(stack);
        int crossing = 0;
        for (int i = 0; i < mHoleCount; i++) {
            int at = i * WorkspaceGround.HOLE_STRIDE;
            if (mHoleNow[at] < right && mHoleNow[at + 2] > left && mHoleNow[at + 1] < bottom
                && mHoleNow[at + 3] > top) crossing++;
        }
        return crossing;
    }

    @NonNull
    private static Paint erasePaint() {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
        return paint;
    }

    @NonNull
    private static Paint takePaint() {
        Paint paint = new Paint();
        paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
        return paint;
    }

    @NonNull
    private static Path[] newPaths(int count) {
        Path[] paths = new Path[count];
        for (int i = 0; i < count; i++) paths[i] = new Path();
        return paths;
    }

    /**
     * Takes the windows out of {@code canvas}'s clip, inside the screen the strip covers. One
     * rounded rect at a time, which the GPU clips by itself: the screen less the windows as one
     * path was drawn into a mask the size of the screen on the CPU and sent to the GPU on every
     * frame drawn, every frame under a moving wallpaper.
     */
    private void clipOutHoles(@NonNull Canvas canvas) {
        tintPath();
        canvas.clipRect(mTintPathCover);
        for (int i = 0; i < mHoleCount; i++) canvas.clipOutPath(mHolePaths[i]);
    }

    /** The screen with the windows cut out, built again only when they moved. */
    private void tintPath() {
        getLocationOnScreen(mOwn);
        int left = Math.min(mOwn[0], mCover.isEmpty() ? mOwn[0] : mCover.left);
        int top = Math.min(mOwn[1], mCover.isEmpty() ? mOwn[1] : mCover.top);
        int right = Math.max(mOwn[0] + getWidth(), mCover.isEmpty() ? 0 : mCover.right);
        int bottom = Math.max(mOwn[1] + getHeight(), mCover.isEmpty() ? 0 : mCover.bottom);
        if (!mTintPathStale && mTintPathCover.left == left && mTintPathCover.top == top
            && mTintPathCover.right == right && mTintPathCover.bottom == bottom) {
            return;
        }
        mTintPathCover.set(left, top, right, bottom);
        mTintPathStale = false;
        for (int i = 0; i < mHoleCount; i++) {
            mHolePaths[i].rewind();
            if (dissolves(i)) WorkspaceGround.addWindow(mHolePaths[i], mHoleNow, mFadeNow, i, mRadiiScratch);
            else WorkspaceGround.addHole(mHolePaths[i], mHoleNow, i);
        }
    }
}
