package com.termux.app.assistant;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.google.android.material.button.MaterialButton;
import com.termux.R;
import com.termux.app.ReducedMotion;
import com.termux.app.assistant.cursor.CursorView;
import com.termux.app.assistant.phone.PhoneControl;
import com.termux.app.controlbar.DockAssistant;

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

    private static final int RADIUS_DP = 26, ASK_RADIUS_DP = 28, STOP_DP = 48, ALONE_DP = 64;

    private final Actions actions;
    private final TextView says;
    private final LinearLayout head;
    private final MaterialButton other;
    private final ImageButton stop;
    private final CursorView sign;
    private final AssistantUi.Palette palette;
    private final Ring ring;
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
        palette = p;
        ground = AssistantUi.fill(p.surfaceHigh, AssistantUi.dp(context, RADIUS_DP));
        ground.setStroke(AssistantUi.dp(context, 1), p.outlineVariant);
        setBackground(ground);
        setClipToOutline(true);
        line = new Line(context);
        head = new LinearLayout(context);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPaddingRelative(AssistantUi.dp(context, 10), 0, AssistantUi.dp(context, 10), 0);
        head.setMinimumHeight(AssistantUi.dp(context, 44));
        sign = CursorView.inBubble(context, 20f);
        head.addView(sign, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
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
        ring = new Ring(p.primary, getResources().getDisplayMetrics().density);
        stop.setForeground(ring);
        line.addView(stop);
        addView(line, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        ask = new AssistantAskView(context, actions, false);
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
        sign.show(done && failed ? DockAssistant.State.FAILED : DockAssistant.State.REST, done && failed ? palette.error : palette.primary);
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
        int around = AssistantUi.dp(this, alone ? 0 : 4), size = AssistantUi.dp(this, alone ? ALONE_DP : STOP_DP);
        stop.setMinimumWidth(size);
        stop.setMinimumHeight(size);
        ring.show(alone);
        // Stop ends where the card's own buttons do.
        line.setPaddingRelative(around, around, question != null ? AssistantUi.dp(this, AssistantAskView.SIDE_DP) : around, around);
        ask.ask(question);
        AssistantUi.setVisible(ask, question != null);
        ground.setCornerRadius(AssistantUi.dp(this, question != null ? ASK_RADIUS_DP : alone ? ALONE_DP / 2f : RADIUS_DP));
    }

    /** How much of its work is done, 0 to 1: the line round Stop goes there. It never goes back. */
    void fill(float share) {
        ring.go(Math.max(ring.to, Math.min(1f, share)), ReducedMotion.mayMove(getContext()) && isLaidOut());
    }

    @androidx.annotation.VisibleForTesting
    float filled() { return ring.to; }

    /** The line round Stop. */
    private static final class Ring extends Drawable {
        private static final float WIDE_DP = 3.6f, IN_DP = 3.5f;
        private static final long MS = 320L;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF at = new RectF();
        private final int colour;
        private final float in;
        /** Its own word: a view tells its foreground of its own visibility. */
        private boolean shown;
        private float from, to;
        private long since;

        Ring(int colour, float density) {
            this.colour = colour;
            in = (IN_DP + WIDE_DP / 2f) * density;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(WIDE_DP * density);
        }

        void show(boolean shown) {
            if (this.shown == shown) return;
            this.shown = shown;
            invalidateSelf();
        }

        void go(float share, boolean moves) {
            if (share == to) return;
            from = moves ? now() : share;
            to = share;
            since = SystemClock.uptimeMillis();
            invalidateSelf();
        }

        private float now() {
            float t = Math.min(1f, (SystemClock.uptimeMillis() - since) / (float) MS);
            return from + (to - from) * (1f - (1f - t) * (1f - t) * (1f - t));
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            if (!shown) return;
            at.set(getBounds());
            at.inset(in, in);
            paint.setColor(ColorUtils.setAlphaComponent(colour, 51));
            canvas.drawOval(at, paint);
            float now = now();
            paint.setColor(colour);
            if (now > 0f) canvas.drawArc(at, -90f, 360f * now, false, paint);
            if (now != to) invalidateSelf();
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(@Nullable android.graphics.ColorFilter filter) { }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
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
