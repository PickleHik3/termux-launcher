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
 *
 * <p>A window can open in it ({@link #openWindow}): the dots move aside like water ({@link DotWater})
 * and what lies under the sheet ({@link SheetWindow}) shows, with the face, small, in its header.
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
    @Nullable private android.animation.ValueAnimator light;
    private int off = 0x1AFFFFFF, accent = 0xFF8FD3FF;

    /** The window's side and top margins in the face's room, the room it leaves under it, and its corner, dp. */
    private static final float WINDOW_SIDE_DP = 14f, WINDOW_TOP_DP = 10f, WINDOW_UNDER_DP = 16f, WINDOW_CORNER_DP = 20f;
    /** Under this there is no window, dp. */
    private static final float WINDOW_LEAST_DP = 80f;
    /** The window's header: the small face stands at its start, and what it covers is no part of the terminal. */
    public static final float WINDOW_HEADER_DP = 44f, FACE_ROOM_DP = 52f;
    /** So long after it began to close, the dots have covered the window. */
    public static final long WINDOW_COVERED_MS = 1000L;
    /** The small face's pitch: its head is a little lower than the header. */
    static final float SMALL_CELL_DP = 1.4f;
    /** The middle of the head: its dots' radius in cells, how much brighter than the sheet they are, and the accent's share. */
    private static final float HEAD_RADIUS_CELLS = .29f, HEAD_ALPHA = 3.1f, HEAD_TINT = .55f;
    /** How bright the small face's unlit dots are, and the outline's. */
    private static final float SMALL_ALPHA = .24f, RIM_LEAST = .12f, RIM_ALPHA = .55f;

    /** Told when the window has opened, or closed, and everything stands still. */
    public interface WindowListener {
        void onWindowSettled(boolean open);

        /** The page was laid out with room for a window where it had none, or the other way round. */
        default void onWindowRoomChanged() { }
    }

    private final WindowShape windowDown = new WindowShape(), windowUp = new WindowShape(), window = new WindowShape();
    private final DotSheet.Place small = new DotSheet.Place();
    /** Whether the page has room for a window with the keyboard down, and with it up. */
    private boolean roomDown, roomUp;
    @Nullable private SheetWindow under;
    @Nullable private WindowListener windowListener;
    /** The dots while a window is open or on its way; null with the sheet whole. */
    @Nullable private DotWater water;
    @Nullable private DotBatch batch;
    @Nullable private android.animation.ValueAnimator tide;
    private int stepsDone;
    /** How far the drawing is between the water's last two steps. */
    private float between = 1f;
    private float stoodAt;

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
        this.accent = accent;
        bot.setAccent(accent);
        if (water != null) ground.invalidate();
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
        if (lines != null) {
            lines.setLook(style, amount);
            lineWindow();
        }
        boolean cells = style == com.termux.app.terminal.PaneRetroStyle.TFT;
        if (cells == square) return;
        square = cells;
        paint.setStrokeCap(capOf());
        bot.setCap(capOf());
        if (batch != null) batch.setCap(capOf());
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

    /** The lines leave the window out as far as it has opened: the terminal there has its own. */
    private void lineWindow() {
        if (lines != null) lines.setWindow(window, water == null || under == null ? 0f : openShare());
    }

    /** How far the water has the window open now, 0 to 1. */
    private float openShare() {
        DotWater w = water;
        if (w == null) return 0f;
        if (!w.moving()) return w.isOpen() ? 1f : 0f;
        float gone = Math.min(1f, stepsDone * DotWater.STEP_S / (w.isOpen() ? DotWater.OPEN_S : DotWater.CLOSE_S));
        return DotWater.ease(w.isOpen() ? gone : 1f - gone);
    }

    // ---------------------------------------------------------------------------------------

    /** Takes the face from {@code d}; null lets it go. */
    public void bind(@Nullable BotDirector d) {
        bot.bind(d);
    }

    /**
     * The page as it is with the keyboard down, px: its size, the face's two places (a cell of 0 is a
     * place too small for a face), and the face's room, from {@code bandTop} down, as tall as it is with
     * the keyboard down and with it up: where a window opens. The dots are made again only when the page
     * or a place changed; the caller stands the face with {@link #standAt} after it.
     */
    public void setPage(float width, float height, float downY, float downCell, float upY, float upCell,
                        float bandTop, float bandDown, float bandUp) {
        boolean hadRoom = face && roomDown;
        roomDown = windowIn(windowDown, width, bandTop, bandDown);
        roomUp = roomDown && upCell > 0f && windowIn(windowUp, width, bandTop, bandUp);
        if (!roomUp) windowUp.set(windowDown.x, windowDown.y, windowDown.w, windowDown.h, windowDown.r);
        sizeWindow();
        // The chat says so while it is laid out, which may be after this view was.
        if (isLaidOut()) layWindow();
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
        if (water != null) {
            // Another page: its own dots stand as the old ones were going to.
            boolean open = water.isOpen() && roomDown;
            stopTide();
            water = null;
            if (open) {
                settleOpen();
            } else {
                dry();
                post(() -> tellSettled(false));
            }
        }
        bot.setBottom(faceBottom());
        if (hadRoom != (face && roomDown) && windowListener != null) {
            WindowListener listener = windowListener;
            post(listener::onWindowRoomChanged);
        }
        redraw();
    }

    /** Stands the face between its place with the keyboard down (0) and with it up (1). */
    public void standAt(float keyboardUp) {
        stoodAt = keyboardUp;
        float x = now.cx, y = now.cy, c = now.cell;
        now.between(down, up, keyboardUp);
        shade();
        boolean moved = x != now.cx || y != now.cy || c != now.cell;
        if (water != null) {
            float wh = window.h, ww = window.w, wy = window.y;
            placeWindow();
            if (moved || wh != window.h || ww != window.w || wy != window.y) {
                water.setPlaces(now, window, small);
                water.follow();
                moved = true;
            }
            showWindow();
        }
        if (moved) redraw();
    }

    /** Gone by half way where the keyboard leaves no room for the face, or for the open window: the thread is there then. */
    private void shade() {
        bot.setShade((isWindowOpen() ? roomUp : faceUp) ? 1f : Math.max(0f, 1f - 2f * stoodAt));
    }

    // ---- the window -----------------------------------------------------------------------

    /** What shows through the window; it lies under every dot. */
    public void setWindowView(@NonNull SheetWindow view) {
        if (under != null) removeView(under);
        under = view;
        view.setVisibility(INVISIBLE);
        addView(view, sky == null ? 0 : 1, new LayoutParams(0, 0));
        sizeWindow();
    }

    public void setWindowListener(@Nullable WindowListener listener) {
        windowListener = listener;
    }

    /** Whether the page has room for a window as the keyboard stands. */
    public boolean hasWindowRoom() {
        return under != null && face && roomDown && sheet != null && (roomUp || stoodAt < .5f);
    }

    /** Keeps the last lines in view in a window lower than the terminal, after it printed. */
    public void followText() {
        if (under != null && isWindowOpen()) under.follow();
    }

    /** Whether a window is open or opening. */
    public boolean isWindowOpen() {
        return water != null && water.isOpen();
    }

    /** Whether it is open and the keyboard leaves it its place. */
    public boolean isWindowInView() {
        return isWindowOpen() && (roomUp || stoodAt < .5f);
    }

    /** Moves the dots aside for the window, or shows it at once without {@code moving}. False with no room for it. */
    public boolean openWindow(boolean moving) {
        if (!hasWindowRoom()) return false;
        if (isWindowOpen()) return true;
        if (!moving || !isShown() || !android.animation.ValueAnimator.areAnimatorsEnabled()) {
            settleOpen();
            return true;
        }
        water(true);
        return true;
    }

    /** Brings the dots back over the window, or closes it at once without {@code moving}. */
    public void closeWindow(boolean moving) {
        if (water == null) return;
        if (moving && isShown() && android.animation.ValueAnimator.areAnimatorsEnabled()) {
            if (water.isOpen()) water(false);
            return;
        }
        stopTide();
        dry();
        redraw();
        tellSettled(false);
    }

    private void settleOpen() {
        stopTide();
        if (water == null) makeWater();
        water.settle(true);
        between = 1f;
        shade();
        showWindow();
        redraw();
        tellSettled(true);
    }

    private void makeWater() {
        placeWindow();
        water = new DotWater(sheet, pageWidth, pageHeight, windowDown.length(), density);
        water.setPlaces(now, window, small);
        water.settle(false);
        if (batch == null) {
            batch = new DotBatch(density);
            batch.setCap(capOf());
        }
    }

    private void water(boolean opens) {
        stopTide();
        if (water == null) makeWater();
        water.begin(opens);
        shade();
        stepsDone = 0;
        between = 1f;
        // Every dot of the page may move, the face's below its usual room too.
        bot.setBottom(getHeight());
        float lasts = opens ? DotWater.OPEN_S : DotWater.CLOSE_S;
        android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(0f, lasts).setDuration(Math.round(1000f * lasts));
        a.setInterpolator(null);
        a.addUpdateListener(v -> runTo((float) v.getAnimatedValue()));
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(@NonNull android.animation.Animator animation) {
                if (tide != animation) return;
                tide = null;
                water.settle(opens);
                between = 1f;
                if (!opens) dry();
                showWindow();
                bot.setBottom(faceBottom());
                redraw();
                tellSettled(opens);
            }
        });
        tide = a;
        a.start();
    }

    /** The water {@code seconds} after it began; drawn between two of its steps. */
    private void runTo(float seconds) {
        DotWater w = water;
        if (w == null) return;
        int steps = (int) (seconds / DotWater.STEP_S);
        for (; stepsDone < steps; stepsDone++) w.step();
        between = w.moving() ? seconds / DotWater.STEP_S - steps : 1f;
        showWindow();
        redraw();
    }

    private void stopTide() {
        android.animation.ValueAnimator a = tide;
        tide = null;
        if (a != null) a.cancel();
    }

    private void dry() {
        water = null;
        shade();
        if (under != null) {
            under.setVisibility(INVISIBLE);
            under.showThrough(null);
        }
        lineWindow();
        bot.setBottom(faceBottom());
    }

    private void tellSettled(boolean open) {
        if (windowListener != null) windowListener.onWindowSettled(open);
    }

    /** The window that fits this room; false when it is too small for one. */
    private boolean windowIn(WindowShape into, float width, float top, float room) {
        float h = room - (WINDOW_TOP_DP + WINDOW_UNDER_DP) * density;
        if (h < WINDOW_LEAST_DP * density) return false;
        into.set(WINDOW_SIDE_DP * density, top + WINDOW_TOP_DP * density, width - 2 * WINDOW_SIDE_DP * density, h,
            WINDOW_CORNER_DP * density);
        return true;
    }

    /** The window and the small face as the keyboard stands. */
    private void placeWindow() {
        window.between(windowDown, windowUp, stoodAt);
        float from = FACE_ROOM_DP / 2f * density;
        small.set(isRightToLeft() ? window.x + window.w - from : window.x + from, window.y + WINDOW_HEADER_DP / 2f * density, SMALL_CELL_DP * density);
    }

    private boolean isRightToLeft() {
        return getLayoutDirection() == LAYOUT_DIRECTION_RTL;
    }

    private void showWindow() {
        SheetWindow v = under;
        DotWater w = water;
        if (v == null || w == null) return;
        v.setVisibility(VISIBLE);
        v.setAlpha(bot.shade() * bot.light());
        v.place(window);
        v.showThrough(w.moving() ? w : null);
        lineWindow();
    }

    /**
     * The size the window is laid out at, for the next measure: it is the caller's pass. Always the one
     * with the keyboard down, so a terminal in it keeps its lines; over the keyboard its last ones show.
     */
    private void sizeWindow() {
        if (under == null) return;
        WindowShape s = windowDown;
        LayoutParams lp = (LayoutParams) under.getLayoutParams();
        lp.width = roomDown ? Math.round(s.w) : 0;
        lp.height = roomDown ? Math.round(s.h) : 0;
    }

    private void layWindow() {
        SheetWindow v = under;
        if (v == null) return;
        WindowShape s = windowDown;
        LayoutParams lp = (LayoutParams) v.getLayoutParams();
        // The chat says where its face stands after this view was measured, in the same pass.
        if (v.getMeasuredWidth() != lp.width || v.getMeasuredHeight() != lp.height) {
            v.measure(MeasureSpec.makeMeasureSpec(lp.width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(lp.height, MeasureSpec.EXACTLY));
        }
        int x = Math.round(s.x), y = Math.round(s.y);
        v.layout(x, y, x + lp.width, y + lp.height);
        if (water != null) showWindow();
    }

    /**
     * Where the small face has to look to see the point {@code (x, y)} of the window's laid-out
     * view, px: cells right and down of straight ahead, into {@code out}.
     */
    public void lookTo(float x, float y, @NonNull float[] out) {
        if (under == null) return;
        float dx = (under.getLeft() + x - small.cx) / density, dy = (under.getTop() + y - under.slide() - small.cy) / density;
        // It stands in a corner over the text: always inwards and down, further for what is further.
        float inwards = Math.max(.6f, Math.min(2.7f, Math.abs(dx) / 82f));
        out[0] = isRightToLeft() ? -inwards : inwards;
        out[1] = Math.max(.8f, Math.min(2.7f, dy / 52f));
    }

    @Nullable DotWater water() { return water; }

    @NonNull DotBatch batch() { return batch; }

    float between() { return between; }

    @NonNull DotSheet.Place smallPlace() { return small; }

    int offColor() { return off; }

    /** The sheet's own faintness and size of a dot, before the water changes them. */
    float restAlpha(DotSheet.Dots dots, int k) {
        return (off >>> 24) / 255f * (face ? DotSheet.alphaOf(dots.run[k], thinned()) : 1f);
    }

    float restRadius(DotSheet.Dots dots, int k) {
        return mix(nearRadius(), FAR_RADIUS_DP * density, dots.far[k]);
    }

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

    /** An unlit dot of a face, {@code head} part of its head: in the two colours laid over each other. */
    static void addUnlit(DotBatch to, float x, float y, float radius, float alpha, float head) {
        float accent = headTint(head) * alpha;
        to.add(x, y, radius, (alpha - accent) / (1f - accent), false);
        if (accent > 0f) to.add(x, y, radius, accent, true);
    }

    /** Every dot but the ones that go with the face, wherever the water has them. */
    private void drawWater(Canvas canvas, DotWater w) {
        DotBatch out = batch();
        out.start(w.count);
        boolean still = !w.moving();
        float shade = bot.shade() * bot.light();
        for (int i = 0; i < w.count; i++) {
            if (w.goes[i]) continue;
            boolean cell = i < BotRaster.CELLS;
            DotSheet.Dots dots = cell ? sheet.face : sheet.rest;
            int k = cell ? i : i - BotRaster.CELLS;
            float x = mix(w.wasX[i], w.x[i], between), y = mix(w.wasY[i], w.y[i], between);
            float look = Math.max(0f, Math.min(1f, mix(w.wasLook[i], w.look[i], between)));
            float fast = still ? 0f : w.speed(i);
            float radius = restRadius(dots, k), alpha = restAlpha(dots, k) + .16f * fast;
            boolean lit = fast > .45f;
            if (w.hasSlot(i)) {
                float near = still ? look : look * w.nearSlot(i, x, y), rim = w.rimOf(i);
                if (w.melts[i]) {
                    alpha *= 1f - near;
                    radius *= 1f - .4f * near;
                } else {
                    alpha = mix(alpha, (RIM_LEAST + rim * RIM_ALPHA) * shade, near);
                    radius = mix(radius, (1.5f + .65f * rim) * density, near);
                    lit |= near > .4f;
                }
            } else if (still && w.isUnderWindow(x, y)) {
                continue;
            }
            out.add(x, y, radius, Math.min(.9f, alpha), lit);
        }
        out.draw(canvas, off, accent);
    }

    /** The alpha of a small face's dot that is not lit: it thins out towards the rim. */
    static float smallAlpha(float gx, float gy) {
        return SMALL_ALPHA * (1f - DotWater.ease((DotWater.outFrom(gx, gy) - .3f) / .72f));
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
        light.addUpdateListener(a -> {
            bot.setLight((float) a.getAnimatedValue());
            if (water == null) return;
            showWindow();
            ground.invalidate();
        });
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
        layWindow();
        bot.setBottom(tide != null ? getHeight() : faceBottom());
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (tide != null) tide.end();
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
        if (water != null) {
            drawWater(canvas, water);
            return;
        }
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
