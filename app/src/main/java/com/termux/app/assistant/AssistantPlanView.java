package com.termux.app.assistant;

import android.content.Context;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.LeadingMarginSpan;
import android.text.style.TabStopSpan;
import android.view.ViewGroup;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.termux.app.assistant.agent.tools.PlanTool;

/** The checklist of the answer being written, over the field ({@link AssistantComposer}): it scrolls where it is long. */
final class AssistantPlanView extends ScrollView {
    /** The most of the screen's height it takes. */
    private static final float MOST = .4f;
    /** The room a mark has beside its step, as large as the words are. */
    private static final float MARK_SP = 24f;

    private final TextView list;

    AssistantPlanView(@NonNull Context context) {
        super(context);
        setOverScrollMode(OVER_SCROLL_NEVER);
        setVerticalFadingEdgeEnabled(true);
        setFadingEdgeLength(AssistantUi.dp(context, 28));
        list = AssistantUi.text(context);
        int side = AssistantUi.dp(context, 14);
        list.setPaddingRelative(side, AssistantUi.dp(context, 12), side, AssistantUi.dp(context, 12));
        addView(list, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setVisibility(GONE);
    }

    /** {@code plan}: as {@link PlanTool#summary} writes it. */
    void show(@NonNull String plan, @NonNull AssistantUi.Palette p) {
        AssistantUi.bodySmall(list, p.onSurface);
        CharSequence said = steps(getContext(), plan, p, false);
        if (!said.toString().contentEquals(list.getText())) list.setText(said);
    }

    /** What it holds is as wide as it is: a tap anywhere on it is its own. */
    @Override
    public void setOnClickListener(OnClickListener tapped) {
        list.setOnClickListener(tapped);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int most = Math.round(getResources().getDisplayMetrics().heightPixels * MOST);
        if (MeasureSpec.getMode(heightSpec) != MeasureSpec.UNSPECIFIED) most = Math.min(most, MeasureSpec.getSize(heightSpec));
        super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(most, MeasureSpec.AT_MOST));
    }

    /** Each step beside its mark, the one at hand brightest; {@code counts}: under a line that says how far it is. */
    @NonNull
    static CharSequence steps(@NonNull Context context, @NonNull String plan, @NonNull AssistantUi.Palette p, boolean counts) {
        SpannableStringBuilder out = new SpannableStringBuilder();
        int in = Math.round(MARK_SP * context.getResources().getDisplayMetrics().scaledDensity), whole = Spanned.SPAN_EXCLUSIVE_EXCLUSIVE;
        String[] lines = plan.trim().split("\n");
        if (counts) out.append(lines[0].split(" ", 2)[0]);
        for (int i = 1; i < lines.length; i++) {
            if (out.length() > 0) out.append('\n');
            int from = out.length();
            out.append(lines[i]);
            out.setSpan(new LeadingMarginSpan.Standard(0, in), from, out.length(), whole);
            out.setSpan(new TabStopSpan.Standard(in), from, out.length(), whole);
            boolean now = lines[i].charAt(0) == PlanTool.MARKS.charAt(1);
            if (!now) out.setSpan(new ForegroundColorSpan(p.onSurfaceVariant), from, out.length(), whole);
        }
        return out;
    }

    /** Which step it is at and of how many, "2" and "5"; empty where the plan does not say. */
    @NonNull
    static String[] at(@NonNull String plan) {
        String first = plan.trim().split("\n", 2)[0];
        String[] parts = first.split(" ", 2)[0].split("/");
        return parts.length == 2 ? parts : new String[0];
    }

    /** What that step is. */
    @NonNull
    static String name(@NonNull String plan) {
        String[] first = plan.trim().split("\n", 2)[0].split(" ", 2);
        return first.length < 2 ? "" : first[1];
    }
}
