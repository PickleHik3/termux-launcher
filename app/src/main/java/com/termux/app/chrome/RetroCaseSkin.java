package com.termux.app.chrome;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import java.util.Collections;
import java.util.Objects;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * The {@link RetroCase} as the chrome wears it: which one, how far it has come in with the
 * Workspace, and every piece of it drawn, so no surface has a drawing of its own nor knows which
 * {@link RetroCase.Finish} is worn. A surface draws its glass while {@link #hides} is false and then
 * asks for its piece, which lies over it at {@link #share}. One per window; allocates nothing per
 * draw, and runs nothing by itself.
 */
public final class RetroCaseSkin {

    /** The light on a piece's top edge, and the foot a raised one stands on, dp. */
    private static final float EDGE_DP = 1f;
    private static final float FOOT_DP = 2f;
    /** The short line under a tool that is on, and how far it stands up from the piece's foot, dp. */
    private static final float LIGHT_LINE_WIDTH_DP = 14f;
    private static final float LIGHT_LINE_DP = 2f;
    /** The light beside the workspace in front, dp. */
    private static final float DOT_DP = 1.5f;
    /** What the recess of the workspace in front reaches out before its picture, for the light there. */
    private static final float DOT_ROOM_DP = 5f;
    /** The TFT's matrix: how far its lines stand apart, dp, and their shade. */
    private static final float CELL_DP = 3f;
    private static final int CELL_LINE = 0x38030E1D;
    /** Where Starfield's light gathers: the slab's top left, and its bottom right. */
    private static final int GLOW_NEAR = 0xFF1E4260;
    private static final int GLOW_FAR = 0xFF42335C;

    private final float mDensity;
    /** The case as picked, and the bars' and the keyboard's as they are let through ({@link RetroCase#through}). */
    @Nullable private RetroCase mPicked;
    @Nullable private RetroCase mCase;
    @Nullable private RetroCase mKeyboardCase;
    private float mShare;
    /** Each slab's Opacity, percent: as asked, and as its print lets it be. */
    private int mBarsAsked = 100;
    private int mBarsPercent = 100;
    private int mKeyboardAsked = 100;
    private int mKeyboardPercent = 100;
    /** What lies under the bars ({@link #setGround}). */
    private int mCover;
    @ColorInt private int mUnderDock;
    @ColorInt private int mUnderTop;
    private double mReads;
    @Nullable private Runnable mGroundReader;
    @Nullable private Runnable mOnPrintChanged;
    @NonNull private final Set<View> mWearers = Collections.newSetFromMap(new WeakHashMap<>());
    @NonNull private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final Paint mLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final Paint mShaded = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final Matrix mAt = new Matrix();
    @NonNull private final RectF mRect = new RectF();
    /** Light from above, dark below, over a unit height; stretched to each slab. */
    @NonNull private final LinearGradient mFall = new LinearGradient(0f, 0f, 0f, 1f,
        new int[] {0x16FFFFFF, 0x00FFFFFF, 0x00000000, 0x2A000000}, new float[] {0f, 0.5f, 0.5f, 1f},
        Shader.TileMode.CLAMP);
    /** Made with the first case that needs them. */
    @Nullable private BitmapShader mCells;
    @Nullable private RadialGradient mNear;
    @Nullable private RadialGradient mFar;
    /** The light where it is a gradient, corner to corner of a unit square; made for {@link #mLightOf}. */
    @Nullable private LinearGradient mLight;
    @Nullable private RetroCase mLightOf;

    public RetroCaseSkin(float density) {
        mDensity = density;
        mLine.setStyle(Paint.Style.STROKE);
    }

    /** A view that chooses its inks ahead of its draws, from {@link #inFront}. */
    public interface Inked {
        /** The case in front is another, or none. */
        void onCaseTurned();
    }

    /** The case worn on a Workspace, null for none; whether that changed it. */
    public boolean setCase(@Nullable RetroCase worn) {
        if (Objects.equals(worn, mPicked)) return false;
        RetroCase before = inFront();
        mPicked = worn;
        settle();
        redraw(before);
        return true;
    }

    /** How far the stack stands from Home toward a Workspace ({@link WorkspaceGround#share}); per frame of a move. */
    public void setShare(float share) {
        if (share == mShare) return;
        RetroCase before = inFront();
        mShare = share;
        if (mCase != null) redraw(before);
    }

    /** The case the bars are, however far it has come in; null for none. */
    @Nullable
    public RetroCase worn() {
        return mCase;
    }

    /** The case as the person picked it, however its bars are let through; null for none. */
    @Nullable
    RetroCase picked() {
        return mPicked;
    }

    /** The case where a surface is one or the other and not between: from halfway in. */
    @Nullable
    public RetroCase inFront() {
        return mShare >= 0.5f ? mCase : null;
    }

    /** {@link #inFront} for what stands on the keyboard's slab, which has an Opacity of its own. */
    @Nullable
    public RetroCase keyboardInFront() {
        return mShare >= 0.5f ? mKeyboardCase : null;
    }

    // ---- how much of it is let through -----------------------------------------------------------

    /** A slab by whose Opacity it wears: the Dock and every bar like it are one thing, the keyboard is another. */
    public enum Slab { BARS, KEYBOARD }

    /** {@code slab} is asked to be {@code percent} solid ({@link RetroCase#slab}). */
    void setOpacity(@NonNull Slab slab, int percent) {
        if (percent == asked(slab)) return;
        if (slab == Slab.BARS) mBarsAsked = percent;
        else mKeyboardAsked = percent;
        resettle(false);
    }

    /**
     * What lies under the bars: {@code underDock} and, at the top of the screen, {@code underTop}, each transparent
     * until it is read. Print has to read {@code target} to 1 there. Over a wallpaper that never can be read a slab
     * stays {@code cover} percent solid; 0 for one that can.
     */
    void setGround(int cover, @ColorInt int underDock, @ColorInt int underTop, double target) {
        if (cover == mCover && underDock == mUnderDock && underTop == mUnderTop && target == mReads) return;
        mCover = cover;
        mUnderDock = underDock;
        mUnderTop = underTop;
        mReads = target;
        // Who asked for no other Opacity does not know that its slab is held at another.
        resettle(true);
    }

    /** {@code reader} reads what lies under the bars and tells it ({@link #setGround}). */
    void setGroundReader(@NonNull Runnable reader) {
        mGroundReader = reader;
    }

    /** What lies under the bars may read anew: another wallpaper, or the first picture of it after a start. */
    public void readGround() {
        if (mPicked != null && mGroundReader != null) mGroundReader.run();
    }

    /**
     * {@code told} runs when the bars or the keyboard are printed in other colours than the picked case's or go back,
     * and when what lies under them has them held more solid or less.
     */
    void setOnPrintChanged(@Nullable Runnable told) {
        mOnPrintChanged = told;
    }

    /** The Opacity {@code slab} is asked to have, percent. */
    int asked(@NonNull Slab slab) {
        return slab == Slab.BARS ? mBarsAsked : mKeyboardAsked;
    }

    /** How solid {@code slab} is now, its print held readable. */
    float solid(@NonNull Slab slab) {
        return RetroCase.slab(slab == Slab.BARS ? mBarsPercent : mKeyboardPercent);
    }

    /** The case at {@code percent} of Opacity over what lies under the bars; null for none worn. */
    @Nullable
    RetroCase.Through through(int percent) {
        return mPicked == null ? null : mPicked.through(Math.max(percent, mCover), mReads, mUnderDock, mUnderTop);
    }

    /** What the bars' slab looks like by the Dock, what is under it showing through; 0 with no case. */
    @ColorInt
    public int slabSeen() {
        return mCase == null ? 0 : mCase.over(mBarsPercent, mUnderDock);
    }

    /** {@link #slabSeen} at the top of the screen. */
    @ColorInt
    public int slabSeenAtTop() {
        return mCase == null ? 0 : mCase.over(mBarsPercent, mUnderTop);
    }

    /** Works both slabs out again; whether either is another case, or another Opacity than it was. */
    private boolean settle() {
        RetroCase.Through bars = through(mBarsAsked);
        RetroCase.Through keyboard = through(mKeyboardAsked);
        int barsPercent = bars == null ? 100 : bars.percent;
        int keyboardPercent = keyboard == null ? 100 : keyboard.percent;
        boolean changed = barsPercent != mBarsPercent || keyboardPercent != mKeyboardPercent;
        mBarsPercent = barsPercent;
        mKeyboardPercent = keyboardPercent;
        RetroCase worn = bars == null ? null : bars.worn;
        RetroCase keys = keyboard == null ? null : keyboard.worn;
        // Kept while it is the same: a view tells another case by the object.
        if (!Objects.equals(worn, mCase)) {
            mCase = worn;
            changed = true;
        }
        if (!Objects.equals(keys, mKeyboardCase)) {
            mKeyboardCase = keys;
            changed = true;
        }
        return changed;
    }

    /** {@link #settle} between two picks: what is drawn again, and who is told; always, for another {@code ground}. */
    private void resettle(boolean ground) {
        RetroCase before = inFront();
        RetroCase bars = mCase;
        RetroCase keyboard = mKeyboardCase;
        if (!settle()) return;
        redraw(before);
        if ((ground || bars != mCase || keyboard != mKeyboardCase) && mOnPrintChanged != null) mOnPrintChanged.run();
    }

    /** {@code glassInk} for what is not drawn again on each frame of a slide: the case's print from halfway in. */
    public int inkOn(int glassInk) {
        RetroCase front = inFront();
        return front == null ? glassInk : front.ink;
    }

    /** {@code accent} for the same: the case's light from halfway in. */
    public int lampOn(int accent) {
        RetroCase front = inFront();
        return front == null ? accent : front.lit;
    }

    /** How much of the case shows now, 0 for none. */
    public float share() {
        return mCase == null ? 0f : mShare;
    }

    /** Whether nothing under the case can be seen. */
    public boolean hides() {
        return share() >= 1f;
    }

    /** {@code view} draws pieces of the case, and is drawn again as it moves. */
    public void follow(@NonNull View view) {
        mWearers.add(view);
    }

    private void redraw(@Nullable RetroCase before) {
        boolean turned = inFront() != before;
        for (View view : mWearers) {
            if (turned && view instanceof Inked) ((Inked) view).onCaseTurned();
            view.invalidate();
        }
    }

    // ---- the slab --------------------------------------------------------------------------------

    /** A slab of the case, {@code topPx} cut from its top: what a bar or a card is made of; whole. */
    public void drawSlab(@NonNull Canvas canvas, @NonNull Rect bounds, float radiusPx, int topPx) {
        drawSlab(canvas, Slab.BARS, bounds, radiusPx, topPx, 1f);
    }

    /** {@link #drawSlab} for {@code slab}, {@code solid} of the way to hiding what is under it ({@link RetroCase#slab}). */
    void drawSlab(@NonNull Canvas canvas, @NonNull Slab slab, @NonNull Rect bounds, float radiusPx, int topPx, float solid) {
        RetroCase c = slab == Slab.BARS ? mCase : mKeyboardCase;
        if (c == null || mShare <= 0f) return;
        mRect.set(bounds.left, bounds.top + topPx, bounds.right, bounds.bottom);
        if (raised(c)) {
            // The lit edge lies under the bed; through a thinner one it would show as a second layer.
            if (solid >= 1f) round(canvas, radiusPx, c.bedEdge, 1f);
            mRect.top += EDGE_DP * mDensity;
        }
        round(canvas, radiusPx, c.bed, solid);
        finish(canvas, c, radiusPx, mShare * solid);
    }

    /**
     * What a slab carries over its colour, for a surface that lays that colour and its own edge itself (the
     * keyboard's {@link KeyboardBed}), {@code alpha} of it.
     */
    public void drawFinish(@NonNull Canvas canvas, @NonNull Rect bounds, float radiusPx, float alpha) {
        RetroCase c = mCase;
        if (c == null || alpha <= 0f) return;
        mRect.set(bounds);
        texture(canvas, c, radiusPx, alpha);
    }

    /** What the slab at {@link #mRect} carries over its colour, and the line round it. */
    private void finish(@NonNull Canvas canvas, @NonNull RetroCase c, float radiusPx, float alpha) {
        texture(canvas, c, radiusPx, alpha);
        if (raised(c)) return;
        outline(canvas, radiusPx, EDGE_DP, c.bedEdge, c.finish == RetroCase.Finish.INK ? 0.7f * alpha : alpha);
        if (c.finish != RetroCase.Finish.TFT) return;
        mRect.inset(EDGE_DP * mDensity, EDGE_DP * mDensity);
        outline(canvas, Math.max(0f, radiusPx - EDGE_DP * mDensity), 2f * EDGE_DP, c.bedFoot, alpha);
    }

    /** The light, the matrix or the night on the slab at {@link #mRect}. */
    private void texture(@NonNull Canvas canvas, @NonNull RetroCase c, float radiusPx, float alpha) {
        float left = mRect.left;
        float top = mRect.top;
        float width = Math.max(1f, mRect.width());
        float height = Math.max(1f, mRect.height());
        switch (c.finish) {
            case TFT:
                if (mCells == null) mCells = cells();
                shaded(canvas, mCells, radiusPx, alpha);
                return;
            case STARFIELD:
                if (mNear == null) mNear = glow(GLOW_NEAR);
                if (mFar == null) mFar = glow(GLOW_FAR);
                mAt.setScale(0.72f * width, 0.95f * height);
                mAt.postTranslate(left, top);
                mNear.setLocalMatrix(mAt);
                shaded(canvas, mNear, radiusPx, alpha);
                mAt.setScale(0.72f * width, 0.95f * height);
                mAt.postTranslate(left + width, top + height);
                mFar.setLocalMatrix(mAt);
                shaded(canvas, mFar, radiusPx, alpha);
                return;
            case INK:
                return;
            default:
                mAt.setScale(1f, height);
                mAt.postTranslate(0f, top);
                mFall.setLocalMatrix(mAt);
                shaded(canvas, mFall, radiusPx, alpha);
        }
    }

    /** Whether the case's pieces stand up from it: plastic, not glass. */
    private static boolean raised(@NonNull RetroCase c) {
        return c.finish == RetroCase.Finish.GRAPHITE || c.finish == RetroCase.Finish.STONE;
    }

    /** The recess the apps stand in: dark at its top, a lit lip at its foot; a line round it where nothing is raised. */
    public void drawWell(@NonNull Canvas canvas, @NonNull RectF at, float radiusPx) {
        RetroCase c = mCase;
        if (c == null || mShare <= 0f || c.well == 0) return;
        mRect.set(at);
        float solid = solid(Slab.BARS);
        if (!raised(c) || solid < 1f) {
            // A recess is three layers, one over another: through a thin one they would all show, so it is one and a line.
            round(canvas, radiusPx, c.well, solid);
            outline(canvas, radiusPx, EDGE_DP, c.line, 0.6f * mShare);
            return;
        }
        recess(canvas, c, radiusPx, c.well);
    }

    /** A recess of {@code glass} at {@link #mRect}. */
    private void recess(@NonNull Canvas canvas, @NonNull RetroCase c, float radiusPx, @ColorInt int glass) {
        float edge = EDGE_DP * mDensity;
        round(canvas, radiusPx, c.bedEdge, c.light ? 1f : 0.7f);
        mRect.bottom -= edge;
        round(canvas, radiusPx, c.bedFoot, 1f);
        mRect.top += edge;
        round(canvas, radiusPx, glass, 1f);
    }

    // ---- the pieces on it ------------------------------------------------------------------------

    /** What a piece is, which says how much of it a finish draws. */
    public enum Piece {
        /** A tool of the Dock. */
        TOOL,
        /** The place's badge: its picture stands on the slab itself. */
        BADGE,
        /** One of the command palette's chips. */
        CHIP
    }

    /** A piece's outline, drawn in {@code paint} where it stands. */
    public interface Shape {
        void draw(@NonNull Canvas canvas, @NonNull Paint paint);
    }

    /** The corner of a piece whose place asks for {@code askedPx}: a finish's pieces are no rounder than it makes them. */
    public float cornerPx(float askedPx) {
        RetroCase c = mCase;
        if (c == null || mShare <= 0f) return askedPx;
        float most = mostCornerDp(c) * mDensity;
        return askedPx <= most ? askedPx : most + (askedPx - most) * (1f - mShare);
    }

    /** What a TFT's pieces are rounded by at the most, dp. */
    public static final float TFT_CORNER_DP = 2.5f;

    private static float mostCornerDp(@NonNull RetroCase c) {
        switch (c.finish) {
            case INK: return 4f;
            case TFT: return TFT_CORNER_DP;
            case STARFIELD: return 9f;
            default: return 6f;
        }
    }

    /**
     * {@code piece} of {@code shape}, whose bounds are {@code at}, {@code lit} while it is on or picked and {@code down}
     * under a finger. A finish that has no cap for it draws only what tells its state.
     */
    public void drawPiece(@NonNull Canvas canvas, @NonNull RectF at, @NonNull Piece piece, boolean lit, boolean down,
                          @NonNull Shape shape) {
        RetroCase c = mCase;
        if (c == null || mShare <= 0f || piece == Piece.BADGE || at.height() <= 2f * FOOT_DP * mDensity) return;
        boolean chip = piece == Piece.CHIP;
        switch (c.finish) {
            case GRAPHITE:
                if (chip) cap(canvas, at, lit ? c.lit : c.key, lit ? c.litFoot : c.keyFoot, down, shape);
                else if (lit || down) flat(canvas, c.display, lit ? 1f : 0.5f, shape);
                if (lit && !chip) lightLine(canvas, at, LIGHT_LINE_WIDTH_DP * mDensity, c.lit);
                return;
            case STONE: {
                int face = chip ? lit ? c.enter : c.key : lit ? c.lit : c.tool;
                int foot = chip && !lit ? c.keyFoot : !chip && lit ? c.litFoot : ColorUtils.blendARGB(face, 0xFF000000, 0.5f);
                cap(canvas, at, face, foot, down, shape);
                return;
            }
            case INK:
                if (chip ? lit : down) flat(canvas, c.enter, 1f, shape);
                if (lit) lightLine(canvas, at, chip ? at.width() : LIGHT_LINE_WIDTH_DP * mDensity, c.lit);
                else if (chip) rule(canvas, at, c.line);
                return;
            case TFT:
                flat(canvas, lit ? c.lit : chip ? c.key : c.tool, 1f, shape);
                if (lit && !chip) lightLine(canvas, at, LIGHT_LINE_WIDTH_DP * mDensity, 0xFF123D62);
                if (!lit) line(canvas, down ? c.lit : c.line, shape);
                return;
            case STARFIELD:
                if (lit) {
                    light(canvas, c, at, shape);
                } else if (chip || down) {
                    flat(canvas, c.key, c.keySolid, shape);
                    if (chip) line(canvas, c.line, shape);
                }
                return;
            default:
        }
    }

    /** How much of a cap a tool stands on: none where it is a bare picture on the slab. */
    public float toolCap() {
        return mCase == null || mCase.tool == 0 ? 0f : mShare;
    }

    /** What is printed on {@code piece}, for a surface whose glass has {@code glassInk} there. */
    @ColorInt
    public int printOn(@NonNull Piece piece, boolean lit, @ColorInt int glassInk) {
        RetroCase c = mCase;
        if (c == null) return glassInk;
        int print = piece == Piece.TOOL ? lit ? c.toolLitInk : c.toolInk : piece == Piece.CHIP ? lit ? c.enterInk : c.letter
            : c.ink;
        return ColorUtils.blendARGB(glassInk, print, mShare);
    }

    /**
     * How far what is printed on {@code piece} moves from the middle of its box, px (down positive), to stand in the
     * middle of its face: up from the foot of a raised one, or down onto it while it is pressed.
     */
    public float printShiftPx(@NonNull Piece piece, boolean down) {
        RetroCase c = mCase;
        if (c == null || piece == Piece.BADGE || !raised(c)) return 0f;
        if (piece == Piece.TOOL && c.tool == 0) return 0f;
        return (down ? 0.5f : -0.5f) * FOOT_DP * mDensity * mShare;
    }

    /** The dark rim of a light that lies flat in a pale slab, under it; nothing on a dark one, where it glows enough. */
    public void drawLampRim(@NonNull Canvas canvas, @NonNull RectF lamp, float radiusPx) {
        RetroCase c = mCase;
        if (c == null || c.litRim == 0 || mShare <= 0f) return;
        float rim = EDGE_DP * mDensity;
        mRect.set(lamp);
        mRect.inset(-rim, -rim);
        round(canvas, radiusPx + rim, c.litRim, 1f);
    }

    /** The place of the workspace in front: a recess with a light beside its picture, or a line under it. */
    public void drawMark(@NonNull Canvas canvas, @NonNull RectF at, float radiusPx) {
        RetroCase c = mCase;
        if (c == null || mShare <= 0f || at.isEmpty()) return;
        float radius = cornerPx(radiusPx);
        mRect.set(at);
        // A mark as narrow as its picture has no light beside it.
        boolean lamp = c.finish != RetroCase.Finish.INK && c.finish != RetroCase.Finish.TFT && at.width() >= 1.6f * at.height();
        if (lamp) mRect.left -= DOT_ROOM_DP * mDensity * mShare;
        float dotX = mRect.left + DOT_ROOM_DP * mDensity;
        switch (c.finish) {
            case INK:
                round(canvas, radius, c.mark, 1f);
                lightLine(canvas, at, at.width(), c.lit);
                return;
            case TFT:
                round(canvas, radius, c.mark, 1f);
                outline(canvas, radius, EDGE_DP, c.line, 0.6f * mShare);
                return;
            case STARFIELD:
                round(canvas, radius, c.mark, 1f);
                outline(canvas, radius, EDGE_DP, c.line, mShare);
                if (lamp) star(canvas, dotX, at.centerY(), c);
                return;
            default:
                recess(canvas, c, radius, c.mark);
                if (lamp) dot(canvas, dotX, at.centerY(), c.lit);
        }
    }

    /**
     * The pane in front's own bar at {@code at}, sunk to the mark's glass where the case is raised; false, drawing
     * nothing, where it is lit as it is on glass.
     */
    public boolean drawSunk(@NonNull Canvas canvas, @NonNull RectF at, float radiusPx) {
        RetroCase c = mCase;
        if (c == null || mShare <= 0f || !raised(c)) return false;
        float in = SUNK_IN_DP * mDensity;
        mRect.set(at);
        mRect.inset(in, in);
        recess(canvas, c, Math.max(0f, radiusPx - in), c.mark);
        return true;
    }

    /** What of the bar stays round that glass, dp. */
    private static final float SUNK_IN_DP = 3f;

    /** What is printed on the mark, for a surface whose glass has {@code glassInk} there. */
    @ColorInt
    public int markInk(@ColorInt int glassInk) {
        return mCase == null ? glassInk : ColorUtils.blendARGB(glassInk, mCase.markInk, mShare);
    }

    /**
     * The dark glass a reading glows on, set into the slab; nothing where it glows on the slab itself. It holds
     * what is read, as a well holds icons, so its corner is the slab's and no piece's: it may lie in the slab's end.
     */
    public void drawDisplay(@NonNull Canvas canvas, @NonNull RectF at, float radiusPx) {
        RetroCase c = mCase;
        if (c == null || mShare <= 0f || c.display == 0 || at.isEmpty()) return;
        mRect.set(at);
        if (raised(c)) recess(canvas, c, radiusPx, c.display);
        else round(canvas, radiusPx, c.display, 1f);
    }

    /** The glass the search is typed on, or the two rules it is typed between. */
    public void drawEntry(@NonNull Canvas canvas, @NonNull RectF at, float radiusPx) {
        RetroCase c = mCase;
        if (c == null || mShare <= 0f || at.isEmpty()) return;
        float radius = cornerPx(radiusPx);
        mRect.set(at);
        if (raised(c)) {
            recess(canvas, c, radius, c.entry);
        } else if (c.entry == 0) {
            mFill.setColor(c.entryLine);
            mFill.setAlpha(Math.round(Color.alpha(c.entryLine) * mShare));
            canvas.drawRect(at.left, at.top, at.right, at.top + EDGE_DP * mDensity, mFill);
            canvas.drawRect(at.left, at.bottom - EDGE_DP * mDensity, at.right, at.bottom, mFill);
        } else {
            round(canvas, radius, c.entry, 1f);
            outline(canvas, radius, EDGE_DP, c.entryLine, mShare);
        }
    }

    // ---- a pane's cabinet ------------------------------------------------------------------------

    /** How thick a pane's cabinet stands round its screen, dp: inside the room its text keeps from the edge. */
    private static final float CABINET_DP = 4f;
    /** The corner of the screen in it, dp. */
    private static final float SCREEN_CORNER_DP = 8f;

    /**
     * The cabinet round a pane's screen: all of {@code width} by {@code height} but the screen, which
     * stands {@code topPx} and {@code bottomPx} in from the bar's side and a cabinet's edge from the
     * others, in a dark seam. Whole wherever the pane shows; {@code shape} is the caller's to keep.
     * Nothing under a case whose panes keep their glass ({@link RetroCase#frame}).
     */
    public void drawCabinet(@NonNull Canvas canvas, @NonNull Cabinet shape, float width, float height,
                            float topPx, float bottomPx, float shown) {
        drawCabinet(canvas, shape, width, height, topPx, bottomPx, 0f, shown);
    }

    /**
     * A cabinet that stands alone, with no pane's frame to cut its corners: even all round, and cut at
     * {@code cornerPx}, which {@link #cabinetCornerPx} makes one with its screen's.
     */
    public void drawCabinet(@NonNull Canvas canvas, @NonNull Cabinet shape, float width, float height, float cornerPx) {
        drawCabinet(canvas, shape, width, height, 0f, 0f, cornerPx, 1f);
    }

    /** The corner of a cabinet that stands alone. */
    public static float cabinetCornerPx(float density) {
        return (SCREEN_CORNER_DP + CABINET_DP) * density;
    }

    private void drawCabinet(@NonNull Canvas canvas, @NonNull Cabinet shape, float width, float height,
                             float topPx, float bottomPx, float outerPx, float shown) {
        RetroCase c = mCase == null ? null : mCase.frame;
        if (c == null) return;
        float side = CABINET_DP * mDensity;
        shape.set(width, height, side, Math.max(topPx, side), Math.max(bottomPx, side), SCREEN_CORNER_DP * mDensity,
            outerPx);
        int alpha = Math.round(255f * Math.max(0f, Math.min(1f, shown)));
        mFill.setColor(c.bed);
        mFill.setAlpha(alpha);
        canvas.drawPath(shape.mPath, mFill);
        mLine.setColor(c.seam);
        mLine.setAlpha(alpha);
        mLine.setStrokeWidth(EDGE_DP * mDensity);
        canvas.drawRoundRect(shape.mScreen, shape.mCorner, shape.mCorner, mLine);
    }

    /** One pane's cabinet as last cut; cut again only when its size moves. */
    public static final class Cabinet {
        @NonNull private final android.graphics.Path mPath = new android.graphics.Path();
        @NonNull private final RectF mScreen = new RectF();
        private float mWidth = -1f;
        private float mHeight;
        private float mCorner;
        private float mOuter;

        private void set(float width, float height, float side, float top, float bottom, float corner, float outer) {
            if (width == mWidth && height == mHeight && corner == mCorner && outer == mOuter && mScreen.left == side
                && mScreen.top == top && mScreen.bottom == height - bottom) return;
            mWidth = width;
            mHeight = height;
            mCorner = corner;
            mOuter = outer;
            mScreen.set(side, top, width - side, height - bottom);
            mPath.rewind();
            mPath.setFillType(android.graphics.Path.FillType.EVEN_ODD);
            mPath.addRoundRect(0f, 0f, width, height, outer, outer, android.graphics.Path.Direction.CW);
            mPath.addRoundRect(mScreen, corner, corner, android.graphics.Path.Direction.CW);
        }
    }

    // ---- drawing ---------------------------------------------------------------------------------

    /** {@link #mRect} filled with {@code colour}, {@code alpha} of its own opacity at the share. */
    private void round(@NonNull Canvas canvas, float radiusPx, @ColorInt int colour, float alpha) {
        mFill.setColor(colour);
        mFill.setAlpha(Math.round(Color.alpha(colour) * alpha * mShare));
        canvas.drawRoundRect(mRect, radiusPx, radiusPx, mFill);
    }

    /** A line of {@code widthDp} just inside {@link #mRect}. */
    private void outline(@NonNull Canvas canvas, float radiusPx, float widthDp, @ColorInt int colour, float alpha) {
        float width = widthDp * mDensity;
        float in = width / 2f;
        float radius = Math.max(0f, radiusPx - in);
        mLine.setStrokeWidth(width);
        mLine.setColor(colour);
        mLine.setAlpha(Math.round(Color.alpha(colour) * alpha));
        canvas.drawRoundRect(mRect.left + in, mRect.top + in, mRect.right - in, mRect.bottom - in, radius, radius, mLine);
    }

    private void shaded(@NonNull Canvas canvas, @NonNull Shader shader, float radiusPx, float alpha) {
        mShaded.setShader(shader);
        mShaded.setAlpha(Math.round(255f * alpha));
        canvas.drawRoundRect(mRect, radiusPx, radiusPx, mShaded);
    }

    /** {@code shape} in {@code colour}, {@code alpha} of it. */
    private void flat(@NonNull Canvas canvas, @ColorInt int colour, float alpha, @NonNull Shape shape) {
        mFill.setColor(colour);
        mFill.setAlpha(Math.round(Color.alpha(colour) * alpha * mShare));
        shape.draw(canvas, mFill);
    }

    private void line(@NonNull Canvas canvas, @ColorInt int colour, @NonNull Shape shape) {
        mLine.setStrokeWidth(EDGE_DP * mDensity);
        mLine.setColor(colour);
        mLine.setAlpha(Math.round(Color.alpha(colour) * mShare));
        shape.draw(canvas, mLine);
    }

    /** A push-button of {@code face}: on its foot, or sunk on it while {@code down}. */
    private void cap(@NonNull Canvas canvas, @NonNull RectF at, @ColorInt int face, @ColorInt int foot, boolean down,
                     @NonNull Shape shape) {
        float height = at.height();
        float footPx = FOOT_DP * mDensity;
        float edge = EDGE_DP * mDensity;
        float top = down ? footPx : 0f;
        layer(canvas, at, 0f, height, foot, shape);
        layer(canvas, at, top, height - footPx, ColorUtils.blendARGB(face, 0xFFFFFFFF, 0.3f), shape);
        layer(canvas, at, top + edge, height - footPx - edge, face, shape);
    }

    /** {@code shape} pressed into {@code height} px from {@code down} px below its own top. */
    private void layer(@NonNull Canvas canvas, @NonNull RectF at, float down, float height, @ColorInt int colour,
                       @NonNull Shape shape) {
        int saved = canvas.save();
        canvas.translate(0f, down);
        canvas.scale(1f, height / at.height(), 0f, at.top);
        flat(canvas, colour, 1f, shape);
        canvas.restoreToCount(saved);
    }

    /** {@code shape} in the case's light, from one corner of {@code at} to the other. */
    private void light(@NonNull Canvas canvas, @NonNull RetroCase c, @NonNull RectF at, @NonNull Shape shape) {
        if (mLight == null || mLightOf != c) {
            mLight = new LinearGradient(0f, 0f, 1f, 1f, c.lit, c.litTo, Shader.TileMode.CLAMP);
            mLightOf = c;
        }
        mAt.setScale(at.width(), at.height());
        mAt.postTranslate(at.left, at.top);
        mLight.setLocalMatrix(mAt);
        mShaded.setShader(mLight);
        mShaded.setAlpha(Math.round(255f * mShare));
        shape.draw(canvas, mShaded);
    }

    /** The line of light at the foot of {@code at}, {@code width} px long and in its middle. */
    private void lightLine(@NonNull Canvas canvas, @NonNull RectF at, float width, @ColorInt int colour) {
        float half = Math.min(width, at.width()) / 2f;
        float thick = LIGHT_LINE_DP * mDensity;
        mFill.setColor(colour);
        mFill.setAlpha(Math.round(Color.alpha(colour) * mShare));
        canvas.drawRoundRect(at.centerX() - half, at.bottom - thick, at.centerX() + half, at.bottom, thick / 2f,
            thick / 2f, mFill);
    }

    /** The fine rule after {@code at}. */
    private void rule(@NonNull Canvas canvas, @NonNull RectF at, @ColorInt int colour) {
        mFill.setColor(colour);
        mFill.setAlpha(Math.round(Color.alpha(colour) * mShare));
        float in = at.height() / 8f;
        canvas.drawRect(at.right, at.top + in, at.right + EDGE_DP * mDensity, at.bottom - in, mFill);
    }

    /** A small light at {@code x, y} and its glow. */
    private void dot(@NonNull Canvas canvas, float x, float y, @ColorInt int colour) {
        float r = DOT_DP * mDensity;
        mFill.setColor(colour);
        mFill.setAlpha(Math.round(64f * mShare));
        canvas.drawCircle(x, y, 2f * r, mFill);
        mFill.setAlpha(Math.round(255f * mShare));
        canvas.drawCircle(x, y, r, mFill);
    }

    /** A white point in the light's own glow. */
    private void star(@NonNull Canvas canvas, float x, float y, @NonNull RetroCase c) {
        float r = DOT_DP * mDensity;
        mFill.setColor(c.lit);
        mFill.setAlpha(Math.round(48f * mShare));
        canvas.drawCircle(x, y, 2.4f * r, mFill);
        mFill.setAlpha(Math.round(110f * mShare));
        canvas.drawCircle(x, y, 1.7f * r, mFill);
        mFill.setColor(c.markInk);
        mFill.setAlpha(Math.round(255f * mShare));
        canvas.drawCircle(x, y, r, mFill);
    }

    /** One cell of the TFT's matrix, its line along two sides, repeated over the slab. */
    @NonNull
    private BitmapShader cells() {
        int cell = Math.max(3, Math.round(CELL_DP * mDensity));
        int line = Math.max(1, Math.round(0.35f * mDensity));
        int[] pixels = new int[cell * cell];
        for (int y = 0; y < cell; y++) {
            for (int x = 0; x < cell; x++) if (x < line || y < line) pixels[y * cell + x] = CELL_LINE;
        }
        return new BitmapShader(Bitmap.createBitmap(pixels, cell, cell, Bitmap.Config.ARGB_8888),
            Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
    }

    /** {@code colour} gathered in a point and gone at a unit's distance. */
    @NonNull
    private static RadialGradient glow(@ColorInt int colour) {
        return new RadialGradient(0f, 0f, 1f, colour, colour & 0x00FFFFFF, Shader.TileMode.CLAMP);
    }
}
