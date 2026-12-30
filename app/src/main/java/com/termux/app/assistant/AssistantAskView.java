package com.termux.app.assistant;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.button.MaterialButton;
import com.termux.R;

/**
 * A step the agent asks the user about, over the text field ({@link AssistantComposer}): what it is, all of it,
 * and the three answers. A long command scrolls between the question and its buttons, which stay in view.
 */
final class AssistantAskView extends LinearLayout {

    interface Answers {
        void answer(long messageId, int step, @NonNull AssistantApprovals.Answer answer);
    }

    /** What is asked, and by which step of which answer. */
    static final class Question {
        final long messageId;
        final int step;
        @NonNull final AssistantJob.Step what;
        /** The model that reads what a command prints. */
        @NonNull final String model;

        Question(long messageId, int step, @NonNull AssistantJob.Step what, @NonNull String model) {
            this.messageId = messageId;
            this.step = step;
            this.what = what;
            this.model = model;
        }

        boolean same(@Nullable Question o) {
            return o != null && messageId == o.messageId && step == o.step && what.command.equals(o.what.command) && model.equals(o.model);
        }
    }

    /** Its ground stands in the field's, with the same round corner. */
    private static final int GROUND_INSET_DP = 5, GROUND_RADIUS_DP = 20;
    /** The next question comes in the last one's place: taps meant for that one do nothing yet. */
    private static final long READ_MS = 700L;

    private final TextView heading;
    /** What a command's output goes to; beside the heading where the screen has no line to spare for it. */
    private final TextView note, noteBeside;
    private final TextView command;
    private final Command block;
    private final AssistantAnswerRow answers;
    private final MaterialButton refuse, run, allow;
    @Nullable private Question question;
    private long since;
    private AssistantUi.Palette palette;

    AssistantAskView(@NonNull Context context, @NonNull Answers listener) {
        super(context);
        setOrientation(VERTICAL);
        int side = AssistantUi.dp(context, 14);
        setPadding(side, AssistantUi.dp(context, 14), side, AssistantUi.dp(context, 10));
        LinearLayout title = new LinearLayout(context);
        heading = AssistantUi.text(context);
        title.addView(heading, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        noteBeside = AssistantUi.text(context);
        noteBeside.setSingleLine();
        noteBeside.setEllipsize(android.text.TextUtils.TruncateAt.END);
        noteBeside.setGravity(android.view.Gravity.END);
        LayoutParams bp = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        bp.setMarginStart(AssistantUi.dp(context, 16));
        title.addView(noteBeside, bp);
        addView(title, wide());
        note = AssistantUi.text(context);
        LayoutParams np = wide();
        np.topMargin = AssistantUi.dp(context, 2);
        addView(note, np);
        command = AssistantUi.mono(context, 13f);
        block = new Command(context, command);
        LayoutParams cp = wide();
        cp.topMargin = AssistantUi.dp(context, 8);
        addView(block, cp);
        answers = new AssistantAnswerRow(context);
        refuse = AssistantUi.pill(context);
        run = AssistantUi.pill(context);
        allow = AssistantUi.pill(context);
        allow.setText(R.string.assistant_job_allow_chat);
        for (MaterialButton b : new MaterialButton[] {refuse, run, allow}) answers.addView(b);
        LayoutParams ap = wide();
        ap.topMargin = AssistantUi.dp(context, 12);
        addView(answers, ap);
        refuse.setOnClickListener(v -> answer(listener, AssistantApprovals.Answer.REFUSE));
        run.setOnClickListener(v -> answer(listener, AssistantApprovals.Answer.RUN));
        allow.setOnClickListener(v -> answer(listener, AssistantApprovals.Answer.ALLOW_CHAT));
        setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        setVisibility(GONE);
    }

    private static LayoutParams wide() {
        return new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private void answer(@NonNull Answers listener, @NonNull AssistantApprovals.Answer answer) {
        Question asked = question;
        if (asked == null || SystemClock.uptimeMillis() - since < READ_MS) return;
        listener.answer(asked.messageId, asked.step, answer);
    }

    /** Whether that changed what is asked. */
    boolean ask(@Nullable Question next) {
        if (next == null ? question == null : next.same(question)) return false;
        boolean another = next != null && (question == null || question.messageId != next.messageId || question.step != next.step);
        question = next;
        if (another) {
            since = SystemClock.uptimeMillis();
            block.scrollTo(0, 0);
        }
        if (next != null) fill(next);
        return true;
    }

    boolean asks() {
        return question != null;
    }

    /** Whether it stands on the colour of its step. */
    boolean hasGround() {
        return getBackground() != null;
    }

    private void fill(@NonNull Question q) {
        Context c = getContext();
        AssistantJob.Step what = q.what;
        boolean changes = what.kind == AssistantJob.Kind.FILE || what.kind == AssistantJob.Kind.SETTING;
        heading.setText(what.kind == AssistantJob.Kind.SETTING ? c.getString(R.string.assistant_job_ask_setting)
            : what.kind == AssistantJob.Kind.FILE ? c.getString(R.string.assistant_job_ask_file)
            : what.kind == AssistantJob.Kind.PROGRAM ? c.getString(R.string.assistant_job_ask_command)
            : what.workspace == null ? c.getString(R.string.assistant_job_ask)
            : c.getString(what.builds() ? R.string.assistant_job_ask_build
                : what.usersOwn ? R.string.assistant_job_ask_yours : R.string.assistant_job_ask_in, what.workspace));
        // A setting is named as Settings names it, not as something typed.
        command.setTypeface(what.kind == AssistantJob.Kind.SETTING ? Typeface.DEFAULT : Typeface.MONOSPACE);
        words(what, command);
        if (what.kind == AssistantJob.Kind.FILE && palette != null) command.setText(changed(command.getText()));
        note.setText(c.getString(R.string.assistant_job_sent, q.model));
        noteBeside.setText(note.getText());
        placeNote();
        run.setText(changes ? R.string.assistant_job_change : R.string.assistant_job_run);
        refuse.setText(changes ? R.string.assistant_job_refuse_change : R.string.assistant_job_refuse);
        AssistantUi.setVisible(allow, !what.once);
        dress(what);
    }

    /** In the colours the step has in the chat, where it goes from here, if it touches what the user has. */
    private void dress(@NonNull AssistantJob.Step what) {
        if (palette == null) return;
        AssistantStepLook look = AssistantStepLook.of(what, palette);
        boolean marked = look.says != 0;
        setBackground(marked ? new android.graphics.drawable.InsetDrawable(
            AssistantUi.fill(look.fill, AssistantUi.dp(this, GROUND_RADIUS_DP)), AssistantUi.dp(this, GROUND_INSET_DP)) : null);
        android.graphics.drawable.Drawable icon = marked ? androidx.core.content.ContextCompat.getDrawable(getContext(), look.icon) : null;
        if (icon != null) {
            icon = icon.mutate();
            icon.setTint(look.ink);
            int size = AssistantUi.dp(this, 20);
            icon.setBounds(0, 0, size, size);
        }
        heading.setCompoundDrawablesRelative(icon, null, null, null);
        heading.setCompoundDrawablePadding(AssistantUi.dp(this, 8));
        // The colour is for the eye; this is the same for the ear.
        heading.setContentDescription(marked ? getContext().getString(look.says) + ". " + heading.getText() : null);
        if (what.loses()) AssistantUi.filledToLose(run, palette);
        else AssistantUi.filled(run, palette);
        allow.setTextColor(marked ? palette.onSurface : palette.primary);
        int quiet = marked ? androidx.core.graphics.ColorUtils.blendARGB(look.fill, palette.onSurface, .82f) : palette.onSurfaceVariant;
        note.setTextColor(quiet);
        noteBeside.setTextColor(quiet);
        placeNote();
    }

    /** What a file loses and gets, in the two colours a terminal gives a change. */
    @NonNull
    private CharSequence changed(@NonNull CharSequence said) {
        android.text.SpannableStringBuilder out = new android.text.SpannableStringBuilder(said);
        String text = said.toString();
        for (int from = 0; from < text.length(); ) {
            int to = text.indexOf('\n', from);
            if (to < 0) to = text.length();
            boolean gone = text.startsWith("- ", from), come = text.startsWith("+ ", from);
            if (gone || come) {
                out.setSpan(new android.text.style.ForegroundColorSpan(gone ? palette.error : palette.success), from, to,
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            from = to + 1;
        }
        return out;
    }

    /** A change sends nothing new: the model wrote it. */
    private void placeNote() {
        if (question == null) return;
        boolean noted = !question.model.isEmpty() && question.what.kind != AssistantJob.Kind.FILE && question.what.kind != AssistantJob.Kind.SETTING;
        boolean low = isLow();
        AssistantUi.setVisible(note, noted && !low);
        AssistantUi.setVisible(noteBeside, noted && low);
        answers.setLastApart(!low);
        int side = AssistantUi.dp(this, 14);
        setPadding(side, AssistantUi.dp(this, low ? 8 : 14), side, AssistantUi.dp(this, low ? 5 : 10));
        ((LayoutParams) answers.getLayoutParams()).topMargin = AssistantUi.dp(this, low ? 5 : 12);
        block.leastPx = AssistantUi.dp(this, low ? LEAST_LOW_DP : LEAST_DP);
        block.setFadingEdgeLength(AssistantUi.dp(this, low ? 7 : 28));
    }

    /** Turned on its side: no line to spare, and all three buttons fit beside each other. */
    private boolean isLow() {
        Configuration screen = getResources().getConfiguration();
        return screen.screenHeightDp < 480 && screen.screenWidthDp >= 600;
    }

    @Override
    protected void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        placeNote();
    }

    void setPalette(@NonNull AssistantUi.Palette p) {
        palette = p;
        AssistantUi.typeWeight(heading, 16f, 22f, 600, p.onSurface);
        AssistantUi.bodySmall(note, p.onSurfaceVariant);
        AssistantUi.bodySmall(noteBeside, p.onSurfaceVariant);
        command.setTextColor(p.onSurface);
        AssistantUi.outline(refuse, p);
        AssistantUi.outline(allow, p);
        allow.setStrokeWidth(0);
        allow.setTextColor(p.primary);
        if (question != null) fill(question);
    }

    /** Measured {@code overPx} too tall for its room: the command gives that up, down to its least. */
    boolean giveUp(int overPx) {
        return block.setMost(Math.max(block.leastPx, block.getMeasuredHeight() - overPx));
    }

    /** All of the command again, before a measure. */
    boolean takeAll() {
        return block.setMost(Integer.MAX_VALUE);
    }

    /** {@code step}'s command, or its panes' under each other with their numbers, each line's rest under its command. */
    static void words(@NonNull AssistantJob.Step step, @NonNull TextView in) {
        if (!step.builds()) {
            in.setText(step.command);
            return;
        }
        android.text.SpannableStringBuilder out = new android.text.SpannableStringBuilder();
        String[] panes = step.command.split("\n");
        for (int i = 0; i < panes.length; i++) {
            int from = out.length();
            String number = (i + 1) + "  ";
            out.append(number).append(panes[i]).append(i == panes.length - 1 ? "" : "\n");
            out.setSpan(new android.text.style.LeadingMarginSpan.Standard(0, Math.round(in.getPaint().measureText(number))),
                from, out.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        in.setText(out);
    }

    /** The least of a command that shows: two lines, or one on a low screen. */
    private static final int LEAST_DP = 36, LEAST_LOW_DP = 19;

    /** All of a command where there is room, else as much as fits, fading where it goes on. */
    private final class Command extends ScrollView {
        private int leastPx;
        private int mostPx = Integer.MAX_VALUE;
        private float downX, downY;

        Command(@NonNull Context context, @NonNull View line) {
            super(context);
            addView(line, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            setVerticalFadingEdgeEnabled(true);
            setFadingEdgeLength(AssistantUi.dp(context, 28));
            setOverScrollMode(OVER_SCROLL_NEVER);
        }

        /** Whether that is another room; what it stands in is then measured afresh too. */
        boolean setMost(int px) {
            if (mostPx == px) return false;
            mostPx = px;
            forceLayout();
            AssistantAskView.this.forceLayout();
            return true;
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            super.onMeasure(widthSpec, mostPx == Integer.MAX_VALUE ? heightSpec
                : MeasureSpec.makeMeasureSpec(mostPx, MeasureSpec.AT_MOST));
        }

        /** A finger that moves up or down here scrolls the command and nothing else; one that moves across still turns the page. */
        @Override
        public boolean dispatchTouchEvent(@NonNull MotionEvent e) {
            if (canScrollVertically(1) || canScrollVertically(-1)) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    downX = e.getX();
                    downY = e.getY();
                    getParent().requestDisallowInterceptTouchEvent(true);
                } else if (e.getActionMasked() == MotionEvent.ACTION_MOVE) {
                    float across = Math.abs(e.getX() - downX);
                    if (across > Math.abs(e.getY() - downY) && across > ViewConfiguration.get(getContext()).getScaledTouchSlop()) {
                        getParent().requestDisallowInterceptTouchEvent(false);
                    }
                }
            }
            return super.dispatchTouchEvent(e);
        }
    }
}
