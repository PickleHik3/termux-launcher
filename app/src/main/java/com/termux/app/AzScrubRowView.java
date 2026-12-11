package com.termux.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Build;
import android.util.AttributeSet;
import android.os.Bundle;
import com.termux.R;
import android.view.MotionEvent;
import android.view.HapticFeedbackConstants;
import android.view.ViewConfiguration;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatTextView;

import com.termux.app.chrome.GlassInk;
import com.termux.app.chrome.OnGlass;
import com.termux.app.haptics.Haptics;
import com.termux.app.launcher.az.AzBarFrame;
import com.termux.app.launcher.az.AzLetterTrack;
import com.termux.app.launcher.az.AzScrubGesture;
import com.termux.app.place.PlaceLayout.Edge;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;

public final class AzScrubRowView extends AppCompatTextView {
    public static final class LetterVisualMetrics {
        public final RectF glyphBoundsRaw = new RectF();
        public final RectF glassBoundsRaw = new RectF();
        public float baselineRawY;
        public float centerRawX;
        public char letter;

        public void clear() {
            glyphBoundsRaw.setEmpty();
            glassBoundsRaw.setEmpty();
            baselineRawY = 0f;
            centerRawX = 0f;
            letter = '\0';
        }

        public boolean isValid() {
            return !glassBoundsRaw.isEmpty();
        }
    }

    public enum InteractionMode {
        WAVE_TRACK,
        INLINE_EMPHASIS_TRACK
    }

    public enum GesturePhase {
        DOWN,
        MOVE,
        UP
    }

    public interface ScrubCallback {
        void onScrub(char letter, int selectionIndex, float touchX, float touchY, float rawX,
                     float rawY, long eventTimeMs, @NonNull GesturePhase phase);
        void onCancel();
        default void onDoubleTap() {}
    }

    public static final char PINNED_APPS_SYMBOL = AzScrubGesture.PINNED_APPS_SYMBOL;
    private static final char[] ALPHABET_LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ#".toCharArray();
    private static final char[] LETTERS = (PINNED_APPS_SYMBOL + "ABCDEFGHIJKLMNOPQRSTUVWXYZ#").toCharArray();
    private char[] visibleLetters = LETTERS;
    private String[] visibleGlyphs = buildGlyphStrings(LETTERS);

    @Nullable private ScrubCallback callback;
    private int currentSelectionIndex = 0;
    private final Paint letterPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    // The halo stroke drawn under each letter: a sharp edge on the far side of the band from the
    // fill, so a letter keeps its shape where the wallpaper under it matches it. Which side that is
    // and how much of it is drawn are GlassInk's answer, not a constant.
    private final Paint letterOutlinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect glyphRect = new Rect();
    private final Paint.FontMetrics letterFontMetrics = new Paint.FontMetrics();
    private final int[] locationOnScreen = new int[2];
    /**
     * The edge the bar stands on. Along the bottom — where the gesture was written — the letters
     * run across the width and the wave lifts them up; on any other edge the same arithmetic is
     * turned or mirrored by {@link AzBarFrame}, with the glyphs left upright.
     */
    @NonNull private Edge barEdge = Edge.BOTTOM;
    /** Where the finger is along the letters: across a row's width, down a column's height. */
    private float activeTouchAlong = -1f;
    private float waveStrength = 0f;
    private int accentColor = Color.WHITE;
    /**
     * The opaque colour the letters were measured to stand on, pushed in from what {@code ChromeInk}
     * sampled under this row, or {@link Color#TRANSPARENT} before anything has been measured. Which
     * side the halo goes and how much of it there is both come off this; see
     * {@link #setGlassBackdrop}.
     */
    private int glassBackdrop = Color.TRANSPARENT;
    /** The halo the current backdrop and fill colours resolve to; recomputed only when they move. */
    private int haloRestingColor = GlassInk.unmeasuredHalo(false);
    private int haloFocusColor = GlassInk.unmeasuredHalo(true);
    private int haloCacheBackdrop = Color.WHITE;
    private int haloCacheBase;
    private int haloCacheFocus;
    // A slow "sword-glint" sweep position (runs off-screen to off-screen) that, while the row is
    // touched, brushes a soft material-colour shimmer across every letter's outline in turn.
    private float shimmerPhase = 0f;
    private boolean shimmerActive;
    @Nullable private ValueAnimator shimmerAnimator;
    @Nullable private ValueAnimator settleAnimator;
    private long lastTapUpTimeMs;
    private float lastTapUpAlong = Float.NaN;
    private int doubleTapTimeoutMs;
    private int doubleTapSlopPx;
    private boolean suppressUpScrub;
    @NonNull private InteractionMode interactionMode = InteractionMode.WAVE_TRACK;
    @Nullable private Character lockedInlineLetter;
    private int activeLetterIndex = -1;
    static final float LETTER_SLOT_HYSTERESIS_RATIO = AzLetterTrack.SLOT_HYSTERESIS_RATIO;
    private boolean interactionRenderActive;
    private boolean rowHapticsEnabled = true;
    private int lastHapticLetterIndex = -1;
    /** Touchable dead space beside the letters, on the side the bar stands on. */
    private int chinPaddingPx;
    /**
     * Which face of the bar the matches are on, as the fan's side: false is the
     * away face, where the pinned apps row has always been, and true the face against the screen's
     * rim, which is where the row stands once the user orders it outside the letters.
     */
    private boolean previewTrackOutward;
    /** Touchable air beside the letters, on the side away from the rim the bar stands on. */
    private int crownPaddingPx;
    /**
     * True while the letters are not what the finger is choosing — it has climbed off this row and
     * is picking an icon out of the apps row, which ticks for itself.
     */
    private boolean letterTicksSuspended;

    /**
     * Hears the letter beads' lift ({@link com.termux.app.dock.AzBeadRow}): where the finger is
     * along the row ({@code fingerAlongPx}, the view's own x; NaN for none) and the lift's share
     * now, 0 at rest, 1 held, a little under 0 at the spring's overshoot. Called only on a change.
     */
    public interface BeadLiftListener {
        void onBeadLift(float fingerAlongPx, float strength);
    }

    /** Whether each letter stands on a bead of its own that lifts under the finger. */
    private boolean beadLift;
    @Nullable private BeadLiftListener beadLiftListener;
    /** The lift's share now (the spring's), and the finger it is centred on (NaN for none). */
    private float beadLiftStrength;
    private float beadFingerAlong = Float.NaN;
    private float beadPublishedStrength;
    private float beadPublishedAlong = Float.NaN;
    @Nullable private ValueAnimator beadSpring;
    private float beadSpringFrom, beadSpringTo;

    public AzScrubRowView(Context context) {
        super(context);
        init();
    }

    public AzScrubRowView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public AzScrubRowView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        setText("");
        setSingleLine(true);
        setTextSize(11f);
        applyEdgePadding();
        setClickable(true);
        updateInteractionRenderLayer(false);
        letterPaint.setTextAlign(Paint.Align.CENTER);
        letterPaint.setTextSize(getTextSize());
        letterPaint.setColor(getCurrentTextColor());
        letterOutlinePaint.setTextAlign(Paint.Align.CENTER);
        letterOutlinePaint.setStyle(Paint.Style.STROKE);
        letterOutlinePaint.setStrokeJoin(Paint.Join.ROUND);
        letterOutlinePaint.setStrokeCap(Paint.Cap.ROUND);
        ViewConfiguration viewConfiguration = ViewConfiguration.get(getContext());
        doubleTapTimeoutMs = ViewConfiguration.getDoubleTapTimeout();
        doubleTapSlopPx = viewConfiguration.getScaledDoubleTapSlop();
    }

    /**
     * Dead space beside the letters, as padding on the side the bar stands on. The letters are
     * placed off that side of the content box, so the padding lifts them clear of the dock's rim
     * and leaves the space beyond them inside the bar — space that takes a touch like the rest.
     */
    public void setChinPaddingPx(int paddingPx) {
        int chin = Math.max(0, paddingPx);
        if (chin == chinPaddingPx)
            return;
        chinPaddingPx = chin;
        applyEdgePadding();
        invalidate();
    }

    /**
     * Stands the letters on {@code edge}: a row across the top or the bottom, a column down either
     * side. Everything that follows — the chin's side, the wave's direction, which axis a touch is
     * read along — comes off this one value, so there is no second layout to keep in step.
     */
    public void setBarEdge(@NonNull Edge edge) {
        if (barEdge == edge)
            return;
        barEdge = edge;
        applyEdgePadding();
        activeTouchAlong = -1f;
        activeLetterIndex = -1;
        invalidate();
    }

    @NonNull
    public Edge barEdge() {
        return barEdge;
    }

    /** True while the letters are stacked down a column rather than laid along a row. */
    public boolean isVerticalBar() {
        return barEdge.isOnSide();
    }

    /**
     * Air over the letters, as padding on the side away from the rim the bar stands on: the dock's
     * row wears it when no apps row stands above it, so the letters are not hard under the glass's
     * top edge. Like the chin it stays inside the bar and takes a touch like the rest.
     */
    public void setCrownPaddingPx(int paddingPx) {
        int crown = Math.max(0, paddingPx);
        if (crown == crownPaddingPx)
            return;
        crownPaddingPx = crown;
        applyEdgePadding();
        invalidate();
    }

    /** The 1dp of air the letters keep, plus the chin and the crown, on the bar's two sides. */
    private void applyEdgePadding() {
        int air = dp(1);
        int chin = air + chinPaddingPx;
        int crown = air + crownPaddingPx;
        switch (barEdge) {
            case TOP:
                setPadding(0, chin, 0, crown);
                break;
            case LEFT:
                setPadding(chin, 0, crown, 0);
                break;
            case RIGHT:
                setPadding(crown, 0, chin, 0);
                break;
            case BOTTOM:
            default:
                setPadding(0, crown, 0, chin);
                break;
        }
    }

    /**
     * Which side of the letters the matches fill, so the overshoot that picks one of them is
     * measured towards the band it is picking from rather than always off the bar's away face.
     *
     * @param outward whether the fan opens towards the bar for the place on screen
     */
    public void setPreviewTrackOutward(boolean outward) {
        if (previewTrackOutward == outward)
            return;
        previewTrackOutward = outward;
    }

    /** The band the letters are drawn in: the bar's thickness without the chin and crown beside them. */
    public int letterBandThicknessPx() {
        return Math.max(0, (isVerticalBar() ? getWidth() : getHeight()) - chinPaddingPx - crownPaddingPx);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    // The letters span the bar's whole length, with no inset. Which length that is — a row's
    // width or a column's height — is the only thing the draw and the touch mapping ask.
    private float letterTrackLengthPx() {
        return Math.max(1f, isVerticalBar() ? getHeight() : getWidth());
    }

    private float letterSlotSizePx() {
        return AzLetterTrack.slotSizePx(letterTrackLengthPx(), visibleLetters.length);
    }

    /** Where letter {@code index} is drawn at rest: the fold's place when the letters are folded. */
    private float letterCenterAlongPx(int index) {
        return foldPlan(letterTrackLengthPx()).posOf(index);
    }

    /** The letter whose touch range {@code alongPx} is in: the drawn letters' ranges, folded or not. */
    private int indexForAlong(float alongPx) {
        if (visibleLetters.length == 0) return 0;
        return foldPlan(letterTrackLengthPx()).pickIndex(alongPx);
    }

    /** How many letters the row shows (the ☆ key and # included). */
    public int letterCount() {
        return visibleLetters.length;
    }

    /** One letter's slot along the row, px. */
    public float letterPitchPx() {
        return letterSlotSizePx();
    }

    /** Letter {@code index}'s centre along the row, px from its start. */
    public float letterCenterPx(int index) {
        return letterCenterAlongPx(index);
    }

    /**
     * Stands each letter on a bead of its own (the dock's Lens beads with the row under the
     * icons) that rises with its letter under the finger, or lets go. {@code listener} hears the
     * lift so the dock's glass draws the beads where the letters are.
     */
    public void setBeadLift(boolean on, @Nullable BeadLiftListener listener) {
        beadLiftListener = on ? listener : null;
        if (beadLift == on) return;
        beadLift = on;
        stopBeadSpring();
        beadLiftStrength = 0f;
        beadFingerAlong = Float.NaN;
        beadPublishedStrength = 0f;
        beadPublishedAlong = Float.NaN;
        invalidate();
    }

    /** Whether the letters stand on lifting beads ({@link #setBeadLift}). */
    public boolean beadLift() {
        return beadLift;
    }

    /** Springs the beads' lift toward {@code target} (1 held, 0 at rest) from where it is now. */
    private void springBeadLiftTo(float target) {
        if (!beadLift) return;
        stopBeadSpring();
        if (!isAttachedToWindow() || beadLiftStrength == target) {
            settleBeadLift(target);
            return;
        }
        beadSpringFrom = beadLiftStrength;
        beadSpringTo = target;
        ValueAnimator spring = ValueAnimator.ofFloat(0f, com.termux.app.dock.AzBeadRow.SPRING_MS);
        spring.setDuration(com.termux.app.dock.AzBeadRow.SPRING_MS);
        spring.setInterpolator(null);
        spring.addUpdateListener(animation -> {
            beadLiftStrength = com.termux.app.dock.AzBeadRow.spring(beadSpringFrom, beadSpringTo,
                (float) animation.getAnimatedValue());
            publishBeadLift();
            invalidate();
        });
        spring.addListener(new android.animation.AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override
            public void onAnimationCancel(android.animation.Animator animation) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                if (!cancelled) settleBeadLift(beadSpringTo);
            }
        });
        beadSpring = spring;
        spring.start();
    }

    private void settleBeadLift(float target) {
        beadLiftStrength = target;
        if (target == 0f) beadFingerAlong = Float.NaN;
        publishBeadLift();
        invalidate();
    }

    private void stopBeadSpring() {
        ValueAnimator spring = beadSpring;
        beadSpring = null;
        if (spring != null) spring.cancel();
    }

    /** Tells the listener where the lift is, when it moved. */
    private void publishBeadLift() {
        BeadLiftListener listener = beadLiftListener;
        if (listener == null) return;
        float along = beadLiftStrength == 0f ? Float.NaN : beadFingerAlong;
        if (Float.compare(along, beadPublishedAlong) == 0
            && Float.compare(beadLiftStrength, beadPublishedStrength) == 0) return;
        beadPublishedAlong = along;
        beadPublishedStrength = beadLiftStrength;
        listener.onBeadLift(along, beadLiftStrength);
    }

    /** The frame that turns this bar's own touch points into the canonical bottom-bar ones. */
    @NonNull
    private AzBarFrame localFrame() {
        return AzBarFrame.of(barEdge, getWidth(), getHeight());
    }

    /**
     * The x a letter's glyph is centred on. A row centres it on its slot along the width; a column
     * centres it across the whole bar, so the letters stand on the pill's middle line, and lets the
     * wave carry it away from the edge, which is sideways there rather than up.
     */
    private float letterDrawX(float alongCenterPx, float waveLiftPx) {
        if (!isVerticalBar())
            return alongCenterPx;
        return com.termux.app.launcher.az.AzBarHostGeometry.columnLetterCentrePx(getWidth(),
            waveLiftPx, barEdge == Edge.LEFT);
    }

    /**
     * The baseline a letter sits on, for whatever text size {@code letterPaint} currently holds.
     * A horizontal bar centres each glyph on the bar's own centre line and lets the wave carry it
     * away from the edge; a column centres each glyph on its own slot down the bar.
     */
    private float letterDrawBaseline(float alongCenterPx, float waveLiftPx) {
        letterPaint.getFontMetrics(letterFontMetrics);
        if (isVerticalBar()) {
            return alongCenterPx - ((letterFontMetrics.ascent + letterFontMetrics.descent) * 0.5f);
        }
        return horizontalLetterBaselinePx(getHeight(), letterFontMetrics.ascent,
            letterFontMetrics.descent, waveLiftPx, barEdge);
    }

    /**
     * Where a glyph sits on a horizontal bar: centred on the view's full-height centre line, chin
     * included, with the scrub wave riding on top of that. The lift always carries the letter away
     * from the screen edge the bar is docked against — down from a top bar, up from a bottom one.
     *
     * @param heightPx the bar's whole height, padding and chin included
     * @param ascent   the font's ascent, negative as {@link android.graphics.Paint.FontMetrics}
     *                 reports it
     * @param descent  the font's descent, positive
     * @param liftPx   how far the wave carries this letter, never negative
     * @param edge     the screen edge the bar is docked against
     */
    static float horizontalLetterBaselinePx(float heightPx, float ascent, float descent,
                                            float liftPx, @NonNull Edge edge) {
        float centred = (heightPx * 0.5f) - ((ascent + descent) * 0.5f);
        return edge == Edge.TOP ? centred + liftPx : centred - liftPx;
    }


    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float width = getWidth();
        float height = getHeight();
        if (width <= 0 || height <= 0) return;

        int baseColor = getCurrentTextColor();
        int focusColor = resolveFocusLetterColor();
        refreshHalos(baseColor, focusColor);
        letterPaint.setColor(baseColor);
        float baseTextSize = getTextSize();
        letterPaint.setTextSize(baseTextSize);
        float trackLength = letterTrackLengthPx();
        float slot = letterSlotSizePx();
        float anchorAlong = activeTouchAlong < 0f ? (trackLength * 0.5f) : activeTouchAlong;
        float waveAmplitude = interactionMode == InteractionMode.INLINE_EMPHASIS_TRACK ? 0f : (dp(ScrubWave.LIFT_DP) * waveStrength);
        int activeIndex = resolveActiveIndex(anchorAlong);
        boolean hasInlineFocus = interactionMode == InteractionMode.INLINE_EMPHASIS_TRACK
            && waveStrength > 0.01f
            && (activeTouchAlong >= 0f || lockedInlineLetter != null);

        // Too few cells for every letter at a readable pitch: every few letters stand with a dot
        // between, and the letters near the finger fan out to the pitch that reads (AzFold).
        float readPitch = baseTextSize * com.termux.app.launcher.az.AzFold.PITCH_EM;
        com.termux.app.launcher.az.AzFold.Plan fold = foldPlan(trackLength);
        boolean folded = fold.folded();
        boolean touching = folded && waveStrength > 0.01f && activeTouchAlong >= 0f;
        float fingerSlot = touching ? fold.indexOf(anchorAlong) : 0f;
        float fanGain = touching ? clamp01(waveStrength) : 0f;
        for (int i = 0; i < visibleLetters.length; i++) {
            float along = letterCenterAlongPx(i);
            float glyphAlpha = 1f;
            if (folded) {
                // A folded letter shows where the fan reaches it and has parted it. The letter under
                // the thumb shows as long as the fan is open; a letter locked while the thumb is on
                // the apps (inline) stands under no fan, so only the parting shows it.
                float shown = touching ? fold.shown(i, fingerSlot, readPitch, fanGain) : (fold.stands(i) ? 1f : 0f);
                boolean underThumb = touching && i == activeIndex
                    && interactionMode != InteractionMode.INLINE_EMPHASIS_TRACK;
                glyphAlpha = underThumb ? Math.max(shown, fanGain) : shown;
                if (glyphAlpha <= 0.02f) continue;
                // One map for drawing and touch; the fan is a lens on the resting places.
                along = touching
                    ? fold.fannedPosOf(i, fingerSlot, readPitch, fanGain)
                    : fold.posOf(i);
                // A glyph the fan pushes past the item's end slides out fading.
                if (touching) glyphAlpha *= com.termux.app.launcher.az.AzFold.edgeFade(along, trackLength, readPitch);
                if (glyphAlpha <= 0.02f) continue;
            }
            float distance = Math.abs(along - anchorAlong) / Math.max(1f, slot);
            float envelope = ScrubWave.envelope(distance);
            float waveLift = ScrubWave.lift(envelope) * waveAmplitude;
            boolean activeFocus = interactionMode == InteractionMode.INLINE_EMPHASIS_TRACK
                ? (hasInlineFocus && i == activeIndex)
                : (waveStrength > 0.01f && i == activeIndex);
            boolean onBead = beadLift && !isVerticalBar();
            if (onBead) {
                // Each letter rides its bead: the bead's own lift, so glyph and glass never part.
                waveLift = com.termux.app.dock.AzBeadRow.liftPx(along, beadFingerAlong, slot,
                    dp(com.termux.app.dock.AzBeadRow.LIFT_PEAK_DP) * beadLiftStrength);
            } else if (activeFocus && interactionMode != InteractionMode.INLINE_EMPHASIS_TRACK) {
                waveLift *= ScrubWave.FOCUS_LIFT_GAIN;
                waveLift = Math.max(waveLift, dp(6));
            }
            // On a bead the glyph swells less, so it stays inside its small lens.
            float scale = interactionMode == InteractionMode.INLINE_EMPHASIS_TRACK
                ? (activeFocus ? 1.14f : 1f)
                : (1f + ((onBead ? 0.12f : 0.34f) * envelope * waveStrength));
            letterPaint.setTextSize(baseTextSize * scale);
            applyLetterWeight(envelope, activeFocus);
            float baseline = letterDrawBaseline(along, waveLift);
            float x = letterDrawX(along, waveLift);
            if (activeFocus) {
                letterPaint.setColor(focusColor);
            } else {
                float colorProgress = interactionMode == InteractionMode.INLINE_EMPHASIS_TRACK
                    ? 0f
                    : clamp01(envelope * waveStrength * 0.72f);
                letterPaint.setColor(blendColors(baseColor, focusColor, colorProgress));
            }
            // Halo pass under the fill: a sharp stroke on the far side of the band from the letter,
            // so the glyph has an edge wherever the wallpaper happens to match it. Constant width
            // so the stroke never thickens enough to fill the letters' inner holes (no "bloat").
            String glyph = visibleGlyphs[i];
            float density = getResources().getDisplayMetrics().density;
            letterOutlinePaint.setTextSize(letterPaint.getTextSize());
            letterOutlinePaint.setTypeface(letterPaint.getTypeface());
            letterOutlinePaint.setStrokeWidth(density * GlassInk.HALO_STROKE_DP);
            // Sword-glint shimmer: a soft material-accent highlight that the sweep brushes across
            // each outline in turn. Gaussian falloff around the sweep position; soothing, capped.
            // The blend only ever moves the halo towards a mid accent, which is towards the band it
            // is drawn on, so a glint can lower the halo's contrast but never raise it past the
            // glyph's — the ceiling in the resolved alpha holds through the sweep.
            int outlineBase = activeFocus ? haloFocusColor : haloRestingColor;
            if (shimmerActive) {
                float lx = along / trackLength;
                float d = (lx - shimmerPhase) / 0.16f;
                float glint = (float) Math.exp(-(d * d));
                if (glint > 0.001f) {
                    outlineBase = blendColors(outlineBase,
                        withAlpha(accentColor, Color.alpha(outlineBase)), clamp01(glint) * 0.6f);
                }
            }
            letterOutlinePaint.setColor(outlineBase);
            if (glyphAlpha < 1f) {
                letterOutlinePaint.setAlpha(Math.round(Color.alpha(letterOutlinePaint.getColor()) * glyphAlpha));
                letterPaint.setAlpha(Math.round(Color.alpha(letterPaint.getColor()) * glyphAlpha));
            }
            canvas.drawText(glyph, x, baseline, letterOutlinePaint);
            canvas.drawText(glyph, x, baseline, letterPaint);
        }
        if (folded) drawFoldDots(canvas, fold, slot, baseColor, baseTextSize, readPitch, touching, fingerSlot, fanGain);
    }

    private com.termux.app.launcher.az.AzFold.Plan foldPlanCache;
    private float foldPlanTrack = -1f;
    private float foldPlanPitch = -1f;
    private int foldPlanCount = -1;

    /** The fold for the track as it stands, kept while track, glyphs and text size stay the same. */
    private com.termux.app.launcher.az.AzFold.Plan foldPlan(float trackLength) {
        float readPitch = getTextSize() * com.termux.app.launcher.az.AzFold.PITCH_EM;
        if (foldPlanCache == null || foldPlanTrack != trackLength || foldPlanPitch != readPitch
            || foldPlanCount != visibleLetters.length) {
            foldPlanCache = com.termux.app.launcher.az.AzFold.plan(trackLength, visibleLetters.length, 1, readPitch);
            foldPlanTrack = trackLength;
            foldPlanPitch = readPitch;
            foldPlanCount = visibleLetters.length;
        }
        return foldPlanCache;
    }

    /** The dots standing for the folded letters between the standing ones, each easing out as the fan opens over it. */
    private void drawFoldDots(Canvas canvas, com.termux.app.launcher.az.AzFold.Plan fold, float slot, int baseColor, float baseTextSize,
                              float readPitch, boolean touching, float fingerSlot, float fanGain) {
        letterPaint.setTextSize(baseTextSize);
        applyLetterWeight(0f, false);
        for (int i = 0; i < visibleLetters.length; i++) {
            float along = fold.dotAlong(i);
            if (Float.isNaN(along)) continue;
            float offset = fold.indexOf(along) - fingerSlot;
            float alpha = touching ? 1f - com.termux.app.launcher.az.AzFold.reveal(offset) * fanGain : 1f;
            if (touching) {
                // The dots move with the standing letters through the same lens, and leave the
                // item's ends with them.
                alpha *= fold.dotFade(i, fingerSlot, readPitch, fanGain);
                along = fold.fannedAt(along, fingerSlot, readPitch, fanGain);
            }
            if (alpha <= 0.02f) continue;
            letterPaint.setColor(baseColor);
            letterPaint.setAlpha(Math.round(Color.alpha(baseColor) * alpha * 0.8f));
            canvas.drawText("\u00B7", letterDrawX(along, 0f), letterDrawBaseline(along, 0f), letterPaint);
        }
    }

    @Override
    public boolean hasOverlappingRendering() {
        return false;
    }

    public void setScrubCallback(@Nullable ScrubCallback callback) {
        this.callback = callback;
    }

    public void setRowHapticsEnabled(boolean enabled) {
        rowHapticsEnabled = enabled;
    }

    /**
     * Hands the letter tick over to whoever the finger is actually choosing with. The scrub can
     * climb off this row and go on picking an icon out of the apps row, which ticks per icon; the
     * letter slots underneath keep passing by, and ticking on those too made the whole gesture
     * feel like a scrub along the letters no matter which row the finger was on.
     */
    public void setLetterHapticTicksSuspended(boolean suspended) {
        letterTicksSuspended = suspended;
    }

    // ---------------------------------------------------------------- TalkBack: one adjustable node

    /** Who opens a letter's first app when TalkBack activates the strip. */
    public interface LetterChosenListener {
        void onLetterChosen(char letter);
    }

    @Nullable private LetterChosenListener letterChosenListener;
    /**
     * The glyphs the row stands now, the pinned-apps mark first: what the editor's board draws for
     * the item, so the board and the Dock show one A-Z. Read only; replaced, never changed, when
     * the letters change.
     */
    @NonNull
    public char[] shownLetters() {
        return visibleLetters;
    }

    /** The letter TalkBack is on: an index into {@link #visibleLetters}, never the pinned-apps mark. */
    private int a11yLetterIndex = 1;

    public void setLetterChosenListener(@Nullable LetterChosenListener listener) {
        letterChosenListener = listener;
    }

    /** The letter TalkBack is on, or 0 when there are none. */
    private char a11yLetter() {
        if (visibleLetters.length < 2) return 0;
        a11yLetterIndex = Math.max(1, Math.min(visibleLetters.length - 1, a11yLetterIndex));
        return visibleLetters[a11yLetterIndex];
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(@NonNull android.view.accessibility.AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName(android.widget.SeekBar.class.getName());
        info.setContentDescription(getContext().getString(R.string.az_strip_description));
        char letter = a11yLetter();
        if (letter != 0 && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            info.setStateDescription(String.valueOf(letter));
        }
        info.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
        info.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
        info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(
            android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK,
            getContext().getString(R.string.az_strip_open_first)));
    }

    @Override
    public boolean performAccessibilityAction(int action, @Nullable Bundle arguments) {
        if (action == android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            || action == android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) {
            int step = action == android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ? 1 : -1;
            int next = a11yLetterIndex + step;
            if (next < 1 || next >= visibleLetters.length) return false;
            a11yLetterIndex = next;
            sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_SELECTED);
            announceForAccessibility(String.valueOf(a11yLetter()));
            return true;
        }
        if (action == android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK) {
            char letter = a11yLetter();
            if (letter == 0 || letterChosenListener == null) return false;
            letterChosenListener.onLetterChosen(letter);
            return true;
        }
        return super.performAccessibilityAction(action, arguments);
    }

    public void setVisibleLetters(@NonNull Set<Character> letters) {
        if (letters.isEmpty()) {
            if (Arrays.equals(visibleLetters, LETTERS)) {
                return;
            }
            visibleLetters = LETTERS;
            visibleGlyphs = buildGlyphStrings(visibleLetters);
            onLettersChanged();
            return;
        }
        LinkedHashSet<Character> normalized = new LinkedHashSet<>();
        for (Character c : letters) {
            if (c == null) continue;
            char upper = Character.toUpperCase(c);
            if ((upper >= 'A' && upper <= 'Z') || upper == '#') {
                normalized.add(upper);
            }
        }
        if (normalized.isEmpty()) {
            if (Arrays.equals(visibleLetters, LETTERS)) {
                return;
            }
            visibleLetters = LETTERS;
            visibleGlyphs = buildGlyphStrings(visibleLetters);
            onLettersChanged();
            return;
        }
        char[] out = new char[normalized.size() + 1];
        int i = 0;
        out[i++] = PINNED_APPS_SYMBOL;
        for (char base : ALPHABET_LETTERS) {
            if (normalized.contains(base)) {
                out[i++] = base;
            }
        }
        char[] nextVisibleLetters;
        if (i <= 1) {
            nextVisibleLetters = LETTERS;
        } else if (i == out.length) {
            nextVisibleLetters = out;
        } else {
            char[] trimmed = new char[i];
            System.arraycopy(out, 0, trimmed, 0, i);
            nextVisibleLetters = trimmed;
        }
        if (Arrays.equals(visibleLetters, nextVisibleLetters)) {
            return;
        }
        visibleLetters = nextVisibleLetters;
        visibleGlyphs = buildGlyphStrings(visibleLetters);
        onLettersChanged();
    }

    /**
     * The letters shown changed: drawn again, and on beads laid out again so the dock reads the
     * row's slots afresh (its layout listener hands the beads their new count and pitch).
     */
    private void onLettersChanged() {
        invalidate();
        if (beadLift) requestLayout();
    }

    public void setInteractionAccentColor(int color) {
        if (accentColor == color) {
            return;
        }
        accentColor = color;
        invalidate();
    }

    /**
     * What the letters stand on, as the chrome measured it: the opaque colour behind this row once
     * the wallpaper, the launcher's dim and any glass over them are composited.
     *
     * <p>The row itself draws no glass — its background is transparent — so this is the only way it
     * can know whether it is standing on something light or something dark, and the halo cannot be
     * decided without it. {@link Color#TRANSPARENT} means nothing has been measured yet, and the
     * letters keep the dark halo they have always had until something has.</p>
     */
    public void setGlassBackdrop(int surfaceColor) {
        if (glassBackdrop == surfaceColor) {
            return;
        }
        glassBackdrop = surfaceColor;
        invalidate();
    }

    /** The opaque colour the letters were last told they stand on; {@code 0} until measured. */
    public int glassBackdrop() {
        return glassBackdrop;
    }

    /** The halo drawn under a resting letter right now, alpha included. For tests and for measuring. */
    public int restingHaloColor() {
        refreshHalos(getCurrentTextColor(), resolveFocusLetterColor());
        return haloRestingColor;
    }

    /** The halo drawn under the focused letter right now, alpha included. */
    public int focusHaloColor() {
        refreshHalos(getCurrentTextColor(), resolveFocusLetterColor());
        return haloFocusColor;
    }

    /**
     * Resolves the two halos, and only when one of the three colours they depend on has moved: the
     * search behind {@link GlassInk#haloAlpha} walks up to 195 alpha steps and this is called from
     * {@link #onDraw}, which runs on every frame of the scrub.
     */
    private void refreshHalos(int baseColor, int focusColor) {
        if (haloCacheBackdrop == glassBackdrop && haloCacheBase == baseColor
            && haloCacheFocus == focusColor) {
            return;
        }
        haloCacheBackdrop = glassBackdrop;
        haloCacheBase = baseColor;
        haloCacheFocus = focusColor;
        if (Color.alpha(glassBackdrop) == 0) {
            // Nothing measured yet: exactly what the row drew before the backdrop was ever sampled.
            haloRestingColor = GlassInk.unmeasuredHalo(false);
            haloFocusColor = GlassInk.unmeasuredHalo(true);
            return;
        }
        haloRestingColor = GlassInk.halo(baseColor, glassBackdrop, false);
        haloFocusColor = GlassInk.focusHalo(focusColor, baseColor, glassBackdrop);
    }

    public void setInteractionMode(@NonNull InteractionMode mode) {
        if (interactionMode == mode && (mode != InteractionMode.WAVE_TRACK || lockedInlineLetter == null)) {
            return;
        }
        interactionMode = mode;
        if (mode == InteractionMode.WAVE_TRACK) {
            lockedInlineLetter = null;
        }
        invalidate();
    }

    public void setLockedInlineLetter(@Nullable Character letter) {
        if (lockedInlineLetter == null ? letter == null : lockedInlineLetter.equals(letter)) {
            return;
        }
        lockedInlineLetter = letter;
        invalidate();
    }

    public void getLetterFocusBoundsOnScreen(char letter, @NonNull RectF out) {
        LetterVisualMetrics metrics = new LetterVisualMetrics();
        if (getLetterVisualMetricsOnScreen(letter, metrics)) {
            out.set(metrics.glassBoundsRaw);
        } else {
            out.setEmpty();
        }
    }

    public boolean getLetterVisualMetricsOnScreen(char letter, @NonNull LetterVisualMetrics out) {
        out.clear();
        if (getWidth() <= 0 || getHeight() <= 0 || visibleLetters.length == 0) {
            return false;
        }

        float trackLength = letterTrackLengthPx();
        float slot = letterSlotSizePx();
        float anchorAlong = activeTouchAlong < 0f ? (trackLength * 0.5f) : activeTouchAlong;
        int activeIndex = resolveActiveIndex(anchorAlong);
        int index = indexOfVisibleLetter(letter);
        if (index < 0) {
            index = activeIndex;
        }
        if (index < 0 || index >= visibleLetters.length) {
            return false;
        }

        boolean activeFocus = index == activeIndex;
        float along = letterCenterAlongPx(index);
        float distance = Math.abs(along - anchorAlong) / Math.max(1f, slot);
        float envelope = ScrubWave.envelope(distance);
        float waveLift = interactionMode == InteractionMode.INLINE_EMPHASIS_TRACK
            ? 0f
            : ScrubWave.lift(envelope) * (dp(ScrubWave.LIFT_DP) * waveStrength);
        if (activeFocus && interactionMode != InteractionMode.INLINE_EMPHASIS_TRACK) {
            waveLift *= ScrubWave.FOCUS_LIFT_GAIN;
            waveLift = Math.max(waveLift, dp(6));
        }
        float baseTextSize = getTextSize();
        float scale = interactionMode == InteractionMode.INLINE_EMPHASIS_TRACK
            ? (activeFocus ? 1.14f : 1f)
            : (1f + (0.34f * envelope * waveStrength));
        letterPaint.setTextSize(baseTextSize * scale);
        applyLetterWeight(envelope, activeFocus);
        float baseline = letterDrawBaseline(along, waveLift);
        float x = letterDrawX(along, waveLift);
        String label = visibleGlyphs[index];
        glyphRect.setEmpty();
        letterPaint.getTextBounds(label, 0, label.length(), glyphRect);
        float glyphLeft = x + glyphRect.left;
        float glyphRight = x + glyphRect.right;
        float glyphTop = baseline + glyphRect.top;
        float glyphBottom = baseline + glyphRect.bottom;
        float glyphWidth = glyphRight - glyphLeft;
        if (glyphRight <= glyphLeft) {
            float textWidth = Math.max(letterPaint.measureText(label), dp(8));
            glyphLeft = x - (textWidth * 0.5f);
            glyphRight = x + (textWidth * 0.5f);
            glyphWidth = textWidth;
        } else {
            glyphWidth = Math.max(dp(8), glyphWidth);
        }
        // The glass is padded from its slot along the bar and from the glyph across it, whichever
        // axis each of those happens to be: a column's slot is its height, a row's is its width.
        float glyphAcross = isVerticalBar() ? glyphWidth : (glyphBottom - glyphTop);
        float padAlong = Math.max(dp(3), Math.min(dp(5), slot * 0.10f));
        float padAcross = Math.max(dp(2), Math.min(dp(4), Math.max(1f, glyphAcross) * 0.22f));
        float padX = isVerticalBar() ? padAcross : padAlong;
        float padY = isVerticalBar() ? padAlong : padAcross;
        float glassLeft = Math.max(0f, glyphLeft - padX);
        float glassRight = Math.min(getWidth(), glyphRight + padX);
        float glassTop = Math.max(0f, glyphTop - padY);
        float glassBottom = Math.min(getHeight(), glyphBottom + padY);

        getLocationOnScreen(locationOnScreen);
        out.letter = visibleLetters[index];
        out.centerRawX = locationOnScreen[0] + x;
        out.baselineRawY = locationOnScreen[1] + baseline;
        out.glyphBoundsRaw.set(
            locationOnScreen[0] + (x - (glyphWidth * 0.5f)),
            locationOnScreen[1] + glyphTop,
            locationOnScreen[0] + (x + (glyphWidth * 0.5f)),
            locationOnScreen[1] + glyphBottom
        );
        out.glassBoundsRaw.set(
            locationOnScreen[0] + glassLeft,
            locationOnScreen[1] + glassTop,
            locationOnScreen[0] + glassRight,
            locationOnScreen[1] + glassBottom
        );
        return true;
    }

    /** The letters' opacity while no finger is on them: the Dock card's Faint, else full. */
    private float restingAlpha = 1f;
    private static final long LETTERS_FADE_IN_MS = 120L;
    private static final long LETTERS_FADE_OUT_MS = 240L;

    /**
     * The letters' opacity at rest ({@code AzShowMode#restingAlpha}): Faint keeps them at about
     * a third, still scrubbable, and a finger on them brings them to full for the scrub.
     */
    public void setRestingAlpha(float alpha) {
        float clamped = Float.isNaN(alpha) ? 1f : Math.max(0f, Math.min(1f, alpha));
        if (restingAlpha == clamped) return;
        restingAlpha = clamped;
        if (activeLetterIndex < 0) {
            animate().cancel();
            setAlpha(clamped);
        }
    }

    private void fadeLettersTo(float alpha, long durationMs) {
        if (getAlpha() == alpha) return;
        animate().cancel();
        if (!isAttachedToWindow()) {
            setAlpha(alpha);
            return;
        }
        animate().alpha(alpha).setDuration(durationMs).start();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (callback == null) return super.onTouchEvent(event);
        int fadeAction = event.getActionMasked();
        if (fadeAction == MotionEvent.ACTION_DOWN) {
            fadeLettersTo(1f, LETTERS_FADE_IN_MS);
        } else if (fadeAction == MotionEvent.ACTION_UP
            || fadeAction == MotionEvent.ACTION_CANCEL) {
            fadeLettersTo(restingAlpha, LETTERS_FADE_OUT_MS);
        }
        // Read in the canonical frame the gesture is written in: "along" the letters, and "away"
        // from the bar, whichever screen axes those are on this edge. A bottom bar is the frame
        // itself, so this is the identity there.
        AzBarFrame frame = localFrame();
        float alongRaw = frame.canonicalX(event.getX(), event.getY());
        float awayRaw = frame.canonicalY(event.getX(), event.getY());
        float along = Math.max(0f, Math.min(letterTrackLengthPx(), alongRaw));
        char letter = pickLetter(along, event.getActionMasked() != MotionEvent.ACTION_DOWN);
        // Measured against the letter band, not the whole bar: the chin beside the letters is
        // touchable space, and letting it stretch the step would retune the drag-up selection
        // behind the user's back the moment the extra-keys row is hidden.
        //
        // The overshoot is how far past the bar the finger has carried, towards the matches. That
        // is off the away face for the arrangement this was written for, and off the rim face when
        // the stack puts the row outside the letters, so the step is signed rather than negated.
        float barThicknessPx = isVerticalBar() ? getWidth() : getHeight();
        float overshoot = previewTrackOutward ? (awayRaw - barThicknessPx) : -awayRaw;
        int selectionIndex = Math.max(0,
            (int) (overshoot / Math.max(dp(12f), letterBandThicknessPx() / 2f)));
        currentSelectionIndex = selectionIndex;

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                stopSettleAnimation();
                startShimmer();
                updateInteractionRenderLayer(true);
                activeTouchAlong = along;
                activeLetterIndex = indexOfVisibleLetter(letter);
                lastHapticLetterIndex = activeLetterIndex;
                waveStrength = 1f;
                beadFingerAlong = along;
                springBeadLiftTo(1f);
                if (interactionMode == InteractionMode.WAVE_TRACK) {
                    lockedInlineLetter = null;
                }
                com.termux.app.window.WindowLayers.raiseWithin(this);
                updateInteractionLayerOffset();
                invalidate();
                long now = event.getEventTime();
                boolean isDoubleTap = (now - lastTapUpTimeMs) <= doubleTapTimeoutMs
                    && !Float.isNaN(lastTapUpAlong)
                    && Math.abs(along - lastTapUpAlong) <= doubleTapSlopPx;
                if (isDoubleTap) {
                    suppressUpScrub = true;
                    callback.onDoubleTap();
                    return true;
                }
                suppressUpScrub = false;
                callback.onScrub(letter, currentSelectionIndex, alongRaw, awayRaw,
                    event.getRawX(), event.getRawY(), event.getEventTime(), GesturePhase.DOWN);
                return true;
            case MotionEvent.ACTION_MOVE:
                int nextHapticLetterIndex = indexOfVisibleLetter(letter);
                boolean crossedLetterBoundary = RowHapticTickHelper.isBoundaryCrossing(
                    lastHapticLetterIndex, nextHapticLetterIndex);
                lastHapticLetterIndex = nextHapticLetterIndex;
                activeTouchAlong = along;
                beadFingerAlong = along;
                publishBeadLift();
                waveStrength = interactionMode == InteractionMode.INLINE_EMPHASIS_TRACK ? 0.92f : 1f;
                updateInteractionLayerOffset();
                invalidate();
                callback.onScrub(letter, currentSelectionIndex, alongRaw, awayRaw,
                    event.getRawX(), event.getRawY(), event.getEventTime(), GesturePhase.MOVE);
                // Ticked after the callback, not before it: the gesture advances in there, and this
                // sample is what decides whose row the finger is on. Asking first would tick a
                // letter for the sample that just handed the gesture to the apps row.
                if (crossedLetterBoundary && rowHapticsEnabled && !letterTicksSuspended) {
                    Haptics.tick(this, HapticFeedbackConstants.CLOCK_TICK);
                }
                return true;
            case MotionEvent.ACTION_UP:
                lastHapticLetterIndex = -1;
                lastTapUpTimeMs = event.getEventTime();
                lastTapUpAlong = along;
                if (!suppressUpScrub) {
                    callback.onScrub(letter, currentSelectionIndex, alongRaw, awayRaw,
                        event.getRawX(), event.getRawY(), event.getEventTime(), GesturePhase.UP);
                }
                suppressUpScrub = false;
                springBeadLiftTo(0f);
                if (interactionMode == InteractionMode.WAVE_TRACK) {
                    activeLetterIndex = -1;
                    animateWaveRelease();
                } else {
                    waveStrength = 0f;
                    activeTouchAlong = -1f;
                    activeLetterIndex = -1;
                    stopShimmer();
                    updateInteractionRenderLayer(false);
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                lastHapticLetterIndex = -1;
                suppressUpScrub = false;
                callback.onCancel();
                springBeadLiftTo(0f);
                if (interactionMode == InteractionMode.WAVE_TRACK) {
                    activeLetterIndex = -1;
                    animateWaveRelease();
                } else {
                    waveStrength = 0f;
                    activeTouchAlong = -1f;
                    activeLetterIndex = -1;
                    stopShimmer();
                    updateInteractionRenderLayer(false);
                    invalidate();
                }
                return true;
            default:
                return super.onTouchEvent(event);
        }
    }

    private void animateWaveRelease() {
        stopSettleAnimation();
        if (!isAttachedToWindow()) {
            waveStrength = 0f;
            activeTouchAlong = -1f;
            stopShimmer();
            updateInteractionRenderLayer(false);
            invalidate();
            return;
        }
        settleAnimator = ValueAnimator.ofFloat(waveStrength, 0f);
        settleAnimator.setDuration(ScrubWave.SETTLE_MS);
        settleAnimator.addUpdateListener(animation -> {
            waveStrength = (float) animation.getAnimatedValue();
            updateInteractionLayerOffset();
            invalidate();
        });
        settleAnimator.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                waveStrength = 0f;
                activeTouchAlong = -1f;
                stopShimmer();
                updateInteractionRenderLayer(false);
                invalidate();
            }

            @Override
            public void onAnimationCancel(android.animation.Animator animation) {
                stopShimmer();
                updateInteractionRenderLayer(false);
            }
        });
        settleAnimator.start();
    }

    private void startShimmer() {
        shimmerActive = true;
        if (shimmerAnimator != null && shimmerAnimator.isRunning()) return;
        if (!isAttachedToWindow()) return;
        // Sweep from just off the left edge to just off the right, slow and linear, repeating.
        shimmerAnimator = ValueAnimator.ofFloat(-0.2f, 1.2f);
        shimmerAnimator.setDuration(1700L);
        shimmerAnimator.setRepeatCount(ValueAnimator.INFINITE);
        shimmerAnimator.setRepeatMode(ValueAnimator.RESTART);
        shimmerAnimator.setInterpolator(new android.view.animation.LinearInterpolator());
        shimmerAnimator.addUpdateListener(animation -> {
            shimmerPhase = (float) animation.getAnimatedValue();
            if (shimmerActive) invalidate();
        });
        shimmerAnimator.start();
    }

    private void stopShimmer() {
        shimmerActive = false;
        if (shimmerAnimator != null) {
            shimmerAnimator.cancel();
            shimmerAnimator = null;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        stopSettleAnimation();
        stopShimmer();
        stopBeadSpring();
        if (beadLiftStrength != 0f) settleBeadLift(0f);
    }

    private void stopSettleAnimation() {
        if (settleAnimator != null) {
            settleAnimator.cancel();
            settleAnimator = null;
        }
    }

    private void updateInteractionRenderLayer(boolean active) {
        if (interactionRenderActive == active && getLayerType() != LAYER_TYPE_NONE) {
            if (!active) return;
        }
        interactionRenderActive = active;
        setLayerType(active ? LAYER_TYPE_NONE : LAYER_TYPE_HARDWARE, null);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            float z = dp(active ? 46 : 24);
            setElevation(z);
            setTranslationZ(z);
        }
    }

    private char pickLetter(float alongPx, boolean applyHysteresis) {
        int index;
        if (interactionMode == InteractionMode.WAVE_TRACK) {
            // A stale index survives a shorter alphabet by one slot, and indexing the letters with
            // it would throw in the middle of a scrub, so it is dropped rather than carried.
            int last = activeLetterIndex >= visibleLetters.length ? -1 : activeLetterIndex;
            // The hysteresis is written for even slots; the position map turns the finger into the
            // even track's place for the same letter, so a touch on a drawn letter picks it.
            float track = letterTrackLengthPx();
            activeLetterIndex = AzLetterTrack.indexWithHysteresis(
                foldPlan(track).evenAlong(alongPx), last, track, visibleLetters.length, applyHysteresis);
            index = activeLetterIndex;
        } else {
            index = indexForAlong(alongPx);
            activeLetterIndex = index;
        }
        return visibleLetters[index];
    }

    private int indexOfVisibleLetter(char letter) {
        char upper = Character.toUpperCase(letter);
        for (int i = 0; i < visibleLetters.length; i++) {
            if (visibleLetters[i] == upper) {
                return i;
            }
        }
        return -1;
    }

    @NonNull
    private static String[] buildGlyphStrings(@NonNull char[] letters) {
        String[] glyphs = new String[letters.length];
        for (int i = 0; i < letters.length; i++) {
            glyphs[i] = String.valueOf(letters[i]);
        }
        return glyphs;
    }

    private int resolveActiveIndex(float anchorAlong) {
        int activeIndex = indexForAlong(anchorAlong);
        if (interactionMode == InteractionMode.INLINE_EMPHASIS_TRACK && lockedInlineLetter != null) {
            int lockedIndex = indexOfVisibleLetter(lockedInlineLetter);
            if (lockedIndex >= 0) {
                activeIndex = lockedIndex;
            }
        }
        return activeIndex;
    }

    private void updateInteractionLayerOffset() {
        setTranslationY(0f);
    }

    /**
     * The letter under the finger: the accent made vivid, then made legible on what the row is
     * actually standing on. The vivid step is the identity — a lifted, slightly bleached accent —
     * and it stays a seed; whether that seed is bright enough to read is not its business, and on a
     * light band the answer used to be no.
     */
    private int resolveFocusLetterColor() {
        int vivid = blendColors(boostColor(accentColor, 1.34f, 1.18f), Color.WHITE, 0.22f);
        if (Color.alpha(glassBackdrop) == 0) return vivid;
        // The same side as the letters around it: a focused letter that resolved the other way
        // would be the one glyph on the row drawn in the opposite polarity.
        return GlassInk.legibleOn(glassBackdrop, vivid,
            GlassInk.isPaleSide(getCurrentTextColor(), glassBackdrop), OnGlass.TARGET_LARGE_TEXT);
    }


    private void applyLetterWeight(float envelope, boolean active) {
        float influence = interactionMode == InteractionMode.INLINE_EMPHASIS_TRACK
            ? (active ? 1f : 0f)
            : Math.max(0f, Math.min(1f, envelope * waveStrength));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            int weight = (int) (420 + (influence * 380));
            if (active) weight = interactionMode == InteractionMode.INLINE_EMPHASIS_TRACK ? 920 : 900;
            weight = Math.max(200, Math.min(900, weight));
            letterPaint.setTypeface(Typeface.create(Typeface.DEFAULT, weight, false));
        } else {
            if (active) {
                letterPaint.setTypeface(Typeface.DEFAULT_BOLD);
                letterPaint.setFakeBoldText(true);
            } else if (influence > 0.55f) {
                letterPaint.setTypeface(Typeface.DEFAULT_BOLD);
                letterPaint.setFakeBoldText(false);
            } else {
                letterPaint.setTypeface(Typeface.DEFAULT);
                letterPaint.setFakeBoldText(false);
            }
        }
    }

    private static int blendColors(int from, int to, float ratio) {
        float t = Math.max(0f, Math.min(1f, ratio));
        int a = (int) (Color.alpha(from) + (Color.alpha(to) - Color.alpha(from)) * t);
        int r = (int) (Color.red(from) + (Color.red(to) - Color.red(from)) * t);
        int g = (int) (Color.green(from) + (Color.green(to) - Color.green(from)) * t);
        int b = (int) (Color.blue(from) + (Color.blue(to) - Color.blue(from)) * t);
        return Color.argb(a, r, g, b);
    }

    private static int boostColor(int color, float saturationMultiplier, float valueMultiplier) {
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        hsv[1] = Math.max(0f, Math.min(1f, hsv[1] * saturationMultiplier));
        hsv[2] = Math.max(0f, Math.min(1f, hsv[2] * valueMultiplier));
        return Color.HSVToColor(Color.alpha(color), hsv);
    }

    private static int withAlpha(int color, int alpha) {
        return (Math.max(0, Math.min(255, alpha)) << 24) | (color & 0x00FFFFFF);
    }

    private static float clamp01(float value) {
        return Math.max(0f, Math.min(1f, value));
    }
}
