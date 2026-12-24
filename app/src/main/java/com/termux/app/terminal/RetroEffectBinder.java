package com.termux.app.terminal;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.RenderEffect;
import android.os.Build;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewParent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import com.termux.R;
import com.termux.app.chrome.RetroVeilView;
import com.termux.app.chrome.UnderGlass;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.util.Random;

/**
 * Keeps one pane drawn through the terminal effect. Before every frame the pane's window draws it
 * re-reads the pane's size, its card and where it stands under the screen's veil, and wraps a new
 * effect only when one of those has moved: a pane at rest costs a comparison, and one that slides
 * keeps its scanlines on the screen's rows instead of carrying them along.
 *
 * <p>Nothing else may set a render effect on the view this binds; NONE, or a phone below API 33,
 * takes off only the effect this binder put on.
 */
public final class RetroEffectBinder {

    /** The card a pane's effect is cut to, and what it is drawn over. */
    public interface Shape {
        /**
         * Writes {@code left, top, right, bottom} of the card in the view's own px, then the bottom
         * it is laid out to (the bend's, below the drawn one while a travel shortens it), into
         * {@code rect}, and returns its corner radius.
         */
        float card(@NonNull View view, @NonNull float[] rect);

        /**
         * Writes the box the view is shown in, {@code left, top, right, bottom} in its own px, into
         * {@code box} while that is not the one it is laid out in (a pane whose size is on its way):
         * the picture is that box's then, and the card is told in its px. False at rest.
         */
        default boolean shownBox(@NonNull float[] box) {
            return false;
        }

        /** Whether the terminal's own ground is light. */
        default boolean lightGround() {
            return false;
        }

        /** The room a bare window's pane fills, edge to edge with no card round it; null for a card. */
        @Nullable
        default View bareRoom() {
            return null;
        }

        /** Draws the view's content through {@code effect} from the next frame on; null for plain. */
        @RequiresApi(Build.VERSION_CODES.S)
        default void wear(@NonNull View view, @Nullable RenderEffect effect) {
            view.setRenderEffect(effect);
        }

        /** Whether {@link #carry} does anything: the view can hold its picture as a layer. */
        default boolean carries() {
            return false;
        }

        /** Whether the view is a Workspace's tile, never seen without the veil; false for one on Home. */
        default boolean tiled() {
            return false;
        }

        /**
         * Holds the view's finished picture, effect and all, as one layer while it moves
         * ({@code on}), multiplied by {@code scale} (RGB, white for nothing). A render effect is
         * worked out again whenever another part of its view shows, so without this a pane sliding
         * on or off the screen runs its whole program every frame.
         */
        default void carry(boolean on, @NonNull float[] scale) {}

        /** The effect was read again, before a frame or at a change: what follows the bend is told. */
        default void onRefreshed() {}
    }

    /** The most a pane stands clear of a system bar with nothing between them; any bar is thicker. */
    private static final float AIR_DP = 8f;

    @NonNull private final View mView;
    @NonNull private final Shape mShape;
    /** What the sliders ask for ({@link #setTuning}): how much of every part, and the CRT's bend. */
    private float mAmount = 1f;
    private float mBend;
    /** The veil over the pane's window, found once for each root the pane stands under. */
    @Nullable private RetroVeilView mVeil;
    @Nullable private View mVeilRoot;
    @NonNull private final PaneRetroEffect mEffect = new PaneRetroEffect();
    /** The Starfield's program, built the first time this view is drawn through it. */
    @Nullable private StarfieldEffect mStars;
    /** Where the Starfield's sky stands for this view: on screen, and read for this frame. */
    @NonNull final StarfieldSky.Place mSkyOnScreen = new StarfieldSky.Place();
    /** How many effects this binder has wrapped; for tests. */
    int mWraps;
    @NonNull private final StarfieldSky.Place mSkyScratch = new StarfieldSky.Place();
    @NonNull private final PreDrawHook mHook;

    @NonNull private PaneRetroStyle mStyle = PaneRetroStyle.NONE;
    /** What the effect on the view was made from; meaningful only while {@link #mApplied}. */
    @NonNull final RetroUniforms mOnScreen = new RetroUniforms();
    @NonNull private PaneRetroStyle mOnScreenStyle = PaneRetroStyle.NONE;
    private boolean mApplied;
    /** Whether the look in use could not be drawn: the picture is plain and flat. */
    private boolean mUndrawn;
    /** Scratch, so a frame where nothing moved allocates nothing. */
    @NonNull private final RetroUniforms mScratch = new RetroUniforms();
    @NonNull private final int[] mLocation = new int[2];
    @NonNull private final int[] mVeilLocation = new int[2];
    @NonNull private final float[] mScale = new float[2];
    @NonNull private final float[] mVeilScale = new float[2];
    @NonNull private final float[] mCard = new float[5];
    /** The box the view is shown in ({@link Shape#shownBox}), and whether it had one when last read. */
    @NonNull private final float[] mBox = new float[4];
    private boolean mBoxed;
    /** Where the pane stood in the veil and how much of it, at the last frame; NaN before one. */
    private float mSeenX = Float.NaN;
    private float mSeenY = Float.NaN;
    private float mSeenVeil;
    /** The edges the pane's ground goes on past, as last read ({@link #readOpenEdges}). */
    private boolean mOpenLeft;
    private boolean mOpenTop;
    private boolean mOpenRight;
    private boolean mOpenBottom;
    /** What they were read from, so a frame where nothing moved reads nothing. */
    @Nullable private android.view.WindowInsets mEdgeInsets;
    @NonNull private final float[] mGaps = new float[4];
    private boolean mDockBelow;
    @Nullable private View mDock;
    /** The pane has moved within {@link #SETTLE_MS}: it wears {@link RetroUniforms#moving}. */
    private boolean mMoving;
    /** Its owner carries it for as long as a travel lasts ({@link #setTravels}). */
    private boolean mTravels;
    /** The moving pane's picture is the one drawn for a whole veil, scaled to the share of it. */
    private boolean mCarried;
    @NonNull private final android.graphics.Rect mSight = new android.graphics.Rect();
    @NonNull private final float[] mCarryScale = {1f, 1f, 1f};
    /** How long a pane stands still before its lines are laid on their exact rows again. */
    private static final long SETTLE_MS = 80L;
    @NonNull private final Runnable mSettle = () -> {
        mMoving = mTravels;
        refresh();
    };
    @NonNull private final PaneScreenEvent.Slot mEvent = new PaneScreenEvent.Slot();
    /** 0..1: how far the picture is dimmed ({@link #setDim}); a pane out of focus is 1. */
    private float mDim;
    /** Whether a pane blends pixels sideways ({@link #setComposite}); CRT only. */
    private boolean mComposite;
    /** The Idle animations switch as last told ({@link #setAmbient}). */
    private boolean mAmbientSwitch;
    /** Whether the ambient loop is scheduled; false means nothing of it is posted. */
    private boolean mAmbientRunning;
    /** The flicker clock's origin and the next ambient tear, in uptime ms. */
    private long mAmbientOrigin;
    private long mNextAmbientTear;
    /** The flicker depth written into the uniforms: 0 unless the loop is playing. */
    private float mFlicker;
    @NonNull private final Random mAmbientRandom = new Random();
    /** The Idle glitch rate, read once each time the loop starts. */
    @NonNull private PaneAmbient.Rate mAmbientRate = PaneAmbient.Rate.RARE;
    @NonNull private final Runnable mAmbientTick = this::ambientTick;

    public RetroEffectBinder(@NonNull View view, @NonNull Shape shape) {
        mView = view;
        mShape = shape;
        mHook = new PreDrawHook(view, this::refresh);
    }

    /**
     * Plays one screen event ({@link PaneScreenEvent}) on this pane, replacing a live one of
     * another kind (one of the same kind still playing is left alone), and draws frames only until
     * it ends. Nothing on a style that is not CRT, while Android's animations are
     * off, or with the Screen events switch ({@code switchOn}) off; a kind that
     * {@link PaneScreenEvent.Kind#waitsForQuiet} also holds within
     * {@link PaneScreenEvent#INPUT_QUIET_MS} of a key or a scroll. The pane goes after its
     * {@code last}, which stays on its last frame until then.
     *
     * @return whether the event started
     */
    public boolean fire(@NonNull PaneScreenEvent.Kind kind, boolean switchOn, boolean last) {
        if (kind == PaneScreenEvent.Kind.NONE) return false;
        if (!PaneScreenEvent.mayFire(kind, mStyle.usesCrt(), ValueAnimator.areAnimatorsEnabled(),
            InputQuiet.isQuiet(), switchOn))
            return false;
        long durationMs = kind.goesWithPanes() ? pacedMs(mView.getContext(), kind.durationMs) : kind.durationMs;
        // Animation speed Off: the panes land at once, and there is nothing to play it over.
        if (durationMs <= 0L) return false;
        if (!mEvent.fire(kind, SystemClock.uptimeMillis(), (float) Math.random(), last, durationMs)) return false;
        mView.postInvalidateOnAnimation();
        return true;
    }

    /** {@code ms} at the speed the panes slide at: Animation speed, and Android's own on its animators. */
    static long pacedMs(@NonNull android.content.Context context, long ms) {
        float system = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ? ValueAnimator.getDurationScale() : 1f;
        return Math.round(com.termux.app.AnimationSpeed.scale(context, ms) * (double) system);
    }

    @NonNull
    public PaneRetroStyle style() {
        return mStyle;
    }

    /** The look to draw the view through, from the next frame on; NONE takes it off now. */
    public void setStyle(@Nullable PaneRetroStyle style) {
        PaneRetroStyle next = style == null || !PaneRetroEffect.available()
            ? PaneRetroStyle.NONE : style;
        mStyle = next;
        if (next != PaneRetroStyle.NONE) RetroEffectPrewarm.request(next);
        mHook.setOn(next != PaneRetroStyle.NONE);
        refresh();
        refreshAmbient();
    }

    /**
     * How far the picture is dimmed, 0..1 (an unfocused pane is 1, {@link PaneDimPolicy}): one
     * uniform, wrapped again only when it changes. Every look but the Starfield's.
     */
    public void setDim(float dim) {
        float next = Math.max(0f, Math.min(1f, dim));
        if (next == mDim) return;
        mDim = next;
        refresh();
    }

    /**
     * The Composite signal switch: on blends neighbouring pixels sideways on a CRT pane. One
     * uniform, wrapped again only when it changes; the TFT ignores it.
     */
    public void setComposite(boolean on) {
        if (on == mComposite) return;
        mComposite = on;
        refresh();
    }

    /**
     * What the Strength and Curve sliders ask for: how much of every part is drawn
     * ({@link RetroTuning#amount}) and the CRT's bend ({@link RetroTuning#bend}).
     */
    public void setTuning(float amount, float bend) {
        if (amount == mAmount && bend == mBend) return;
        mAmount = amount;
        mBend = bend;
        refresh();
    }

    /**
     * The bend the picture is drawn with now, 0 while it is flat (every look but the CRT's, and a
     * CRT this phone could not draw): what is drawn over the pane, and a touch on it, follow it
     * through {@link ScreenBend}.
     */
    public float bend() {
        return mUndrawn ? 0f : styleBend();
    }

    /**
     * What the glass under the picture is multiplied by, RGB ({@link RetroVeil#glassTint}): with
     * the lines the picture does not lay itself while it is carried.
     */
    int glassTint() {
        return tint(mCarried ? mAmount : 0f);
    }

    /** What the ground round the picture is multiplied by (a title bar's), which wears no lines on Home. */
    int groundTint() {
        return tint(0f);
    }

    private int tint(float linesAmount) {
        return mUndrawn || !mApplied ? 0xFFFFFFFF : RetroVeil.glassTint(mStyle, mSeenVeil, linesAmount);
    }

    private float styleBend() {
        return mStyle.usesCrt() ? mBend : 0f;
    }

    /**
     * The Idle animations switch: on lets a CRT pane play its ambient flicker and tear
     * ({@link PaneAmbient}) whenever the gate holds; off stops them and posts nothing at all.
     */
    public void setAmbient(boolean switchOn) {
        mAmbientSwitch = switchOn;
        refreshAmbient();
    }

    /**
     * Re-checks the ambient gate now: starts the loop if it may play and is not running, stops it
     * if it may not. For an owner whose visibility, window or screen state just changed.
     */
    public void refreshAmbient() {
        if (ambientStanding()) {
            if (!mAmbientRunning) startAmbient();
        } else {
            stopAmbient();
        }
    }

    /** Every gate of {@link PaneAmbient#ambientAllowed} but the typing hold, which only pauses. */
    private boolean ambientStanding() {
        if (!mAmbientSwitch || !mStyle.usesCrt() || !PaneRetroEffect.available()
            || !mView.isAttachedToWindow())
            return false;
        Context context = mView.getContext();
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context, false);
        PowerManager power = context.getSystemService(PowerManager.class);
        return PaneAmbient.ambientAllowed(true, true, ValueAnimator.areAnimatorsEnabled(),
            prefs != null && prefs.isLazyModeEnabled(),
            power != null && power.isPowerSaveMode(),
            power == null || power.isInteractive(),
            mView.isShown(), mView.getWindowVisibility() == View.VISIBLE, true);
    }

    private void startAmbient() {
        long now = SystemClock.uptimeMillis();
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(mView.getContext(), false);
        mAmbientRate = PaneAmbient.Rate.fromId(prefs == null ? null : prefs.getIdleTearRate());
        mAmbientRunning = true;
        mAmbientOrigin = now;
        mNextAmbientTear = now + PaneAmbient.nextTearDelayMs(mAmbientRandom, mAmbientRate);
        mView.removeCallbacks(mAmbientTick);
        mView.postDelayed(mAmbientTick, PaneAmbient.TICK_MS);
    }

    private void stopAmbient() {
        if (!mAmbientRunning) return;
        mAmbientRunning = false;
        mView.removeCallbacks(mAmbientTick);
        if (mFlicker != 0f) {
            mFlicker = 0f;
            refresh();
        }
    }

    /**
     * One tick of the ambient loop: stops for good once a gate fails, holds (flicker off, one
     * re-check after {@link PaneScreenEvent#INPUT_QUIET_MS}) after a key or a scroll, else
     * advances the flicker and fires the tear when it is due.
     */
    private void ambientTick() {
        if (!mAmbientRunning) return;
        if (!ambientStanding()) {
            stopAmbient();
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (!InputQuiet.isQuiet()) {
            if (mFlicker != 0f) {
                mFlicker = 0f;
                refresh();
            }
            mView.postDelayed(mAmbientTick, PaneScreenEvent.INPUT_QUIET_MS);
            return;
        }
        mFlicker = PaneAmbient.flickerAmplitude(true);
        // A tear never cuts into an event already playing; it waits for the next tick.
        if (now >= mNextAmbientTear && mEvent.live(now) == null) {
            mEvent.fire(PaneScreenEvent.Kind.AMBIENT_TEAR, now, mAmbientRandom.nextFloat());
            mNextAmbientTear = now + PaneAmbient.nextTearDelayMs(mAmbientRandom, mAmbientRate);
        }
        refresh();
        mView.postDelayed(mAmbientTick, PaneAmbient.TICK_MS);
    }

    /**
     * The pane's owner moves it, or the edge that cuts it, until this is off: its picture is held as
     * a moving pane's all that time, through a frame, or a finger, that stands still on the way.
     */
    public void setTravels(boolean on) {
        if (on == mTravels) return;
        mTravels = on;
        mView.removeCallbacks(mSettle);
        if (on) {
            mMoving = true;
            refresh();
        } else {
            mView.postDelayed(mSettle, SETTLE_MS);
        }
    }

    /** Off for good: the effect comes off and the view keeps no reference to this binder. */
    public void release() {
        setStyle(PaneRetroStyle.NONE);
        stopAmbient();
        mHook.release();
    }

    /**
     * Re-reads the view now rather than on its next frame: for an owner that has just changed
     * what {@link Shape} answers. Cheap when nothing moved.
     */
    public void refresh() {
        android.os.Trace.beginSection("Effect.retro.refresh");
        try {
            refreshInternal();
            mShape.onRefreshed();
        } finally {
            android.os.Trace.endSection();
        }
    }

    private void refreshInternal() {
        if (mStyle == PaneRetroStyle.NONE || !PaneRetroEffect.available()) {
            clear();
            return;
        }
        boolean boxed = mShape.shownBox(mBox);
        int width = boxed ? Math.round(mBox[2] - mBox[0]) : mView.getWidth();
        int height = boxed ? Math.round(mBox[3] - mBox[1]) : mView.getHeight();
        if (width <= 0 || height <= 0) {
            // A pane that opens from an edge, or closes to one, shows nothing there: the look stays on.
            if (!boxed) clear();
            return;
        }
        // Where the view is, is only known in a window; the first frame after attaching asks again.
        if (!mView.isAttachedToWindow()) return;
        mView.getLocationInWindow(mLocation);
        scaleOf(mView, mScale);
        if (boxed) {
            mLocation[0] += Math.round(mBox[0] * mScale[0]);
            mLocation[1] += Math.round(mBox[1] * mScale[1]);
        }
        View root = mView.getRootView();
        if (root != mVeilRoot) {
            mVeilRoot = root;
            mVeil = root.findViewById(R.id.retro_veil);
        }
        float density = mView.getResources().getDisplayMetrics().density;
        // In the veil's own px: scaled with the shell (Edit mode's miniature), pane and veil keep
        // the same rows.
        RetroVeilView veil = mVeil;
        float originX = mLocation[0];
        float originY = mLocation[1];
        float toVeilX = mScale[0];
        float toVeilY = mScale[1];
        if (veil != null) {
            veil.getLocationInWindow(mVeilLocation);
            scaleOf(veil, mVeilScale);
            originX = (originX - mVeilLocation[0]) / mVeilScale[0];
            originY = (originY - mVeilLocation[1]) / mVeilScale[1];
            toVeilX /= mVeilScale[0];
            toVeilY /= mVeilScale[1];
        }
        float share = veil == null ? 0f : veil.share();
        if (originX != mSeenX || originY != mSeenY || share != mSeenVeil) {
            // The first place it is seen at is no move, nor is one on its way to another size: its
            // picture is worked out for each box, on the screen's own rows from the first to the last.
            if (!Float.isNaN(mSeenX) && !boxed && !mBoxed) {
                mMoving = true;
                mView.removeCallbacks(mSettle);
                mView.postDelayed(mSettle, SETTLE_MS);
            }
            mSeenX = originX;
            mSeenY = originY;
            mSeenVeil = share;
        }
        mBoxed = boxed;
        float radius = mShape.card(mView, mCard);
        if (!boxed) readOpenEdges(root);
        boolean tube = mStyle.usesCrt();
        mScratch.place(width, height, originX, originY, toVeilX, toVeilY, density,
                RetroVeil.periodPx(mStyle, density), share)
            .card(mCard[0], mCard[1], mCard[2], mCard[3], radius, mCard[4])
            .tuning(mAmount, styleBend())
            .open(mOpenLeft, mOpenTop, mOpenRight, mOpenBottom)
            .picture(mShape.lightGround(), mStyle.wearsVeil() ? mDim : 0f, tube && mComposite);
        if (mApplied && mOnScreenStyle == mStyle) mScratch.nearScale(mOnScreen);
        if (boxed) {
            setDown();
        } else if (away()) {
            // The picture it wears as it comes into sight, so neither way out nor in makes another.
            setDown();
            mScratch.moving(1f);
        } else if (mMoving) mScratch.moving(carry(share));
        else if (UnderGlass.any()) hold();
        else setDown();
        long now = SystemClock.uptimeMillis();
        if (mFlicker > 0f && tube)
            mScratch.ambient(mFlicker, PaneAmbient.clockSeconds(now - mAmbientOrigin));
        PaneScreenEvent live = mEvent.live(now);
        if (live != null) {
            mScratch.event(live.kind.id, live.progress(now), live.seed);
            // The next frame of the event; once it is done the slot is empty, the uniforms go
            // back to 0 and the plain effect is wrapped once more, and the frames stop.
            if (live.progress(now) < 1f) mView.postInvalidateOnAnimation();
            else mView.postInvalidateDelayed(live.leftMs(now));
        }
        boolean stars = mStyle == PaneRetroStyle.STARFIELD;
        if (stars) {
            // The window's size, the wallpaper's pan and which sky: read every frame, so a page
            // slide or a stack move wraps one new effect per frame and nothing at rest.
            mSkyScratch.set(mLocation[0], mLocation[1], mScale[0], mScale[1], root.getWidth(),
                root.getHeight(), StarSkyFeed.panX(), StarSkyFeed.panY(), StarSkyFeed.oneSky());
        }
        if (mApplied && mOnScreenStyle == mStyle && mOnScreen.equals(mScratch)
            && (!stars || mSkyOnScreen.equals(mSkyScratch)))
            return;
        mOnScreen.copyFrom(mScratch);
        if (stars) mSkyOnScreen.copyFrom(mSkyScratch);
        mOnScreenStyle = mStyle;
        mApplied = true;
        mWraps++;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (stars && mStars == null) mStars = new StarfieldEffect();
            // Null when the shader failed to compile: the view goes back to plain, and stays so
            // without retrying every frame, since the uniforms are recorded as on screen.
            RenderEffect effect = stars
                ? mStars.effectFor(mSkyOnScreen, mOnScreen) : mEffect.effectFor(mStyle, mOnScreen);
            mUndrawn = effect == null;
            mShape.wear(mView, effect);
        }
    }

    /** Whether this is a Workspace's tile out of sight, on a place above or below the one in front. */
    private boolean away() {
        boolean plain = mUndrawn && mApplied && mOnScreenStyle == mStyle;
        return !plain && mShape.tiled() && mShape.carries() && mStyle.wearsVeil()
            && !(mView.isShown() && mView.getGlobalVisibleRect(mSight));
    }

    /**
     * The pane is on the move under {@code share} of the veil: its picture is held in a layer, and
     * once there is a veil to speak of it is the picture for a whole one, scaled down on the layer
     * as the veil comes and goes, so the program runs once for the whole move. The share to draw
     * it for: a Float still on Home keeps its own lines until the veil starts.
     */
    private float carry(float share) {
        // A look this phone could not draw leaves the picture plain: nothing to hold or to dim.
        boolean plain = mUndrawn && mApplied && mOnScreenStyle == mStyle;
        if (plain || !mShape.carries() || !mStyle.wearsVeil()) {
            setDown();
            return share;
        }
        // A tile sliding in starts under next to no veil: waiting for more would draw it for none
        // first and for a whole one a frame or two later.
        if (RetroUniforms.movingShare(share) > 0f || (share > 0f && mShape.tiled())) mCarried = true;
        if (mCarried) RetroVeil.carryScale(mStyle, mAmount, share, mCarryScale);
        else java.util.Arrays.fill(mCarryScale, 1f);
        // Out of sight there is nothing to hold: the layer would be drawn, program and all, unseen.
        mShape.carry(mView.getGlobalVisibleRect(mSight), mCarryScale);
        return mCarried ? 1f : 0f;
    }

    /**
     * The pane stands still under a sheet of glass, which draws it again on every frame the sheet
     * moves: the picture it has is held as a layer, so its program does not run in there each time.
     */
    private void hold() {
        mCarried = false;
        if (!mShape.carries()) return;
        java.util.Arrays.fill(mCarryScale, 1f);
        mShape.carry(mView.getGlobalVisibleRect(mSight), mCarryScale);
        if (mHeld) return;
        mHeld = true;
        UnderGlass.whenClear(mCleared);
    }

    /** Waits for the last sheet to go ({@link #hold}). */
    private boolean mHeld;
    @NonNull private final Runnable mCleared = () -> {
        mHeld = false;
        refresh();
    };

    /** The pane stands still: no layer, and its lines on their rows. */
    private void setDown() {
        mCarried = false;
        if (mShape.carries()) mShape.carry(false, mCarryScale);
    }

    /**
     * Reads which edges of a bare pane its ground goes on past ({@link RetroUniforms#runsPast}).
     * Its sides are those of the room it fills at rest, whichever window of its page it is; places
     * are as laid out, not where a slide or Edit mode's miniature has them now.
     */
    private void readOpenEdges(@NonNull View root) {
        View room = mShape.bareRoom();
        android.view.WindowInsets insets = room == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.R
            ? null : mView.getRootWindowInsets();
        if (insets == null) {
            mOpenLeft = mOpenTop = mOpenRight = mOpenBottom = false;
            mEdgeInsets = null;
            return;
        }
        float left = 0f;
        for (View v = room; v != null && v != root; v = parentOf(v)) left += v.getLeft();
        float top = 0f;
        for (View v = mView; v != null && v != root; v = parentOf(v)) top += v.getTop();
        float right = root.getWidth() - left - room.getWidth();
        float bottom = root.getHeight() - top - mCard[3];
        top += mCard[1];
        if (mDock == null || mDock.getRootView() != root) mDock = root.findViewById(R.id.control_bar);
        // The Dock's row lies along the bottom, its place kept while the app drawer hides it; a rail
        // stands down a side.
        boolean dockBelow = mDock != null && mDock.getVisibility() != View.GONE
            && mDock.getWidth() > root.getWidth() / 2;
        if (insets == mEdgeInsets && left == mGaps[0] && top == mGaps[1] && right == mGaps[2]
            && bottom == mGaps[3] && dockBelow == mDockBelow)
            return;
        mEdgeInsets = insets;
        mGaps[0] = left;
        mGaps[1] = top;
        mGaps[2] = right;
        mGaps[3] = bottom;
        mDockBelow = dockBelow;
        android.graphics.Insets edge = insets.getInsets(android.view.WindowInsets.Type.systemBars()
            | android.view.WindowInsets.Type.displayCutout());
        float air = AIR_DP * mView.getResources().getDisplayMetrics().density;
        mOpenLeft = RetroUniforms.runsPast(left, edge.left, air);
        mOpenTop = RetroUniforms.runsPast(top, edge.top, air);
        mOpenRight = RetroUniforms.runsPast(right, edge.right, air);
        mOpenBottom = RetroUniforms.runsPastBottom(bottom, edge.bottom, air, dockBelow);
    }

    @Nullable
    private static View parentOf(@NonNull View view) {
        ViewParent parent = view.getParent();
        return parent instanceof View ? (View) parent : null;
    }

    /** {@code view}'s scale and every ancestor's, multiplied. */
    private static void scaleOf(@NonNull View view, @NonNull float[] out) {
        float x = 1f;
        float y = 1f;
        for (View v = view; v != null; ) {
            x *= v.getScaleX();
            y *= v.getScaleY();
            ViewParent parent = v.getParent();
            v = parent instanceof View ? (View) parent : null;
        }
        out[0] = x > 0f ? x : 1f;
        out[1] = y > 0f ? y : 1f;
    }

    private void clear() {
        mEvent.clear();
        mView.removeCallbacks(mSettle);
        mMoving = mTravels;
        setDown();
        mSeenX = Float.NaN;
        if (!mApplied) return;
        mApplied = false;
        mOnScreenStyle = PaneRetroStyle.NONE;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) mShape.wear(mView, null);
    }
}
