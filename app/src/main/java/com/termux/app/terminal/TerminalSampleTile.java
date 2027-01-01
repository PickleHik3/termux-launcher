package com.termux.app.terminal;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.Typeface;
import android.os.Build;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.chrome.RetroVeilPainter;
import com.termux.terminal.TerminalColors;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TextStyle;
import com.termux.view.CursorAnimation;

/**
 * One choice of the Workspace card's two strips, shown as it looks: a few lines of a terminal in the
 * colours in use, under the screen effect itself ({@link #wear}) or with the cursor's own trail
 * drawn by the view the terminals use ({@link #play}), or with the cursor doing what it does while
 * it waits ({@link #animate}). Ringed while it is the choice in force.
 *
 * <p>An effect's tile is a still picture. A trail's tile moves only while it plays, a few jumps
 * long, and then rests on a frame from the middle of the last one, so each trail can be told from
 * the others at rest and nothing repaints.
 */
public final class TerminalSampleTile extends FrameLayout {

    private static final float CORNER_DP = 12f;
    /** The text's size and its inset from the tile's edges. */
    private static final float TEXT_DP = 10f;
    private static final float INSET_DP = 9f;
    private static final float LINE_SPACING = 1.32f;
    /** The longest line, in cells. */
    private static final int COLUMNS = 11;
    /** How much of the theme's colour the ground has at its lighter corner. */
    private static final float GROUND_LIGHT = 0.34f;

    /** Between two jumps of a playing trail, and from the last one to the frame it rests on. */
    static final long JUMP_MS = 850L;
    static final long REST_MS = 90L;
    private static final long REST_STEP_MS = 10L;

    /** The sample: {@code {text, colour index, bold}} runs, a line each. Code, not words to translate. */
    private static final Object[][][] LINES = {
        {{"~ ", TextStyle.COLOR_INDEX_FOREGROUND, false}, {"$ ls", 2, true}},
        {{"src ", 4, true}, {"run.py", 2, false}},
        {{"2 new ", 3, false}, {"0 err", 1, false}},
        {{"~ ", TextStyle.COLOR_INDEX_FOREGROUND, false}, {"$ ", 2, true}},
    };
    /** Where the cursor jumps, as {line, column}; the last pair is the one the tile rests in. */
    private static final int[][] JUMPS = {{3, 4}, {0, 7}, {2, 1}, {0, 9}, {3, 4}};

    private final float mDensity;
    private final Sample mSample;
    private final Paint mRing = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRingRect = new RectF();
    private boolean mWorn;
    private int mAccent;
    private int mHairline;

    // The effect's tile.
    @Nullable private PaneRetroStyle mStyle;
    @Nullable private Painter mPainter;
    private float mAmount = 1f;
    private float mBend;
    private boolean mComposite;
    /** The effect lays the screen's own layer too ({@link RetroVeilPainter}), over the whole tile. */
    private boolean mVeiled;

    // The trail's tile.
    @Nullable private PaneMotionOverlayView mTrail;
    private int mJump;
    private long mJumpedAt;
    /** The place the playing began at: with reduced motion the last but one. */
    private int mFirst;
    private final Runnable mNextJump = this::jump;
    private final Runnable mRest = this::rest;

    // The cursor animation's tile.
    /** How long it plays, and the plain blink's pace there. */
    private static final long ANIMATION_PLAYS_MS = 3_200L;
    private static final long BLINK_MS = 600L;
    private boolean mBlinks;
    private long mPlayedMs;
    private final Runnable mNextPicture = this::nextPicture;

    /** The effects every tile of a strip draws with, each program compiled once. */
    public static final class Painter {
        private final PaneRetroEffect mRetro = new PaneRetroEffect();
        private final StarfieldEffect mStars = new StarfieldEffect();
        private final RetroUniforms mUniforms = new RetroUniforms();
        private final StarfieldSky.Place mPlace = new StarfieldSky.Place();
        private final RetroVeilPainter mVeil = new RetroVeilPainter();
    }

    public TerminalSampleTile(@NonNull Context context) {
        super(context);
        mDensity = context.getResources().getDisplayMetrics().density;
        mRing.setStyle(Paint.Style.STROKE);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        // The terminals' ground with some light behind it, as the glass has: what an effect lays
        // over the ground does not show on a flat one.
        int ground = colour(TextStyle.COLOR_INDEX_BACKGROUND) | 0xFF000000;
        int light = com.google.android.material.color.MaterialColors.getColor(context,
            androidx.appcompat.R.attr.colorPrimary, 0xFF808890);
        com.termux.app.surfaces.EditSurfaceLook.sampleGround(this,
            androidx.core.graphics.ColorUtils.blendARGB(ground, light, GROUND_LIGHT), ground);
        setClipToOutline(true);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), CORNER_DP * mDensity);
            }
        });
        mSample = new Sample(context);
        addView(mSample, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
    }

    /**
     * The sample under the screen effect named {@code id}, for a strip whose own frames ring the
     * choice in force (a widget's settings sheet).
     */
    @NonNull
    public static View effectSample(@NonNull Context context, @Nullable String id,
                                    @NonNull Painter painter, int strength, int curve,
                                    boolean composite) {
        TerminalSampleTile tile = new TerminalSampleTile(context);
        tile.wear(PaneRetroStyle.fromId(id), painter, strength, curve, composite);
        return tile;
    }

    private static int colour(int index) {
        return TerminalColors.COLOR_SCHEME.mDefaultColors[index];
    }

    /** Ringed in {@code accent} while it is the choice in force. */
    public void setWorn(boolean worn, int accent, int hairline) {
        if (mWorn == worn && mAccent == accent && mHairline == hairline) return;
        mWorn = worn;
        mAccent = accent;
        mHairline = hairline;
        invalidate();
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        super.dispatchDraw(canvas);
        if (mVeiled && mPainter != null && mStyle != null) {
            mPainter.mVeil.draw(canvas, 0f, 0f, getWidth(), getHeight(), mStyle, mDensity, mAmount, 1f);
        }
        float ring = (mWorn ? 2f : 1f) * mDensity;
        mRing.setStrokeWidth(ring);
        mRing.setColor(mWorn ? mAccent : mHairline);
        mRingRect.set(ring / 2f, ring / 2f, getWidth() - ring / 2f, getHeight() - ring / 2f);
        float corner = CORNER_DP * mDensity - ring / 2f;
        canvas.drawRoundRect(mRingRect, corner, corner, mRing);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (mStyle != null) dress();
    }

    // ---------------------------------------------------------------- an effect

    /** Shows the sample through {@code style}, at the sliders' {@code strength} and {@code curve}. */
    public void wear(@NonNull PaneRetroStyle style, @NonNull Painter painter, int strength, int curve,
              boolean composite) {
        float amount = RetroTuning.amount(strength);
        float bend = style.usesCrt() ? RetroTuning.bend(curve) : 0f;
        if (mStyle == style && mAmount == amount && mBend == bend && mComposite == composite) return;
        mStyle = style;
        mPainter = painter;
        mAmount = amount;
        mBend = bend;
        mComposite = composite;
        dress();
    }

    private void dress() {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0 || mStyle == null || mPainter == null
            || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return;
        mVeiled = mStyle.wearsVeil();
        RetroUniforms pane = mPainter.mUniforms
            .place(w, h, 0f, 0f, 1f, 1f, mDensity, RetroVeil.periodPx(mStyle, mDensity), mVeiled ? 1f : 0f)
            .card(0f, 0f, w, h, CORNER_DP * mDensity, h)
            .tuning(mAmount, mBend)
            .picture(androidx.core.graphics.ColorUtils.calculateLuminance(
                colour(TextStyle.COLOR_INDEX_BACKGROUND) | 0xFF000000) > 0.5, 0f, mComposite);
        RenderEffect effect;
        if (mStyle == PaneRetroStyle.STARFIELD) {
            // The sky as a pane cut from the whole screen shows it: the stars at their own size.
            android.util.DisplayMetrics screen = getResources().getDisplayMetrics();
            effect = mPainter.mStars.effectFor(mPainter.mPlace.set(w, h, 1f, 1f,
                screen.widthPixels, screen.heightPixels, 0f, 0f, false), pane);
        } else {
            effect = mPainter.mRetro.effectFor(mStyle, pane);
        }
        mSample.setRenderEffect(effect);
        invalidate();
    }

    // ---------------------------------------------------------------- a trail

    /** Makes this a cursor's tile, its trail drawn as {@code style}; null for no trail. */
    public void trail(@Nullable CursorTrailStyle style) {
        mSample.cursorLine = JUMPS[JUMPS.length - 1][0];
        mSample.cursorColumn = JUMPS[JUMPS.length - 1][1];
        mSample.quiet = true;
        if (style == null) return;
        PaneMotionOverlayView overlay = new PaneMotionOverlayView(getContext());
        overlay.setCursorTrailStyle(style);
        overlay.setCursorTargetProvider(this::target);
        // The trail runs under the text, as in a pane whose cursor is drawn with its text.
        addView(overlay, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        mTrail = overlay;
    }

    /**
     * Makes this a waiting cursor's tile: in {@code animation}, or with none a plain cursor that
     * {@code blinks} or not. At rest it shows the picture that tells the animation from the others.
     */
    public void animate(@Nullable CursorAnimation animation, boolean blinks) {
        mSample.quiet = true;
        mSample.animation = animation;
        mSample.picture = telling();
        mBlinks = blinks;
        mSample.invalidate();
    }

    private int telling() {
        return mSample.animation == null ? 0 : mSample.animation.telling;
    }

    private void nextPicture() {
        CursorAnimation animation = mSample.animation;
        long step = animation == null ? BLINK_MS : animation.stepMillis;
        mPlayedMs += step;
        boolean ends = mPlayedMs >= ANIMATION_PLAYS_MS;
        mSample.picture = ends ? telling() : mSample.picture + 1;
        mSample.cursorHidden = !ends && animation == null && !mSample.cursorHidden;
        mSample.invalidate();
        if (!ends) postDelayed(mNextPicture, step);
    }

    /**
     * Plays the trail: the cursor jumps about the sample, then rests partway through its last
     * jump. {@code still} (reduced motion) goes straight to that frame. A waiting cursor's tile
     * runs through its pictures for a few seconds, or stands still.
     */
    public void play(boolean still) {
        if (mTrail == null) {
            stop();
            mPlayedMs = 0;
            if (mBlinks && !still) post(mNextPicture);
            return;
        }
        stop();
        mTrail.setCursorTrailEnabled(true);
        mTrail.setAlpha(still ? 0f : 1f);
        mFirst = mJump = still ? JUMPS.length - 2 : 0;
        place(JUMPS[mJump]);
        mTrail.clearMotion();
        mTrail.requestCursorTrailFrame();
        // The first place is landed on; the jumps go from it.
        postDelayed(mNextJump, still ? REST_MS : JUMP_MS / 2);
    }

    /** Ends the playing and lets every frame go: the strip is hidden, or going. */
    public void stop() {
        removeCallbacks(mNextJump);
        removeCallbacks(mRest);
        removeCallbacks(mNextPicture);
        mSample.picture = telling();
        mSample.cursorHidden = false;
        if (mTrail != null) mTrail.clearMotion();
    }

    private void jump() {
        if (mTrail == null) return;
        mJump++;
        place(JUMPS[mJump]);
        mTrail.requestCursorTrailFrame();
        if (mJump < JUMPS.length - 1) postDelayed(mNextJump, JUMP_MS);
        else postDelayed(mRest, REST_MS);
    }

    private void rest() {
        if (mTrail == null) return;
        // The whole play once more, in even steps: its frames differ from one time to the next. Every jump of
        // it, because a spark's pattern goes by how many jumps came before.
        mTrail.clearMotion();
        place(JUMPS[mFirst]);
        // With reduced motion the cursor did not stand long enough for the trail to gain strength by it.
        long stood = mFirst == 0 ? JUMP_MS : 0L;
        for (int i = mFirst + 1; i < JUMPS.length; i++) {
            long at = mJumpedAt + stood;
            mTrail.holdCursorTrailFrame(at);
            place(JUMPS[i]);
            mJumpedAt = at;
            for (long ms = 0; ms <= REST_MS; ms += REST_STEP_MS) mTrail.holdCursorTrailFrame(at + ms);
        }
        mTrail.setAlpha(1f);
    }

    private void place(@NonNull int[] at) {
        mSample.cursorLine = at[0];
        mSample.cursorColumn = at[1];
        mJumpedAt = SystemClock.uptimeMillis();
        mSample.invalidate();
    }

    private boolean target(@NonNull PaneMotionOverlayView.CursorTarget out) {
        if (getWidth() <= 0) return false;
        mSample.cursorRect(mRingRect);
        out.left = mRingRect.left;
        out.top = mRingRect.top;
        out.right = mRingRect.right;
        out.bottom = mRingRect.bottom;
        out.cellWidthPx = mRingRect.width();
        out.cellHeightPx = mRingRect.height();
        out.dectcemOn = true;
        out.positionChangedAtMillis = mJumpedAt;
        out.ownerId = 1L;
        out.color = colour(TextStyle.COLOR_INDEX_CURSOR);
        out.hasClip = true;
        out.clipLeft = 0f;
        out.clipTop = 0f;
        out.clipRight = getWidth();
        out.clipBottom = getHeight();
        return true;
    }

    @Override
    protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }

    /** The lines and the cursor, on nothing: the tile's ground is behind it, as a pane's glass is. */
    private static final class Sample extends View {
        private final Paint mText = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mCursor = new RectF();
        private float mInset;
        private float mLine;
        private float mCell;
        int cursorLine = LINES.length - 1;
        int cursorColumn = 4;
        /** A cursor's tile: its text steps back so the cursor is what is seen. */
        boolean quiet;
        /** What the cursor does while it waits, and which picture of it stands; null for a plain one. */
        @Nullable CursorAnimation animation;
        int picture;
        boolean cursorHidden;

        Sample(@NonNull Context context) {
            super(context);
            mText.setTypeface(Typeface.MONOSPACE);
            size(1f);
        }

        /** The whole sample shows in a smaller tile too, drawn smaller. */
        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            size(1f);
            size(Math.min(1f, Math.min(w / (COLUMNS * mCell + 2f * mInset),
                h / (LINES.length * mLine + mInset))));
        }

        private void size(float scale) {
            android.util.DisplayMetrics screen = getResources().getDisplayMetrics();
            mText.setTextSize(scale
                * TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, TEXT_DP, screen));
            mInset = scale * INSET_DP * screen.density;
            mCell = mText.measureText("0");
            mLine = mText.getTextSize() * LINE_SPACING;
        }

        void cursorRect(@NonNull RectF out) {
            float top = top() + cursorLine * mLine;
            out.set(mInset + cursorColumn * mCell, top, mInset + (cursorColumn + 1) * mCell, top + mLine);
        }

        /** The lines stand centred in the tile's height. */
        private float top() {
            return (getHeight() - LINES.length * mLine) / 2f;
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            float top = top();
            Paint.FontMetrics metrics = mText.getFontMetrics();
            float rise = (mLine - (metrics.descent - metrics.ascent)) / 2f - metrics.ascent;
            cursorRect(mCursor);
            mText.setColor(colour(TextStyle.COLOR_INDEX_CURSOR));
            if (animation != null)
                animation.draw(canvas, TerminalEmulator.TERMINAL_CURSOR_STYLE_BLOCK, picture, mCursor.left, mCursor.top,
                    mCursor.right, mCursor.bottom, colour(TextStyle.COLOR_INDEX_CURSOR), mText);
            else if (!cursorHidden) canvas.drawRect(mCursor, mText);
            for (int i = 0; i < LINES.length; i++) {
                float x = mInset;
                for (Object[] run : LINES[i]) {
                    String text = (String) run[0];
                    mText.setColor(colour((Integer) run[1]));
                    mText.setAlpha(quiet ? 0x66 : 0xFF);
                    mText.setFakeBoldText((Boolean) run[2]);
                    canvas.drawText(text, x, top + i * mLine + rise, mText);
                    x += text.length() * mCell;
                }
            }
            mText.setFakeBoldText(false);
        }
    }
}
