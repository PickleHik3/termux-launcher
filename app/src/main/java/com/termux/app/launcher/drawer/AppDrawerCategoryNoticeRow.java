package com.termux.app.launcher.drawer;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.termux.app.chrome.ChromeShade;
import com.termux.app.chrome.GlassTokens;

/**
 * The row above the category cards: a line of text and, in a pill, what a tap does, on a card like theirs.
 *
 * <p>It takes no touches itself: they fall through to the list under it, so a drag that starts on
 * the row scrolls the list or closes the drawer as one beside it does. The category view hears the
 * tap ({@link AppDrawerCategoryView#setNotice}); a screen reader's click lands here.
 */
final class AppDrawerCategoryNoticeRow extends LinearLayout {

    private static final float MIN_HEIGHT_DP = 48f;
    private static final float TEXT_GAP_DP = 12f;
    private static final float PILL_HEIGHT_DP = 32f;
    private static final float PILL_SIDE_DP = 14f;
    private static final float PILL_GAP_DP = 8f;
    /** The pill is made of the row's ink alone, so it reads on the card in either polarity. */
    private static final int PILL_ALPHA = 0x24;

    final TextView message;
    final TextView action;
    private final GradientDrawable pill = new GradientDrawable();
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float radius;
    private int inner;

    AppDrawerCategoryNoticeRow(@NonNull Context context) {
        super(context);
        float density = getResources().getDisplayMetrics().density;
        setWillNotDraw(false);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setMinimumHeight(Math.round(MIN_HEIGHT_DP * density));
        fill.setStyle(Paint.Style.FILL);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(Math.max(1f, density));
        message = text(context, "sans-serif");
        message.setMaxLines(2);
        message.setEllipsize(TextUtils.TruncateAt.END);
        addView(message, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        action = text(context, "sans-serif-medium");
        action.setSingleLine(true);
        action.setGravity(Gravity.CENTER);
        action.setMinHeight(Math.round(PILL_HEIGHT_DP * density));
        int side = Math.round(PILL_SIDE_DP * density);
        action.setPadding(side, 0, side, 0);
        pill.setCornerRadius(PILL_HEIGHT_DP * density);
        action.setBackground(pill);
        LayoutParams trailing = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        trailing.setMarginStart(Math.round(TEXT_GAP_DP * density));
        addView(action, trailing);
    }

    @NonNull
    private static TextView text(@NonNull Context context, @NonNull String family) {
        TextView view = new TextView(context);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, AppDrawerCategoryTileView.HEADING_TEXT_SP);
        view.setTypeface(Typeface.create(family, Typeface.NORMAL));
        return view;
    }

    void bind(@NonNull CharSequence text, @Nullable CharSequence tap, int ink) {
        message.setText(text);
        message.setTextColor(ColorUtils.setAlphaComponent(ink, 0xE6));
        action.setText(tap);
        action.setTextColor(ink);
        pill.setColor(ColorUtils.setAlphaComponent(ink, PILL_ALPHA));
        action.setVisibility(tap == null ? GONE : VISIBLE);
        pad();
    }

    /** The cards' own corner and inner spacing. */
    void setCard(float radiusPx, float innerPaddingPx) {
        radius = radiusPx;
        inner = Math.round(innerPaddingPx);
        pad();
    }

    /** The pill stands as far from the row's end as from its top; a row without one ends as it starts. */
    private void pad() {
        int above = Math.round(PILL_GAP_DP * getResources().getDisplayMetrics().density);
        setPaddingRelative(inner, above, action.getVisibility() == VISIBLE ? above : inner, above);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent event) {
        return false;
    }

    @Override protected void dispatchSetPressed(boolean pressed) {
        super.dispatchSetPressed(pressed);
        invalidate();
    }

    @Override protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        // Read on each draw, as the cards do: the wallpaper's polarity moves without telling a view.
        fill.setColor(ChromeShade.fill(isPressed() ? GlassTokens.TILE_FILL_PRESSED : GlassTokens.TILE_FILL));
        stroke.setColor(ChromeShade.rim(GlassTokens.TILE_STROKE));
        float corner = Math.min(radius, getHeight() / 2f);
        canvas.drawRoundRect(0f, 0f, getWidth(), getHeight(), corner, corner, fill);
        canvas.drawRoundRect(0f, 0f, getWidth(), getHeight(), corner, corner, stroke);
    }
}
