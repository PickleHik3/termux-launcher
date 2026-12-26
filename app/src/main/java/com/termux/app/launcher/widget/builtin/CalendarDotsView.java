package com.termux.app.launcher.widget.builtin;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.View;

import androidx.annotation.NonNull;

import com.termux.app.launcher.widget.builtin.CalendarDays.Day;
import com.termux.app.launcher.widget.builtin.CalendarDays.Tone;

import java.util.List;

/**
 * The month as one dot a day: small and faint once it is over, bigger on a day with events, and
 * today a disc with its number. Nothing is allocated while drawing.
 */
final class CalendarDotsView extends View {
    /** Today's figures, in shares of its disc's radius. */
    private static final float FIGURES = 0.86f;
    private static final float PROBE_PX = 100f;

    private final CalendarLayoutPlanner.Dots dots;
    private final List<Day> days;
    @NonNull private CalendarInk ink;
    private final float density;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint number = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect bounds = new Rect();

    CalendarDotsView(@NonNull Context context, @NonNull BuiltinWidgetStyle style,
                     @NonNull CalendarInk ink, @NonNull CalendarLayoutPlanner.Dots dots,
                     @NonNull List<Day> days) {
        super(context);
        this.ink = ink;
        this.dots = dots;
        this.days = days;
        density = context.getResources().getDisplayMetrics().density;
        number.setTypeface(style.monoNumerals() ? style.monoMedium
            : CalendarTypefaces.of(context, CalendarTypefaces.Face.ROUNDED));
        number.setTextSize(PROBE_PX);
        number.getTextBounds("0", 0, 1, bounds);
        number.setTextSize(PROBE_PX * dots.today * FIGURES * density / Math.max(1, bounds.height()));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** The same month in the colours its ground now asks for. */
    void dress(@NonNull CalendarInk next) {
        ink = next;
        invalidate();
    }

    @Override protected void onDraw(@NonNull Canvas canvas) {
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        for (int i = 0; i < days.size(); i++) {
            Day day = days.get(i);
            if (day == null) continue;
            float x = dots.x(i) * density, y = dots.y(i) * density;
            if (rtl) x = getWidth() - x;
            boolean today = day.tone == Tone.TODAY, past = day.tone == Tone.PAST;
            fill.setColor(today ? ink.fill : past ? ink.past
                : day.tone == Tone.WEEKEND ? ink.soft : ink.strong);
            float radius = today ? dots.today : past ? dots.past
                : day.marks.length > 0 ? dots.busy : dots.free;
            canvas.drawCircle(x, y, radius * density, fill);
            if (!today) continue;
            number.setColor(ink.onFill);
            number.getTextBounds(day.number, 0, day.number.length(), bounds);
            canvas.drawText(day.number, x - (bounds.left + bounds.right) / 2f,
                y - (bounds.top + bounds.bottom) / 2f, number);
        }
    }
}
