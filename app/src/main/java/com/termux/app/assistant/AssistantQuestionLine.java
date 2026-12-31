package com.termux.app.assistant;

import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.termux.R;

/**
 * The question whose answer is read, in one line over the chat once its own bubble is out of sight (ADR 0092 §5). It
 * comes in as far as the bubble has gone, and the next question pushes it out again. A tap goes back to the question.
 */
final class AssistantQuestionLine extends FrameLayout {
    private static final float HIGH_DP = 44f, ICON_DP = 24f;
    /** Where the way to the end has its middle, from the chat's end. */
    private static final float ICON_END_DP = 22f;

    private final TextView words;
    private final ImageView up;
    private final View rule;
    private int shownPx;

    AssistantQuestionLine(@NonNull Context context) {
        super(context);
        setMinimumHeight(AssistantUi.dp(context, HIGH_DP));
        words = AssistantUi.text(context);
        words.setSingleLine(true);
        words.setEllipsize(TextUtils.TruncateAt.END);
        words.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        int icon = AssistantUi.dp(context, ICON_DP), end = AssistantUi.dp(context, ICON_END_DP);
        LayoutParams wp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL);
        // Over the words of what is read.
        wp.setMarginStart(AssistantUi.dp(context, AssistantChatView.SIDE_DP + AssistantThreadAdapter.WORDS_SIDE_DP));
        wp.setMarginEnd(end + icon + AssistantUi.dp(context, 12));
        addView(words, wp);
        up = new ImageView(context);
        up.setImageResource(R.drawable.ic_assistant_up);
        LayoutParams ip = new LayoutParams(icon, icon, Gravity.CENTER_VERTICAL | Gravity.END);
        ip.setMarginEnd(end);
        addView(up, ip);
        rule = new View(context);
        addView(rule, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1, Gravity.BOTTOM));
        setBackground(AssistantUi.lineRipple(context, 0));
        setVisibility(INVISIBLE);
    }

    void applyPalette(@NonNull AssistantUi.Palette p) {
        AssistantUi.type(words, 15f, 20f, false, p.onSurface);
        up.setColorFilter(p.onSurfaceVariant);
        rule.setBackgroundColor(p.outlineVariant);
    }

    /** Shows the lowest {@code px} of it, with {@code question}. */
    void show(@NonNull String question, int px) {
        shownPx = px;
        int seen = px > 0 ? VISIBLE : INVISIBLE;
        if (getVisibility() != seen) setVisibility(seen);
        if (px <= 0) return;
        if (!question.contentEquals(words.getText())) {
            words.setText(question);
            setContentDescription(getContext().getString(R.string.assistant_question_line, question));
        }
        setTranslationY(px - getHeight());
    }

    /** How much of the top's fade is left with so much of it there. */
    float fade() {
        return getHeight() == 0 ? 1f : 1f - shownPx / (float) getHeight();
    }
}
