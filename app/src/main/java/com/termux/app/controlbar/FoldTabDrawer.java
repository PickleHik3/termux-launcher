package com.termux.app.controlbar;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import com.termux.app.chrome.ConcentricCorner;

import com.termux.app.terminal.WindowStateMark;
import com.termux.app.tiling.AttentionGlass;
import com.termux.app.tiling.AttentionGlassPainter;
import com.termux.app.tiling.WindowKind;
import com.termux.app.tiling.WindowMarkLook;
import com.termux.app.tiling.WindowMarkPainter;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Holds and draws the folded windows' tabs (#487) in the bar's row ({@link FoldTabs}): each a
 * capsule in the bar's capsule glass, so the tabs wear the bar's glass, with its window's kind
 * glyph, its "number · name" label and, after it, the window's state badge (#488). Labels are cut
 * when the tabs are placed; nothing is allocated per frame.
 */
final class FoldTabDrawer {
    @NonNull private final BarDrawKit mKit;
    @NonNull private final android.view.View mHost;
    @NonNull private final AttentionGlassPainter mGlass = new AttentionGlassPainter();
    /** Each window's last seen state, and when its attention arrival began (uptime ms; 0 for none). */
    @NonNull private final Map<Long, WindowStateMark> mSeen = new HashMap<>();
    @NonNull private final Map<Long, Long> mArrivedAt = new HashMap<>();
    private long mArrivalMs = AttentionGlass.DURATION_MS;
    @NonNull private final Map<WindowKind, Drawable> mKindIcons;
    @NonNull private final ToolDrawer mTools;
    @NonNull final List<RectF> cells = new ArrayList<>();
    @NonNull private final List<ControlBarFront.FoldTab> mTabs = new ArrayList<>();
    @NonNull private final List<String> mLabels = new ArrayList<>();
    @NonNull private final WindowMarkPainter mMarkPainter = new WindowMarkPainter();
    @NonNull private final float[] mBadge = new float[4];
    @NonNull private final float[] mSpan = new float[2];
    @NonNull private final RectF mGlyph = new RectF();
    @NonNull private final Paint.FontMetrics mMetrics = new Paint.FontMetrics();
    /** The "+n" cell for the tabs that did not fit: empty with none; a tap on it opens the Switcher. */
    @NonNull final RectF more = new RectF();
    /** How many tabs the "+n" cell stands for. */
    int hidden;
    @NonNull private int[] mNumbers = new int[8];
    private boolean mRail;
    /** Floating pills ({@link FoldTabRow}): their glass is their own views', this draws the content. */
    private boolean mFloating;
    private float mInsetAlong;
    private float mInsetAcross;

    FoldTabDrawer(@NonNull android.view.View host, @NonNull BarDrawKit kit,
                  @NonNull Map<WindowKind, Drawable> kindIcons, @NonNull ToolDrawer tools) {
        mHost = host;
        mKit = kit;
        mKindIcons = kindIcons;
        mTools = tools;
    }

    void clear() {
        cells.clear();
        mTabs.clear();
        mLabels.clear();
        more.setEmpty();
        hidden = 0;
    }

    /**
     * Places {@code tabs} on a line from {@code start} to {@code end} (x on a row, y down the
     * rail), across from {@code acrossFrom} to {@code acrossTo}, {@code gapPx} between two;
     * {@code insetAlong} and {@code insetAcross} are the room between the bar's outline and the
     * tabs, which their corners nest by.
     */
    void place(@NonNull List<ControlBarFront.FoldTab> tabs, boolean rail, float start, float end, float acrossFrom,
               float acrossTo, float gapPx, float insetAlong, float insetAcross) {
        clear();
        mFloating = false;
        mRail = rail;
        mInsetAlong = insetAlong;
        mInsetAcross = insetAcross;
        float density = mKit.density;
        int count = tabs.size();
        noteStates(tabs);
        if (mNumbers.length < count) mNumbers = new int[count];
        for (int i = 0; i < count; i++) mNumbers[i] = tabs.get(i).number;
        // Each tab keeps at least its minimum: when they do not fit, the ones around the focused
        // window show and one "+n" cell opens the Switcher for the rest.
        FoldTabs.Window window = FoldTabs.window(count, FoldTabs.anchor(mNumbers, count), end - start, gapPx,
            FoldTabs.MIN_TAB_DP * density);
        for (int i = 0; i < window.shown; i++) {
            ControlBarFront.FoldTab tab = tabs.get(window.first + i);
            FoldTabs.cell(i, window.slots(), start, end, gapPx, mSpan);
            RectF cell = span(acrossFrom, acrossTo);
            cells.add(cell);
            mTabs.add(tab);
            // Down the rail a tab is too narrow for words: its glyph and number stand alone.
            float room = cell.width() - 2f * FoldTabs.PAD_DP * density - FoldTabs.GLYPH_DP * density
                - FoldTabs.LABEL_GAP_DP * density
                - (WindowMarkLook.draws(tab.state) ? WindowMarkLook.tabRoomPx(density) : 0f);
            String name = rail ? "" : tab.name;
            mLabels.add(FoldTabs.label(tab.number, name, room, mKit.text::measureText));
        }
        if (window.hidden > 0) {
            FoldTabs.cell(window.shown, window.slots(), start, end, gapPx, mSpan);
            more.set(span(acrossFrom, acrossTo));
            hidden = window.hidden;
        }
    }

    /**
     * Places {@code tabs} as floating pills ({@link FoldTabRow}) in a row {@code rowPx} wide and
     * {@code heightPx} tall, {@code gapPx} between two: each as long as its content, the row
     * centred, in the row view's own coordinates. Their glass is their own views'.
     */
    void placeFloating(@NonNull List<ControlBarFront.FoldTab> tabs, float rowPx, float heightPx, float gapPx) {
        clear();
        mFloating = true;
        mRail = false;
        mCorner = heightPx / 2f;
        noteStates(tabs);
        float density = mKit.density;
        int count = tabs.size();
        if (mNumbers.length < count) mNumbers = new int[count];
        float[] natural = new float[count];
        float fixed = 2f * FoldTabs.PAD_DP * density + FoldTabs.GLYPH_DP * density;
        for (int i = 0; i < count; i++) {
            ControlBarFront.FoldTab tab = tabs.get(i);
            mNumbers[i] = tab.number;
            String label = FoldTabs.label(tab.number, tab.name, Float.MAX_VALUE, mKit.text::measureText);
            natural[i] = fixed + (label == null ? 0f : FoldTabs.LABEL_GAP_DP * density + mKit.text.measureText(label))
                + (WindowMarkLook.draws(tab.state) ? WindowMarkLook.tabRoomPx(density) : 0f);
        }
        FoldTabRow.Layout layout = FoldTabRow.layout(natural, count, FoldTabs.anchor(mNumbers, count), rowPx, gapPx,
            FoldTabs.MIN_TAB_DP * density, FoldTabRow.MAX_DP * density);
        for (int i = 0; i < layout.shown; i++) {
            ControlBarFront.FoldTab tab = tabs.get(layout.first + i);
            RectF cell = new RectF(layout.lefts[i], 0f, layout.lefts[i] + layout.widths[i], heightPx);
            cells.add(cell);
            mTabs.add(tab);
            float room = cell.width() - fixed - FoldTabs.LABEL_GAP_DP * density
                - (WindowMarkLook.draws(tab.state) ? WindowMarkLook.tabRoomPx(density) : 0f);
            mLabels.add(FoldTabs.label(tab.number, tab.name, room, mKit.text::measureText));
        }
        if (layout.hidden > 0) {
            int i = layout.shown;
            more.set(layout.lefts[i], 0f, layout.lefts[i] + layout.widths[i], heightPx);
            hidden = layout.hidden;
        }
    }

    /**
     * Places {@code tabs} as floating pills in a column ({@link FoldTabRow#columnLayout}):
     * {@code columnPx} wide, from the top of a view {@code availPx} tall, in the view's own
     * coordinates. Their glass is their own views'.
     */
    void placeColumn(@NonNull List<ControlBarFront.FoldTab> tabs, float columnPx, float availPx, float heightPx,
                     float gapPx) {
        clear();
        mFloating = true;
        mRail = false;
        float density = mKit.density;
        noteStates(tabs);
        int count = tabs.size();
        if (mNumbers.length < count) mNumbers = new int[count];
        for (int i = 0; i < count; i++) mNumbers[i] = tabs.get(i).number;
        FoldTabRow.Layout layout = FoldTabRow.columnLayout(count, FoldTabs.anchor(mNumbers, count), availPx, heightPx,
            gapPx, FoldTabRow.MIN_COLUMN_PILL_DP * density);
        float fixed = 2f * FoldTabs.PAD_DP * density + FoldTabs.GLYPH_DP * density;
        float shortest = heightPx;
        for (int i = 0; i < layout.slots(); i++) shortest = Math.min(shortest, layout.widths[i]);
        mCorner = shortest / 2f;
        for (int i = 0; i < layout.shown; i++) {
            ControlBarFront.FoldTab tab = tabs.get(layout.first + i);
            cells.add(new RectF(0f, layout.lefts[i], columnPx, layout.lefts[i] + layout.widths[i]));
            mTabs.add(tab);
            float room = columnPx - fixed - FoldTabs.LABEL_GAP_DP * density
                - (WindowMarkLook.draws(tab.state) ? WindowMarkLook.tabRoomPx(density) : 0f);
            mLabels.add(FoldTabs.label(tab.number, tab.name, room, mKit.text::measureText));
        }
        if (layout.hidden > 0) {
            int i = layout.shown;
            more.set(0f, layout.lefts[i], columnPx, layout.lefts[i] + layout.widths[i]);
            hidden = layout.hidden;
        }
    }

    /**
     * Starts an arrival for each tab whose window just began needing attention, after being seen
     * in another state (a tab first shown already marked rests without one), when motion is
     * allowed; forgets windows no longer here.
     */
    private void noteStates(@NonNull List<ControlBarFront.FoldTab> tabs) {
        mSeen.keySet().retainAll(idsOf(tabs));
        mArrivedAt.keySet().retainAll(mSeen.keySet());
        for (ControlBarFront.FoldTab tab : tabs) {
            WindowStateMark before = mSeen.put(tab.windowId, tab.state);
            if (tab.state != WindowStateMark.ATTENTION) {
                mArrivedAt.remove(tab.windowId);
            } else if (before != null && before != WindowStateMark.ATTENTION && motionAllowed()) {
                mArrivedAt.put(tab.windowId, android.os.SystemClock.uptimeMillis());
            }
        }
    }

    @NonNull
    private static java.util.Set<Long> idsOf(@NonNull List<ControlBarFront.FoldTab> tabs) {
        java.util.Set<Long> ids = new java.util.HashSet<>();
        for (ControlBarFront.FoldTab tab : tabs) ids.add(tab.windowId);
        return ids;
    }

    /** Whether the arrival may move: animators on, no reduced motion, animation speed not Off. */
    private boolean motionAllowed() {
        android.content.Context context = mHost.getContext();
        float speed = com.termux.app.AnimationSpeed.multiplier(context);
        if (!android.animation.ValueAnimator.areAnimatorsEnabled() || com.termux.app.ReducedMotion.isEnabled(context)
            || speed <= 0f) {
            return false;
        }
        mArrivalMs = com.termux.app.AnimationSpeed.scaleDuration(speed, AttentionGlass.DURATION_MS);
        return true;
    }

    @NonNull
    private RectF span(float acrossFrom, float acrossTo) {
        return mRail ? new RectF(acrossFrom, mSpan[0], acrossTo, mSpan[1])
            : new RectF(mSpan[0], acrossFrom, mSpan[1], acrossTo);
    }

    /** Whether ({@code x}, {@code y}) is on the "+n" cell. */
    boolean moreAt(float x, float y) {
        return !more.isEmpty() && more.contains(x, y);
    }

    /** The window whose tab holds ({@code x}, {@code y}), or -1. */
    long windowAt(float x, float y) {
        for (int i = 0; i < cells.size(); i++) if (cells.get(i).contains(x, y)) return mTabs.get(i).windowId;
        return -1L;
    }

    @NonNull
    ControlBarFront.FoldTab tab(int index) {
        return mTabs.get(index);
    }

    /** "+n": the tabs that did not fit. */
    @NonNull
    static String moreLabel(int hidden) {
        return "+" + hidden;
    }

    private float mCorner;

    /**
     * Takes the tabs' corner concentric with the bar's {@code barCornerPx} (the nearer edge's gap
     * sets it); true when it moved.
     */
    float cornerPx() { return mCorner; }

    boolean followCorner(float barCornerPx, float density) {
        float across = 0f;
        if (!cells.isEmpty()) across = mRail ? cells.get(0).width() : cells.get(0).height();
        else if (!more.isEmpty()) across = mRail ? more.width() : more.height();
        float corner = ConcentricCorner.radiusPx(barCornerPx, Math.min(mInsetAlong, mInsetAcross), across, density);
        boolean changed = corner != mCorner;
        mCorner = corner;
        return changed;
    }

    /** The tabs: each a capsule of the bar's glass, concentric with the bar's corner. */
    void draw(@NonNull Canvas canvas) {
        float density = mKit.density;
        Paint text = mKit.text;
        for (int i = 0; i < cells.size(); i++) {
            RectF cell = cells.get(i);
            float corner = mCorner;
            if (!mFloating) {
                mKit.capsule.draw(canvas, cell, corner, mKit.capsuleBacking, mKit.ink, CapsuleLook.Role.TOOLS);
            }
            ControlBarFront.FoldTab tab = mTabs.get(i);
            drawAttention(canvas, tab, cell, corner, density);
            String label = mLabels.get(i);
            float glyph = FoldTabs.GLYPH_DP * density;
            float gap = FoldTabs.LABEL_GAP_DP * density;
            boolean marked = WindowMarkLook.draws(tab.state);
            float labelWidth = label == null ? 0f : text.measureText(label);
            float content = glyph + (label == null ? 0f : gap + labelWidth)
                + (marked ? WindowMarkLook.tabRoomPx(density) : 0f);
            float left = Math.max(cell.left + FoldTabs.PAD_DP * density, cell.centerX() - content / 2f);
            mGlyph.set(left, cell.centerY() - glyph / 2f, left + glyph, cell.centerY() + glyph / 2f);
            mTools.drawIcon(canvas, mKindIcons.get(tab.kind), mGlyph, glyph, mKit.ink);
            float labelEnd = left + glyph;
            if (label != null) {
                text.setColor(mKit.ink);
                text.getFontMetrics(mMetrics);
                canvas.drawText(label, left + glyph + gap,
                    cell.centerY() - (mMetrics.ascent + mMetrics.descent) / 2f, text);
                labelEnd += gap + labelWidth;
            }
            if (marked) {
                WindowMarkLook.tabBadge(labelEnd, cell.height(), density, mBadge);
                mMarkPainter.draw(canvas, tab.state, mBadge[0], cell.top + mBadge[1], mBadge[2],
                    cell.top + mBadge[3], density);
            }
        }
        if (!more.isEmpty()) {
            float corner = mCorner;
            if (!mFloating) mKit.capsule.draw(canvas, more, corner, mKit.capsuleBacking, mKit.ink, CapsuleLook.Role.TOOLS);
            String label = moreLabel(hidden);
            text.setColor(mKit.ink);
            text.getFontMetrics(mMetrics);
            canvas.drawText(label, more.centerX() - text.measureText(label) / 2f,
                more.centerY() - (mMetrics.ascent + mMetrics.descent) / 2f, text);
        }
    }

    /**
     * An attention tab's liquid glass over its capsule: the rest look, plus the arrival while one
     * runs (it asks the bar to redraw only this tab's region, and stops when it ends).
     */
    private void drawAttention(@NonNull Canvas canvas, @NonNull ControlBarFront.FoldTab tab, @NonNull RectF cell,
                               float corner, float density) {
        if (tab.state != WindowStateMark.ATTENTION) return;
        Long began = mArrivedAt.get(tab.windowId);
        long elapsed = began == null ? -1L : android.os.SystemClock.uptimeMillis() - began;
        boolean running = AttentionGlass.running(elapsed, mArrivalMs);
        float t = running ? AttentionGlass.progress(elapsed, mArrivalMs) : 1f;
        mGlass.drawRest(canvas, cell, corner, density, AttentionGlass.restIn(t));
        if (!running) {
            if (began != null) mArrivedAt.remove(tab.windowId);
            return;
        }
        float originX = mRail ? cell.centerX() : cell.right - WindowMarkLook.tabRoomPx(density) / 2f;
        mGlass.drawArrival(canvas, cell, corner, density, t, originX);
        float grow = AttentionGlass.HALO_DP * density;
        mHost.postInvalidateOnAnimation((int) (cell.left - grow), (int) (cell.top - grow),
            (int) Math.ceil(cell.right + grow), (int) Math.ceil(cell.bottom + grow));
    }

    /** What tab {@code index} is spoken as: its label whole, and its window's state. */
    @NonNull
    String spoken(@NonNull android.content.Context context, int index) {
        ControlBarFront.FoldTab tab = mTabs.get(index);
        String label = tab.name.isEmpty() ? Integer.toString(tab.number)
            : tab.number + FoldTabs.SEPARATOR + tab.name;
        if (tab.state == WindowStateMark.NONE) return label;
        return context.getString(com.termux.R.string.window_state_spoken, label, context.getString(
            tab.state == WindowStateMark.FINISHED ? com.termux.R.string.window_state_finished
                : com.termux.R.string.window_state_attention));
    }
}
