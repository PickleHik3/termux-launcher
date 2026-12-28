package com.termux.app.controlbar;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;

import com.termux.app.terminal.WindowStateMark;
import com.termux.app.tiling.AttentionGlass;
import com.termux.app.tiling.AttentionGlassPainter;
import com.termux.app.tiling.PaneKind;
import com.termux.app.tiling.PaneMarkLook;
import com.termux.app.tiling.PaneMarkPainter;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Holds and draws the folded panes' tabs (#487) in the bar's row ({@link FoldTabs}): each a
 * capsule in the bar's capsule glass, so the tabs wear the bar's glass, with its pane's kind
 * glyph, its "number · name" label and, after it, the pane's state badge (#488). Labels are cut
 * when the tabs are placed; nothing is allocated per frame.
 */
final class FoldTabDrawer {
    @NonNull private final BarDrawKit mKit;
    @NonNull private final android.view.View mHost;
    @NonNull private final AttentionGlassPainter mGlass = new AttentionGlassPainter();
    /** Each pane's last seen state, and when its attention arrival began (uptime ms; 0 for none). */
    @NonNull private final Map<Long, WindowStateMark> mSeen = new HashMap<>();
    @NonNull private final Map<Long, Long> mArrivedAt = new HashMap<>();
    private long mArrivalMs = AttentionGlass.DURATION_MS;
    @NonNull private final Map<PaneKind, Drawable> mKindIcons;
    @NonNull private final ToolDrawer mTools;
    @NonNull final List<RectF> cells = new ArrayList<>();
    @NonNull private final List<ControlBarFront.FoldTab> mTabs = new ArrayList<>();
    @NonNull private final List<String> mLabels = new ArrayList<>();
    @NonNull private final PaneMarkPainter mMarkPainter = new PaneMarkPainter();
    @NonNull private final float[] mBadge = new float[4];
    @NonNull private final RectF mGlyph = new RectF();
    @NonNull private final Paint.FontMetrics mMetrics = new Paint.FontMetrics();
    /**
     * The "+n" cell for the tabs hidden after the shown ones (right, or below in a column): empty
     * with none; a tap on it opens the Switcher.
     */
    @NonNull final RectF more = new RectF();
    /** How many tabs the "+n" cell behind stands for. */
    int hidden;
    /** The "+n" cell for the tabs hidden before the shown ones (left, or above): empty with none. */
    @NonNull final RectF moreBefore = new RectF();
    /** How many tabs the "+n" cell ahead stands for. */
    int hiddenBefore;
    @NonNull private int[] mNumbers = new int[8];

    FoldTabDrawer(@NonNull android.view.View host, @NonNull BarDrawKit kit,
                  @NonNull Map<PaneKind, Drawable> kindIcons, @NonNull ToolDrawer tools) {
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
        moreBefore.setEmpty();
        hiddenBefore = 0;
    }

    /**
     * Places {@code tabs} as floating capsules ({@link FoldTabRow#fill}) in a row {@code rowPx}
     * wide and {@code heightPx} tall, {@code gapPx} between two: each an equal share of the row,
     * corners {@code cornerPx}, in the row view's own coordinates. Their glass is their own views'.
     */
    void placeFloating(@NonNull List<ControlBarFront.FoldTab> tabs, float rowPx, float heightPx, float gapPx,
                       float cornerPx) {
        clear();
        mCorner = cornerPx;
        noteStates(tabs);
        float density = mKit.density;
        int count = tabs.size();
        if (mNumbers.length < count) mNumbers = new int[count];
        int focused = -1;
        for (int i = 0; i < count; i++) {
            mNumbers[i] = tabs.get(i).number;
            if (tabs.get(i).focused) focused = i;
        }
        float fixed = 2f * FoldTabs.PAD_DP * density + FoldTabs.GLYPH_DP * density;
        FoldTabRow.Layout layout = FoldTabRow.fill(count, FoldTabs.anchor(mNumbers, count, focused), rowPx, gapPx,
            FoldTabs.MIN_TAB_DP * density);
        int ahead = layout.window.before > 0 ? 1 : 0;
        if (ahead > 0) {
            moreBefore.set(layout.lefts[0], 0f, layout.lefts[0] + layout.widths[0], heightPx);
            hiddenBefore = layout.window.before;
        }
        for (int t = 0; t < layout.shown; t++) {
            int i = t + ahead;
            ControlBarFront.FoldTab tab = tabs.get(layout.first + t);
            RectF cell = new RectF(layout.lefts[i], 0f, layout.lefts[i] + layout.widths[i], heightPx);
            cells.add(cell);
            mTabs.add(tab);
            float room = cell.width() - fixed - FoldTabs.LABEL_GAP_DP * density
                - (PaneMarkLook.draws(tab.state) ? PaneMarkLook.tabRoomPx(density) : 0f);
            mLabels.add(FoldTabs.label(tab.number, tab.name, room, mKit.text::measureText));
        }
        if (layout.window.after > 0) {
            int i = layout.slots() - 1;
            more.set(layout.lefts[i], 0f, layout.lefts[i] + layout.widths[i], heightPx);
            hidden = layout.window.after;
        }
    }

    /**
     * Places {@code tabs} as floating pills in a column ({@link FoldTabRow#columnLayout}):
     * {@code columnPx} wide, from the top of a view {@code availPx} tall, in the view's own
     * coordinates, corners the panes' {@code paneCornerPx} (negative: half the shortest pill).
     * Their glass is their own views'.
     */
    void placeColumn(@NonNull List<ControlBarFront.FoldTab> tabs, float columnPx, float availPx, float heightPx,
                     float gapPx, float paneCornerPx) {
        clear();
        float density = mKit.density;
        noteStates(tabs);
        int count = tabs.size();
        if (mNumbers.length < count) mNumbers = new int[count];
        int focused = -1;
        for (int i = 0; i < count; i++) {
            mNumbers[i] = tabs.get(i).number;
            if (tabs.get(i).focused) focused = i;
        }
        FoldTabRow.Layout layout = FoldTabRow.columnLayout(count, FoldTabs.anchor(mNumbers, count, focused), availPx,
            heightPx, gapPx, FoldTabRow.MIN_COLUMN_PILL_DP * density);
        float fixed = 2f * FoldTabs.PAD_DP * density + FoldTabs.GLYPH_DP * density;
        float shortest = heightPx;
        for (int i = 0; i < layout.slots(); i++) shortest = Math.min(shortest, layout.widths[i]);
        mCorner = FoldTabRow.cornerPx(paneCornerPx < 0f ? shortest / 2f : paneCornerPx, shortest);
        int ahead = layout.window.before > 0 ? 1 : 0;
        if (ahead > 0) {
            moreBefore.set(0f, layout.lefts[0], columnPx, layout.lefts[0] + layout.widths[0]);
            hiddenBefore = layout.window.before;
        }
        for (int t = 0; t < layout.shown; t++) {
            int i = t + ahead;
            ControlBarFront.FoldTab tab = tabs.get(layout.first + t);
            cells.add(new RectF(0f, layout.lefts[i], columnPx, layout.lefts[i] + layout.widths[i]));
            mTabs.add(tab);
            float room = columnPx - fixed - FoldTabs.LABEL_GAP_DP * density
                - (PaneMarkLook.draws(tab.state) ? PaneMarkLook.tabRoomPx(density) : 0f);
            mLabels.add(FoldTabs.label(tab.number, tab.name, room, mKit.text::measureText));
        }
        if (layout.window.after > 0) {
            int i = layout.slots() - 1;
            more.set(0f, layout.lefts[i], columnPx, layout.lefts[i] + layout.widths[i]);
            hidden = layout.window.after;
        }
    }

    /**
     * Starts an arrival for each tab whose pane just began needing attention, after being seen
     * in another state (a tab first shown already marked rests without one), when motion is
     * allowed; forgets panes no longer here.
     */
    private void noteStates(@NonNull List<ControlBarFront.FoldTab> tabs) {
        mSeen.keySet().retainAll(idsOf(tabs));
        mArrivedAt.keySet().retainAll(mSeen.keySet());
        for (ControlBarFront.FoldTab tab : tabs) {
            WindowStateMark before = mSeen.put(tab.paneId, tab.state);
            if (tab.state != WindowStateMark.ATTENTION) {
                mArrivedAt.remove(tab.paneId);
            } else if (before != null && before != WindowStateMark.ATTENTION && motionAllowed()) {
                mArrivedAt.put(tab.paneId, android.os.SystemClock.uptimeMillis());
            }
        }
    }

    @NonNull
    private static java.util.Set<Long> idsOf(@NonNull List<ControlBarFront.FoldTab> tabs) {
        java.util.Set<Long> ids = new java.util.HashSet<>();
        for (ControlBarFront.FoldTab tab : tabs) ids.add(tab.paneId);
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
    ControlBarFront.FoldTab tab(int index) {
        return mTabs.get(index);
    }

    /** "+n": the tabs that did not fit. */
    @NonNull
    static String moreLabel(int hidden) {
        return "+" + hidden;
    }

    private float mCorner;

    /** The capsules' corner radius now, px: the panes' in a row, half the shortest in a column. */
    float corner() {
        return mCorner;
    }

    /**
     * The tabs: each a capsule of the bar's glass, its corner the panes'; the focused pane's lit
     * ({@link FoldTabs#LIT_FILL}, {@link FoldTabs#LIT_RIM}), or sunk into a raised case.
     */
    void draw(@NonNull Canvas canvas) {
        float density = mKit.density;
        Paint text = mKit.text;
        for (int i = 0; i < cells.size(); i++) {
            RectF cell = cells.get(i);
            float corner = mCorner;
            ControlBarFront.FoldTab tab = mTabs.get(i);
            com.termux.app.chrome.RetroCaseSkin plastic = mKit.plastic();
            boolean sunk = tab.focused && plastic != null && plastic.drawSunk(canvas, cell, corner);
            // On a slide the wash goes as the recess comes.
            float wash = sunk ? 1f - plastic.share() : 1f;
            if (tab.focused && wash > 0f) drawLit(canvas, cell, corner, density, wash);
            int ink = sunk ? plastic.markInk(mKit.ink) : mKit.ink;
            drawAttention(canvas, tab, cell, corner, density);
            String label = mLabels.get(i);
            float glyph = FoldTabs.GLYPH_DP * density;
            float gap = FoldTabs.LABEL_GAP_DP * density;
            boolean marked = PaneMarkLook.draws(tab.state);
            float labelWidth = label == null ? 0f : text.measureText(label);
            float content = glyph + (label == null ? 0f : gap + labelWidth)
                + (marked ? PaneMarkLook.tabRoomPx(density) : 0f);
            float left = Math.max(cell.left + FoldTabs.PAD_DP * density, cell.centerX() - content / 2f);
            mGlyph.set(left, cell.centerY() - glyph / 2f, left + glyph, cell.centerY() + glyph / 2f);
            mTools.drawIcon(canvas, mKindIcons.get(tab.kind), mGlyph, glyph, ink);
            float labelEnd = left + glyph;
            if (label != null) {
                text.setColor(ink);
                text.getFontMetrics(mMetrics);
                canvas.drawText(label, left + glyph + gap,
                    cell.centerY() - (mMetrics.ascent + mMetrics.descent) / 2f, text);
                labelEnd += gap + labelWidth;
            }
            if (marked) {
                PaneMarkLook.tabBadge(labelEnd, cell.height(), density, mBadge);
                mMarkPainter.draw(canvas, tab.state, mBadge[0], cell.top + mBadge[1], mBadge[2],
                    cell.top + mBadge[3], density);
            }
        }
        drawMore(canvas, text, moreBefore, hiddenBefore);
        drawMore(canvas, text, more, hidden);
    }

    /** A "+n" cell's count, centred in {@code cell}; nothing for an empty cell. */
    private void drawMore(@NonNull Canvas canvas, @NonNull Paint text, @NonNull RectF cell, int count) {
        if (cell.isEmpty()) return;
        String label = moreLabel(count);
        text.setColor(mKit.ink);
        text.getFontMetrics(mMetrics);
        canvas.drawText(label, cell.centerX() - text.measureText(label) / 2f,
            cell.centerY() - (mMetrics.ascent + mMetrics.descent) / 2f, text);
    }

    @NonNull private final Paint mLit = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final RectF mLitRect = new RectF();

    /** The focused pane's capsule: a wash and a rim of the bar's ink over its glass, {@code by} of them. */
    private void drawLit(@NonNull Canvas canvas, @NonNull RectF cell, float corner, float density, float by) {
        int ink = mKit.ink;
        mLit.setStyle(Paint.Style.FILL);
        mLit.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(ink, Math.round(by * FoldTabs.LIT_FILL)));
        canvas.drawRoundRect(cell, corner, corner, mLit);
        float stroke = FoldTabs.LIT_RIM_DP * density;
        mLit.setStyle(Paint.Style.STROKE);
        mLit.setStrokeWidth(stroke);
        mLit.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(ink, Math.round(by * FoldTabs.LIT_RIM)));
        mLitRect.set(cell);
        mLitRect.inset(stroke / 2f, stroke / 2f);
        float inner = Math.max(0f, corner - stroke / 2f);
        canvas.drawRoundRect(mLitRect, inner, inner, mLit);
    }

    /**
     * An attention tab's liquid glass over its capsule: the rest look, plus the arrival while one
     * runs (it asks the bar to redraw only this tab's region, and stops when it ends).
     */
    private void drawAttention(@NonNull Canvas canvas, @NonNull ControlBarFront.FoldTab tab, @NonNull RectF cell,
                               float corner, float density) {
        if (tab.state != WindowStateMark.ATTENTION) return;
        Long began = mArrivedAt.get(tab.paneId);
        long elapsed = began == null ? -1L : android.os.SystemClock.uptimeMillis() - began;
        boolean running = AttentionGlass.running(elapsed, mArrivalMs);
        float t = running ? AttentionGlass.progress(elapsed, mArrivalMs) : 1f;
        mGlass.drawRest(canvas, cell, corner, density, AttentionGlass.restIn(t));
        if (!running) {
            if (began != null) mArrivedAt.remove(tab.paneId);
            return;
        }
        float originX = cell.right - PaneMarkLook.tabRoomPx(density) / 2f;
        mGlass.drawArrival(canvas, cell, corner, density, t, originX);
        float grow = AttentionGlass.HALO_DP * density;
        mHost.postInvalidateOnAnimation((int) (cell.left - grow), (int) (cell.top - grow),
            (int) Math.ceil(cell.right + grow), (int) Math.ceil(cell.bottom + grow));
    }

    /** What tab {@code index} is spoken as: its label whole, and its pane's state. */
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
