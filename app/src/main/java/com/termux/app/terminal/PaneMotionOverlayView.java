package com.termux.app.terminal;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Build;
import android.view.Choreographer;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.view.KittyCursorTrail;

import java.util.ArrayList;
import java.util.List;

/**
 * The pane layer's transient motion, drawn above every pane and float: a contracting ghost where a
 * pane just closed, and the one cursor trail every pane's own view used to draw for itself.
 *
 * <p>Neither belongs to a pane. A closing pane cannot animate itself — by the time layout knows it
 * is gone its view is detached — and the trail can target any pane, including one that is not the
 * view it is drawn over while focus is settling, so it cannot live inside any one of them either.
 *
 * <p>The trail is a single line-for-line port of kitty's own ({@link KittyCursorTrail}): a quad
 * whose four corners chase the cursor's shape rect at different rates, so the leading edge arrives
 * first and the shape shears along the direction of travel. To this engine a pane switch is no
 * different from a cursor jumping across one pane — both are just the target rect changing — so a
 * focus change animates through exactly the same law as an in-pane move; see
 * {@link TerminalPaneController#focusSession}. The engine carries no velocity and therefore cannot
 * overshoot when a frame is dropped; it runs until every corner has caught up rather than for a
 * fixed duration, which is why the whole layer is driven from a {@link Choreographer} callback
 * instead of a {@link ValueAnimator}.
 */
public final class PaneMotionOverlayView extends View {

    /** Hyprland/niri-ish close: fast off the mark, settling out, and a legible contraction. */
    private static final long GHOST_DURATION_MS = 230L;
    private static final float GHOST_END_SCALE = 0.82f;
    /** More ghosts than this on screen at once is a burst nobody can read; drop the oldest. */
    private static final int MAX_GHOSTS = 4;

    /**
     * Two curves for the whole layer, built once (PathInterpolator bakes a lookup table, and these
     * used to be constructed per ghost and per flight).
     *
     * <p>A disappearance eases <em>out</em>: quick off the mark, settling as it goes. The first cut
     * used an ease-in here, which made the ghost hang and then snap away — the opposite reading of
     * a window leaving. niri closes on EaseOutQuad for the same reason.
     */
    private static final Interpolator EXIT = interpolator(0.2f, 0.9f, 0.3f, 1f, 1.6f);
    private static final Interpolator STANDARD = interpolator(0.2f, 0.8f, 0.2f, 1f, 1.8f);

    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mSmearPath = new Path();
    private final RectF mScratch = new RectF();
    private final Rect mDirty = new Rect();
    private final List<Ghost> mGhosts = new ArrayList<>();

    /** kitty's own cursor-trail law; see the class doc. */
    private final KittyCursorTrail mCursorTrail = new KittyCursorTrail();
    private KittyCursorTrail.Config mCursorTrailConfig = DEFAULT_TRAIL_CONFIG;
    private boolean mCursorTrailEnabled = true;
    @Nullable private CursorTargetProvider mCursorTargetProvider;
    /** The last target the provider gave, kept so {@link #onDraw} can mask the live cursor cell. */
    private final CursorTarget mCursorTarget = new CursorTarget();
    private boolean mCursorTargetValid;
    private boolean mCursorFrameScheduled;
    /**
     * Whether the move in flight started in another pane: drawn in the box of the two panes'
     * visible clips, not in one pane.
     */
    private boolean mTrailCrossesPanes;
    /**
     * What showed of the pane the trail's accepted target belongs to, refreshed on every frame
     * that pane is the target; a flight leaves from it, so it is the source's clip when the move
     * starts.
     */
    private boolean mTrailHasClip;
    private float mTrailClipLeft, mTrailClipTop, mTrailClipRight, mTrailClipBottom;
    /** The source pane's visible clip, held for the flight in progress. */
    private boolean mSourceHasClip;
    private float mSourceClipLeft, mSourceClipTop, mSourceClipRight, mSourceClipBottom;

    /** Frame-source counter for the idle audit: cursorTrail. */
    private static final com.termux.terminal.FrameProbe.Source FRAMES = com.termux.terminal.FrameProbe.source("cursorTrail");

    private final Choreographer.FrameCallback mFrameCallback = this::onFrame;

    private CursorTrailStyle mCursorTrailStyle = CursorTrailStyle.DEFAULT;
    private final CursorTrailParticles mParticles = new CursorTrailParticles();
    private final CursorTrailMotionBlur mMotionBlur = new CursorTrailMotionBlur();
    private final CursorTrailRailgun mRailgun = new CursorTrailRailgun();
    private final CursorTrailTorpedo mTorpedo = new CursorTrailTorpedo();
    private final CursorTrailComet mComet = new CursorTrailComet();
    private final CursorTrailHalo mHalo = new CursorTrailHalo();
    private final float[] mHaloPts = new float[8];
    private final float[] mParticleBuf = new float[CursorTrailParticles.OUT_SIZE];
    private boolean mParticlesWereAlive;
    private boolean mEffectWasAlive;
    /**
     * The latest frame's vsync time in milliseconds. Every effect keeps the time its move was made
     * on this same clock and ages by subtraction, the way kitty hands its shaders
     * {@code now - move.at}; there is no second clock to rebase.
     */
    private long mFrameMs;

    /** App defaults, per the design brief: delay 10ms, decay 0.1/0.4s, threshold 2/2 cells. */
    private static final KittyCursorTrail.Config DEFAULT_TRAIL_CONFIG =
        new KittyCursorTrail.Config(10L, 0.10f, 0.40f, 2, 2);

    /**
     * Fills in the focused pane's current cursor target, in this overlay's own pixel coordinates.
     * Pulled fresh every animated frame rather than pushed, since the trail must keep tracking a
     * cursor that is still moving (or a blink state that changed) without every pane view having to
     * notify on every one of those; see {@code TerminalView.CursorTrailListener} for what does push.
     */
    public interface CursorTargetProvider {
        /**
         * @return false when there is no cursor to track right now: no focused pane, it left the
         *         screen, or it is scrolled back into its history
         */
        boolean provideCursorTarget(@NonNull CursorTarget out);
    }

    /** One frame's worth of the focused pane's cursor, in overlay pixel coordinates. */
    public static final class CursorTarget {
        public float left, top, right, bottom;
        public float cellWidthPx, cellHeightPx;
        public boolean dectcemOn;
        public long positionChangedAtMillis;
        /**
         * Which pane the cursor belongs to, never 0 for a real pane. A move into another pane
         * always trails, whatever the start threshold, as kitty always trails a move into another
         * window.
         */
        public long ownerId;
        public int color;
        /**
         * What shows of the focused pane, in this overlay's pixels. Everything the trail draws
         * (the streak, its halo, the style's effect and the particles) stays inside it for a
         * cursor that stays in one pane, and inside the box of it and the source pane's clip for
         * a flight between two; an empty rect draws nothing of its own.
         */
        public boolean hasClip;
        public float clipLeft, clipTop, clipRight, clipBottom;
    }

    private static final class Ghost {
        final RectF bounds = new RectF();
        final float radiusPx;
        final int fillColor;
        final int rimColor;
        float progress;
        @Nullable ValueAnimator animator;

        Ghost(RectF bounds, float radiusPx, int fillColor, int rimColor) {
            this.bounds.set(bounds);
            this.radiusPx = radiusPx;
            this.fillColor = fillColor;
            this.rimColor = rimColor;
        }
    }

    public PaneMotionOverlayView(@NonNull Context context) {
        super(context);
        setWillNotDraw(false);
        // Purely decorative: every touch belongs to the panes and the interaction overlay below.
        setClickable(false);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /**
     * A pane that has just been removed, contracting out of the space it held.
     *
     * @param bounds in this overlay's coordinates
     * @param fillColor the pane's surface tint, or 0 for an outline-only ghost
     */
    public void ghostPane(@NonNull RectF bounds, float radiusPx, int fillColor, int rimColor) {
        if (bounds.width() <= 0f || bounds.height() <= 0f) return;
        while (mGhosts.size() >= MAX_GHOSTS) {
            Ghost oldest = mGhosts.remove(0);
            if (oldest.animator != null) oldest.animator.cancel();
        }
        Ghost ghost = new Ghost(bounds, radiusPx, fillColor, rimColor);
        mGhosts.add(ghost);
        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(GHOST_DURATION_MS);
        animator.setInterpolator(EXIT);
        animator.addUpdateListener(a -> {
            FRAMES.tick();
            ghost.progress = (float) a.getAnimatedValue();
            invalidateRect(ghost.bounds);
        });
        // A listener, not withEndAction: this has to run on cancel too, or a cancelled ghost is
        // painted forever.
        animator.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator a) {
                mGhosts.remove(ghost);
                invalidateRect(ghost.bounds);
            }
        });
        ghost.animator = animator;
        animator.start();
    }

    /** Sets the tunables read from {@code kitty.conf}, or the app defaults when it names none. */
    public void setCursorTrailConfig(@NonNull KittyCursorTrail.Config config) {
        mCursorTrailConfig = config;
    }

    /** Picks how the trail looks; resets any particles or effect in flight. */
    public void setCursorTrailStyle(@NonNull CursorTrailStyle style) {
        if (mCursorTrailStyle == style) return;
        mCursorTrailStyle = style;
        resetStyleState();
        invalidate();
    }

    private void resetStyleState() {
        mParticles.reset();
        mMotionBlur.reset();
        mRailgun.reset();
        mTorpedo.reset();
        mComet.reset();
        mParticlesWereAlive = false;
        mEffectWasAlive = false;
    }

    /**
     * The single on/off switch for the whole trail: the preference, power save and reduce-motion
     * folded together by the caller. Off means no trail at all, for either kind of move.
     */
    public void setCursorTrailEnabled(boolean enabled) {
        if (mCursorTrailEnabled == enabled) return;
        mCursorTrailEnabled = enabled;
        if (!enabled) {
            mCursorTrail.reset();
            resetStyleState();
            mCursorTargetValid = false;
            stopCursorTrailFrames();
            invalidate();
        } else {
            requestCursorTrailFrame();
        }
    }

    /** Where the engine pulls this frame's cursor target from; see {@link CursorTargetProvider}. */
    public void setCursorTargetProvider(@Nullable CursorTargetProvider provider) {
        mCursorTargetProvider = provider;
    }

    /** Scratch for {@link #onFrame}, so the per-frame path allocates nothing. */
    private final RectF mPreviousTrailBounds = new RectF();

    /**
     * The cursor may have moved (an in-pane jump), or focus may have moved to another pane — to the
     * engine these are the same event, since both just change what {@link #mCursorTargetProvider}
     * returns. Idempotent and cheap to call every frame: it only arms the {@link Choreographer}
     * loop, which decides for itself whether anything needs to keep animating.
     */
    public void requestCursorTrailFrame() {
        if (!mCursorTrailEnabled || mCursorFrameScheduled) return;
        mCursorFrameScheduled = true;
        Choreographer.getInstance().postFrameCallback(mFrameCallback);
    }

    /**
     * A discontinuity the trail must not be smeared across — kitty's own example is a live resize;
     * ours adds a whole-window switch, where {@link TerminalPaneController} already snaps the panes
     * themselves rather than sliding them. The next target change snaps instead of animating; the
     * trail keeps its opacity and keeps following, unlike {@link #clearMotion()}.
     */
    public void snapCursorTrailOnNextFrame() {
        mCursorTrail.requestSnapOnNextUpdate();
        requestCursorTrailFrame();
    }

    /**
     * Stops on the frame showing now and keeps it: a still picture of a trail in flight, for a
     * sample of one. The next {@link #requestCursorTrailFrame} goes on from it.
     */
    public void holdCursorTrailFrame() {
        stopCursorTrailFrames();
    }

    private void stopCursorTrailFrames() {
        if (mCursorFrameScheduled) {
            Choreographer.getInstance().removeFrameCallback(mFrameCallback);
            mCursorFrameScheduled = false;
        }
    }

    private void onFrame(long frameTimeNanos) {
        mCursorFrameScheduled = false;
        FRAMES.tick();
        if (!mCursorTrailEnabled) return;
        // The frame's own vsync time, so every step is one even frame interval rather than
        // whenever this callback happened to run. It is System.nanoTime's clock, the same one
        // {@code TerminalEmulator#monotonicMillis()} stamps getCursorPositionChangedAtMillis() on, so the
        // delay gate still compares like with like.
        long now = frameTimeNanos / 1_000_000L;
        mFrameMs = now;
        CursorTargetProvider provider = mCursorTargetProvider;
        boolean hasTarget = provider != null && provider.provideCursorTarget(mCursorTarget);
        boolean needsFrame = false;
        boolean moved = false;
        if (hasTarget) {
            // Coming back from no target (scrolled back, no focused pane on screen): the old
            // corners belong to a picture that is gone, so land on the cursor rather than smear in.
            if (!mCursorTargetValid) mCursorTrail.requestSnapOnNextUpdate();
            mCursorTargetValid = true;
            // The trail's own owner, not the last frame's: it follows the target only once the
            // delay gate lets it, so a flight into a pane busy with output still counts as one.
            long trailOwnerBefore = mCursorTrail.ownerId();
            RectF previous = mPreviousTrailBounds;
            previous.set(cursorTrailBounds());
            float previousOpacity = mCursorTrail.opacity();
            boolean previousRender = mCursorTrail.needsRender();
            needsFrame = mCursorTrail.update(now, mCursorTarget.left, mCursorTarget.top,
                mCursorTarget.right, mCursorTarget.bottom, mCursorTarget.dectcemOn,
                mCursorTarget.positionChangedAtMillis, false, mCursorTarget.ownerId,
                mCursorTarget.cellWidthPx, mCursorTarget.cellHeightPx, mCursorTrailConfig);
            moved = mCursorTrail.moveStartedOnLastUpdate();
            if (moved) {
                mTrailCrossesPanes = trailOwnerBefore != 0L
                    && mCursorTrail.ownerId() != trailOwnerBefore;
                mSourceHasClip = mTrailHasClip;
                mSourceClipLeft = mTrailClipLeft;
                mSourceClipTop = mTrailClipTop;
                mSourceClipRight = mTrailClipRight;
                mSourceClipBottom = mTrailClipBottom;
            }
            if (mCursorTrail.ownerId() == mCursorTarget.ownerId) {
                mTrailHasClip = mCursorTarget.hasClip;
                mTrailClipLeft = mCursorTarget.clipLeft;
                mTrailClipTop = mCursorTarget.clipTop;
                mTrailClipRight = mCursorTarget.clipRight;
                mTrailClipBottom = mCursorTarget.clipBottom;
            }
            RectF current = cursorTrailBounds();
            // A settled trail draws nothing and drew nothing last time (the quad is painted only
            // while needsRender holds, and update() asks for a frame whenever it did or does), so
            // the many calls a pane makes per output burst or blink repaint nothing. Anything the
            // quad could show differently — a frame asked for, a corner or opacity that moved —
            // still repaints the union of where it was and where it is. A style that draws its
            // own effect instead of the quad repaints that effect's bounds below.
            boolean haloed = haloStyle(mCursorTrailStyle);
            if ((effectFor(mCursorTrailStyle) == null || haloed)
                && (needsFrame || previousRender != mCursorTrail.needsRender()
                || previousOpacity != mCursorTrail.opacity() || !previous.equals(current))) {
                previous.union(current);
                if (haloed) {
                    float w = haloWidth() * CursorTrailHalo.SKIRT;
                    previous.inset(-w, -w);
                }
                invalidateRect(previous);
            }
        } else if (mCursorTargetValid) {
            // Nothing to track (scrolled back, or no focused pane on screen): the trail is no
            // longer drawn, and snaps when tracking resumes. Effects already launched play out.
            mCursorTargetValid = false;
            invalidate();
        }
        boolean styleLive = updateStyleEffects(now, moved);
        if (needsFrame || styleLive) requestCursorTrailFrame();
    }

    /**
     * Feeds a move the trail just accepted to the particle style or the style's own effect,
     * stamped with this frame's time; true while either still has something to show.
     */
    private boolean updateStyleEffects(long nowMs, boolean moved) {
        CursorTrailStyle style = mCursorTrailStyle;
        boolean particleStyle = isParticleStyle(style);
        CursorTrailEffect effect = effectFor(style);
        if (!particleStyle && effect == null) return false;
        if (moved && particleStyle) {
            mParticles.record(mCursorTrail.moveFromEdge(0), mCursorTrail.moveFromEdge(1),
                mCursorTrail.moveFromEdge(2), mCursorTrail.moveFromEdge(3),
                mCursorTrail.moveToEdge(0), mCursorTrail.moveToEdge(1),
                mCursorTrail.moveToEdge(2), mCursorTrail.moveToEdge(3), nowMs);
        }
        if (moved && effect != null) {
            // The new effect replaces the old one, which must be erased where it was.
            if (mEffectWasAlive) invalidateRect(effect.bounds());
            effect.start(mCursorTrail.moveFromEdge(0), mCursorTrail.moveFromEdge(1),
                mCursorTrail.moveFromEdge(2), mCursorTrail.moveFromEdge(3),
                mCursorTrail.moveToEdge(0), mCursorTrail.moveToEdge(1),
                mCursorTrail.moveToEdge(2), mCursorTrail.moveToEdge(3), nowMs,
                mCursorTrailConfig);
        }
        boolean particlesAlive = particleStyle && mParticles.alive(nowMs);
        boolean effectAlive = effect != null && effect.alive(nowMs);
        // Particles can wander anywhere near the path; repaint the whole layer while they live,
        // and once more on the frame they die so the last ones are erased.
        if (particlesAlive || mParticlesWereAlive) invalidate();
        if (effect != null && (effectAlive || mEffectWasAlive)) invalidateRect(effect.bounds());
        mParticlesWereAlive = particlesAlive;
        mEffectWasAlive = effectAlive;
        return particlesAlive || effectAlive;
    }

    /**
     * The effect a style draws in place of kitty's quad, or null for the styles that draw the
     * quad itself (Default, and Pixie dust under its particles).
     */
    @Nullable
    private CursorTrailEffect effectFor(@NonNull CursorTrailStyle style) {
        switch (style) {
            case MOTION_BLUR: return mMotionBlur;
            case RAILGUN: return mRailgun;
            case TORPEDO: return mTorpedo;
            case COMET: return mComet;
            default: return null;
        }
    }

    private static boolean isParticleStyle(@NonNull CursorTrailStyle style) {
        return style == CursorTrailStyle.PIXIEDUST;
    }

    /** Drop everything in flight, for a re-render that invalidates the coordinates we captured. */
    public void clearMotion() {
        stopCursorTrailFrames();
        mCursorTrail.reset();
        resetStyleState();
        mCursorTargetValid = false;
        mTrailCrossesPanes = false;
        mTrailHasClip = false;
        mSourceHasClip = false;
        for (Ghost ghost : new ArrayList<>(mGhosts)) {
            if (ghost.animator != null) ghost.animator.cancel();
        }
        mGhosts.clear();
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        // The frame callback outlives the view otherwise.
        clearMotion();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        for (int i = 0; i < mGhosts.size(); i++) drawGhost(canvas, mGhosts.get(i));
        if (!mCursorTrailEnabled) return;
        android.os.Trace.beginSection("Effect.cursorTrail.draw");
        try {
            drawCursorTrail(canvas);
        } finally {
            android.os.Trace.endSection();
        }
    }

    private void drawGhost(@NonNull Canvas canvas, @NonNull Ghost ghost) {
        float eased = ghost.progress;
        float scale = 1f - (1f - GHOST_END_SCALE) * eased;
        float alpha = 1f - eased;
        float cx = ghost.bounds.centerX();
        float cy = ghost.bounds.centerY();
        mScratch.set(
            cx - ghost.bounds.width() * scale / 2f, cy - ghost.bounds.height() * scale / 2f,
            cx + ghost.bounds.width() * scale / 2f, cy + ghost.bounds.height() * scale / 2f);
        if (Color.alpha(ghost.fillColor) > 0) {
            mPaint.setStyle(Paint.Style.FILL);
            mPaint.setColor(ghost.fillColor);
            mPaint.setAlpha(Math.round(Color.alpha(ghost.fillColor) * alpha));
            canvas.drawRoundRect(mScratch, ghost.radiusPx, ghost.radiusPx, mPaint);
        }
        mPaint.setStyle(Paint.Style.STROKE);
        mPaint.setStrokeWidth(Math.max(1f, getResources().getDisplayMetrics().density));
        mPaint.setColor(ghost.rimColor);
        mPaint.setAlpha(Math.round(Color.alpha(ghost.rimColor) * alpha));
        canvas.drawRoundRect(mScratch, ghost.radiusPx, ghost.radiusPx, mPaint);
        mPaint.setStyle(Paint.Style.FILL);
    }

    /**
     * The trail as kitty composes it: the quad through the trail's four corners, or the style's
     * own effect in its place, with the live cursor cell masked out so the cursor renders cleanly
     * on top; then, for the particle styles, every live particle of the recent moves, which
     * outlive the quad as kitty's do.
     */
    private void drawCursorTrail(@NonNull Canvas canvas) {
        int color = mCursorTrailConfig.hasColor ? mCursorTrailConfig.color : mCursorTarget.color;
        int baseAlpha = Color.alpha(color) > 0 ? Color.alpha(color) : 255;
        float opacity = clamp01(mCursorTrail.opacity());
        CursorTrailStyle style = mCursorTrailStyle;
        // One clip for everything below: the overlay is full size over the chrome too.
        boolean clipped = clipTrail(canvas);
        boolean maskCursor = mCursorTargetValid && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O;
        if (maskCursor) {
            canvas.save();
            canvas.clipOutRect(mCursorTarget.left, mCursorTarget.top,
                mCursorTarget.right, mCursorTarget.bottom);
        }
        CursorTrailEffect effect = effectFor(style);
        if (effect != null) {
            // Like the quad it stands in for, an effect is clipped by clipTrail above.
            if (style == CursorTrailStyle.COMET) drawHalo(canvas, color, opacity);
            effect.draw(canvas, color, opacity, mFrameMs);
        } else if (mCursorTargetValid && opacity > 0f && mCursorTrail.needsRender()) {
            // kitty draws its trail only while needs_render holds (shaders.c draw_cursor_trail
            // call; cursor_trail_color.a is zero for custom shaders otherwise): a settled trail
            // leaves nothing behind, however much opacity it still has.
            if (style == CursorTrailStyle.DEFAULT) drawHalo(canvas, color, opacity);
            drawQuad(canvas, color, baseAlpha, opacity);
        }
        if (maskCursor) canvas.restore();
        if (isParticleStyle(style) && mParticlesWereAlive) {
            // The particle shader runs after cursor-trail-default and masks nothing, so particles
            // pass over the cursor too.
            drawParticles(canvas, color, baseAlpha);
        }
        if (clipped) canvas.restore();
    }

    /**
     * Saves and clips to where the trail may show: what shows of the pane for a cursor that
     * stays in one pane; for a flight between two, the box of the source pane's visible clip
     * and the destination's, which holds the two panes and the gap between them and nothing
     * outside the panes' own extent (no bar, Dock, rail or keyboard). A pane with nothing
     * showing adds nothing to the box. False (nothing saved) when the provider named no clip.
     */
    private boolean clipTrail(@NonNull Canvas canvas) {
        CursorTarget t = mCursorTarget;
        if (!t.hasClip) return false;
        float left = t.clipLeft, top = t.clipTop, right = t.clipRight, bottom = t.clipBottom;
        if (mTrailCrossesPanes && mSourceHasClip) {
            boolean sourceShows = mSourceClipRight > mSourceClipLeft
                && mSourceClipBottom > mSourceClipTop;
            if (sourceShows) {
                if (right > left && bottom > top) {
                    left = Math.min(left, mSourceClipLeft);
                    top = Math.min(top, mSourceClipTop);
                    right = Math.max(right, mSourceClipRight);
                    bottom = Math.max(bottom, mSourceClipBottom);
                } else {
                    left = mSourceClipLeft;
                    top = mSourceClipTop;
                    right = mSourceClipRight;
                    bottom = mSourceClipBottom;
                }
            }
        }
        canvas.save();
        canvas.clipRect(left, top, right, bottom);
        return true;
    }

    private static boolean haloStyle(@NonNull CursorTrailStyle style) {
        return CursorTrailHalo.available()
            && (style == CursorTrailStyle.DEFAULT || style == CursorTrailStyle.COMET);
    }

    /** One cell: the larger side of the live cursor cell. */
    private float haloWidth() {
        return Math.max(mCursorTarget.right - mCursorTarget.left,
            mCursorTarget.bottom - mCursorTarget.top);
    }

    /** The additive glow under kitty's quad, drawn only while the quad itself would be. */
    private void drawHalo(@NonNull Canvas canvas, int color, float opacity) {
        if (!haloStyle(mCursorTrailStyle) || !mCursorTargetValid || opacity <= 0f
            || !mCursorTrail.needsRender()) return;
        for (int i = 0; i < 4; i++) {
            mHaloPts[i * 2] = mCursorTrail.cornerX(i);
            mHaloPts[i * 2 + 1] = mCursorTrail.cornerY(i);
        }
        mHalo.draw(canvas, mHaloPts, (mCursorTarget.left + mCursorTarget.right) / 2f,
            (mCursorTarget.top + mCursorTarget.bottom) / 2f, haloWidth(), color, opacity);
    }

    private void drawQuad(@NonNull Canvas canvas, int color, int baseAlpha, float opacity) {
        mSmearPath.reset();
        mSmearPath.moveTo(mCursorTrail.cornerX(0), mCursorTrail.cornerY(0));
        mSmearPath.lineTo(mCursorTrail.cornerX(1), mCursorTrail.cornerY(1));
        mSmearPath.lineTo(mCursorTrail.cornerX(2), mCursorTrail.cornerY(2));
        mSmearPath.lineTo(mCursorTrail.cornerX(3), mCursorTrail.cornerY(3));
        mSmearPath.close();
        mPaint.setStyle(Paint.Style.FILL);
        mPaint.setColor(color);
        mPaint.setAlpha(Math.round(baseAlpha * opacity));
        canvas.drawPath(mSmearPath, mPaint);
    }

    /**
     * kitty blends the particle colour in by each particle's own coverage times {@code OPACITY}; the
     * trail's opacity does not enter into it, so particles finish their flight whatever the
     * cursor does next.
     */
    private void drawParticles(@NonNull Canvas canvas, int color, int baseAlpha) {
        int count = mParticles.collect(mFrameMs, mParticleBuf);
        mPaint.setStyle(Paint.Style.FILL);
        mPaint.setColor(color);
        for (int i = 0; i < count; i++) {
            int o = i * 4;
            mPaint.setAlpha(Math.round(baseAlpha * mParticleBuf[o + 3]));
            canvas.drawCircle(mParticleBuf[o], mParticleBuf[o + 1], mParticleBuf[o + 2], mPaint);
        }
    }

    private static float clamp01(float value) {
        return value < 0f ? 0f : (value > 1f ? 1f : value);
    }

    @NonNull
    private RectF cursorTrailBounds() {
        float c0x = mCursorTrail.cornerX(0), c1x = mCursorTrail.cornerX(1);
        float c2x = mCursorTrail.cornerX(2), c3x = mCursorTrail.cornerX(3);
        float c0y = mCursorTrail.cornerY(0), c1y = mCursorTrail.cornerY(1);
        float c2y = mCursorTrail.cornerY(2), c3y = mCursorTrail.cornerY(3);
        float left = Math.min(Math.min(c0x, c1x), Math.min(c2x, c3x));
        float right = Math.max(Math.max(c0x, c1x), Math.max(c2x, c3x));
        float top = Math.min(Math.min(c0y, c1y), Math.min(c2y, c3y));
        float bottom = Math.max(Math.max(c0y, c1y), Math.max(c2y, c3y));
        mScratch.set(left, top, right, bottom);
        return mScratch;
    }

    /** Repaint only what moved: this overlay is the size of the whole pane area. */
    private void invalidateRect(@NonNull RectF rect) {
        float slack = getResources().getDisplayMetrics().density * 2f;
        mDirty.set((int) Math.floor(rect.left - slack), (int) Math.floor(rect.top - slack),
            (int) Math.ceil(rect.right + slack), (int) Math.ceil(rect.bottom + slack));
        invalidate(mDirty);
    }

    private static Interpolator interpolator(float x1, float y1, float x2, float y2,
                                             float decelerateFallback) {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP
            ? new PathInterpolator(x1, y1, x2, y2) : new DecelerateInterpolator(decelerateFallback);
    }

    /** The standard curve, exposed so the pane frames' own animations share this family. */
    public static Interpolator standardInterpolator() {
        return STANDARD;
    }
}
