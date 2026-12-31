package com.termux.app.assistant;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.Layout;
import android.text.Spanned;
import android.text.SpannableStringBuilder;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;
import androidx.appcompat.widget.AppCompatTextView;
import androidx.core.graphics.ColorUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What a change took from a file and gave it: a line that goes on red, one that comes on green. It scrolls sideways. */
final class AssistantDiffView extends HorizontalScrollView {
    /** Of a line's own colour in its ground. */
    private static final int GROUND = 33;
    /** Over the first line and under the last, dp. */
    private static final int ENDS_DP = 6;

    /** The numbers from here on, or that there are none. */
    private static final Pattern FROM = Pattern.compile("@(?: ([0-9]{1,9}) ([0-9]{1,9}))?");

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

    /** {@code diff}: lines that begin with "+ ", "- " or "  ", numbered from each "@ 12 14" on ({@code LineDiff#numbered}). */
    void show(@NonNull String diff, @NonNull AssistantUi.Palette p) {
        boolean dark = ColorUtils.calculateLuminance(p.onSurface) > .5;
        // Darker or lighter than the card, whichever its words are not: they are read on their colours too.
        setBackgroundColor(dark ? 0x2E000000 : 0x73FFFFFF);
        lines.gives = p.success;
        lines.takes = p.stepLoseInk;
        lines.setTextColor(p.onSurface);
        List<String> told = new ArrayList<>();
        List<Integer> numbers = new ArrayList<>();
        // Of the next line, in the file as it was and as it is; 0 where nobody counted.
        int old = 0, now = 0, most = 0;
        for (String line : diff.split("\n", -1)) {
            Matcher from = FROM.matcher(line);
            // Another agent's own "@@ -1 +1 @@" is a line like any other.
            if (from.matches()) {
                // Lines are left out here, or another change begins.
                if (!told.isEmpty()) {
                    told.add("");
                    numbers.add(0);
                }
                old = from.group(1) == null ? 0 : Integer.parseInt(from.group(1));
                now = from.group(2) == null ? 0 : Integer.parseInt(from.group(2));
                continue;
            }
            char mark = line.isEmpty() ? ' ' : line.charAt(0);
            int number = mark == '-' ? old : now;
            told.add(line);
            numbers.add(number);
            most = Math.max(most, number);
            if (old == 0) continue;
            if (mark != '+') old++;
            if (mark != '-') now++;
        }
        int digits = most == 0 ? 0 : String.valueOf(most).length();
        SpannableStringBuilder said = new SpannableStringBuilder();
        lines.marks = new char[told.size()];
        List<Integer> gaps = new ArrayList<>();
        for (int i = 0; i < told.size(); i++) {
            if (i > 0) said.append('\n');
            int from = said.length();
            if (told.get(i).isEmpty()) {
                lines.marks[i] = ' ';
                // Half a line high: its break is.
                gaps.add(from);
                continue;
            }
            String number = numbers.get(i) == 0 ? "" : String.valueOf(numbers.get(i));
            for (int n = number.length(); n < digits; n++) said.append(' ');
            said.append(number);
            if (digits > 0) said.append("  ");
            int at = said.length();
            if (at > from) said.setSpan(new ForegroundColorSpan(p.onSurfaceVariant), from, at, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            said.append(told.get(i));
            lines.marks[i] = told.get(i).charAt(0);
            int ink = lines.ink(lines.marks[i]);
            if (ink != 0) said.setSpan(new ForegroundColorSpan(ink), at, at + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        for (int gap : gaps) said.setSpan(new RelativeSizeSpan(.4f), gap, gap + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (!said.toString().contentEquals(lines.getText())) scrollTo(0, 0);
        lines.setText(said);
    }

    @VisibleForTesting
    @NonNull
    String told() {
        return lines.getText().toString();
    }

    private static final class Lines extends AppCompatTextView {
        private final Paint paint = new Paint();
        private int gives, takes;
        /** What each line begins with, after its number. */
        private char[] marks = {};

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
            for (int i = 0; layout != null && i < layout.getLineCount(); i++) {
                int ink = i < marks.length ? ink(marks[i]) : 0;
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
