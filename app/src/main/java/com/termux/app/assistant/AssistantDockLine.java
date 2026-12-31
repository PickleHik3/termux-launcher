package com.termux.app.assistant;

import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.assistant.cursor.CursorView;
import com.termux.app.controlbar.DockAssistant;

/**
 * What the Dock says of the Assistant over its rows, wherever the user is but on its page ({@link AssistantDock}): the
 * cursor, the step it is at, how far that is and Stop; how it ended, until it was looked at; and a question whole, with
 * its answers. It wears the Dock's ink and stands on the Dock's own glass.
 */
final class AssistantDockLine extends FrameLayout {

    interface Host {
        void onStop();

        /** The line was tapped: the chat it is of. */
        void onLine();
    }

    private static final float ROW_DP = 46f, SIGN_DP = 23f, BUTTON_DP = 44f;
    /** The most of the screen's height a question takes: the rows under it, and some of the place over it, stay. */
    private static final float MOST = .45f;

    private final LinearLayout row;
    private final CursorView sign;
    private final TextView says, count;
    private final ImageButton stop;
    private final ImageView opens;
    private final AssistantAskView ask;
    @Nullable private AssistantUi.Palette palette;
    @NonNull private DockAssistant.State state = DockAssistant.State.REST;

    AssistantDockLine(@NonNull Context context, @NonNull AssistantAskView.Answers answers, @NonNull Host host) {
        super(context);
        row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(AssistantUi.dp(context, ROW_DP));
        row.setPaddingRelative(AssistantUi.dp(context, 12), 0, AssistantUi.dp(context, 1), 0);
        row.setBackground(AssistantUi.lineRipple(context, 16));
        row.setOnClickListener(v -> host.onLine());
        sign = new CursorView(context, SIGN_DP);
        row.addView(sign, own());
        says = AssistantUi.text(context);
        says.setSingleLine(true);
        says.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        wp.setMarginStart(AssistantUi.dp(context, 12));
        wp.setMarginEnd(AssistantUi.dp(context, 10));
        row.addView(says, wp);
        count = AssistantUi.text(context);
        count.setSingleLine(true);
        count.setFontFeatureSettings("tnum");
        row.addView(count, own());
        int touch = AssistantUi.dp(context, BUTTON_DP);
        stop = AssistantUi.iconButton(context, R.drawable.ic_assistant_stop, R.string.assistant_stop, 0, 22f, BUTTON_DP);
        stop.setOnClickListener(v -> host.onStop());
        row.addView(stop, new LinearLayout.LayoutParams(touch, touch));
        opens = new ImageView(context);
        opens.setImageResource(R.drawable.ic_assistant_up);
        opens.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        int in = AssistantUi.dp(context, (BUTTON_DP - 20f) / 2f);
        opens.setPadding(in, in, in, in);
        opens.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(opens, new LinearLayout.LayoutParams(touch, touch));
        addView(row, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        ask = new AssistantAskView(context, answers);
        ask.setOnStop(host::onStop);
        ask.setOnAsked(host::onLine);
        addView(ask, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private static LinearLayout.LayoutParams own() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    /** {@code step}: "4 of 5", or empty. {@code typed}: the words are a command. */
    void say(@NonNull DockAssistant.State now, @NonNull String words, boolean typed, @NonNull String step) {
        ask.ask(null);
        AssistantUi.setVisible(ask, false);
        AssistantUi.setVisible(row, true);
        boolean another = now != state;
        state = now;
        if (!TextUtils.equals(says.getText(), words)) says.setText(words);
        says.setTypeface(typed ? android.graphics.Typeface.MONOSPACE : android.graphics.Typeface.DEFAULT);
        says.setTextDirection(typed ? TEXT_DIRECTION_LTR : TEXT_DIRECTION_FIRST_STRONG);
        if (!TextUtils.equals(count.getText(), step)) count.setText(step);
        AssistantUi.setVisible(count, !step.isEmpty());
        boolean works = now == DockAssistant.State.WORKS;
        AssistantUi.setVisible(stop, works);
        AssistantUi.setVisible(opens, !works);
        // Its steps are not called out one by one; that it ended is.
        row.setAccessibilityLiveRegion(works ? ACCESSIBILITY_LIVE_REGION_NONE : ACCESSIBILITY_LIVE_REGION_POLITE);
        String went = getContext().getString(works ? R.string.dock_assistant_works
            : now == DockAssistant.State.FAILED ? R.string.dock_assistant_failed : R.string.dock_assistant_done);
        row.setContentDescription(getContext().getString(R.string.assistant_title) + ". " + went
            + (went.equals(words) ? "" : ". " + words) + (step.isEmpty() ? "" : ". " + step));
        if (another) dressSign();
    }

    /** A step waits for the user's word. */
    void ask(@NonNull AssistantAskView.Question question) {
        state = DockAssistant.State.ASKS;
        ask.ask(question);
        AssistantUi.setVisible(row, false);
        AssistantUi.setVisible(ask, true);
    }

    /** The Dock's ink and accent, over the theme's own colours for what has one meaning everywhere. */
    void wear(int ink, int accent) {
        AssistantUi.Palette p = AssistantInk.onBar(AssistantUi.Palette.read(this), ink, accent);
        palette = p;
        AssistantUi.type(says, 15f, 20f, false, p.onSurface);
        AssistantUi.type(count, 15f, 20f, false, p.onSurfaceVariant);
        AssistantUi.tint(stop, p.onSurface);
        opens.setColorFilter(p.onSurface);
        ask.setPalette(p);
        dressSign();
    }

    private void dressSign() {
        if (palette == null || state == DockAssistant.State.ASKS) return;
        sign.show(state, state == DockAssistant.State.DONE ? palette.success : state == DockAssistant.State.FAILED ? palette.error : palette.primary);
    }

    /** A long command scrolls in its question, so that its answers and the Dock's rows stay in view. */
    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        if (ask.takeAll()) ask.forceLayout();
        super.onMeasure(widthSpec, heightSpec);
        if (ask.getVisibility() != VISIBLE) return;
        int over = getMeasuredHeight() - Math.round(MOST * getResources().getDisplayMetrics().heightPixels);
        if (over <= 0 || !ask.giveUp(over)) return;
        ask.forceLayout();
        super.onMeasure(widthSpec, heightSpec);
    }
}
