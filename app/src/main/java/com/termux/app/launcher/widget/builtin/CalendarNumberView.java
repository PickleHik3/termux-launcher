package com.termux.app.launcher.widget.builtin;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.view.View;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.widget.builtin.WidgetLayoutPlan.Box;

/** Today's date, or its month's name, drawn as large as its box: a picture more than a text. */
final class CalendarNumberView extends View {
    private static final float PROBE_PX = 100f;

    private final String text;
    /** Figures fill their box to the ink; a name keeps room for its descenders. */
    private final boolean figures;
    /** Whether it stands at the box's end and foot rather than at its start and middle. */
    private final boolean atFoot;
    /** Where it goes, in dp from this view's top left; null for the whole view. */
    @Nullable private final Box box;
    private final float density;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect bounds = new Rect();
    private float x, baseline;

    CalendarNumberView(@NonNull Context context, @NonNull String text, @NonNull Typeface face,
                       boolean figures, boolean atFoot, @Nullable Box box) {
        super(context);
        this.text = text;
        this.figures = figures;
        this.atFoot = atFoot;
        this.box = box;
        density = context.getResources().getDisplayMetrics().density;
        paint.setTypeface(face);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void dress(@ColorInt int colour) {
        paint.setColor(colour);
        invalidate();
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        fit(w, h);
    }

    @Override public void onRtlPropertiesChanged(int layoutDirection) {
        super.onRtlPropertiesChanged(layoutDirection);
        fit(getWidth(), getHeight());
    }

    private void fit(int w, int h) {
        if (w <= 0 || h <= 0 || text.isEmpty()) return;
        float left = box == null ? 0f : box.left * density;
        float top = box == null ? 0f : box.top * density;
        float width = box == null ? w : box.width * density;
        float height = box == null ? h : box.height * density;
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        if (rtl) left = w - left - width;
        paint.setTextSize(PROBE_PX);
        paint.getTextBounds(text, 0, text.length(), bounds);
        Paint.FontMetrics metrics = paint.getFontMetrics();
        float tall = figures ? bounds.height() : metrics.descent - metrics.ascent;
        if (bounds.width() <= 0 || tall <= 0f) return;
        float scale = Math.min(width / bounds.width(), height / tall);
        paint.setTextSize(PROBE_PX * scale);
        paint.getTextBounds(text, 0, text.length(), bounds);
        x = atFoot != rtl ? left + width - bounds.right : left - bounds.left;
        if (atFoot) {
            baseline = top + height - bounds.bottom;
        } else if (figures) {
            baseline = top + (height - bounds.height()) / 2f - bounds.top;
        } else {
            baseline = top + height - metrics.descent * scale;
        }
        invalidate();
    }

    @Override protected void onDraw(@NonNull Canvas canvas) {
        canvas.drawText(text, x, baseline, paint);
    }
}
