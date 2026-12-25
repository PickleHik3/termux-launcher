package com.termux.app.activities;

import android.text.TextPaint;
import android.util.TypedValue;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.Toolbar;

import com.termux.R;

/**
 * Settings' heading at the size its page's name fits the bar in: its own size, or as much smaller as
 * a long name needs. A name too long for {@link #LEAST_SP} ends in dots.
 */
final class ToolbarTitleFit {

    private static final float LEAST_SP = 18f;
    /** The way back and the search button, each a touch target wide, and the air beside the name, dp. */
    private static final float BUTTONS_DP = 60f + 48f + 8f;

    private ToolbarTitleFit() {}

    /** Sizes the title {@code toolbar} shows now; before its first layout for the screen's width. */
    static void apply(@NonNull Toolbar toolbar) {
        TextView title = titleView(toolbar);
        if (title == null || title.getText() == null) return;
        android.util.DisplayMetrics metrics = toolbar.getResources().getDisplayMetrics();
        int width = toolbar.getWidth() > 0 ? toolbar.getWidth() : metrics.widthPixels;
        float room = width - toolbar.getPaddingLeft() - toolbar.getPaddingRight() - BUTTONS_DP * metrics.density;
        float full = toolbar.getResources().getDimension(R.dimen.settings_heading_text);
        TextPaint paint = new TextPaint(title.getPaint());
        paint.setTextSize(full);
        float wants = paint.measureText(title.getText().toString());
        float least = Math.min(full, TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, LEAST_SP, metrics));
        float size = wants <= room || wants <= 0f ? full : Math.max(least, full * room / wants);
        if (Math.abs(title.getTextSize() - size) > 0.5f) title.setTextSize(TypedValue.COMPLEX_UNIT_PX, size);
    }

    /** The toolbar's own title view, which it makes with its first title; Settings sets no subtitle. */
    @Nullable
    private static TextView titleView(@NonNull Toolbar toolbar) {
        for (int i = 0; i < toolbar.getChildCount(); i++) {
            View child = toolbar.getChildAt(i);
            if (child instanceof TextView) return (TextView) child;
        }
        return null;
    }
}
