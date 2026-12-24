package com.termux.app.launcher.widget.builtin;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.widget.builtin.CalendarDays.Day;
import com.termux.app.launcher.widget.builtin.CalendarDays.Tone;
import com.termux.app.launcher.widget.builtin.WidgetLayoutPlan.Box;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Weeks of numbered days, for the month, the almanac and the five weeks: the plan's
 * {@link CalendarLayoutPlanner.Grid} with today on a shape of its own, a day that is over in the
 * faint ink, and marks under a day with events. The geometry is the planner's, so what is tested
 * is what draws. Nothing is allocated while drawing.
 */
final class CalendarGridView extends View {
    /** What today stands on. */
    enum TodayShape { FLOWER, DISC, CELL }

    /** From one mark's middle to the next one's. */
    private static final float MARK_PITCH_DP = 6f;
    /** Today's marks keep this much of its shape under them. */
    private static final float MARK_INSET_DP = 1.5f;
    private static final float TURN_LINE_DP = 1f;
    /** The widest two-digit date in most fonts; today's shape is sized to hold it. */
    private static final String SIZING_SAMPLE = "28";
    private static final int PETALS = 8;
    /** How deep the flower's petals are cut, in shares of its radius. */
    private static final float PETAL_DEPTH = 0.06f;
    /** The flower at radius 1 around 0,0. */
    private static final Path FLOWER = flower();

    private final BuiltinWidgetStyle style;
    /** The widget's live corner: today's cell is cut at half of it, as it moves. */
    private final BuiltinWidgetCorner corner;
    private final float density;
    @NonNull private CalendarInk ink;
    private final Paint letterPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dayPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint.FontMetrics metrics = new Paint.FontMetrics();
    private final RectF rect = new RectF();
    /** Start-aligned twin of {@link #dayPaint}, to read the numbers' ink bounds from. */
    private final Paint inkPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect inkBounds = new Rect();
    /** A two-digit number's ink, so today's shape is one size on every day of the month. */
    private final Rect sizing = new Rect();
    private final float[] disc = new float[3];
    private float shapeBottom;
    private final Path turnLine = new Path();
    private Typeface dayFace = Typeface.DEFAULT;
    private Typeface todayFace = Typeface.DEFAULT;

    @Nullable private CalendarLayoutPlanner.Grid grid;
    @NonNull private List<Day> days = Collections.emptyList();
    @NonNull private TodayShape shape = TodayShape.DISC;
    /** One mark a day in the accent, on the days to come, instead of the calendars' colours. */
    private boolean plainMarks;
    @NonNull private String[] names = new String[0];
    /** The column whose name stands in the accent, or -1. */
    private int todayColumn = -1;
    /** The cells where a new month starts, and what they are called. */
    @NonNull private Map<Integer, String> turns = Collections.emptyMap();
    /** Per cell, its marks as they show on this ground. */
    @NonNull private int[][] marks = new int[0][];

    CalendarGridView(@NonNull Context context, @NonNull BuiltinWidgetStyle style,
                     @NonNull CalendarInk ink, @NonNull BuiltinWidgetCorner corner) {
        super(context);
        this.style = style;
        this.ink = ink;
        this.corner = corner;
        density = context.getResources().getDisplayMetrics().density;
        letterPaint.setTextAlign(Paint.Align.CENTER);
        dayPaint.setTextAlign(Paint.Align.CENTER);
        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeWidth(TURN_LINE_DP * density);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** Shows {@code days} laid out by {@code grid}; {@code names} are the column names it asks for. */
    void set(@NonNull CalendarLayoutPlanner.Grid grid, @NonNull List<Day> days,
             @NonNull TodayShape shape, boolean plainMarks, @NonNull String[] names) {
        this.grid = grid;
        this.days = days;
        this.shape = shape;
        this.plainMarks = plainMarks;
        this.names = names;
        CalendarWidgetSupport.dressNumerals(dayPaint, style, CalendarLayoutPlanner.DAY_ROLE,
            grid.digitSizeDp * density);
        dayFace = dayPaint.getTypeface();
        todayFace = style.monoNumerals() ? dayFace : style.sansBold;
        inkPaint.setTypeface(todayFace);
        inkPaint.setFontFeatureSettings(dayPaint.getFontFeatureSettings());
        inkPaint.setTextSize(dayPaint.getTextSize());
        letterPaint.setTypeface(style.sansMedium);
        letterPaint.setTextSize(grid.letterSizeDp * density);
        resolveMarks();
        invalidate();
    }

    /** Names today's column in the accent, and draws a line where the month turns. */
    void setWeeks(int todayColumn, @NonNull Map<Integer, String> turns) {
        this.todayColumn = todayColumn;
        this.turns = turns;
        invalidate();
    }

    /** The same days in the colours their ground now asks for. */
    void dress(@NonNull CalendarInk next) {
        ink = next;
        resolveMarks();
        invalidate();
    }

    private void resolveMarks() {
        marks = new int[days.size()][];
        for (int i = 0; i < marks.length; i++) {
            Day day = days.get(i);
            if (day == null) continue;
            if (plainMarks) {
                marks[i] = day.marks.length == 0 || day.tone == Tone.PAST ? null
                    : new int[] {ink.accent};
                continue;
            }
            marks[i] = new int[day.marks.length];
            for (int m = 0; m < day.marks.length; m++) {
                marks[i][m] = day.tone == Tone.PAST ? ink.past : ink.mark(day.marks[m]);
            }
        }
    }

    @Override protected void onDraw(@NonNull Canvas canvas) {
        CalendarLayoutPlanner.Grid grid = this.grid;
        if (grid == null) return;
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        float width = getWidth();
        for (int col = 0; col < grid.letters.size() && col < names.length; col++) {
            letterPaint.setColor(col == todayColumn ? ink.accentText : ink.soft);
            drawText(canvas, names[col], grid.letters.get(col), letterPaint, rtl, width);
        }
        for (int i = 0; i < grid.cells.size(); i++) {
            int cell = grid.firstRow * 7 + i;
            Day day = cell < days.size() ? days.get(cell) : null;
            if (day == null) continue;
            boolean today = day.tone == Tone.TODAY;
            dayPaint.setTypeface(today ? todayFace : dayFace);
            if (today) drawToday(canvas, grid, i, day.number, rtl, width);
            dayPaint.setColor(colour(day.tone));
            String label = day.number;
            String opens = turns.get(cell);
            if (opens != null) {
                drawTurn(canvas, grid, i, rtl, width);
                if (dayPaint.measureText(opens) <= grid.cells.get(i).width * density) label = opens;
            }
            drawText(canvas, label, grid.digits.get(i), dayPaint, rtl, width);
            int[] shown = grid.marks.isEmpty() ? null : marks[cell];
            if (shown != null && shown.length > 0) {
                drawMarks(canvas, grid.marks.get(i), shown, today, rtl, width);
            }
        }
    }

    @ColorInt private int colour(@NonNull Tone tone) {
        switch (tone) {
            case TODAY: return ink.onFill;
            case PAST: return ink.past;
            case WEEKEND: return ink.soft;
            case COMING:
            default: return ink.strong;
        }
    }

    /** Draws today's shape, and leaves its foot in {@link #shapeBottom}. */
    private void drawToday(@NonNull Canvas canvas, @NonNull CalendarLayoutPlanner.Grid grid,
                           int index, @NonNull String number, boolean rtl, float width) {
        fillPaint.setColor(ink.fill);
        fitDisc(grid, index, number, rtl, width);
        shapeBottom = disc[1] + disc[2];
        if (shape == TodayShape.CELL) {
            Box cell = grid.cells.get(index);
            float reach = Math.min((grid.pitch - CalendarLayoutPlanner.CELL_GAP_DP - cell.height) / 2f,
                WidgetTokens.GAP_TIGHT_DP);
            set(rect, cell, rtl, width);
            rect.inset(CalendarLayoutPlanner.CELL_GAP_DP * density / 2f, -Math.max(0f, reach) * density);
            float radius = Math.min(corner.radiusPx() / 2f, rect.height() / 2f);
            canvas.drawRoundRect(rect, radius, radius, fillPaint);
            shapeBottom = rect.bottom;
            return;
        }
        if (shape == TodayShape.DISC) {
            canvas.drawCircle(disc[0], disc[1], disc[2], fillPaint);
            return;
        }
        canvas.save();
        canvas.translate(disc[0], disc[1]);
        // The petals' cuts fall inside the circle, so the flower is drawn that much wider.
        canvas.scale(disc[2] * (1f + PETAL_DEPTH), disc[2] * (1f + PETAL_DEPTH));
        canvas.drawPath(FLOWER, fillPaint);
        canvas.restore();
    }

    private void drawMarks(@NonNull Canvas canvas, @NonNull Box box, @NonNull int[] colours,
                           boolean today, boolean rtl, float width) {
        set(rect, box, rtl, width);
        float cy = rect.centerY(), radius = rect.width() / 2f;
        if (today) {
            cy = CalendarTodayDisc.markY(cy, radius, disc[1] + sizing.height() / 2f, shapeBottom,
                MARK_INSET_DP * density);
        }
        boolean on = today && cy < shapeBottom;
        float x = rect.centerX() - (colours.length - 1) / 2f * MARK_PITCH_DP * density;
        for (int colour : colours) {
            fillPaint.setColor(on ? ink.onFill : colour);
            canvas.drawCircle(x, cy, radius, fillPaint);
            x += MARK_PITCH_DP * density;
        }
    }

    /**
     * The line between two months, where the new one opens in cell {@code index}: over its first
     * days and under the old one's last, where there is a week on the other side of it.
     */
    private void drawTurn(@NonNull Canvas canvas, @NonNull CalendarLayoutPlanner.Grid grid,
                          int index, boolean rtl, float width) {
        Box cell = grid.cells.get(index);
        float half = (grid.pitch - cell.height) / 2f * density;
        set(rect, cell, rtl, width);
        float gap = CalendarLayoutPlanner.CELL_GAP_DP * density / 2f;
        float x = rtl ? rect.right + gap : rect.left - gap;
        float start = rtl ? width : 0f, end = width - start;
        float top = rect.top - half, bottom = rect.bottom + half;
        boolean divided = index % 7 != 0;
        turnLine.rewind();
        if (divided && index / 7 < grid.rows - 1) {
            turnLine.moveTo(start, bottom);
            turnLine.lineTo(x, bottom);
        } else {
            turnLine.moveTo(x, divided ? bottom : top);
        }
        if (divided) turnLine.lineTo(x, top);
        if (index >= 7) turnLine.lineTo(end, top);
        linePaint.setColor(ink.line);
        canvas.drawPath(turnLine, linePaint);
    }

    /** Fills {@link #disc} for the number in cell {@code index}: its drawn ink, clear of the rest. */
    private void fitDisc(@NonNull CalendarLayoutPlanner.Grid grid, int index,
                         @NonNull String text, boolean rtl, float width) {
        set(rect, grid.digits.get(index), rtl, width);
        inkPaint.getFontMetrics(metrics);
        float baseline = rect.top + (rect.height() - (metrics.descent - metrics.ascent)) / 2f
            - metrics.ascent;
        inkPaint.getTextBounds(text, 0, text.length(), inkBounds);
        inkPaint.getTextBounds(SIZING_SAMPLE, 0, SIZING_SAMPLE.length(), sizing);
        float advance = inkPaint.measureText(text);
        // Drawn centre-aligned on the box's centre, so the text starts half an advance back.
        float inkCx = rect.centerX() - advance / 2f + (inkBounds.left + inkBounds.right) / 2f;
        float inkCy = baseline + (inkBounds.top + inkBounds.bottom) / 2f;
        Box cell = grid.cells.get(index);
        CalendarTodayDisc.fit(inkCx, inkCy, sizing.width(), sizing.height(),
            (cell.width + CalendarLayoutPlanner.CELL_GAP_DP) * density, grid.pitch * density,
            CalendarLayoutPlanner.CELL_GAP_DP * density, disc);
    }

    /** {@code text} centred in {@code box}, the box mirrored for a right-to-left layout. */
    private void drawText(@NonNull Canvas canvas, @NonNull String text, @NonNull Box box,
                          @NonNull Paint paint, boolean rtl, float width) {
        set(rect, box, rtl, width);
        paint.getFontMetrics(metrics);
        float baseline = rect.top + (rect.height() - (metrics.descent - metrics.ascent)) / 2f
            - metrics.ascent;
        canvas.drawText(text, rect.centerX(), baseline, paint);
    }

    private void set(@NonNull RectF out, @NonNull Box box, boolean rtl, float width) {
        CalendarWidgetSupport.place(out, box, density, rtl, width);
    }

    @NonNull private static Path flower() {
        Path path = new Path();
        int steps = PETALS * 24;
        for (int i = 0; i <= steps; i++) {
            double turn = 2 * Math.PI * i / steps;
            double radius = 1 - PETAL_DEPTH + PETAL_DEPTH * Math.cos(PETALS * turn);
            float x = (float) (radius * Math.sin(turn)), y = (float) (-radius * Math.cos(turn));
            if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
        }
        path.close();
        return path;
    }
}
