package com.termux.app.assistant;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.Layout;
import android.text.Spanned;
import android.text.SpannableStringBuilder;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;

import androidx.annotation.NonNull;
import androidx.appcompat.widget.AppCompatTextView;
import androidx.core.graphics.ColorUtils;

/** What a change took from a file and gave it: a line that goes on red, one that comes on green. It scrolls sideways. */
final class AssistantDiffView extends HorizontalScrollView {
    /** Of a line's own colour in its ground. */
    private static final int GROUND = 33;
    /** Over the first line and under the last, dp. */
    private static final int ENDS_DP = 6;

    private final Lines lines;

    AssistantDiffView(@NonNull Context context, int startPx, int endPx) {
        super(context);
        setHorizontalScrollBarEnabled(false);
        setOverScrollMode(View.OVER_SCROLL_NEVER);
        // Its grounds reach the card's edge, however short the lines are.
        setFillViewport(true);
        lines = new Lines(context);
        int ends = AssistantUi.dp(context, ENDS_DP);
        lines.setPadding(startPx, ends, endPx, ends);
        addView(lines, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /** {@code diff}: lines that begin with "+ " or "- ". */
    void show(@NonNull String diff, @NonNull AssistantUi.Palette p) {
        boolean dark = ColorUtils.calculateLuminance(p.onSurface) > .5;
        // Darker or lighter than the card, whichever its words are not: they are read on their colours too.
        setBackgroundColor(dark ? 0x2E000000 : 0x73FFFFFF);
        lines.gives = p.success;
        lines.takes = p.stepLoseInk;
        lines.setTextColor(p.onSurface);
        SpannableStringBuilder said = new SpannableStringBuilder(diff);
        for (int from = 0; from < said.length(); ) {
            int to = diff.indexOf('\n', from);
            if (to < 0) to = diff.length();
            int ink = lines.ink(diff.charAt(Math.min(from, diff.length() - 1)));
            if (ink != 0) said.setSpan(new ForegroundColorSpan(ink), from, from + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            from = to + 1;
        }
        if (!said.toString().contentEquals(lines.getText())) scrollTo(0, 0);
        lines.setText(said);
    }

    private static final class Lines extends AppCompatTextView {
        private final Paint paint = new Paint();
        private int gives, takes;

        Lines(@NonNull Context context) {
            super(context);
            AssistantUi.type(this, 12f, 19f, false, 0);
            setTypeface(AssistantMarkdownViews.mono());
            setTextDirection(View.TEXT_DIRECTION_LTR);
            setHorizontallyScrolling(true);
        }

        int ink(char mark) {
            return mark == '+' ? gives : mark == '-' ? takes : 0;
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            Layout layout = getLayout();
            CharSequence text = getText();
            for (int i = 0; layout != null && i < layout.getLineCount(); i++) {
                int at = layout.getLineStart(i), ink = at < text.length() ? ink(text.charAt(at)) : 0;
                if (ink == 0) continue;
                paint.setColor(ColorUtils.setAlphaComponent(ink, GROUND));
                // The first and the last reach the ends, so none of the bare ground is left as a stripe.
                float top = i == 0 ? 0 : getTotalPaddingTop() + layout.getLineTop(i);
                float bottom = i == layout.getLineCount() - 1 ? getHeight() : getTotalPaddingTop() + layout.getLineBottom(i);
                canvas.drawRect(0, top, getWidth(), bottom, paint);
            }
            super.onDraw(canvas);
        }
    }
}
