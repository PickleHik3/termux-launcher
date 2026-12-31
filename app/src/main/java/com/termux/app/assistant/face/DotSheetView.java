package com.termux.app.assistant.face;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The AI page's ground: one sheet of dots ({@link DotSheet}) with the face in it. Two views, so
 * that a blink redraws the face's dots alone and the sheet round them stays recorded.
 *
 * <p>The chat says where the face stands ({@link #setPage}, {@link #standAt}); between its two
 * places it goes with the keyboard and lays nothing out.
 */
public final class DotSheetView extends FrameLayout {

    /** The sheet's dots, dp: near the face, and far from it. A face's dot is never over this share of its pitch. */
    private static final float NEAR_RADIUS_DP = 1.6f;
    private static final float FAR_RADIUS_DP = 1.15f;
    private static final float NEAR_RADIUS_CELLS = 0.21f;
    /** Room under the face's cells for a dot's glow, in cells. */
    private static final float FACE_ROOM_CELLS = 1f;

    private final float density;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final View ground;
    private final BotView bot;
    @Nullable private DotSheet sheet;
    private float[] points = new float[0];
    private float pageWidth, pageHeight;
    private final DotSheet.Place down = new DotSheet.Place(), up = new DotSheet.Place();
    private final DotSheet.Place now = new DotSheet.Place();
    private boolean face;
    /** Whether there is a face with the keyboard up; without one it goes dark on the way there. */
    private boolean faceUp;
    /** How far the keyboard is up, as it was last told. */
    private float stoodAt;
    @Nullable private android.animation.ValueAnimator light;
    private int off = 0x1AFFFFFF;

    /** The middle of the head: its dots' radius in cells, how much brighter than the sheet they are, and the accent's share. */
    private static final float HEAD_RADIUS_CELLS = .29f, HEAD_ALPHA = 3.1f, HEAD_TINT = .55f;
    public DotSheetView(@NonNull Context context) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;
        paint.setStrokeCap(Paint.Cap.ROUND);
        ground = new View(context) {
            @Override protected void onDraw(@NonNull Canvas canvas) {
                drawGround(canvas);
            }
        };
        bot = new BotView(context, this);
        LayoutParams all = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        addView(ground, all);
        addView(bot, new LayoutParams(all));
        ground.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        bot.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** The sheet's colour with its own alpha, and the lit dots' accent. */
    public void setColors(int offColor, int accent) {
        if (off != offColor) {
            off = offColor;
            ground.invalidate();
        }
        bot.setAccent(accent);
    }

    private static final long BARE_MS = 220L;

    /** Something is read on the page: dots are no ground for that. */
    public void setBare(boolean is) {
        for (View dots : new View[] {ground, bot}) {
            if (isShown()) {
                dots.animate().alpha(is ? 0f : 1f).setDuration(BARE_MS);
            } else {
                dots.animate().cancel();
                dots.setAlpha(is ? 0f : 1f);
            }
        }
    }

    // ---- the screen effect ----------------------------------------------------------------

    /** The stars under everything, and the lines over the dots and the face; null until an effect needs them. */
    @Nullable private SheetSkyView sky;
    @Nullable private SheetLinesView lines;
    private boolean square;
    /** A square covers more than the round dot it stands for. */
    static final float SQUARE_SIZE = .89f;

    /** Prints the sheet as {@code style}'s screen shows it, {@code amount} of it: lined, in square cells, or before a night of stars. */
    public void setEffect(@NonNull com.termux.app.terminal.PaneRetroStyle style, float amount) {
        boolean stars = style == com.termux.app.terminal.PaneRetroStyle.STARFIELD, lined = style.wearsVeil();
        if (stars && sky == null) {
            sky = new SheetSkyView(getContext());
            addView(sky, 0, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            sky.slide(slid);
        } else if (!stars && sky != null) {
            removeView(sky);
            sky = null;
        }
        if (sky != null) sky.setAmount(amount);
        if (lined && lines == null) {
            lines = new SheetLinesView(getContext());
            addView(lines, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } else if (!lined && lines != null) {
            removeView(lines);
            lines = null;
        }
        if (lines != null) lines.setLook(style, amount);
        boolean cells = style == com.termux.app.terminal.PaneRetroStyle.TFT;
        if (cells == square) return;
        square = cells;
        paint.setStrokeCap(capOf());
        bot.setCap(capOf());
        redraw();
    }

    @NonNull
    private Paint.Cap capOf() {
        return square ? Paint.Cap.SQUARE : Paint.Cap.ROUND;
    }

    boolean isSquare() { return square; }

    private float slid;

    /** The page stands {@code x} px from its place on the wall: the stars stay behind by their depth. */
    public void slide(float x) {
        slid = x;
        if (sky != null) sky.slide(x);
    }

    // ---------------------------------------------------------------------------------------

    /** Takes the face from {@code d}; null lets it go. */
    public void bind(@Nullable BotDirector d) {
        bot.bind(d);
    }

    /**
     * The page as it is with the keyboard down, px: its size and the face's two places (a cell of 0 is a
     * place too small for a face). The dots are made again only when the page or a place changed; the
     * caller stands the face with {@link #standAt} after it.
     */
    public void setPage(float width, float height, float downY, float downCell, float upY, float upCell) {
        boolean shown = downCell > 0f, over = shown && upCell > 0f;
        float cell = shown ? downCell : DotSheet.FLAT_PITCH_DP * density;
        DotSheet.Place d = new DotSheet.Place(), u = new DotSheet.Place();
        d.set(width / 2f, shown ? downY : height / 2f, cell);
        u.set(width / 2f, over ? upY : d.cy, over ? upCell : cell);
        if (sheet != null && width == pageWidth && height == pageHeight && d.same(down) && u.same(up)
            && shown == face && over == faceUp) return;
        pageWidth = width;
        pageHeight = height;
        face = shown;
        faceUp = over;
        down.set(d);
        up.set(u);
        sheet = DotSheet.build(width, height, down, up, shown);
        points = new float[2 * Math.max(sheet.rest.count, BotRaster.CELLS)];
        bot.setBottom(faceBottom());
        redraw();
    }

    /** Stands the face between its place with the keyboard down (0) and with it up (1). */
    public void standAt(float keyboardUp) {
        stoodAt = keyboardUp;
        float x = now.cx, y = now.cy, c = now.cell;
        now.between(down, up, keyboardUp);
        shade();
        boolean moved = x != now.cx || y != now.cy || c != now.cell;
        if (moved) redraw();
    }

    /** Gone by half way where the keyboard leaves no room for the face: the thread is there then. */
    private void shade() {
        bot.setShade(faceUp ? 1f : Math.max(0f, 1f - 2f * stoodAt));
    }

    int offColor() { return off; }

    /** The radius of the sheet's dots round the face. */
    float nearRadius() {
        return Math.min(NEAR_RADIUS_DP * density, NEAR_RADIUS_CELLS * now.cell);
    }

    /** How far the sheet has thinned out for the face as small as it is now. */
    private float thinned() {
        return face ? DotSheet.thinned(now.cell, down.cell) : 0f;
    }

    static float mix(float a, float b, float t) {
        return a + (b - a) * t;
    }

    /** The alpha of a dot in the middle of the head, on a sheet of the colour {@code off}. */
    static float headAlpha(int off) {
        return Math.min(.6f, HEAD_ALPHA * (off >>> 24) / 255f);
    }

    /** The radius of a dot in the middle of the head of a face with this pitch. */
    static float headRadius(float cell) {
        return HEAD_RADIUS_CELLS * cell;
    }

    /** How much of a dot that is {@code head} part of the head is the accent. */
    static float headTint(float head) {
        return HEAD_TINT * head;
    }

    /** Lights the face, or lets it go dark and leaves the plain sheet, over {@code ms}. */
    public void lightFace(boolean lit, long ms) {
        if (light != null) light.cancel();
        light = null;
        if (ms == 0L) {
            bot.setLight(lit ? 1f : 0f);
            return;
        }
        light = android.animation.ValueAnimator.ofFloat(bot.light(), lit ? 1f : 0f).setDuration(ms);
        light.addUpdateListener(a -> bot.setLight((float) a.getAnimatedValue()));
        light.start();
    }

    /**
     * The face's view ends under the face at its larger place, so a frame of it (a blink, a word)
     * draws that much of the page again and not all of it.
     */
    private int faceBottom() {
        return face ? Math.min(getHeight(), Math.round(down.cy + (BotRaster.ROWS / 2f + FACE_ROOM_CELLS) * down.cell)) : 0;
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        bot.setBottom(faceBottom());
    }

    private void redraw() {
        ground.invalidate();
        bot.invalidate();
    }

    @NonNull DotSheet.Place place() { return now; }

    boolean hasFace() { return face; }

    @Nullable DotSheet.Dots faceDots() { return sheet == null ? null : sheet.face; }

    /** The face's pitch as it is drawn, px; 0 with no face. */
    public float cellPx() { return face && bot.shade() > 0f ? now.cell : 0f; }

    /** Where the face's centre is drawn, px from the top. */
    public float faceY() { return now.cy; }

    private void drawGround(Canvas canvas) {
        if (sheet == null) return;
        // With no room for a face its cells are dots like any other.
        if (!face) drawRuns(canvas, sheet.face, null);
        drawRuns(canvas, sheet.rest, null);
    }

    /** The dots of the face's cells with {@code skip} below 0. */
    void drawPlain(Canvas canvas, DotSheet.Dots dots, byte[] skip) {
        drawRuns(canvas, dots, skip);
    }

    /** One {@code drawPoints} per run; {@code sheet.rest} stands in that order, the face's cells do not. */
    private void drawRuns(Canvas canvas, DotSheet.Dots dots, @Nullable byte[] skip) {
        float w = getWidth(), h = getHeight(), thinned = thinned();
        boolean ordered = dots == sheet.rest;
        int i = 0;
        // The face's cells are too near it to go.
        for (int run = 0; run < DotSheet.RUNS; run += ordered ? 1 : DotSheet.GOES) {
            int n = 0;
            float far = 0f, alpha = face ? DotSheet.alphaOf(run, thinned) : 1f;
            for (int k = ordered ? i : 0; k < dots.count; k++) {
                if (dots.run[k] != run) {
                    if (ordered) break;
                    continue;
                }
                i = k + 1;
                if (alpha <= 0f || skip != null && skip[k] >= 0) continue;
                float x = dots.x(k, now), y = dots.y(k, now);
                if (x < 0f || y < 0f || x > w || y > h) continue;
                far = Math.max(far, dots.far[k]);
                points[n++] = x;
                points[n++] = y;
            }
            if (n == 0) continue;
            float least = FAR_RADIUS_DP * density;
            paint.setStrokeWidth(2f * mix(face ? nearRadius() : least, least, far) * (square ? SQUARE_SIZE : 1f));
            paint.setColor(off);
            paint.setAlpha(Math.min(255, Math.round((off >>> 24) * alpha)));
            canvas.drawPoints(points, 0, n, paint);
        }
    }
}
