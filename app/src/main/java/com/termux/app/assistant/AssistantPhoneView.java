package com.termux.app.assistant;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.google.android.material.button.MaterialButton;
import com.termux.R;
import com.termux.app.assistant.phone.PhoneControl;

/**
 * What stands over the apps while the Assistant uses the phone: Stop, and what it asks the user, with the page's own
 * card.
 */
final class AssistantPhoneView extends LinearLayout {

    interface Actions extends AssistantAskView.Answers {
        void stop();

        void goOn();

        void openChat();

        /** The user touched something else; {@code finger}: a finger surely did it. */
        void touchedElsewhere(boolean finger);

        void redress();
    }

    private static final int RADIUS_DP = 26, ASK_RADIUS_DP = 28, STOP_DP = 48;

    private final Actions actions;
    private final TextView says;
    private final LinearLayout head;
    private final MaterialButton other;
    private final ImageButton stop;
    private final GradientDrawable round;
    private final int quiet;
    private final AssistantAskView ask;
    private final GradientDrawable ground;
    private final Line line;

    AssistantPhoneView(@NonNull Context context, @NonNull Actions actions) {
        super(context);
        this.actions = actions;
        setOrientation(VERTICAL);
        AssistantUi.Palette p = AssistantUi.Palette.read(this);
        ground = AssistantUi.fill(p.surfaceHigh, AssistantUi.dp(context, RADIUS_DP));
        ground.setStroke(AssistantUi.dp(context, 1), p.outlineVariant);
        setBackground(ground);
        setClipToOutline(true);
        line = new Line(context);
        head = new LinearLayout(context);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPaddingRelative(AssistantUi.dp(context, 10), 0, AssistantUi.dp(context, 10), 0);
        head.setMinimumHeight(AssistantUi.dp(context, 44));
        ImageView icon = new ImageView(context);
        icon.setImageResource(R.drawable.ic_symbol_smart_toy);
        icon.setColorFilter(p.primary);
        icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        int size = AssistantUi.dp(context, 20);
        head.addView(icon, new LayoutParams(size, size));
        says = AssistantUi.text(context);
        AssistantUi.type(says, 15f, 20f, true, p.onSurface);
        LayoutParams sp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.setMarginStart(AssistantUi.dp(context, 10));
        head.addView(says, sp);
        line.addView(head);
        other = AssistantUi.pill(context);
        AssistantUi.filled(other, p);
        other.setMinHeight(AssistantUi.dp(context, STOP_DP));
        other.setMinimumHeight(AssistantUi.dp(context, STOP_DP));
        other.setCornerRadius(AssistantUi.dp(context, STOP_DP) / 2);
        line.addView(other);
        stop = new ImageButton(context);
        stop.setImageResource(R.drawable.ic_assistant_stop);
        stop.setColorFilter(p.onSurface);
        stop.setContentDescription(context.getString(R.string.assistant_stop));
        stop.setOnClickListener(v -> actions.stop());
        quiet = ColorUtils.setAlphaComponent(p.onSurface, 41);
        round = AssistantUi.fill(Color.TRANSPARENT, AssistantUi.dp(context, STOP_DP) / 2f);
        stop.setBackground(new RippleDrawable(ColorStateList.valueOf(ColorUtils.setAlphaComponent(p.onSurface, 51)), round,
            AssistantUi.fill(Color.WHITE, AssistantUi.dp(context, STOP_DP) / 2f)));
        stop.setPadding(0, 0, 0, 0);
        stop.setMinimumWidth(AssistantUi.dp(context, STOP_DP));
        stop.setMinimumHeight(AssistantUi.dp(context, STOP_DP));
        line.addView(stop);
        addView(line, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        ask = new AssistantAskView(context, actions);
        ask.setNarrow();
        ask.setPalette(p);
        addView(ask, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setAccessibilityPaneTitle(this, context.getString(R.string.assistant_title));
    }

    private static void setAccessibilityPaneTitle(@NonNull LinearLayout view, @NonNull CharSequence title) {
        androidx.core.view.ViewCompat.setAccessibilityPaneTitle(view, title);
    }

    /** Stop alone while it works; with the way on beside it once the user touched the screen; at the end the way to the chat. */
    void show(@NonNull PhoneControl.State state, boolean failed, @Nullable AssistantAskView.Question question) {
        boolean done = state == PhoneControl.State.DONE;
        AssistantUi.setText(says, getContext().getString(done ? R.string.assistant_inbox_failed : R.string.assistant_title));
        AssistantUi.setVisible(head, question != null || done && failed);
        // It goes on by itself once the question is answered.
        AssistantUi.setVisible(other, done || state == PhoneControl.State.PAUSED && question == null);
        other.setText(done ? R.string.assistant_phone_open_chat : R.string.assistant_phone_go_on);
        other.setOnClickListener(v -> {
            if (done) actions.openChat();
            else actions.goOn();
        });
        AssistantUi.setVisible(stop, !done);
        boolean alone = stop.getVisibility() == VISIBLE && other.getVisibility() != VISIBLE && question == null;
        round.setColor(alone ? Color.TRANSPARENT : quiet);
        int around = AssistantUi.dp(this, alone ? 1 : 4);
        // Stop ends where the card's own buttons do.
        line.setPaddingRelative(around, around, question != null ? AssistantUi.dp(this, AssistantAskView.SIDE_DP) : around, around);
        ask.ask(question);
        AssistantUi.setVisible(ask, question != null);
        ground.setCornerRadius(AssistantUi.dp(this, question != null ? ASK_RADIUS_DP : RADIUS_DP));
    }

    /** The most it may be high: a long question scrolls within it. */
    private int most() {
        return getResources().getDisplayMetrics().heightPixels - AssistantUi.dp(this, 88) - AssistantPhone.top(getContext(), true);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int free = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        ask.takeAll();
        super.onMeasure(widthSpec, free);
        int over = getMeasuredHeight() - most();
        if (over > 0 && ask.giveUp(over)) super.onMeasure(widthSpec, free);
    }

    @Override
    public boolean onTouchEvent(@NonNull MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_OUTSIDE) {
            actions.touchedElsewhere(event.getDeviceId() > 0);
            return true;
        }
        return super.onTouchEvent(event);
    }

    @Override
    protected void onConfigurationChanged(@NonNull Configuration next) {
        super.onConfigurationChanged(next);
        // Its colours and sizes are read once.
        post(actions::redress);
    }

    /** How it stands at the start and the buttons at the end; what does not fit beside the rest goes below it. */
    private static final class Line extends ViewGroup {
        private final int gap;

        Line(@NonNull Context context) {
            super(context);
            gap = AssistantUi.dp(context, 4);
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            boolean set = MeasureSpec.getMode(widthSpec) == MeasureSpec.EXACTLY;
            int sides = getPaddingLeft() + getPaddingRight();
            int most = MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED ? Integer.MAX_VALUE : MeasureSpec.getSize(widthSpec) - sides;
            int each = most == Integer.MAX_VALUE ? MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
                : MeasureSpec.makeMeasureSpec(Math.max(0, most), MeasureSpec.AT_MOST);
            for (int i = 0; i < getChildCount(); i++) {
                if (getChildAt(i).getVisibility() != GONE) getChildAt(i).measure(each, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            }
            int width = 0, height = 0;
            for (int from = next(0); from < getChildCount(); ) {
                int end = rowEnd(from, most);
                width = Math.max(width, width(from, end));
                height += (height == 0 ? 0 : gap) + height(from, end);
                from = next(end);
            }
            setMeasuredDimension(set ? MeasureSpec.getSize(widthSpec) : width + sides, height + getPaddingTop() + getPaddingBottom());
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            boolean mirrored = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            int most = r - l - getPaddingLeft() - getPaddingRight(), top = getPaddingTop();
            for (int from = next(0); from < getChildCount(); ) {
                int end = rowEnd(from, most), high = height(from, end), x = 0;
                int free = most - width(from, end);
                for (int i = from; i < end; i = next(i + 1)) {
                    View child = getChildAt(i);
                    // Everything but the first of all stands at the end.
                    if (i > 0 && i == from || i > 0 && from == 0 && i == next(1)) x += free;
                    int wide = child.getMeasuredWidth(), left = getPaddingLeft() + (mirrored ? most - x - wide : x);
                    int y = top + (high - child.getMeasuredHeight()) / 2;
                    child.layout(left, y, left + wide, y + child.getMeasuredHeight());
                    x += wide + gap;
                }
                top += high + gap;
                from = next(end);
            }
        }

        /** The first one there from {@code i} on. */
        private int next(int i) {
            while (i < getChildCount() && getChildAt(i).getVisibility() == GONE) i++;
            return i;
        }

        /** Where the row that begins at {@code from} ends; it holds one at least. */
        private int rowEnd(int from, int most) {
            int i = next(from + 1);
            while (i < getChildCount() && width(from, i + 1) <= most) i = next(i + 1);
            return i;
        }

        private int width(int from, int end) {
            int wide = -gap;
            for (int i = from; i < end; i = next(i + 1)) wide += getChildAt(i).getMeasuredWidth() + gap;
            return wide;
        }

        private int height(int from, int end) {
            int high = 0;
            for (int i = from; i < end; i = next(i + 1)) high = Math.max(high, getChildAt(i).getMeasuredHeight());
            return high;
        }
    }
}
