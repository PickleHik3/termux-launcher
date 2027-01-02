package com.termux.app.assistant;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import com.termux.R;
import com.termux.app.assistant.cursor.CursorView;
import com.termux.app.controlbar.DockAssistant;

/**
 * A chat before its first question: the Assistant's cursor, large, what it asks, and what the phone may offer. It stands a
 * little over the middle of the room it has ({@link #place}), gives up the cursor where there is no room for both, and
 * scrolls where not even the words fit.
 */
final class AssistantEmptyPage extends ScrollView {
    private static final float CURSOR_DP = 112f, ASKS_DP = 64f, TRIES_DP = 90f, GLOW_DP = 46f, SIDE_DP = 16f;
    /** From the cursor to the words, less the room its glow keeps. */
    private static final float UNDER_DP = 38f - GLOW_DP;
    /** How much of the free room is over it. */
    static final float OVER = .38f;

    private final LinearLayout column;
    private final Glow mark;
    private CursorView cursor;
    private float cursorDp;
    private final TextView heading, subline;
    private final FrameLayout offer;
    private AssistantUi.Palette palette;
    @NonNull private String offerTitle = "", offerSince = "";
    @NonNull private Runnable taken = () -> { };

    AssistantEmptyPage(@NonNull Context context, @NonNull AssistantUi.Palette palette) {
        super(context);
        this.palette = palette;
        setOverScrollMode(OVER_SCROLL_NEVER);
        setVerticalScrollBarEnabled(false);
        // Cut off, it fades there as the thread does.
        setVerticalFadingEdgeEnabled(true);
        setFadingEdgeLength(AssistantUi.dp(context, 32));
        column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.CENTER_HORIZONTAL);
        addView(column, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        mark = new Glow(context);
        int side = AssistantUi.dp(context, SIDE_DP);
        column.addView(mark);
        size(CURSOR_DP);
        heading = AssistantUi.text(context);
        heading.setText(R.string.assistant_empty_heading);
        heading.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hp.setMargins(side, AssistantUi.dp(context, UNDER_DP), side, 0);
        column.addView(heading, hp);
        subline = AssistantUi.text(context);
        subline.setText(R.string.assistant_idle_subline);
        subline.setGravity(Gravity.CENTER_HORIZONTAL);
        subline.setVisibility(GONE);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.setMargins(side, AssistantUi.dp(context, 10), side, 0);
        column.addView(subline, sp);
        offer = new FrameLayout(context);
        offer.setVisibility(GONE);
        LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        op.setMargins(side, AssistantUi.dp(context, 24), side, 0);
        column.addView(offer, op);
        applyPalette(palette);
    }

    void applyPalette(@NonNull AssistantUi.Palette p) {
        palette = p;
        cursor.show(DockAssistant.State.REST, p.primary);
        mark.setColour(AssistantGlass.isDark(p) ? p.primary : 0);
        AssistantUi.serif(heading, 31f, 38f, p.onSurface);
        heading.setLetterSpacing(-.01f);
        AssistantUi.type(subline, 15f, 22f, false, p.onSurfaceVariant);
        fillOffer();
    }

    private void size(float dp) {
        if (cursorDp == dp) return;
        cursorDp = dp;
        mark.removeAllViews();
        cursor = new CursorView(getContext(), dp);
        cursor.show(DockAssistant.State.REST, palette.primary);
        mark.addView(cursor, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        int all = AssistantUi.dp(getContext(), dp + 2 * GLOW_DP);
        mark.setLayoutParams(new LinearLayout.LayoutParams(all, all));
    }

    /** It asks who is to answer, before there is anyone to ask; {@code small}: something stands under it that needs the room. */
    void setAsksWho(boolean asks, boolean small) {
        size(asks ? ASKS_DP : small ? TRIES_DP : CURSOR_DP);
        AssistantUi.setText(heading, getContext().getString(asks ? R.string.assistant_first_who : R.string.assistant_empty_heading));
    }

    /** Whether the chosen model runs on the phone. */
    void setOnDevice(boolean is) {
        AssistantUi.setVisible(subline, is);
    }

    @androidx.annotation.VisibleForTesting
    boolean saysOnDevice() {
        return subline.getVisibility() == VISIBLE;
    }

    /** The offer to sum up the new notifications: how many and since when, both empty for none; {@code taken}: it was tapped. */
    void setOffer(@NonNull String title, @NonNull String since, @NonNull Runnable taken) {
        this.taken = taken;
        if (title.equals(offerTitle) && since.equals(offerSince)) return;
        offerTitle = title;
        offerSince = since;
        fillOffer();
    }

    private void fillOffer() {
        Context context = getContext();
        offer.removeAllViews();
        AssistantUi.setVisible(offer, !offerTitle.isEmpty());
        if (offerTitle.isEmpty()) return;
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(AssistantUi.dp(context, 48));
        row.setPaddingRelative(AssistantUi.dp(context, 18), AssistantUi.dp(context, 6), AssistantUi.dp(context, 18), AssistantUi.dp(context, 6));
        android.widget.ImageView bell = new android.widget.ImageView(context);
        bell.setImageResource(R.drawable.ic_ms_notifications);
        bell.setColorFilter(palette.onSurfaceVariant);
        bell.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(AssistantUi.dp(context, 20), AssistantUi.dp(context, 20));
        bp.setMarginEnd(AssistantUi.dp(context, 12));
        row.addView(bell, bp);
        LinearLayout words = new LinearLayout(context);
        words.setOrientation(LinearLayout.VERTICAL);
        words.addView(line(offerTitle, false));
        if (!offerSince.isEmpty()) words.addView(line(offerSince, true));
        row.addView(words, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView does = AssistantUi.text(context);
        AssistantUi.labelSmall(does, palette.primary);
        does.setSingleLine(true);
        does.setText(R.string.assistant_missed_offer);
        LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dp.setMarginStart(AssistantUi.dp(context, 16));
        row.addView(does, dp);
        android.graphics.drawable.Drawable ground = AssistantUi.fill(palette.bubble, AssistantUi.dp(context, 24));
        row.setBackground(new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] {ground, AssistantUi.lineRipple(context, 24)}));
        row.setOnClickListener(v -> taken.run());
        offer.addView(row, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    @NonNull
    private TextView line(@NonNull String words, boolean small) {
        TextView v = AssistantUi.text(getContext());
        if (small) AssistantUi.type(v, 13f, 18f, false, palette.onSurfaceVariant);
        else AssistantUi.bodySmall(v, palette.onSurface);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        v.setText(words);
        return v;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        showMark(true);
        super.onMeasure(widthSpec, heightSpec);
        if (MeasureSpec.getMode(heightSpec) == MeasureSpec.UNSPECIFIED || column.getMeasuredHeight() <= MeasureSpec.getSize(heightSpec)) return;
        showMark(false);
        super.onMeasure(widthSpec, heightSpec);
    }

    /** Without it the words have no glow to stand in, and would be cut at the top. */
    private void showMark(boolean shows) {
        AssistantUi.setVisible(mark, shows);
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) heading.getLayoutParams();
        int top = shows ? AssistantUi.dp(getContext(), UNDER_DP) : 0;
        if (lp.topMargin == top) return;
        lp.topMargin = top;
        heading.setLayoutParams(lp);
    }

    /** Where its top stands in a room {@code roomPx} high. */
    int place(int roomPx) {
        return Math.round(Math.max(0, roomPx - getMeasuredHeight()) * OVER);
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        // On its side over the keyboard not even the heading fits: nothing then, rather than half of it.
        if (getHeight() >= heading.getHeight()) super.dispatchDraw(canvas);
    }

    /** The light round the cursor, on a dark page. */
    private static final class Glow extends FrameLayout {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        private int colour;

        Glow(@NonNull Context context) {
            super(context);
            setWillNotDraw(false);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        }

        void setColour(int colour) {
            if (this.colour == colour) return;
            this.colour = colour;
            shade();
            invalidate();
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            shade();
        }

        private void shade() {
            if (colour == 0 || getWidth() == 0) return;
            int[] stops = new int[5];
            int[] alphas = {74, 56, 27, 8, 0};
            for (int i = 0; i < stops.length; i++) stops[i] = ColorUtils.setAlphaComponent(colour, alphas[i]);
            paint.setShader(new RadialGradient(0f, 0f, getWidth() / 2f, stops, new float[] {0f, .28f, .55f, .8f, 1f}, Shader.TileMode.CLAMP));
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            if (colour == 0) return;
            // As tall and narrow as what it is the light of.
            canvas.save();
            canvas.translate(getWidth() / 2f, getHeight() / 2f);
            canvas.scale(.66f, 1f);
            canvas.drawCircle(0f, 0f, getWidth() / 2f, paint);
            canvas.restore();
        }
    }
}
