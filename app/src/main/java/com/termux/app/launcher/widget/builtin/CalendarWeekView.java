package com.termux.app.launcher.widget.builtin;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.View;

import androidx.annotation.NonNull;

import com.termux.app.launcher.widget.builtin.CalendarDays.Day;
import com.termux.app.launcher.widget.builtin.CalendarDays.Tone;
import com.termux.app.launcher.widget.builtin.WidgetLayoutPlan.Box;

import java.util.List;

/**
 * This week as seven pills, today's filled: a day's name over its number over a mark for each of
 * its first events. Nothing is allocated while drawing.
 */
final class CalendarWeekView extends View {
    private static final float MARK_PITCH_DP = 6f;
    private static final float PROBE_PX = 100f;

    private final CalendarLayoutPlanner.Week week;
    private final List<Day> days;
    private final String[] names;
    /** The widget's live corner: a pill is as round as it allows, as it moves. */
    private final BuiltinWidgetCorner corner;
    private final float density;
    @NonNull private CalendarInk ink;
    @NonNull private final int[][] marks;
    private final Paint name = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint number = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint.FontMetrics metrics = new Paint.FontMetrics();
    private final Rect bounds = new Rect();
    private final RectF rect = new RectF();

    CalendarWeekView(@NonNull Context context, @NonNull BuiltinWidgetStyle style,
                     @NonNull CalendarInk ink, @NonNull BuiltinWidgetCorner corner,
                     @NonNull CalendarLayoutPlanner.Week week, @NonNull List<Day> days,
                     @NonNull String[] names, float fontScale) {
        super(context);
        this.ink = ink;
        this.corner = corner;
        this.week = week;
        this.days = days;
        this.names = names;
        density = context.getResources().getDisplayMetrics().density;
        marks = new int[days.size()][];
        name.setTextAlign(Paint.Align.CENTER);
        name.setTypeface(style.sansMedium);
        name.setTextSize(WidgetTokens.sizeDp(week.nameRole, fontScale) * density);
        number.setTypeface(style.monoNumerals() ? style.monoMedium
            : CalendarTypefaces.of(context, CalendarTypefaces.Face.ROUNDED));
        number.setTextSize(PROBE_PX);
        number.getTextBounds("0", 0, 1, bounds);
        number.setTextSize(PROBE_PX * week.numbers.get(0).height * density
            / Math.max(1, bounds.height()));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        dress(ink);
    }

    /** The same week in the colours its ground now asks for. */
    void dress(@NonNull CalendarInk next) {
        ink = next;
        for (int i = 0; i < marks.length; i++) {
            Day day = days.get(i);
            marks[i] = new int[day.marks.length];
            for (int m = 0; m < marks[i].length; m++) {
                marks[i][m] = day.tone == Tone.TODAY ? ink.onFill
                    : day.tone == Tone.PAST ? ink.past : ink.mark(day.marks[m]);
            }
        }
        invalidate();
    }

    @Override protected void onDraw(@NonNull Canvas canvas) {
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        float width = getWidth();
        for (int i = 0; i < days.size(); i++) {
            Day day = days.get(i);
            boolean today = day.tone == Tone.TODAY, past = day.tone == Tone.PAST;
            if (today) {
                place(week.pills.get(i), rtl, width);
                float radius = Math.min(corner.radiusPx(), rect.width() / 2f);
                fill.setColor(ink.fill);
                canvas.drawRoundRect(rect, radius, radius, fill);
            }
            place(week.names.get(i), rtl, width);
            name.setColor(today ? ink.onFill : past ? ink.past : ink.soft);
            name.getFontMetrics(metrics);
            canvas.drawText(names[i], rect.centerX(), rect.centerY()
                - (metrics.ascent + metrics.descent) / 2f, name);
            place(week.numbers.get(i), rtl, width);
            number.setColor(today ? ink.onFill : past ? ink.past : ink.strong);
            number.getTextBounds(day.number, 0, day.number.length(), bounds);
            canvas.drawText(day.number, rect.centerX() - (bounds.left + bounds.right) / 2f,
                rect.centerY() - (bounds.top + bounds.bottom) / 2f, number);
            place(week.marks.get(i), rtl, width);
            float x = rect.centerX() - (marks[i].length - 1) / 2f * MARK_PITCH_DP * density;
            for (int colour : marks[i]) {
                fill.setColor(colour);
                canvas.drawCircle(x, rect.centerY(), rect.width() / 2f, fill);
                x += MARK_PITCH_DP * density;
            }
        }
    }

    private void place(@NonNull Box box, boolean rtl, float width) {
        CalendarWidgetSupport.place(rect, box, density, rtl, width);
    }
}
