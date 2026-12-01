package com.termux.app.launcher.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.material.M3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Launcher-owned widget edit chrome drawn over the whole pane, in the edit mode's style (#506): the
 * selected widget wears an accent ring, a short bar on each resizable edge (grabbed by a 48 dp
 * square), its size as a small chip, and one raised pill holding its settings and its bin; every
 * other widget on the page wears a dashed outline, the grid shows as faint dots, and the snap-target
 * ghost is shown while a move drag is live. {@link WidgetEditChrome} says where each piece stands.
 * Widgets that refuse to make room for a move or a resize are tinted in the refusing ghost's red
 * while the finger asks, and the tint fades out once it lets go.
 * All input on this overlay is consumed; a press on an outlined widget moves the selection there,
 * a press on empty space dismisses edit mode.
 */
public final class WidgetEditOverlayView extends View {
    public interface Listener {
        void onMoveDragStart(float rawX, float rawY);
        void onMoveDragMove(float rawX, float rawY);
        void onMoveDragEnd(boolean canceled);
        void onResizeDrag(@NonNull WidgetEditPolicy.Handle handle, int desiredEdgePx);
        void onResizeDragEnd();
        void onRemove();
        /** The cog was tapped: open this widget's own settings. Only offered when it has any. */
        void onConfigure();
        /**
         * A press landed on one of the outlined widgets. The selection moves there and this same
         * finger carries on as its move drag, exactly as a long-press on it would have.
         */
        void onSelectWidget(int appWidgetId, float rawX, float rawY);
        void onDismiss();
    }

    /** One editable widget other than the selected one: what to outline, and what it belongs to. */
    public static final class Outline {
        public final int appWidgetId;
        @NonNull public final Rect bounds;

        public Outline(int appWidgetId, @NonNull Rect bounds) {
            this.appWidgetId = appWidgetId;
            this.bounds = new Rect(bounds);
        }
    }

    private enum Mode { NONE, MOVE, RESIZE, CHIP, SETTINGS }

    /** How long a refusal's tint takes to fade once the finger lets go. */
    static final long REFUSAL_FADE_MS = 600L;

    private final Paint framePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint outlinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint handlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sizeChipPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sizeTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ghostStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ghostFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint blockedStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint blockedFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** The pill's gear and bin: the Roundline icons, the bin in the warning tint. */
    @Nullable private android.graphics.drawable.Drawable settingsIcon;
    @Nullable private android.graphics.drawable.Drawable binIcon;
    /** The pill: the shared physical surface, raised. */
    @NonNull private final com.termux.app.chrome.surface.PhysicalSurfaceDrawable pillSurface;
    @NonNull private final int[] pillInsets;

    private final Rect frame = new Rect();
    /** Where the chrome stands, worked out when the frame, the span or the size changes. */
    private final RectF frameF = new RectF();
    private final RectF ringRect = new RectF();
    private final RectF pillRect = new RectF();
    private final RectF chipRect = new RectF();
    private final RectF boundsF = new RectF();
    private final RectF scratch = new RectF();
    private final RectF outlineRect = new RectF();
    private final Rect pillBounds = new Rect();
    /** The grid's line crossings, as drawPoints wants them; empty when no grid was given. */
    @NonNull private float[] gridDots = new float[0];
    /** The selected widget's span as the chip reads it, and the text's width. */
    @NonNull private String sizeLabel = "";
    private float sizeLabelWidth;
    @NonNull private List<Outline> outlines = Collections.emptyList();
    @Nullable private Rect ghost;
    /** Whether the ghost is somewhere the widget can actually land. */
    private boolean ghostValid = true;
    private boolean frameVisible;
    private boolean dragging;
    private boolean horizontalResizable;
    private boolean verticalResizable;
    private boolean configurable;
    @Nullable private Listener listener;
    private Mode mode = Mode.NONE;
    @Nullable private WidgetEditPolicy.Handle activeHandle;
    /** The widgets refusing the current ask, or the last one while its tint fades. */
    @NonNull private List<Rect> refusal = Collections.emptyList();
    /** When the refusal's fade began, in uptime milliseconds; 0 while the finger still asks. */
    private long refusalFadeStart;
    private final Runnable clearRefusalAfterFade = this::clearRefusal;
    /** Its own handler, so the fade ends even while the view is between windows. */
    private final Handler handler = new Handler(Looper.getMainLooper());

    public WidgetEditOverlayView(@NonNull Context context) {
        super(context);
        setVisibility(GONE);
        // Advertises interactivity to ancestor hit tests (the status pane's pull-up must never
        // steal a stream this overlay is using for move/resize drags).
        setClickable(true);
        float density = context.getResources().getDisplayMetrics().density;
        int primary = M3.primary(context);
        int error = M3.error(context);
        int onSurface = M3.onSurface(context);
        framePaint.setStyle(Paint.Style.STROKE);
        framePaint.setStrokeWidth(2f * density);
        framePaint.setColor(primary);
        // The others: a dashed line, editable but not selected.
        outlinePaint.setStyle(Paint.Style.STROKE);
        outlinePaint.setStrokeWidth(1.5f * density);
        outlinePaint.setColor((onSurface & 0x00FFFFFF) | (OUTLINE_ALPHA << 24));
        outlinePaint.setPathEffect(new android.graphics.DashPathEffect(
            new float[] {4f * density, 3f * density}, 0f));
        handlePaint.setStyle(Paint.Style.FILL);
        handlePaint.setColor(primary);
        handlePaint.setShadowLayer(1.5f * density, 0f, 1f * density, 0x80000000);
        dotPaint.setColor((onSurface & 0x00FFFFFF) | (DOT_ALPHA << 24));
        dotPaint.setStrokeWidth(2.8f * density);
        dotPaint.setStrokeCap(Paint.Cap.ROUND);
        sizeChipPaint.setColor(M3.surfaceContainerHigh(context));
        sizeTextPaint.setColor(onSurface);
        sizeTextPaint.setTextSize(11f * context.getResources().getDisplayMetrics().scaledDensity);
        sizeTextPaint.setTextAlign(Paint.Align.CENTER);
        ghostStrokePaint.setStyle(Paint.Style.STROKE);
        ghostStrokePaint.setStrokeWidth(1.5f * density);
        ghostStrokePaint.setColor(primary);
        ghostFillPaint.setStyle(Paint.Style.FILL);
        ghostFillPaint.setColor(M3.stateLayer(primary, M3.STATE_DRAGGED));
        // The same ghost in the colour of a refusal: this page has no room for the widget, so the
        // drop will spring back. Red rather than simply hidden, because a ghost that vanishes over
        // one page and reappears over the next reads as a glitch.
        blockedStrokePaint.setStyle(Paint.Style.STROKE);
        blockedStrokePaint.setStrokeWidth(1.5f * density);
        blockedStrokePaint.setColor(error);
        blockedFillPaint.setStyle(Paint.Style.FILL);
        blockedFillPaint.setColor(M3.stateLayer(error, M3.STATE_DRAGGED));
        settingsIcon = com.termux.app.launcher.widget.builtin.WidgetIcons.drawable(context,
            com.termux.app.launcher.widget.builtin.WidgetIcons.SETTINGS, onSurface);
        android.graphics.drawable.Drawable bin = context.getDrawable(com.termux.R.drawable.ic_rl_delete);
        if (bin != null) {
            bin = bin.mutate();
            bin.setTint(error);
        }
        binIcon = bin;
        com.termux.app.chrome.surface.PhysicalSurface.Spec spec =
            com.termux.app.chrome.surface.PhysicalSurfaceViews.spec(context,
                com.termux.app.chrome.surface.PhysicalSurface.Level.RAISED);
        float pillHeight = (WidgetEditChrome.PILL_BUTTON_DP + 2f * WidgetEditChrome.PILL_PAD_DP)
            * density;
        pillSurface = new com.termux.app.chrome.surface.PhysicalSurfaceDrawable(spec,
            pillHeight / 2f, density);
        pillInsets = com.termux.app.chrome.surface.PhysicalSurfaceViews.insetsPx(spec, density);
    }

    /** The dashed outline's and the grid dots' share of the ink: faint, behind the selection. */
    private static final int OUTLINE_ALPHA = 0x99;
    private static final int DOT_ALPHA = 0x66;

    public void setListener(@Nullable Listener value) { listener = value; }

    public void show(@NonNull Rect frameBounds, boolean horizontal, boolean vertical) {
        show(frameBounds, horizontal, vertical, Collections.emptyList(), false);
    }

    public void show(@NonNull Rect frameBounds, boolean horizontal, boolean vertical,
                     @NonNull List<Outline> others) {
        show(frameBounds, horizontal, vertical, others, false);
    }

    /**
     * The selected widget's frame plus the other widgets on the page, which are outlined and can
     * take the selection with one press. Every session hands over the whole set, so an outline can
     * never outlive the layout it was measured from. {@code hasSettings} adds the cog chip, for a
     * provider that has a settings screen of its own and will reopen it.
     */
    public void show(@NonNull Rect frameBounds, boolean horizontal, boolean vertical,
                     @NonNull List<Outline> others, boolean hasSettings) {
        outlines = others.isEmpty() ? Collections.emptyList() : new ArrayList<>(others);
        frame.set(frameBounds);
        horizontalResizable = horizontal;
        verticalResizable = vertical;
        configurable = hasSettings;
        frameVisible = true;
        dragging = false;
        ghost = null;
        ghostValid = true;
        setVisibility(VISIBLE);
        placeChrome();
        invalidate();
    }

    /**
     * The selected widget's span, as its size chip reads it: given when it is selected and on every
     * step of a resize, so the chip follows the finger.
     */
    public void setSpan(int columns, int rows) {
        String label = getResources().getString(com.termux.R.string.widget_grid_size_tab,
            columns, rows);
        if (label.equals(sizeLabel)) return;
        sizeLabel = label;
        sizeLabelWidth = sizeTextPaint.measureText(label);
        placeChrome();
        invalidate();
    }

    /** What the size chip reads now. */
    @NonNull public String sizeLabel() { return sizeLabel; }

    /**
     * The grid the widgets stand on, in this overlay's coordinates: a faint dot on every crossing
     * of its cell lines. Given once a layout is known; the dots are worked out here, not per draw.
     */
    public void setGrid(@NonNull Rect bounds, int columns, int rows) {
        if (columns <= 0 || rows <= 0 || bounds.isEmpty()) {
            if (gridDots.length == 0) return;
            gridDots = new float[0];
            invalidate();
            return;
        }
        int count = (columns + 1) * (rows + 1) * 2;
        float[] dots = gridDots.length == count ? gridDots : new float[count];
        int i = 0;
        for (int row = 0; row <= rows; row++) {
            float y = bounds.top + bounds.height() * row / (float) rows;
            for (int column = 0; column <= columns; column++) {
                dots[i++] = bounds.left + bounds.width() * column / (float) columns;
                dots[i++] = y;
            }
        }
        gridDots = dots;
        invalidate();
    }

    /** How many dots the grid shows. */
    int gridDotCount() { return gridDots.length / 2; }

    public void hide() {
        frameVisible = false;
        dragging = false;
        configurable = false;
        ghost = null;
        clearRefusal();
        outlines = Collections.emptyList();
        mode = Mode.NONE;
        setVisibility(GONE);
    }

    public boolean isShowing() { return frameVisible; }

    /** While a move drag is live the frame chrome hides and only the snap ghost renders. */
    public void setDragging(boolean value) {
        dragging = value;
        if (!value) ghost = null;
        invalidate();
    }

    /**
     * Hands this view back the drag it was holding. A page turning under a dragged widget takes
     * the chrome down and puts it up again mid-gesture, and {@link #hide()} forgets what the
     * stream was doing; without this the finger still on the screen moved nothing.
     */
    public void resumeMoveDrag() {
        mode = Mode.MOVE;
        dragging = true;
        invalidate();
    }

    public void setFrameBounds(@NonNull Rect bounds) {
        frame.set(bounds);
        placeChrome();
        invalidate();
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        placeChrome();
    }

    /** Where the ring, the pill and the size chip stand for the frame as it is now. */
    private void placeChrome() {
        frameF.set(frame);
        float ring = dp(WidgetEditChrome.RING_OFFSET_DP);
        ringRect.set(frameF);
        ringRect.inset(-ring, -ring);
        int buttons = configurable ? 2 : 1;
        float pillW = WidgetEditChrome.pillWidth(buttons, dp(WidgetEditChrome.PILL_BUTTON_DP),
            dp(WidgetEditChrome.PILL_PAD_DP), dp(WidgetEditChrome.PILL_GAP_DP));
        float pillH = dp(WidgetEditChrome.PILL_BUTTON_DP) + 2f * dp(WidgetEditChrome.PILL_PAD_DP);
        float chipH = dp(SIZE_CHIP_HEIGHT_DP);
        float chipW = sizeLabel.isEmpty() ? 0f : sizeLabelWidth + 2f * dp(SIZE_CHIP_PAD_DP);
        boundsF.set(0f, 0f, getWidth(), getHeight());
        WidgetEditChrome.place(frameF, boundsF, ring, dp(WidgetEditChrome.CLEARANCE_DP),
            pillW, pillH, chipW, chipH, pillRect, chipRect);
        pillBounds.set(Math.round(pillRect.left) - pillInsets[0],
            Math.round(pillRect.top) - pillInsets[1], Math.round(pillRect.right) + pillInsets[2],
            Math.round(pillRect.bottom) + pillInsets[3]);
        pillSurface.setBounds(pillBounds);
    }

    /** The size chip's height and its room either side of the text, dp. */
    private static final float SIZE_CHIP_HEIGHT_DP = 22f;
    private static final float SIZE_CHIP_PAD_DP = 8f;

    /** Where the pill stands, in this overlay's coordinates. */
    @NonNull RectF pillBounds() { return new RectF(pillRect); }

    /** Where the size chip stands. */
    @NonNull RectF sizeChipBounds() { return new RectF(chipRect); }

    /** The bin's button in the pill: its last. */
    @NonNull RectF binBounds() {
        RectF out = new RectF();
        WidgetEditChrome.pillButton(pillRect, configurable ? 1 : 0,
            dp(WidgetEditChrome.PILL_BUTTON_DP), dp(WidgetEditChrome.PILL_PAD_DP),
            dp(WidgetEditChrome.PILL_GAP_DP), out);
        return out;
    }

    /** The gear's button in the pill: its first, when the widget has settings. */
    @NonNull RectF settingsBounds() {
        RectF out = new RectF();
        WidgetEditChrome.pillButton(pillRect, 0, dp(WidgetEditChrome.PILL_BUTTON_DP),
            dp(WidgetEditChrome.PILL_PAD_DP), dp(WidgetEditChrome.PILL_GAP_DP), out);
        return out;
    }

    @NonNull public Rect frameBounds() { return new Rect(frame); }

    /** The widgets drawn as editable-but-unselected, in the order the page holds them. */
    @NonNull public List<Outline> outlines() { return Collections.unmodifiableList(outlines); }

    public void setGhostBounds(@Nullable Rect bounds) {
        setGhostBounds(bounds, true);
    }

    /**
     * The snap target under the finger. {@code valid} false is the page saying it has no room:
     * the ghost stays where the finger is and turns red, and the drop springs the widget back.
     */
    public void setGhostBounds(@Nullable Rect bounds, boolean valid) {
        ghost = bounds == null ? null : new Rect(bounds);
        ghostValid = valid;
        invalidate();
    }

    /**
     * The widgets standing where the finger asked, which would not make room: tinted red for as
     * long as the ask stands. An empty list clears the tint at once.
     */
    public void showRefusal(@NonNull List<Rect> blockers) {
        handler.removeCallbacks(clearRefusalAfterFade);
        refusalFadeStart = 0L;
        if (blockers.isEmpty()) {
            if (refusal.isEmpty()) return;
            refusal = Collections.emptyList();
        } else {
            List<Rect> copy = new ArrayList<>(blockers.size());
            for (Rect bounds : blockers) copy.add(new Rect(bounds));
            refusal = copy;
        }
        invalidate();
    }

    /**
     * The finger let go: a refusal still showing fades out, so a drop that went back or a grow
     * that stopped short still says who stopped it. Nothing happens when nothing refused.
     */
    public void flashRefusal() {
        if (refusal.isEmpty()) return;
        refusalFadeStart = Math.max(1L, SystemClock.uptimeMillis());
        handler.removeCallbacks(clearRefusalAfterFade);
        handler.postDelayed(clearRefusalAfterFade, REFUSAL_FADE_MS);
        invalidate();
    }

    public void clearRefusal() {
        handler.removeCallbacks(clearRefusalAfterFade);
        refusalFadeStart = 0L;
        if (refusal.isEmpty()) return;
        refusal = Collections.emptyList();
        invalidate();
    }

    /** The bounds tinted as refusing, live or fading. */
    @NonNull public List<Rect> refusalBounds() {
        List<Rect> copy = new ArrayList<>(refusal.size());
        for (Rect bounds : refusal) copy.add(new Rect(bounds));
        return copy;
    }

    /** The snap target being shown, or null while none is. */
    @Nullable public Rect ghostBounds() { return ghost == null ? null : new Rect(ghost); }

    /** Whether the ghost on screen is the refusing one. */
    public boolean ghostBlocked() { return ghost != null && !ghostValid; }

    @Override protected void onDraw(@NonNull Canvas canvas) {
        if (!frameVisible) return;
        if (gridDots.length > 0) canvas.drawPoints(gridDots, dotPaint);
        drawRefusal(canvas);
        float radius = dp(14f);
        if (ghost != null) {
            scratch.set(ghost);
            canvas.drawRoundRect(scratch, radius, radius,
                ghostValid ? ghostFillPaint : blockedFillPaint);
            canvas.drawRoundRect(scratch, radius, radius,
                ghostValid ? ghostStrokePaint : blockedStrokePaint);
        }
        if (dragging) return;
        float ring = dp(WidgetEditChrome.RING_OFFSET_DP);
        for (int i = 0; i < outlines.size(); i++) {
            outlineRect.set(outlines.get(i).bounds);
            outlineRect.inset(-ring, -ring);
            canvas.drawRoundRect(outlineRect, radius + ring, radius + ring, outlinePaint);
        }
        canvas.drawRoundRect(ringRect, radius + ring, radius + ring, framePaint);
        float length = dp(WidgetEditChrome.HANDLE_LENGTH_DP);
        float thickness = dp(WidgetEditChrome.HANDLE_THICKNESS_DP);
        if (horizontalResizable) {
            drawHandle(canvas, WidgetEditPolicy.Handle.LEFT, length, thickness);
            drawHandle(canvas, WidgetEditPolicy.Handle.RIGHT, length, thickness);
        }
        if (verticalResizable) {
            drawHandle(canvas, WidgetEditPolicy.Handle.TOP, length, thickness);
            drawHandle(canvas, WidgetEditPolicy.Handle.BOTTOM, length, thickness);
        }
        if (!sizeLabel.isEmpty()) {
            float chipRadius = chipRect.height() / 2f;
            canvas.drawRoundRect(chipRect, chipRadius, chipRadius, sizeChipPaint);
            float baseline = chipRect.centerY()
                - (sizeTextPaint.descent() + sizeTextPaint.ascent()) / 2f;
            canvas.drawText(sizeLabel, chipRect.centerX(), baseline, sizeTextPaint);
        }
        pillSurface.draw(canvas);
        float button = dp(WidgetEditChrome.PILL_BUTTON_DP);
        float pad = dp(WidgetEditChrome.PILL_PAD_DP);
        float gap = dp(WidgetEditChrome.PILL_GAP_DP);
        int index = 0;
        if (configurable) {
            WidgetEditChrome.pillButton(pillRect, index++, button, pad, gap, scratch);
            drawIcon(canvas, settingsIcon, scratch);
        }
        WidgetEditChrome.pillButton(pillRect, index, button, pad, gap, scratch);
        drawIcon(canvas, binIcon, scratch);
    }

    private void drawIcon(@NonNull Canvas canvas, @Nullable android.graphics.drawable.Drawable icon,
                          @NonNull RectF button) {
        if (icon == null) return;
        int half = Math.round(dp(ICON_DP) / 2f);
        int cx = Math.round(button.centerX()), cy = Math.round(button.centerY());
        icon.setBounds(cx - half, cy - half, cx + half, cy + half);
        icon.draw(canvas);
    }

    /** The gear's and the bin's size in the pill, dp. */
    private static final float ICON_DP = 20f;

    private void drawRefusal(@NonNull Canvas canvas) {
        if (refusal.isEmpty()) return;
        float alpha = 1f;
        if (refusalFadeStart > 0L) {
            long elapsed = SystemClock.uptimeMillis() - refusalFadeStart;
            alpha = 1f - Math.min(1f, Math.max(0f, elapsed / (float) REFUSAL_FADE_MS));
            if (alpha <= 0f) return;
            postInvalidateOnAnimation();
        }
        int fillAlpha = blockedFillPaint.getAlpha(), strokeAlpha = blockedStrokePaint.getAlpha();
        blockedFillPaint.setAlpha(Math.round(fillAlpha * alpha));
        blockedStrokePaint.setAlpha(Math.round(strokeAlpha * alpha));
        float radius = dp(14f);
        for (int i = 0; i < refusal.size(); i++) {
            scratch.set(refusal.get(i));
            canvas.drawRoundRect(scratch, radius, radius, blockedFillPaint);
            canvas.drawRoundRect(scratch, radius, radius, blockedStrokePaint);
        }
        blockedFillPaint.setAlpha(fillAlpha);
        blockedStrokePaint.setAlpha(strokeAlpha);
    }

    private void drawHandle(@NonNull Canvas canvas, @NonNull WidgetEditPolicy.Handle handle,
                            float length, float thickness) {
        WidgetEditChrome.handleBar(handle, ringRect, length, thickness, scratch);
        float r = thickness / 2f;
        canvas.drawRoundRect(scratch, r, r, handlePaint);
    }

    /** Whether the gear is in the pill at all. */
    boolean hasSettingsChip() { return configurable; }

    @Override public boolean onTouchEvent(@NonNull MotionEvent event) {
        if (!frameVisible) return false;
        float x = event.getX(), y = event.getY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (hitChip(x, y)) {
                    mode = Mode.CHIP;
                } else if (hitSettings(x, y)) {
                    mode = Mode.SETTINGS;
                } else if ((activeHandle = hitHandle(x, y)) != null) {
                    mode = Mode.RESIZE;
                } else if (frame.contains(Math.round(x), Math.round(y))) {
                    mode = Mode.MOVE;
                    if (listener != null) listener.onMoveDragStart(event.getRawX(), event.getRawY());
                } else {
                    Outline pressed = hitOutline(x, y);
                    if (pressed == null) {
                        mode = Mode.NONE;
                        if (listener != null) listener.onDismiss();
                    } else {
                        // The selection moves under the finger and the stream stays a move drag,
                        // so a press that travels drags the newly selected widget and a press
                        // that does not simply leaves it selected.
                        mode = Mode.MOVE;
                        if (listener != null) {
                            listener.onSelectWidget(pressed.appWidgetId,
                                event.getRawX(), event.getRawY());
                        }
                    }
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                if (mode == Mode.MOVE && listener != null) {
                    listener.onMoveDragMove(event.getRawX(), event.getRawY());
                } else if (mode == Mode.RESIZE && listener != null && activeHandle != null) {
                    boolean horizontal = activeHandle == WidgetEditPolicy.Handle.LEFT
                        || activeHandle == WidgetEditPolicy.Handle.RIGHT;
                    listener.onResizeDrag(activeHandle, Math.round(horizontal ? x : y));
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                boolean canceled = event.getActionMasked() == MotionEvent.ACTION_CANCEL;
                Mode ended = mode;
                mode = Mode.NONE;
                activeHandle = null;
                if (listener == null) return true;
                if (ended == Mode.MOVE) listener.onMoveDragEnd(canceled);
                else if (ended == Mode.RESIZE) listener.onResizeDragEnd();
                else if (ended == Mode.CHIP && !canceled && hitChip(x, y)) listener.onRemove();
                else if (ended == Mode.SETTINGS && !canceled && hitSettings(x, y)) {
                    listener.onConfigure();
                }
                return true;
            default:
                return true;
        }
    }

    @Nullable private Outline hitOutline(float x, float y) {
        int px = Math.round(x), py = Math.round(y);
        for (Outline outline : outlines) {
            if (outline.bounds.contains(px, py)) return outline;
        }
        return null;
    }

    /**
     * Which of the pill's buttons a press at ({@code x}, {@code y}) takes: each owns its half of
     * the pill, grown to a 48 dp reach at the pill's edges; -1 for none.
     */
    private int pillButtonAt(float x, float y) {
        if (dragging) return -1;
        float grow = Math.max(0f, (dp(WidgetEditChrome.HANDLE_HIT_DP)
            - dp(WidgetEditChrome.PILL_BUTTON_DP)) / 2f);
        if (x < pillRect.left - grow || x > pillRect.right + grow
            || y < pillRect.top - grow || y > pillRect.bottom + grow) return -1;
        if (!configurable) return 0;
        return x < pillRect.centerX() ? 0 : 1;
    }

    /** The bin. */
    private boolean hitChip(float x, float y) {
        return pillButtonAt(x, y) == (configurable ? 1 : 0);
    }

    private boolean hitSettings(float x, float y) {
        return configurable && pillButtonAt(x, y) == 0;
    }

    /**
     * Whether a point in this overlay's coordinates belongs to the edit chrome rather than to the
     * page underneath. The page's frame asks before it claims a border tap of its own, so a chip
     * or a handle sitting in that band is still the user's to press.
     */
    public boolean wantsPoint(float x, float y) {
        if (!frameVisible) return false;
        return hitChip(x, y) || hitSettings(x, y) || hitHandle(x, y) != null
            || frame.contains(Math.round(x), Math.round(y));
    }

    @Nullable private WidgetEditPolicy.Handle hitHandle(float x, float y) {
        return WidgetEditChrome.handleAt(ringRect, horizontalResizable, verticalResizable, x, y,
            dp(WidgetEditChrome.HANDLE_HIT_DP));
    }

    private float dp(float value) { return value * getResources().getDisplayMetrics().density; }
}
