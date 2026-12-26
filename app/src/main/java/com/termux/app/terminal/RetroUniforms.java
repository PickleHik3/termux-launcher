package com.termux.app.terminal;

import androidx.annotation.NonNull;

/**
 * The numbers one pane's terminal effect is drawn with, in the pane's own px. Pure arithmetic and a
 * reusable holder: {@link RetroEffectBinder} fills a scratch one before every frame and wraps a new
 * effect only when it no longer {@link #equals} the one on screen, so a pane at rest allocates
 * nothing.
 *
 * <p>The screen is one display: a scanline (or a TFT cell edge) falls on the same row whichever
 * pane it is drawn on, the row the veil over them all ({@link RetroVeil}) draws it on. Each pane
 * therefore carries where its own 0 falls inside the veil's period ({@link #phase}) and how long a
 * px of its own is there.
 */
public final class RetroUniforms {

    public float width;
    public float height;
    /** Where the pane's own 0 falls in the veil's period, along x and along y, in the veil's px. */
    public float phaseX;
    public float phaseY;
    /** A px of this pane in the veil's px: 1 but for a pane scaled on its own (a lifted window). */
    public float scaleX;
    public float scaleY;
    public float density;
    /** The scanlines' period (or the TFT cell's) in the veil's px. */
    public float period;
    /** How much of the veil is over this pane: 1 on the Workspace, 0 on Home and with no veil. */
    public float veil;
    /** 1 for a pane on the move, drawn with its lines' average ({@link #moving(float)}). */
    public float moving;
    /** The card the effect is cut to, {@code left, top, right, bottom} in the pane's own px. */
    public float cardLeft;
    public float cardTop;
    public float cardRight;
    public float cardBottom;
    /** The card's corner radius, already capped at half its shorter side. */
    public float radius;
    /**
     * The bottom the bend is worked out to: the card's as laid out, below the drawn one while a
     * travel shortens it, so the travel cuts the picture off rather than squeezing it.
     */
    public float bendBottom;
    /** The CRT's barrel bend ({@link RetroTuning#bend}), 0 for a flat screen. */
    public float bend;
    /** 1 for an edge the pane's ground goes on past ({@link #runsPast}). */
    public float openLeft;
    public float openTop;
    public float openRight;
    public float openBottom;
    /** How much of every part is drawn ({@link RetroTuning#amount}). */
    public float amount;
    /** 1 where the terminal's own ground is light, whose corners darken half as far. */
    public float lightGround;
    /** 0..1: how far the picture loses brightness and colour; 0 for none. */
    public float dim;
    /** 1 blends neighbouring pixels sideways like a video cable; 0 for none. */
    public float composite;
    /** The live screen event's {@link PaneScreenEvent.Kind#id}, 0 for none. */
    public float event;
    /** The live screen event's progress, 0..1. */
    public float eventT;
    /** The live screen event's random, 0..1. */
    public float seed;
    /** The ambient flicker's depth, 0..{@link PaneAmbient#FLICKER_MAX}; 0 for none. */
    public float flicker;
    /** The ambient flicker's clock in seconds, wrapping at {@link PaneAmbient#TIME_WRAP_S}. */
    public float time;

    /**
     * Where in a period of {@code periodPx} the coordinate {@code originPx} falls, in
     * {@code [0, periodPx)}: what the shader adds to a pane's own coordinates so that its rows
     * are the screen's rows.
     */
    public static float phase(float originPx, float periodPx) {
        if (!(periodPx > 0f) || Float.isNaN(originPx) || Float.isInfinite(originPx)) return 0f;
        float m = originPx % periodPx;
        if (m < 0f) m += periodPx;
        return m >= periodPx ? 0f : m;
    }

    /**
     * Fills the pane's size and place and clears every other field: a pane {@code width} by
     * {@code height} px whose top-left stands at ({@code originX}, {@code originY}) in the veil's
     * px, one of its own px being {@code scaleX} by {@code scaleY} of the veil's, under
     * {@code veil} of it. The card is the whole pane until {@link #card}.
     *
     * @return this, for chaining
     */
    @NonNull
    public RetroUniforms place(float width, float height, float originX, float originY,
                               float scaleX, float scaleY, float density, float period, float veil) {
        this.width = width;
        this.height = height;
        this.phaseX = phase(originX, period);
        this.phaseY = phase(originY, period);
        this.scaleX = usableScale(scaleX);
        this.scaleY = usableScale(scaleY);
        this.density = density;
        this.period = period;
        this.veil = veil;
        moving = 0f;
        bend = 0f;
        openLeft = 0f;
        openTop = 0f;
        openRight = 0f;
        openBottom = 0f;
        amount = 1f;
        lightGround = 0f;
        dim = 0f;
        composite = 0f;
        event = 0f;
        eventT = 0f;
        seed = 0f;
        flicker = 0f;
        time = 0f;
        return card(0f, 0f, width, height, 0f, height);
    }

    /** The steps a moving pane follows the veil in. */
    private static final int MOVING_STEPS = 5;

    /**
     * The pane is on the move, after {@link #place}: which rows its lines fall on no longer counts
     * and the veil is followed in steps, so its picture stays the same for many frames and is only
     * drawn somewhere else. With no veil at all it draws its own lines, which move with it.
     */
    @NonNull
    public RetroUniforms moving(float veil) {
        this.veil = movingShare(veil);
        moving = this.veil > 0f ? 1f : 0f;
        phaseX = 0f;
        phaseY = 0f;
        return this;
    }

    /**
     * Keeps {@code was}'s scale, after {@link #place}, while no line would fall half a px from
     * where it does on it: a pane tipping under a finger shrinks by a thousandth, by a little less
     * each frame, and every change of scale draws the whole pane again. At its own size it is exact.
     */
    @NonNull
    RetroUniforms nearScale(@NonNull RetroUniforms was) {
        if (scaleX == 1f && scaleY == 1f) return this;
        if (Math.abs(scaleX - was.scaleX) * width >= 0.5f || Math.abs(scaleY - was.scaleY) * height >= 0.5f)
            return this;
        scaleX = was.scaleX;
        scaleY = was.scaleY;
        return this;
    }

    /** The step of the veil's share a moving pane is drawn for ({@link #moving(float)}). */
    static float movingShare(float share) {
        return Math.round(share * MOVING_STEPS) / (float) MOVING_STEPS;
    }

    /** The card the effect is cut to, after {@link #place}. */
    @NonNull
    public RetroUniforms card(float left, float top, float right, float bottom, float radius,
                              float bendBottom) {
        cardLeft = left;
        cardTop = top;
        cardRight = Math.max(left, right);
        cardBottom = Math.max(top, bottom);
        this.radius = cappedRadius(radius, cardRight - left, cardBottom - top);
        this.bendBottom = Math.max(cardBottom, bendBottom);
        return this;
    }

    /** What the sliders ask for, after {@link #place}: how much of every part, and the bend. */
    @NonNull
    public RetroUniforms tuning(float amount, float bend) {
        this.amount = amount;
        this.bend = bend;
        return this;
    }

    /**
     * Whether a bare pane's ground goes on past one of its edges, which stands {@code gapPx} from
     * the window's: with no card of its own it shares its ground with the strip beside the camera
     * or under a system bar ({@code insetPx}), which the effect does not reach. What the effect
     * lays on the ground may not stop at that edge, or it draws a line. An edge further in than
     * the strip and {@code airPx} meets the Dock or another bar, and ends there.
     */
    public static boolean runsPast(float gapPx, int insetPx, float airPx) {
        return gapPx > 0.5f && gapPx <= insetPx + airPx;
    }

    /**
     * {@link #runsPast} for the bottom edge, where the ground goes on to whatever stands below: the
     * gesture bar, or the launcher's keyboard while it is up. Only the Dock's row ({@code dockBelow})
     * meets the pane there.
     */
    static boolean runsPastBottom(float gapPx, int insetPx, float airPx, boolean dockBelow) {
        return dockBelow ? runsPast(gapPx, insetPx, airPx) : gapPx > 0.5f;
    }

    /** The edges the pane's ground goes on past ({@link #runsPast}), after {@link #place}. */
    @NonNull
    public RetroUniforms open(boolean left, boolean top, boolean right, boolean bottom) {
        openLeft = left ? 1f : 0f;
        openTop = top ? 1f : 0f;
        openRight = right ? 1f : 0f;
        openBottom = bottom ? 1f : 0f;
        return this;
    }

    /**
     * Whether the ground goes on past a side or the bottom, where the picture's darkened corners
     * would end in a line. Along the top the title row stands over them.
     */
    public boolean cornersEndInALine() {
        return openLeft + openRight + openBottom > 0f;
    }

    /** The picture's own state, after {@link #place}. */
    @NonNull
    public RetroUniforms picture(boolean lightGround, float dim, boolean composite) {
        this.lightGround = lightGround ? 1f : 0f;
        this.dim = dim;
        this.composite = composite ? 1f : 0f;
        return this;
    }

    /** The live screen event, after {@link #place}. */
    @NonNull
    public RetroUniforms event(int id, float progress, float seed) {
        this.event = id;
        this.eventT = progress;
        this.seed = seed;
        return this;
    }

    /** The ambient flicker, after {@link #place}. */
    @NonNull
    public RetroUniforms ambient(float flicker, float time) {
        this.flicker = flicker;
        this.time = time;
        return this;
    }

    /** The radius a card {@code w} by {@code h} can hold: never negative, never past half a side. */
    public static float cappedRadius(float radius, float w, float h) {
        if (!(radius > 0f)) return 0f;
        return Math.min(radius, Math.max(0f, Math.min(w, h)) * 0.5f);
    }

    private static float usableScale(float scale) {
        return scale > 0f && !Float.isInfinite(scale) ? scale : 1f;
    }

    public void copyFrom(@NonNull RetroUniforms o) {
        width = o.width;
        height = o.height;
        phaseX = o.phaseX;
        phaseY = o.phaseY;
        scaleX = o.scaleX;
        scaleY = o.scaleY;
        density = o.density;
        period = o.period;
        veil = o.veil;
        moving = o.moving;
        cardLeft = o.cardLeft;
        cardTop = o.cardTop;
        cardRight = o.cardRight;
        cardBottom = o.cardBottom;
        radius = o.radius;
        bendBottom = o.bendBottom;
        bend = o.bend;
        openLeft = o.openLeft;
        openTop = o.openTop;
        openRight = o.openRight;
        openBottom = o.openBottom;
        amount = o.amount;
        lightGround = o.lightGround;
        dim = o.dim;
        composite = o.composite;
        event = o.event;
        eventT = o.eventT;
        seed = o.seed;
        flicker = o.flicker;
        time = o.time;
    }

    private static boolean same(float a, float b) {
        return Float.compare(a, b) == 0;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof RetroUniforms)) return false;
        RetroUniforms o = (RetroUniforms) other;
        return same(width, o.width) && same(height, o.height)
            && same(phaseX, o.phaseX) && same(phaseY, o.phaseY)
            && same(scaleX, o.scaleX) && same(scaleY, o.scaleY)
            && same(density, o.density) && same(period, o.period) && same(veil, o.veil)
            && same(moving, o.moving)
            && same(cardLeft, o.cardLeft) && same(cardTop, o.cardTop)
            && same(cardRight, o.cardRight) && same(cardBottom, o.cardBottom)
            && same(radius, o.radius) && same(bendBottom, o.bendBottom)
            && same(bend, o.bend) && same(openLeft, o.openLeft) && same(openTop, o.openTop)
            && same(openRight, o.openRight) && same(openBottom, o.openBottom)
            && same(amount, o.amount) && same(lightGround, o.lightGround)
            && same(dim, o.dim) && same(composite, o.composite)
            && same(event, o.event) && same(eventT, o.eventT) && same(seed, o.seed)
            && same(flicker, o.flicker) && same(time, o.time);
    }

    @Override
    public int hashCode() {
        int h = Float.floatToIntBits(width);
        h = 31 * h + Float.floatToIntBits(height);
        h = 31 * h + Float.floatToIntBits(phaseX);
        h = 31 * h + Float.floatToIntBits(phaseY);
        h = 31 * h + Float.floatToIntBits(cardTop);
        h = 31 * h + Float.floatToIntBits(cardBottom);
        h = 31 * h + Float.floatToIntBits(veil);
        h = 31 * h + Float.floatToIntBits(bend);
        h = 31 * h + Float.floatToIntBits(amount);
        h = 31 * h + Float.floatToIntBits(event);
        return 31 * h + Float.floatToIntBits(eventT);
    }
}
