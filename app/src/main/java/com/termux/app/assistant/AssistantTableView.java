package com.termux.app.assistant;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;

/**
 * A table of an answer, from one side of its bubble to the other: lines between the rows and beside the first column, which
 * is in medium as the head is. Its
 * columns share the bubble's width while the longest word of each has room, and it scrolls sideways when they don't.
 */
final class AssistantTableView extends HorizontalScrollView {

    private static final int SIDE_DP = 14, BETWEEN_DP = 12, OVER_DP = 8;
    /** The widest a column gets when they do not all fit. */
    private static final int WIDEST_DP = 140;

    private final Grid grid;
    private List<List<String>> shown = new ArrayList<>();
    private int shownColor;

    AssistantTableView(@NonNull Context context) {
        super(context);
        setHorizontalScrollBarEnabled(false);
        setHorizontalFadingEdgeEnabled(true);
        setFadingEdgeLength(AssistantUi.dp(context, 28));
        setOverScrollMode(OVER_SCROLL_NEVER);
        grid = new Grid(context);
        addView(grid, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /**
     * Shows {@code rows}, the head first; the cells that stand are kept, as rows come one by one.
     *
     * @param starts nothing comes over it, so no line parts it from that
     * @param ends   nor under it
     */
    void show(@NonNull List<List<String>> rows, boolean starts, boolean ends, int ink, int line, @NonNull AssistantMarkdown.Style style) {
        grid.starts = starts;
        grid.ends = ends;
        int columns = rows.isEmpty() ? 0 : rows.get(0).size();
        grid.lines.setColor(line);
        if (ink != shownColor || columns != grid.columns) {
            grid.removeAllViews();
            shown = new ArrayList<>();
        }
        shownColor = ink;
        grid.columns = columns;
        int at = 0;
        for (int r = 0; r < rows.size(); r++) {
            for (int c = 0; c < columns; c++, at++) {
                String words = rows.get(r).get(c);
                TextView cell = (TextView) grid.getChildAt(at);
                if (cell == null) {
                    cell = AssistantUi.text(getContext());
                    if (r == 0 || c == 0) AssistantUi.labelSmall(cell, ink);
                    else AssistantUi.bodySmall(cell, ink);
                    cell.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
                    grid.addView(cell);
                } else if (r < shown.size() && TextUtils.equals(shown.get(r).get(c), words)) {
                    continue;
                }
                cell.setText(AssistantMarkdown.inline(words, style));
            }
        }
        while (grid.getChildCount() > at) grid.removeViewAt(grid.getChildCount() - 1);
        shown = new ArrayList<>(rows);
        grid.invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int room = MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED ? 0 : MeasureSpec.getSize(widthMeasureSpec);
        if (room != grid.room) {
            grid.room = room;
            grid.requestLayout();
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }

    private static final class Grid extends ViewGroup {
        final Paint lines = new Paint();
        int columns, room;
        boolean starts, ends;
        /** Of each column, of each row, and how far down each row's words stand: one of code alone is lower than one of words. */
        private int[] widths = new int[0], heights = new int[0], baselines = new int[0];

        Grid(@NonNull Context context) {
            super(context);
            setWillNotDraw(false);
            lines.setStrokeWidth(Math.max(1f, AssistantUi.dp(context, 1)));
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int side = AssistantUi.dp(this, SIDE_DP), between = AssistantUi.dp(this, BETWEEN_DP), over = AssistantUi.dp(this, OVER_DP);
            int count = getChildCount(), rows = columns == 0 ? 0 : count / columns;
            int[] whole = new int[columns], least = new int[columns];
            for (int i = 0; i < count; i++) {
                TextView cell = (TextView) getChildAt(i);
                int c = i % columns, around = (c == 0 ? side : between) + (c == columns - 1 ? side : between);
                cell.setPaddingRelative(c == 0 ? side : between, over, c == columns - 1 ? side : between, over);
                CharSequence words = cell.getText();
                whole[c] = Math.max(whole[c], around + (int) Math.ceil(android.text.Layout.getDesiredWidth(words, cell.getPaint())));
                int from = 0;
                for (int j = 0; j <= words.length(); j++) {
                    if (j < words.length() && !Character.isWhitespace(words.charAt(j))) continue;
                    if (j > from) least[c] = Math.max(least[c], around + (int) Math.ceil(
                        android.text.Layout.getDesiredWidth(words, from, j, cell.getPaint())));
                    from = j + 1;
                }
            }
            widths = share(whole, least, room, AssistantUi.dp(this, WIDEST_DP));
            heights = new int[rows];
            baselines = new int[rows];
            int width = 0, height = 0;
            for (int w : widths) width += w;
            for (int r = 0; r < rows; r++) {
                for (int c = 0; c < columns; c++) {
                    View cell = getChildAt(r * columns + c);
                    cell.measure(MeasureSpec.makeMeasureSpec(widths[c], MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                    baselines[r] = Math.max(baselines[r], cell.getBaseline());
                }
                for (int c = 0; c < columns; c++) {
                    View cell = getChildAt(r * columns + c);
                    heights[r] = Math.max(heights[r], baselines[r] - cell.getBaseline() + cell.getMeasuredHeight());
                }
                height += heights[r];
            }
            setMeasuredDimension(width, height);
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            int y = 0;
            for (int row = 0; row < heights.length; row++) {
                int x = rtl ? getWidth() : 0;
                for (int c = 0; c < columns; c++) {
                    if (rtl) x -= widths[c];
                    View cell = getChildAt(row * columns + c);
                    cell.layout(x, y + baselines[row] - cell.getBaseline(), x + widths[c], y + heights[row]);
                    if (!rtl) x += widths[c];
                }
                y += heights[row];
            }
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            int y = 0;
            // Half of a line at the very edge would be cut away.
            float half = lines.getStrokeWidth() / 2f;
            if (!starts) canvas.drawLine(0, half, getWidth(), half, lines);
            for (int row = 0; row < heights.length; row++) {
                y += heights[row];
                if (row + 1 < heights.length) canvas.drawLine(0, y, getWidth(), y, lines);
                else if (!ends) canvas.drawLine(0, y - half, getWidth(), y - half, lines);
            }
            if (columns < 2) return;
            float beside = getLayoutDirection() == LAYOUT_DIRECTION_RTL ? getWidth() - widths[0] : widths[0];
            canvas.drawLine(beside, 0, beside, getHeight(), lines);
        }
    }

    /**
     * How wide each column is: as wide as its words when all fit, what is left over going to the last; else {@code room}
     * shared by how much each still wants over its longest word; else each its words up to {@code widest}, and it scrolls.
     */
    @NonNull
    static int[] share(@NonNull int[] whole, @NonNull int[] least, int room, int widest) {
        int columns = whole.length, all = 0, narrow = 0;
        int[] widths = whole.clone();
        for (int c = 0; c < columns; c++) {
            all += whole[c];
            narrow += least[c];
        }
        if (columns == 0) return widths;
        if (all <= room) {
            widths[columns - 1] += room - all;
            return widths;
        }
        // Three columns of one word a line each fit too, and read worse than a table that scrolls.
        if (narrow <= room && (columns < 3 || all <= room * 3 / 2)) {
            int left = room - narrow, want = Math.max(1, all - narrow), given = 0;
            for (int c = 0; c < columns; c++) {
                widths[c] = least[c] + (int) ((long) left * (whole[c] - least[c]) / want);
                given += widths[c];
            }
            widths[columns - 1] += room - given;
            return widths;
        }
        for (int c = 0; c < columns; c++) widths[c] = Math.max(least[c], Math.min(whole[c], widest));
        int now = 0;
        for (int w : widths) now += w;
        if (now < room) widths[columns - 1] += room - now;
        return widths;
    }
}
