package com.termux.app.assistant;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.text.Layout;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.termux.R;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * An answer's work as one card ({@link AssistantWork}): a title that says what came of it and opens or folds the rest,
 * and under it a line for each step and remark. A tap on a step opens all of it: a change with its colours, a command
 * with what it printed. The step the user is asked about is no part of it: the field asks ({@link AssistantAskView}).
 */
final class AssistantWorkView extends LinearLayout {
    /** Where an icon begins and where the words do, and the room at the end, dp. */
    private static final int ICON_START_DP = 14, WORDS_DP = 42, END_DP = 14, ICON_DP = 16;
    /** The title's sign, and where it begins, dp. */
    private static final int SIGN_DP = 20, SIGN_START_DP = 12;
    private static final int TITLE_DP = 42, LINE_DP = 34, ONE_LINE_DP = 42, BUTTON_DP = 40, BUTTON_SIDE_DP = 12;
    /** Under the last line, dp: a coloured one does not reach the card's corners. */
    private static final int UNDER_DP = 6;

    private final AssistantThreadAdapter.Actions actions;
    private final AssistantThreadAdapter.InPlace inPlace;
    /** The steps that are open, by {@link AssistantThreadAdapter#pieceOf}, and the answers whose thoughts are. */
    private final Set<String> openSteps;
    private final Set<Long> openThoughts;
    private final AssistantMarkdownViews.CodeActions code;
    /** Told what the card stands on, which the terminal goes on from. */
    private final java.util.function.IntConsumer ground;

    private final Title title;
    private final Lines lines;
    /** The way to where it worked. */
    private final TextView goes;
    private AssistantRows.Row row;
    private AssistantUi.Palette palette;

    AssistantWorkView(@NonNull Context context, @NonNull AssistantThreadAdapter.Actions actions, @NonNull AssistantThreadAdapter.InPlace inPlace,
                      @NonNull Set<String> openSteps, @NonNull Set<Long> openThoughts, @NonNull java.util.function.IntConsumer ground) {
        super(context);
        this.actions = actions;
        this.inPlace = inPlace;
        this.openSteps = openSteps;
        this.openThoughts = openThoughts;
        this.ground = ground;
        code = new AssistantMarkdownViews.CodeActions() {
            @Override public void copy(@NonNull String text) { actions.copy(text); }
            @Override public void toTerminal(@NonNull String command) { actions.typeInTerminal(command); }
        };
        setOrientation(VERTICAL);
        // While it rolls, its lines are lower than its new end.
        setClipChildren(false);
        setClipToPadding(false);
        title = new Title(context);
        title.setOnClickListener(v -> {
            if (row != null) actions.unfold(row, row.hides());
        });
        addView(title, wide());
        lines = new Lines(context);
        addView(lines, wide());
        goes = button(context);
        goes.setOnClickListener(v -> {
            if (row != null && row.jobGoesTo != null) actions.goToWorkspace(row.jobGoesToPane);
            else actions.openTerminal();
        });
        addView(goes, atEnd(context));
        setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
    }

    /** Words at the card's end that do something. */
    @NonNull
    private static TextView button(@NonNull Context context) {
        TextView button = AssistantUi.text(context);
        button.setGravity(Gravity.CENTER_VERTICAL);
        button.setMinHeight(AssistantUi.dp(context, BUTTON_DP));
        button.setPadding(AssistantUi.dp(context, BUTTON_SIDE_DP), 0, AssistantUi.dp(context, BUTTON_SIDE_DP), 0);
        return button;
    }

    @NonNull
    private static LayoutParams atEnd(@NonNull Context context) {
        LayoutParams params = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.gravity = Gravity.END;
        // Its words end where those of the lines do.
        params.setMarginEnd(AssistantUi.dp(context, END_DP - BUTTON_SIDE_DP));
        return params;
    }

    private static void dress(@NonNull TextView button, @StringRes int says, @NonNull AssistantUi.Palette p) {
        AssistantUi.labelSmall(button, p.primary);
        button.setText(says);
        button.setBackground(AssistantUi.ripple(button.getContext(), AssistantUi.fill(Color.WHITE, AssistantUi.dp(button.getContext(), BUTTON_DP) / 2f)));
    }

    private int dp(float dp) {
        return AssistantUi.dp(getContext(), dp);
    }

    @NonNull
    private static LayoutParams wide() {
        return new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    void show(@NonNull AssistantRows.Row r, @NonNull AssistantUi.Palette p) {
        boolean same = row != null && row.key.equals(r.key);
        AssistantWork.Shows before = same ? row.shows : null;
        row = r;
        palette = p;
        AssistantWork did = r.did;
        if (did == null) return;
        boolean titled = did.hasTitle(), all = r.shows == AssistantWork.Shows.ALL;
        AssistantUi.setVisible(title, titled);
        if (titled) title.show(did, r.jobLive, !r.hides(), same, p);

        // The way to the terminal stands under all of it. Where there is but one line, that opens to it, whatever it was.
        boolean opensTerminal = r.jobOpens && r.jobGoesTo == null && !r.jobLive && !r.opensUnder;
        lines.begin(same && before == r.shows && r.jobLive);
        boolean looksIn = titled && all;
        int fill = p.stepLook;
        for (int i = 0; i < r.stands.length; i++) {
            if (!r.stands[i]) continue;
            AssistantWork.Line line = did.lines.get(i);
            if (line.isThought()) {
                lines.next("t", Thought.class, () -> new Thought(getContext())).show(r, p);
            } else if (!line.isStep()) {
                lines.next("r" + i, Remark.class, () -> new Remark(getContext())).show(line.words == null ? "" : line.words, p);
            } else {
                AssistantJob.Step step = did.job.steps.get(line.step);
                String key = AssistantThreadAdapter.pieceOf(r.messageId, r.jobFrom + line.step);
                boolean open = openSteps.contains(key);
                StepLine view = lines.next(key, StepLine.class, () -> new StepLine(getContext()));
                view.show(step, line.step, key, open, !titled, opensTerminal && !titled, p);
                looksIn |= !titled && open;
                if (!titled) fill = view.fill;
            }
        }
        lines.end();
        boolean opens = !r.asks() && (r.jobGoesTo != null || opensTerminal && looksIn);
        AssistantUi.setVisible(goes, opens);
        if (opens) {
            dress(goes, R.string.assistant_job_open, p);
            if (r.jobGoesTo != null) goes.setText(getContext().getString(R.string.assistant_job_go, r.jobGoesTo));
        }
        setPadding(0, 0, 0, titled && lines.getChildCount() > 0 && !opens ? dp(UNDER_DP) : 0);
        float[] radii = AssistantThreadAdapter.corners(this, r.starts, r.ends, r.opensUnder);
        AssistantThreadAdapter.ground(this, fill, radii);
        // What a finger lights keeps to the corners: the title is the card's top, and all of it while nothing stands under it.
        boolean alone = lines.getChildCount() == 0 && !opens;
        float[] top = radii.clone();
        if (!alone) java.util.Arrays.fill(top, 4, 8, 0f);
        title.setBackground(AssistantThreadAdapter.pressed(this, top));
        if (r.opensUnder) ground.accept(fill);
    }

    /** Whether its lines go to their new places by themselves, those that are gone included: its ground has to reach as far as they do. */
    boolean rolls() {
        return lines.rolls;
    }

    /** Opens or closes what has {@code key} in {@code open}, and the card with it. */
    private <T> void toggle(@NonNull Set<T> open, @NonNull T key) {
        if (row == null) return;
        if (!open.remove(key)) open.add(key);
        inPlace.keep(row.key, () -> show(row, palette));
    }

    /** What came of it, how many of the steps failed, and whether the rest is shown. */
    private final class Title extends LinearLayout {
        private final ImageView sign;
        private final TextView says, failed;
        private boolean open;

        Title(@NonNull Context context) {
            super(context);
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            setMinimumHeight(AssistantUi.dp(context, TITLE_DP));
            setPaddingRelative(AssistantUi.dp(context, SIGN_START_DP), AssistantUi.dp(context, 6), AssistantUi.dp(context, END_DP), AssistantUi.dp(context, 6));
            sign = new ImageView(context);
            sign.setImageResource(R.drawable.ic_assistant_chevron);
            sign.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            LayoutParams sp = new LayoutParams(AssistantUi.dp(context, SIGN_DP), AssistantUi.dp(context, SIGN_DP));
            sp.setMarginEnd(AssistantUi.dp(context, WORDS_DP - SIGN_START_DP - SIGN_DP));
            addView(sign, sp);
            says = AssistantUi.text(context);
            says.setSingleLine(true);
            says.setEllipsize(TextUtils.TruncateAt.END);
            addView(says, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            failed = AssistantUi.text(context);
            LayoutParams fp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            fp.setMarginStart(AssistantUi.dp(context, 12));
            addView(failed, fp);
        }

        void show(@NonNull AssistantWork did, boolean live, boolean open, boolean same, @NonNull AssistantUi.Palette p) {
            Context context = getContext();
            boolean touched = did.touched();
            AssistantUi.bodySmall(says, touched ? p.stepOwnInk : p.onSurface);
            String words = did.title(getResources(), live);
            AssistantUi.setText(says, words);
            says.setContentDescription(touched ? words + ". " + context.getString(R.string.assistant_step_own) : null);
            int n = did.failed();
            AssistantUi.setVisible(failed, n > 0);
            if (n > 0) {
                AssistantUi.type(failed, 13f, 18f, false, p.error);
                failed.setText(getResources().getQuantityString(R.plurals.assistant_work_failed, n, n));
            }
            sign.setColorFilter(p.onSurfaceVariant);
            float turned = open ? 0f : -90f;
            sign.animate().cancel();
            if (same && this.open != open && isAttachedToWindow() && ValueAnimator.areAnimatorsEnabled()) {
                sign.animate().rotation(turned).setDuration(AssistantThreadRide.MS).setInterpolator(AssistantThreadRide.CURVE);
            } else {
                sign.setRotation(turned);
            }
            this.open = open;
        }

        @Override
        public void onInitializeAccessibilityNodeInfo(@NonNull AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            AssistantThreadAdapter.sayTap(this, info, open);
        }
    }

    /**
     * The lines, each with the view it had: a finger on one stays there. While the newest go on, the oldest leaves at the
     * top and the rest go up to make room, instead of all being somewhere else at once.
     */
    private static final class Lines extends LinearLayout {
        private final Map<String, View> byKey = new HashMap<>();
        private final Set<String> seen = new HashSet<>();
        private final Map<View, Float> was = new HashMap<>();
        private boolean rolls, rolled;
        private int at;

        Lines(@NonNull Context context) {
            super(context);
            setOrientation(VERTICAL);
        }

        /** {@code rolls}: the same card goes on. */
        void begin(boolean rolls) {
            this.rolls = rolls && isLaidOut() && ValueAnimator.areAnimatorsEnabled();
            at = 0;
            seen.clear();
            was.clear();
            if (this.rolls) for (int i = 0; i < getChildCount(); i++) was.put(getChildAt(i), getChildAt(i).getY());
        }

        @NonNull
        <V extends View> V next(@NonNull String key, @NonNull Class<V> kind, @NonNull java.util.function.Supplier<V> makes) {
            seen.add(key);
            View view = byKey.get(key);
            if (!kind.isInstance(view)) {
                if (view != null) removeView(view);
                view = makes.get();
                byKey.put(key, view);
            }
            if (indexOfChild(view) != at) {
                if (view.getParent() == this) removeView(view);
                addView(view, at, wide());
            }
            at++;
            return kind.cast(view);
        }

        void end() {
            for (int i = getChildCount() - 1; i >= at; i--) leaves(getChildAt(i));
            byKey.keySet().retainAll(seen);
            rolled = rolls;
        }

        private void leaves(@NonNull View view) {
            Float top = was.get(view);
            removeView(view);
            if (!rolls || top == null) return;
            getOverlay().add(view);
            view.animate().translationYBy(-view.getHeight()).alpha(0f).setDuration(AssistantThreadRide.MS / 2)
                .setInterpolator(AssistantThreadRide.CURVE).withEndAction(() -> {
                    getOverlay().remove(view);
                    still(view);
                });
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            // One that leaves goes in under the title.
            setClipBounds(new android.graphics.Rect(0, 0, w, h + w));
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            super.onLayout(changed, l, t, r, b);
            if (!rolled) return;
            rolled = false;
            float by = 0f;
            for (int i = 0; i < getChildCount(); i++) {
                View view = getChildAt(i);
                Float top = was.get(view);
                // What is new comes after the line over it.
                if (top != null) by = top - view.getTop();
                if (Math.abs(by) < 1f) continue;
                view.animate().cancel();
                view.setTranslationY(by);
                view.animate().translationY(0f).setDuration(AssistantThreadRide.MS).setInterpolator(AssistantThreadRide.CURVE);
            }
            was.clear();
        }

        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            getOverlay().clear();
            for (int i = 0; i < getChildCount(); i++) still(getChildAt(i));
        }

        private static void still(@NonNull View view) {
            view.animate().cancel();
            view.setTranslationY(0f);
            view.setAlpha(1f);
        }
    }

    /** What the model said on the way to the next step. */
    private final class Remark extends LinearLayout {
        @Nullable private String shown;
        private AssistantUi.Palette in;

        Remark(@NonNull Context context) {
            super(context);
            setOrientation(VERTICAL);
            setPaddingRelative(AssistantUi.dp(context, WORDS_DP), AssistantUi.dp(context, 5), AssistantUi.dp(context, END_DP), AssistantUi.dp(context, 5));
        }

        void show(@NonNull String words, @NonNull AssistantUi.Palette p) {
            if (words.equals(shown) && p == in) return;
            shown = words;
            in = p;
            AssistantMarkdownViews.bind(this, AssistantMarkdown.parse(words), p, true, code);
        }
    }

    /** That it thought and for how long; a tap opens what. */
    private final class Thought extends LinearLayout {
        private final Line line;
        private final TextView thoughts;

        Thought(@NonNull Context context) {
            super(context);
            setOrientation(VERTICAL);
            line = new Line(context);
            addView(line, wide());
            thoughts = AssistantUi.text(context);
            thoughts.setPaddingRelative(AssistantUi.dp(context, WORDS_DP), 0, AssistantUi.dp(context, END_DP), AssistantUi.dp(context, 6));
            addView(thoughts, wide());
        }

        void show(@NonNull AssistantRows.Row r, @NonNull AssistantUi.Palette p) {
            Context context = getContext();
            boolean open = openThoughts.contains(r.messageId);
            line.icon.setImageResource(R.drawable.ic_ms_more_horiz);
            line.icon.setColorFilter(p.onSurfaceVariant);
            line.icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            TextView says = line.words(1).get(0);
            line.sans(says, true);
            says.setTextColor(p.onSurfaceVariant);
            says.setText(AssistantThreadAdapter.thinkingLabel(context, r));
            line.ends(null, 0, null);
            line.setBackground(AssistantUi.ripple(context, new ColorDrawable(Color.WHITE)));
            line.place(LINE_DP);
            line.taps(() -> toggle(openThoughts, r.messageId), true, open, open ? R.string.assistant_thinking_hide : R.string.assistant_thinking_show);
            AssistantUi.setVisible(thoughts, open);
            if (!open) return;
            AssistantUi.bodySmall(thoughts, p.onSurfaceVariant);
            AssistantUi.setText(thoughts, r.thinking);
        }
    }

    /** One step: its line, and under that the newest line of what it prints while it runs, or all of it once open. */
    private final class StepLine extends LinearLayout {
        private static final int OUTPUT_LINES = 12;
        /** One that was done sooner says nothing of its time. */
        private static final long LEAST_MS = 100L;
        private final Line line;
        private final TextView printed;
        @Nullable private AssistantDiffView diff;
        /** Its file opens; it goes back to what it was before this step, or to what the step made of it. */
        @Nullable private LinearLayout acts;
        /** What it stands on. */
        private int fill;

        StepLine(@NonNull Context context) {
            super(context);
            setOrientation(VERTICAL);
            line = new Line(context);
            addView(line, wide());
            printed = AssistantUi.mono(context, 12f);
            printed.setPaddingRelative(AssistantUi.dp(context, WORDS_DP), 0, AssistantUi.dp(context, END_DP), AssistantUi.dp(context, 6));
            addView(printed, wide());
        }

        /**
         * @param index the step's number in its card's job
         * @param alone it is all of the card, which has its colour then
         * @param leads something else opens with it
         */
        void show(@NonNull AssistantJob.Step step, int index, @NonNull String key, boolean open, boolean alone, boolean leads, @NonNull AssistantUi.Palette p) {
            Context context = getContext();
            AssistantStepLook look = AssistantStepLook.of(step, p);
            boolean refused = step.state == AssistantJob.State.REFUSED, failed = step.failed(), agent = step.kind == AssistantJob.Kind.AGENT;
            boolean runs = row.jobLive && step.state == AssistantJob.State.RUNNING;
            // One that never ran touched nothing.
            fill = refused ? p.stepLook : look.fill;
            setBackground(alone || fill == p.stepLook ? null : new ColorDrawable(fill));

            boolean fails = failed && !agent;
            line.icon.setImageResource(fails ? R.drawable.ic_assistant_close : look.icon);
            line.icon.setColorFilter(fails ? p.error : refused ? p.onSurfaceVariant : look.ink);
            line.icon.setImportantForAccessibility(look.says == 0 ? IMPORTANT_FOR_ACCESSIBILITY_NO : IMPORTANT_FOR_ACCESSIBILITY_YES);
            line.icon.setContentDescription(look.says == 0 ? null : context.getString(look.says));

            // An agent's line leads to its chat, and says what it does there now. One that was not started has none.
            Conversation.Work work = row.work.get(index);
            words(step, open, work, refused ? p.onSurfaceVariant : p.onSurface, p);
            ends(step, runs || work == Conversation.Work.WORKS, look.ink, p);

            String output = refused ? "" : step.output.trim(), change = step.file() == null ? "" : rest(step.command);
            boolean toTerminal = runs && step.isCommand() && row.jobShows, toChat = step.chat > 0L;
            Runnable tap = toChat ? () -> actions.openAgent(step.chat) : toTerminal ? actions::showTerminal : () -> toggle(openSteps, key);
            boolean more = toChat || toTerminal || leads || !output.isEmpty() || !step.builds() && !rest(step.command).isEmpty();
            line.taps(tap, more, open, toChat ? R.string.assistant_agent_open : toTerminal ? R.string.assistant_job_show_terminal
                : open ? R.string.assistant_job_hide : R.string.assistant_job_show);
            line.setBackground(alone ? AssistantThreadAdapter.pressed(this, AssistantThreadAdapter.corners(this, row.starts, row.ends, row.opensUnder))
                : AssistantUi.ripple(context, new ColorDrawable(Color.WHITE)));
            line.place(alone ? ONE_LINE_DP : LINE_DP);

            boolean changed = open && !change.isEmpty();
            if (changed && diff == null) addView(diff = new AssistantDiffView(context, AssistantUi.dp(context, WORDS_DP), AssistantUi.dp(context, END_DP)), 1, wide());
            if (diff != null) AssistantUi.setVisible(diff, changed);
            if (changed) diff.show(change, p);
            boolean goesBack = open && step.earlier != null && !row.jobLive;
            java.io.File file = open && step.path != null && step.state == AssistantJob.State.DONE ? new java.io.File(step.path) : null;
            boolean opens = file != null && AssistantFiles.opens(getContext(), file);
            if ((goesBack || opens) && acts == null) {
                acts = new LinearLayout(context);
                for (int i = 0; i < 2; i++) acts.addView(button(context));
                addView(acts, atEnd(context));
            }
            if (acts != null) AssistantUi.setVisible(acts, goesBack || opens);
            if (goesBack || opens) {
                TextView opener = (TextView) acts.getChildAt(0), back = (TextView) acts.getChildAt(1);
                AssistantUi.setVisible(opener, opens);
                dress(opener, R.string.action_hyperlink_open, p);
                opener.setOnClickListener(v -> actions.openFile(file));
                AssistantUi.setVisible(back, goesBack);
                dress(back, goesBack && step.earlier.isBack ? R.string.assistant_card_apply : R.string.assistant_skill_put_back, p);
                long message = row.messageId;
                int at = row.jobFrom + index;
                back.setOnClickListener(v -> actions.swapEarlier(message, at));
            }

            boolean newest = runs && !open && !row.jobTaken && step.isCommand(), prints = !output.isEmpty() && (open || newest);
            AssistantUi.setVisible(printed, prints);
            if (!prints) return;
            printed.setTextColor(p.onSurfaceVariant);
            printed.setSingleLine(newest);
            printed.setEllipsize(newest ? TextUtils.TruncateAt.END : null);
            String[] all = output.split("\n");
            int from = Math.max(0, all.length - (newest ? 1 : OUTPUT_LINES));
            AssistantUi.setText(printed, newest ? all[from].trim() : String.join("\n", java.util.Arrays.asList(all).subList(from, all.length)));
        }

        /** All of {@code command} but its first line. */
        @NonNull
        private String rest(@NonNull String command) {
            int first = command.trim().indexOf('\n');
            return first < 0 ? "" : command.trim().substring(first + 1);
        }

        private void words(@NonNull AssistantJob.Step step, boolean open, @Nullable Conversation.Work work, int ink, @NonNull AssistantUi.Palette p) {
            Context context = getContext();
            String command = step.command.trim();
            boolean plan = step.kind == AssistantJob.Kind.PLAN, sans = plan || step.kind == AssistantJob.Kind.SETTING || step.isAbroad()
                || step.kind == AssistantJob.Kind.AGENT;
            // Each pane it sets up has its line; of anything else the first one names it.
            String[] all = command.split("\n", step.builds() && !open ? -1 : 2);
            java.util.List<TextView> words = line.words(step.builds() && !open ? all.length : 1);
            for (int i = 0; i < words.size(); i++) {
                TextView each = words.get(i);
                line.sans(each, sans);
                each.setTextColor(ink);
                boolean whole = open || step.kind == AssistantJob.Kind.AGENT;
                each.setSingleLine(!whole);
                each.setMaxLines(whole ? Integer.MAX_VALUE : 1);
                each.setEllipsize(whole ? null : TextUtils.TruncateAt.MIDDLE);
                if (step.kind == AssistantJob.Kind.AGENT) agent(each, all, work, step.failed(), p);
                else if (step.builds() && !open) each.setText((i + 1) + "  " + all[i]);
                else if (plan && open) each.setText(AssistantPlanView.steps(context, command, p, true));
                else if (open && step.file() == null) AssistantAskView.words(step, each);
                else each.setText(open || sans ? all[0] : AssistantWork.inShort(step.file() == null ? command : all[0]));
            }
        }

        /** Who it is, and under that what it does now, or else what it was given. In the colour in which the list of chats marks it. */
        private void agent(@NonNull TextView in, @NonNull String[] lines, @Nullable Conversation.Work work, boolean failed, @NonNull AssistantUi.Palette p) {
            @StringRes int now = work != null ? AssistantThreadAdapter.saysOf(work) : failed ? R.string.assistant_inbox_failed : 0;
            int marked = now == R.string.assistant_chat_asks ? p.primary : now == R.string.assistant_inbox_failed ? p.error : 0;
            String under = now != 0 ? getContext().getString(now) : lines.length > 1 ? lines[1].trim().split("\n", 2)[0] : "";
            in.setMaxLines(under.isEmpty() ? 1 : 2);
            in.setEllipsize(TextUtils.TruncateAt.END);
            SpannableStringBuilder out = new SpannableStringBuilder(lines[0]);
            if (!under.isEmpty()) {
                int from = out.append('\n').length();
                out.append(under).setSpan(new ForegroundColorSpan(marked != 0 ? marked : p.onSurfaceVariant), from, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                if (marked != 0) out.setSpan(new StyleSpan(Typeface.BOLD), from, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            in.setText(out);
        }

        /** How it went, at the line's end: the code it failed with, the lines it changed, or its time. */
        private void ends(@NonNull AssistantJob.Step step, boolean runs, int ink, @NonNull AssistantUi.Palette p) {
            Context context = getContext();
            line.runs(runs, ink);
            if (runs) {
                line.ends(null, 0, null);
            } else if (step.state == AssistantJob.State.REFUSED) {
                line.ends(context.getString(R.string.assistant_job_refused), p.onSurfaceVariant, null);
            } else if (step.kind == AssistantJob.Kind.AGENT) {
                line.ends(null, 0, null);
            } else if (step.state == AssistantJob.State.STOPPED) {
                line.ends(context.getString(R.string.assistant_stopped), p.onSurfaceVariant, null);
            } else if (step.failed()) {
                boolean code = step.isCommand();
                line.ends(code ? context.getString(R.string.assistant_work_code, step.exitCode) : context.getString(R.string.assistant_inbox_failed), p.error,
                    code ? context.getString(R.string.assistant_job_failed, step.exitCode) : null);
            } else if (step.earlier != null && step.earlier.isBack) {
                line.ends(context.getString(R.string.assistant_card_undone), p.onSurfaceVariant, null);
            } else if (step.plus > 0 || step.minus > 0) {
                line.ends((step.plus > 0 ? "+" + step.plus : "") + (step.plus > 0 && step.minus > 0 ? " " : "") + (step.minus > 0 ? "−" + step.minus : ""),
                    p.onSurfaceVariant, context.getString(R.string.assistant_work_lines, step.plus, Math.max(0, step.minus)));
            } else if (step.isCommand() && step.tookMs >= LEAST_MS) {
                line.ends(TerminalStep.time(step.tookMs), p.onSurfaceVariant, null);
            } else {
                line.ends(null, 0, null);
            }
        }
    }

    /** An icon, a few words beside it and how it went. */
    private static final class Line extends LinearLayout {
        private final ImageView icon;
        private final LinearLayout words;
        private final TextView end;
        private final ProgressBar runs;
        private boolean opens;
        @StringRes private int does;

        Line(@NonNull Context context) {
            super(context);
            setBaselineAligned(false);
            icon = new ImageView(context);
            LayoutParams ip = new LayoutParams(AssistantUi.dp(context, ICON_DP), AssistantUi.dp(context, ICON_DP));
            ip.setMarginEnd(AssistantUi.dp(context, WORDS_DP - ICON_START_DP - ICON_DP));
            addView(icon, ip);
            words = new LinearLayout(context);
            words.setOrientation(VERTICAL);
            addView(words, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            end = AssistantUi.text(context);
            end.setTextSize(13f);
            end.setFontFeatureSettings("tnum");
            end.setGravity(Gravity.CENTER_VERTICAL);
            LayoutParams ep = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ep.setMarginStart(AssistantUi.dp(context, 12));
            addView(end, ep);
            runs = new ProgressBar(context);
            runs.setIndeterminate(true);
            runs.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            LayoutParams rp = new LayoutParams(AssistantUi.dp(context, 14), AssistantUi.dp(context, 14));
            rp.setMarginStart(AssistantUi.dp(context, 12));
            addView(runs, rp);
            runs(false, 0);
        }

        /** {@code count} views for words under each other. */
        @NonNull
        java.util.List<TextView> words(int count) {
            if (words.getChildCount() > count) words.removeViews(count, words.getChildCount() - count);
            while (words.getChildCount() < count) {
                TextView line = AssistantUi.mono(getContext(), 13f);
                // As much room over its letters as under them, or they stand high in the line.
                line.setIncludeFontPadding(false);
                words.addView(line, wide());
            }
            java.util.List<TextView> all = new java.util.ArrayList<>();
            for (int i = 0; i < count; i++) all.add((TextView) words.getChildAt(i));
            return all;
        }

        /** Words the user would say, or as they are typed. */
        void sans(@NonNull TextView line, boolean sans) {
            line.setTypeface(sans ? Typeface.DEFAULT : Typeface.MONOSPACE);
            line.setTextSize(sans ? 14f : 13f);
        }

        void ends(@Nullable String says, int ink, @Nullable String aloud) {
            AssistantUi.setVisible(end, says != null);
            if (says == null) return;
            AssistantUi.setText(end, says);
            end.setTextColor(ink);
            end.setContentDescription(aloud);
        }

        void runs(boolean now, int ink) {
            AssistantUi.setVisible(runs, now);
            if (now) runs.setIndeterminateTintList(ColorStateList.valueOf(ink));
        }

        /** Stands everything beside the first line of the words, however large those are, in a line at least {@code highDp} high. */
        void place(int highDp) {
            Context context = getContext();
            int high = ((TextView) words.getChildAt(0)).getLineHeight(), of = AssistantUi.dp(context, ICON_DP), first = Math.max(high, of);
            int over = Math.max(AssistantUi.dp(context, 6), (AssistantUi.dp(context, highDp) - first) / 2);
            setPaddingRelative(AssistantUi.dp(context, ICON_START_DP), over, AssistantUi.dp(context, END_DP), over);
            words.setPadding(0, (first - high) / 2, 0, (first - high) / 2);
            end.setMinHeight(first);
            icon.setTranslationY((first - of) / 2f);
            runs.setTranslationY((first - AssistantUi.dp(context, 14)) / 2f);
        }

        /**
         * @param more there is more than the line shows, besides what may not fit
         * @param does what a tap does, for who hears the page
         */
        void taps(@NonNull Runnable tap, boolean more, boolean open, @StringRes int does) {
            this.does = does;
            opens = more || open;
            setOnClickListener(v -> tap.run());
            setClickable(opens);
        }

        @Override
        public void onInitializeAccessibilityNodeInfo(@NonNull AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            if (does != 0) AssistantThreadAdapter.sayTap(this, info, does);
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            super.onLayout(changed, l, t, r, b);
            // A tap on a line that did not fit opens the rest of it.
            if (hasOnClickListeners()) setClickable(opens || isCut());
        }

        private boolean isCut() {
            for (int i = 0; i < words.getChildCount(); i++) {
                Layout text = ((TextView) words.getChildAt(i)).getLayout();
                if (text != null && text.getLineCount() > 0 && text.getEllipsisCount(text.getLineCount() - 1) > 0) return true;
            }
            return false;
        }
    }
}
