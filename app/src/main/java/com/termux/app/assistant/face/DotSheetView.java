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
    /** Room under the face's cells for a look down and the glow, in cells. */
    private static final float FACE_ROOM_CELLS = 5f;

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
    @Nullable private android.animation.ValueAnimator light;
    private int off = 0x1AFFFFFF;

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
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
    }

    /** The sheet's colour with its own alpha, and the lit dots' accent. */
    public void setColors(int offColor, int accent) {
        if (off != offColor) {
            off = offColor;
            ground.invalidate();
        }
        bot.setAccent(accent);
    }

    /** Takes the face from {@code d}; null lets it go. */
    public void bind(@Nullable BotDirector d) {
        bot.bind(d);
    }

    /**
     * The page as it is with the keyboard down, px: its size, and the face's two places; a cell of
     * 0 is a place too small for a face. The dots are made again only when one of them changed; the caller stands the face with {@link #standAt} after it.
     */
    public void setPage(float width, float height, float downY, float downCell, float upY, float upCell) {
        boolean shown = downCell > 0f, small = shown && upCell > 0f;
        float cell = shown ? downCell : DotSheet.FLAT_PITCH_DP * density;
        float bend = shown ? DotSheet.bendPx(downCell, density) : 0f;
        DotSheet.Place d = new DotSheet.Place(), u = new DotSheet.Place();
        d.set(width / 2f, shown ? downY : height / 2f, cell, bend);
        u.set(width / 2f, small ? upY : d.cy, small ? upCell : cell, bend);
        if (sheet != null && width == pageWidth && height == pageHeight && d.same(down) && u.same(up)
            && shown == face && small == faceUp) return;
        pageWidth = width;
        pageHeight = height;
        face = shown;
        faceUp = small;
        down.set(d);
        up.set(u);
        sheet = DotSheet.build(width, height, down, up);
        points = new float[2 * Math.max(sheet.rest.count, BotRaster.CELLS)];
        bot.setBottom(faceBottom());
        redraw();
    }

    /** Stands the face between its place with the keyboard down (0) and with it up (1). */
    public void standAt(float keyboardUp) {
        float x = now.cx, y = now.cy, c = now.cell, b = now.bend;
        now.between(down, up, keyboardUp);
        // Gone by half way: the thread's text is over its dots from there.
        bot.setShade(faceUp ? 1f : Math.max(0f, 1f - 2f * keyboardUp));
        if (x != now.cx || y != now.cy || c != now.cell || b != now.bend) redraw();
    }

    /** Lights the face, or lets it go dark and leaves the plain sheet, over {@code ms}. */
    public void lightFace(boolean lit, long ms) {
        if (light != null) light.cancel();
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
        if (!face) drawRun(canvas, sheet.face, null, null, null);
        drawRun(canvas, sheet.rest, null, null, null);
    }

    /** The face's dots that are not lit, at {@code xs}, {@code ys}; {@code lit} is below 0 where one is not. */
    void drawUnlit(Canvas canvas, DotSheet.Dots dots, float[] xs, float[] ys, byte[] lit) {
        drawRun(canvas, dots, xs, ys, lit);
    }

    /** One {@code drawPoints} per faintness; {@code sheet.rest} stands in that order, the face's cells do not. */
    private void drawRun(Canvas canvas, DotSheet.Dots dots, @Nullable float[] xs, @Nullable float[] ys,
                         @Nullable byte[] lit) {
        float w = getWidth(), h = getHeight();
        boolean ordered = dots == sheet.rest;
        int i = 0;
        for (int level = 0; level < DotSheet.LEVELS; level++) {
            int n = 0;
            float far = 0f;
            for (int k = ordered ? i : 0; k < dots.count; k++) {
                if (dots.level[k] != level) {
                    if (ordered) break;
                    continue;
                }
                i = k + 1;
                if (lit != null && lit[k] >= 0) continue;
                float x = xs == null ? dots.x(k, now) : xs[k];
                float y = ys == null ? dots.y(k, now) : ys[k];
                if (x < 0f || y < 0f || x > w || y > h) continue;
                far = Math.max(far, dots.far[k]);
                points[n++] = x;
                points[n++] = y;
            }
            if (n == 0) continue;
            float near = Math.min(NEAR_RADIUS_DP * density, NEAR_RADIUS_CELLS * now.cell);
            if (!face) near = FAR_RADIUS_DP * density;
            paint.setStrokeWidth(2f * (near + (FAR_RADIUS_DP * density - near) * far));
            paint.setColor(off);
            paint.setAlpha(Math.min(255, Math.round((off >>> 24) * (face ? DotSheet.levelAlpha(level) : 1f))));
            canvas.drawPoints(points, 0, n, paint);
        }
    }
}
