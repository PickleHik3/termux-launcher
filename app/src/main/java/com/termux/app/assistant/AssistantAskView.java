package com.termux.app.assistant;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.button.MaterialButton;
import com.termux.R;
import com.termux.app.assistant.cursor.CursorView;
import com.termux.app.controlbar.DockAssistant;

import java.util.List;

/**
 * A step the agent asks the user about, over the text field ({@link AssistantComposer}): its icon, all of it, and the
 * answers in one row, which say what is asked. Over it stands only where it would run, if that is not the
 * Assistant's own terminal. A long command scrolls over the buttons, which stay in view. Where the user is to choose
 * it is the question, and under it a row for each answer; those with a picture stand side by side, each under its own.
 */
final class AssistantAskView extends LinearLayout {

    interface Answers {
        void answer(long messageId, int step, @NonNull AssistantApprovals.Answer answer);

        /** One of the answers of a step that has the user choose. */
        void choose(long messageId, int step, @NonNull String choice);
    }

    /** What is asked, and by which step of which answer. */
    static final class Question {
        final long messageId;
        final int step;
        @NonNull final AssistantJob.Step what;
        /** The model that gets to see what an app shows. */
        @NonNull final String model;
        /** The coding agent that asks; null for the Assistant. */
        @Nullable final String agent;

        Question(long messageId, int step, @NonNull AssistantJob.Step what, @NonNull String model) {
            this(messageId, step, what, model, null);
        }

        Question(long messageId, int step, @NonNull AssistantJob.Step what, @NonNull String model, @Nullable String agent) {
            this.agent = agent;
            this.messageId = messageId;
            this.step = step;
            this.what = what;
            this.model = model;
        }

        boolean same(@Nullable Question o) {
            // Whose chat it is can be known later than what is asked there.
            return o != null && messageId == o.messageId && step == o.step && what.command.equals(o.what.command)
                && java.util.Objects.equals(agent, o.agent);
        }
    }

    private static final java.util.concurrent.Executor IO = java.util.concurrent.Executors.newSingleThreadExecutor(r -> AssistantEngine.daemon(r, "assistant-asks"));

    /** How far in from its sides the buttons stand, dp. */
    static final int SIDE_DP = 12;
    private static final int MARK_DP = 24, WORDS_DOWN_DP = 2;
    private static final float ANSWER_SP = 14f;
    /** The answers of a choice stand apart from the ends as the buttons do, and this far from each other. */
    private static final int CHOICE_DP = 48, CHOICE_GAP_DP = 3, CHOICE_RADIUS_DP = 12, CHOICE_SIDE_DP = 14, STOP_DP = 40;
    /** An answer with a picture: how high that is, how low it goes so that its words are in view, and what is round it. */
    private static final float SHOWN_HIGH_DP = 280f, SHOWN_LEAST_DP = 88f, SHOWN_GAP_DP = 8f, SHOWN_ROUND_DP = 6f;
    /** What an answer says, beside its picture on a low screen: under it the picture would have half the height. */
    private static final float SHOWN_BESIDE_DP = 148f;
    /** As wide as a sentence under a picture needs, or it takes the picture's height in lines of two words. */
    private static final float SHOWN_SENTENCE_DP = 176f;
    /** So far over the end of the answers it stands over the field's round button, which ends an answer at any other time. */
    private static final float OVER_END_DP = SIDE_DP - (48 - STOP_DP) / 2f;
    /** The next question comes in the last one's place: taps meant for that one do nothing yet. */
    static final long READ_MS = 700L;

    /** Which of the user's terminals or Workspaces it is for; gone where that is neither. */
    private final TextView place;
    private final CursorView mark;
    private final TextView command;
    private final Command block;
    /** What a delete takes, at the end of the command's first line. */
    private final TextView takes;
    private final AssistantAnswerRow answers;
    private final MaterialButton refuse, run, allow;
    /** What the user is to choose, with {@link #stop} at its end, and the answers. */
    private final LinearLayout title, choices;
    private final TextView chooses;
    /** The step's sign, what scrolls, and what it takes. */
    private final LinearLayout asked;
    private final AssistantPictures pictures = new AssistantPictures(IO);
    /** The answers that are shown, which scroll sideways; null where they are words. */
    @Nullable private AssistantPicturesView shown;
    /** Ends the answer, where the round button of the field is the microphone's while the user is to choose. */
    private final ImageButton stop;
    /** The same for a command, a file or a setting, at the end of its first line. */
    private final ImageButton end;
    @NonNull private final Answers listener;
    @Nullable private Runnable onStop;
    /** What is asked, in its scroll. */
    private final LinearLayout said;
    /** It stands in a window of its own, which is never as wide as a screen on its side. */
    private boolean narrow;
    @Nullable private Question question;
    private long since;
    private AssistantUi.Palette palette;

    /** Away from its chat a tap on what is asked leads there. */
    void setOnAsked(@NonNull Runnable opens) {
        for (View each : new View[] {asked, said}) each.setOnClickListener(v -> opens.run());
    }

    /** {@code onPage}: it stands on the Assistant's page, where its sign is the cursor alone. */
    AssistantAskView(@NonNull Context context, @NonNull Answers listener, boolean onPage) {
        super(context);
        this.listener = listener;
        setOrientation(VERTICAL);
        // What the user is to choose reaches into it.
        setClipToPadding(false);
        asked = new LinearLayout(context);
        mark = onPage ? new CursorView(context, MARK_DP) : CursorView.inBubble(context, MARK_DP);
        int size = AssistantUi.dp(context, MARK_DP);
        LayoutParams mp = new LayoutParams(size, size);
        mp.setMarginEnd(AssistantUi.dp(context, 10));
        asked.addView(mark, mp);
        LinearLayout words = new LinearLayout(context);
        words.setOrientation(VERTICAL);
        // The first line's middle is the icon's.
        words.setPadding(0, AssistantUi.dp(context, WORDS_DOWN_DP), 0, 0);
        place = AssistantUi.text(context);
        LayoutParams pp = wide();
        pp.bottomMargin = AssistantUi.dp(context, 2);
        words.addView(place, pp);
        command = AssistantUi.mono(context, 14f);
        title = new LinearLayout(context);
        chooses = AssistantUi.text(context);
        // The first line's middle is the button's, and there is as much room without one.
        int beside = AssistantUi.dp(context, (STOP_DP - 22) / 2f);
        chooses.setPadding(0, beside, 0, beside);
        title.addView(chooses, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        stop = AssistantUi.iconButton(context, R.drawable.ic_assistant_stop, R.string.assistant_stop, android.graphics.Color.WHITE, 18f, STOP_DP);
        stop.setOnClickListener(v -> {
            if (onStop != null) onStop.run();
        });
        title.addView(stop, new LayoutParams(AssistantUi.dp(context, STOP_DP), AssistantUi.dp(context, STOP_DP)));
        choices = new LinearLayout(context);
        choices.setOrientation(VERTICAL);
        LinearLayout all = new LinearLayout(context);
        all.setOrientation(VERTICAL);
        all.addView(command, wide());
        all.addView(title, wide());
        LayoutParams cp = wide();
        cp.setMarginEnd(AssistantUi.dp(context, OVER_END_DP));
        all.addView(choices, cp);
        block = new Command(context, all);
        said = all;
        words.addView(block, wide());
        asked.addView(words, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        takes = AssistantUi.text(context);
        takes.setPaddingRelative(AssistantUi.dp(context, 10), AssistantUi.dp(context, WORDS_DOWN_DP), 0, 0);
        takes.setFontFeatureSettings("tnum");
        asked.addView(takes, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        end = AssistantUi.iconButton(context, R.drawable.ic_assistant_stop, R.string.assistant_stop, android.graphics.Color.WHITE, 18f, STOP_DP);
        end.setOnClickListener(v -> {
            if (onStop != null) onStop.run();
        });
        LayoutParams ep = new LayoutParams(AssistantUi.dp(context, STOP_DP), AssistantUi.dp(context, STOP_DP));
        // Its middle is the first line's, and its glyph ends where the buttons do.
        ep.topMargin = -AssistantUi.dp(context, (STOP_DP - MARK_DP) / 2f - WORDS_DOWN_DP);
        ep.bottomMargin = ep.topMargin;
        ep.setMarginEnd(-AssistantUi.dp(context, (STOP_DP - 18) / 2f - 2));
        asked.addView(end, ep);
        addView(asked, wide());
        answers = new AssistantAnswerRow(context);
        refuse = AssistantUi.pill(context);
        run = AssistantUi.pill(context);
        allow = AssistantUi.pill(context);
        allow.setText(R.string.assistant_job_allow_chat);
        for (MaterialButton b : new MaterialButton[] {refuse, run, allow}) answers.addView(b);
        LayoutParams ap = wide();
        ap.topMargin = AssistantUi.dp(context, 6);
        addView(answers, ap);
        refuse.setOnClickListener(v -> answer(AssistantApprovals.Answer.REFUSE));
        run.setOnClickListener(v -> answer(AssistantApprovals.Answer.RUN));
        allow.setOnClickListener(v -> answer(AssistantApprovals.Answer.ALLOW_CHAT));
        setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        setVisibility(GONE);
    }

    private static LayoutParams wide() {
        return new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private void answer(@NonNull AssistantApprovals.Answer answer) {
        Question asked = question;
        if (asked != null && isRead()) listener.answer(asked.messageId, asked.step, answer);
    }

    private boolean isRead() {
        return SystemClock.uptimeMillis() - since >= READ_MS;
    }

    void setNarrow() {
        narrow = true;
    }

    /** The user can end the answer here. */
    void setOnStop(@NonNull Runnable stop) {
        onStop = stop;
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
        else pictures.letGo();
        return true;
    }

    boolean asks() {
        return question != null;
    }

    /** Whether the user is to choose, and can also say it in their own words. */
    boolean asksToChoose() {
        return question != null && question.what.kind == AssistantJob.Kind.CHOICE;
    }

    private void fill(@NonNull Question q) {
        Context c = getContext();
        AssistantJob.Step what = q.what;
        boolean choice = asksToChoose();
        for (View each : new View[] {mark, command, answers}) AssistantUi.setVisible(each, !choice);
        for (View each : new View[] {title, choices}) AssistantUi.setVisible(each, choice);
        AssistantUi.setVisible(end, !choice && onStop != null);
        // What scrolls is wider than the answers in it: the stop and the scroll bar stand beside them.
        LayoutParams lp = (LayoutParams) asked.getLayoutParams();
        lp.setMarginEnd(choice ? -AssistantUi.dp(c, OVER_END_DP) : 0);
        asked.setLayoutParams(lp);
        if (choice) {
            fillChoices(q);
            return;
        }
        boolean changes = changes(what), phone = what.isAbroad();
        AssistantUi.setVisible(place, q.agent != null || !changes && what.kind != AssistantJob.Kind.PROGRAM && what.workspace != null);
        place.setText(q.agent != null ? q.agent : asks(what));
        // A setting is named as Settings names it, not as something typed.
        command.setTypeface(what.kind == AssistantJob.Kind.SETTING || what.kind == AssistantJob.Kind.AGENT || phone ? Typeface.DEFAULT : Typeface.MONOSPACE);
        words(what, command);
        if (what.kind == AssistantJob.Kind.FILE && palette != null) command.setText(changed(command.getText()));
        if (phone) command.setText(android.text.TextUtils.concat(command.getText(), quiet("\n" + c.getString(what.kind == AssistantJob.Kind.WEB ? R.string.assistant_web_sent : R.string.assistant_phone_sent, q.model))));
        run.setText(runs(what));
        refuse.setText(refuses(changes, phone));
        AssistantUi.setVisible(allow, what.yes == AssistantJob.Yes.EITHER);
        AssistantUi.setVisible(takes, what.takes != null);
        if (what.takes != null) takes.setText(takes(c, what));
        dress(what);
        fitScreen();
    }

    /** {@code q} for the Dock's widget, which asks it with these three answers or leaves it to a place with more room: {@code above} the rows or not. */
    @NonNull
    static DockAssistant.Ask forWidget(@NonNull Context c, @NonNull Question q, boolean above) {
        AssistantJob.Step what = q.what;
        boolean changes = changes(what), phone = what.isAbroad();
        // Which place it is for, what a file loses, who sees a page: more than a command and its answers.
        boolean whole = what.kind != AssistantJob.Kind.COMMAND && what.kind != AssistantJob.Kind.PROGRAM && what.kind != AssistantJob.Kind.SETTING
            || q.agent != null || what.builds() || what.kind == AssistantJob.Kind.COMMAND && what.workspace != null;
        return new DockAssistant.Ask(q.messageId, q.step, what.kind == AssistantJob.Kind.CHOICE ? what.asked() : what.command.trim(), what.isCommand(), what.takes == null ? "" : takes(c, what), what.loses(),
            c.getString(refuses(changes, phone)), c.getString(runs(what)), what.yes != AssistantJob.Yes.EITHER ? "" : c.getString(R.string.assistant_job_allow_chat), whole, above);
    }

    private static boolean changes(@NonNull AssistantJob.Step what) {
        return what.kind == AssistantJob.Kind.FILE || what.kind == AssistantJob.Kind.SETTING;
    }

    @androidx.annotation.StringRes
    private static int runs(@NonNull AssistantJob.Step what) {
        return what.yes == AssistantJob.Yes.CHAT ? R.string.assistant_job_allow_launcher : what.isAbroad() ? R.string.assistant_phone_allow : changes(what) ? R.string.assistant_job_change : R.string.assistant_job_run;
    }

    @androidx.annotation.StringRes
    private static int refuses(boolean changes, boolean phone) {
        return phone ? R.string.assistant_phone_refuse : changes ? R.string.assistant_job_refuse_change : R.string.assistant_job_refuse;
    }

    @NonNull
    private static String takes(@NonNull Context c, @NonNull AssistantJob.Step what) {
        return c.getString(R.string.assistant_ask_takes, c.getResources().getQuantityString(R.plurals.assistant_storage_file_count, what.takes.files,
            what.takes.files), android.text.format.Formatter.formatShortFileSize(c, what.takes.bytes));
    }

    /** The question, and a row for each answer. */
    private void fillChoices(@NonNull Question q) {
        Context c = getContext();
        AssistantUi.setVisible(place, q.agent != null);
        place.setText(q.agent);
        place.setContentDescription(null);
        AssistantUi.setVisible(takes, false);
        AssistantUi.setVisible(stop, onStop != null);
        fitScreen();
        chooses.setText(q.what.question());
        // With no stop beside it the question ends where the answers do.
        chooses.setPaddingRelative(0, chooses.getPaddingTop(), onStop == null ? AssistantUi.dp(c, OVER_END_DP) : 0, chooses.getPaddingBottom());
        choices.removeAllViews();
        shown = null;
        if (palette == null) return;
        AssistantUi.typeWeight(chooses, 16f, 22f, 600, palette.onSurface);
        AssistantUi.tint(stop, palette.onSurfaceVariant);
        List<String> all = q.what.choices();
        if (all.stream().anyMatch(each -> picture(each) != null)) choices.addView(shown = new AssistantPicturesView(c, 0f, SHOWN_GAP_DP), wide());
        int number = 0;
        for (String each : all) {
            String[] said = each.split("\t", 3);
            String means = said.length > 1 ? said[1] : "";
            LinearLayout words = words(++number, said[0], means);
            LayoutParams lp = wide();
            if (shown != null) {
                words.setGravity(android.view.Gravity.TOP);
                shown.add(answers(shown(picture(each), words, !means.isEmpty()), said[0], means, SHOWN_ROUND_DP + AssistantPictureView.CORNER_DP));
                continue;
            }
            lp.topMargin = number == 1 ? 0 : AssistantUi.dp(c, CHOICE_GAP_DP);
            words.setMinimumHeight(AssistantUi.dp(c, CHOICE_DP));
            choices.addView(answers(words, said[0], means, CHOICE_RADIUS_DP), lp);
        }
    }

    /** The file of the picture that shows an answer; null where it has none. */
    @Nullable
    private static String picture(@NonNull String choice) {
        String[] said = choice.split("\t", 3);
        return said.length == 3 ? said[2] : null;
    }

    /** {@code words}, which may be {@code sentences}, under their picture, or beside it where the screen is low. */
    @NonNull
    private AssistantPicturesView.Cell shown(@Nullable String file, @NonNull View words, boolean sentences) {
        Context c = getContext();
        AssistantPictureView picture = file == null ? null : new AssistantPictureView(c, SHOWN_HIGH_DP);
        AssistantPicturesView.Cell cell = new AssistantPicturesView.Cell(c, picture, picture != null && isLow() ? SHOWN_BESIDE_DP : 0f,
            sentences ? SHOWN_SENTENCE_DP * Math.max(1f, getResources().getConfiguration().fontScale) : AssistantPicturesView.LEAST_DP);
        int round = AssistantUi.dp(c, SHOWN_ROUND_DP);
        cell.setPadding(round, round, round, round);
        cell.addView(words, wide());
        if (picture == null) return cell;
        picture.setBackgroundColor(palette.surfaceHigh);
        pictures.show(picture, file, picture.highPx(), true);
        return cell;
    }

    /** What an answer says, with its number. */
    @NonNull
    private LinearLayout words(int number, @NonNull String says, @NonNull String means) {
        Context c = getContext();
        LinearLayout row = new LinearLayout(c);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        int side = AssistantUi.dp(c, shown == null ? CHOICE_SIDE_DP : SHOWN_ROUND_DP), over = AssistantUi.dp(c, 8);
        row.setPaddingRelative(side, over, side, over);
        TextView count = AssistantUi.text(c);
        AssistantUi.type(count, 16f, 22f, false, palette.onSurfaceVariant);
        count.setText(String.format(java.util.Locale.getDefault(), "%d", number));
        count.setMinWidth(AssistantUi.dp(c, 20));
        row.addView(count);
        LinearLayout words = new LinearLayout(c);
        words.setOrientation(VERTICAL);
        TextView label = AssistantUi.text(c);
        AssistantUi.type(label, 16f, 22f, false, palette.onSurface);
        label.setText(says);
        words.addView(label, wide());
        row.addView(words, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (means.isEmpty()) return row;
        TextView meaning = AssistantUi.text(c);
        AssistantUi.bodySmall(meaning, palette.onSurfaceVariant);
        meaning.setText(means);
        if (shown == null) {
            words.addView(meaning, wide());
            return row;
        }
        // Under a picture there is no width to spare for standing clear of the number.
        LinearLayout under = new LinearLayout(c);
        under.setOrientation(VERTICAL);
        under.setPaddingRelative(side, over, side, over);
        row.setPadding(0, 0, 0, 0);
        row.setGravity(android.view.Gravity.TOP);
        under.addView(row, wide());
        LayoutParams below = wide();
        below.topMargin = AssistantUi.dp(c, 2);
        under.addView(meaning, below);
        return under;
    }

    /** {@code row} as a button that gives the answer {@code says}. */
    @NonNull
    private <T extends View> T answers(@NonNull T row, @NonNull String says, @NonNull String means, float roundDp) {
        row.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(
            androidx.core.graphics.ColorUtils.setAlphaComponent(palette.onSurface, 31)),
            AssistantUi.fill(androidx.core.graphics.ColorUtils.setAlphaComponent(palette.onSurface, 20), AssistantUi.dp(this, roundDp)), null));
        row.setContentDescription(means.isEmpty() ? says : says + ". " + means);
        androidx.core.view.ViewCompat.setAccessibilityDelegate(row, new androidx.core.view.AccessibilityDelegateCompat() {
            @Override public void onInitializeAccessibilityNodeInfo(@NonNull View host, @NonNull androidx.core.view.accessibility.AccessibilityNodeInfoCompat info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(android.widget.Button.class.getName());
            }
        });
        row.setOnClickListener(v -> {
            Question asked = question;
            if (asked != null && isRead()) listener.choose(asked.messageId, asked.step, says);
        });
        return row;
    }

    /** The question in words: over the command where it names a place, else for the ear alone. */
    @NonNull
    private String asks(@NonNull AssistantJob.Step what) {
        Context c = getContext();
        return what.isAbroad() ? c.getString(R.string.assistant_phone_ask)
            : what.kind == AssistantJob.Kind.SETTING ? c.getString(R.string.assistant_job_ask_setting)
            : what.kind == AssistantJob.Kind.FILE ? c.getString(R.string.assistant_job_ask_file)
            : what.kind == AssistantJob.Kind.PROGRAM ? c.getString(R.string.assistant_job_ask_command)
            : what.kind == AssistantJob.Kind.AGENT ? c.getString(R.string.assistant_job_ask_agent)
            : what.workspace == null ? c.getString(R.string.assistant_job_ask)
            : c.getString(what.builds() ? R.string.assistant_job_ask_build
                : what.usersOwn ? R.string.assistant_job_ask_yours : R.string.assistant_job_ask_in, what.workspace);
    }

    /** Its sign and the button that says yes: red where something is lost. */
    private void dress(@NonNull AssistantJob.Step what) {
        if (palette == null) return;
        AssistantStepLook look = AssistantStepLook.of(what, palette);
        boolean marked = look.says != 0;
        mark.show(DockAssistant.State.ASKS, what.loses() ? palette.stepLoseInk : palette.stepOwnInk);
        AssistantUi.tint(end, palette.onSurface);
        // The colour and the buttons are for the eye; this is the same for the ear.
        String said = (question != null && question.agent != null ? question.agent + ". " : "")
            + (marked ? getContext().getString(look.says) + ". " : "") + asks(what);
        place.setContentDescription(said);
        command.setContentDescription(place.getVisibility() == VISIBLE ? null : said + " " + command.getText());
        if (what.loses()) AssistantUi.filledToLose(run, palette);
        else AssistantUi.filled(run, palette);
        run.setTextSize(ANSWER_SP);
    }

    /** Who gets to see an app's screen: said with the question whether they may. */
    @NonNull
    private CharSequence quiet(@NonNull String said) {
        android.text.SpannableString out = new android.text.SpannableString(said);
        if (palette != null) out.setSpan(new android.text.style.ForegroundColorSpan(palette.onSurfaceVariant), 0, said.length(),
            android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return out;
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

    /** The room round it; less on a low screen. */
    private void fitScreen() {
        boolean low = isLow();
        int side = AssistantUi.dp(this, SIDE_DP);
        int over = asksToChoose() ? 0 : low ? 6 : 10;
        setPadding(side, AssistantUi.dp(this, 5 + over), side, AssistantUi.dp(this, low ? 5 : 8));
        // Beside the first line, however large the words are.
        android.graphics.Paint.FontMetrics first = (place.getVisibility() == VISIBLE ? place : command).getPaint().getFontMetrics();
        float middle = AssistantUi.dp(this, WORDS_DOWN_DP) + (first.descent - first.ascent) / 2f - AssistantUi.dp(this, MARK_DP) / 2f;
        mark.setTranslationY(middle);
        end.setTranslationY(middle - AssistantUi.dp(this, WORDS_DOWN_DP));
        ((LayoutParams) answers.getLayoutParams()).topMargin = AssistantUi.dp(this, low ? 2 : 6);
        block.leastPx = AssistantUi.dp(this, asksToChoose() ? low ? LEAST_CHOICE_LOW_DP : LEAST_CHOICE_DP : low ? LEAST_LOW_DP : LEAST_DP);
        block.setFadingEdgeLength(AssistantUi.dp(this, low ? 7 : 28));
    }

    /** Turned on its side: no line to spare. */
    private boolean isLow() {
        Configuration screen = getResources().getConfiguration();
        return !narrow && screen.screenHeightDp < 480 && screen.screenWidthDp >= 600;
    }

    @Override
    protected void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (showsPictures()) fill(question);
        else fitScreen();
    }

    void setPalette(@NonNull AssistantUi.Palette p) {
        palette = p;
        AssistantUi.typeWeight(place, 14f, 20f, 600, p.onSurface);
        command.setTextColor(p.onSurface);
        AssistantUi.type(takes, 13f, 18f, false, p.error);
        // As high as the command's own lines.
        takes.setLineSpacing(0f, 1f);
        for (MaterialButton b : new MaterialButton[] {refuse, allow}) {
            AssistantUi.tonal(b, p);
            b.setTextSize(ANSWER_SP);
        }
        if (question != null) fill(question);
    }

    /** Whether its answers have pictures, which are worth the room there is. */
    boolean showsPictures() {
        return shown != null && asksToChoose();
    }

    /** Measured {@code overPx} too tall for its room: pictures give that up first, then the command, each down to its least. */
    boolean giveUp(int overPx) {
        if (showsPictures()) {
            int high = shown.highest(), least = AssistantUi.dp(this, SHOWN_LEAST_DP);
            if (high > least && shown.setHigh(Math.max(least, high - overPx))) {
                block.relay(shown);
                return true;
            }
        }
        return block.setMost(Math.max(block.leastPx, block.getMeasuredHeight() - overPx));
    }

    /** All of the command again, before a measure. */
    boolean takeAll() {
        boolean higher = shown != null && shown.setHigh(Integer.MAX_VALUE);
        if (higher) block.relay(shown);
        return higher | block.setMost(Integer.MAX_VALUE);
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
    /** The question, one answer, and that there are more; on a low screen as much as leaves the field whole over the keyboard. */
    private static final int LEAST_CHOICE_DP = 120, LEAST_CHOICE_LOW_DP = 100;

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
            relay(this);
            return true;
        }

        /** What {@code from} stands in is measured afresh with it. */
        void relay(@NonNull View from) {
            for (View at = from; at != AssistantAskView.this; at = (View) at.getParent()) at.forceLayout();
            AssistantAskView.this.forceLayout();
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            super.onMeasure(widthSpec, mostPx == Integer.MAX_VALUE ? heightSpec
                : MeasureSpec.makeMeasureSpec(mostPx, MeasureSpec.AT_MOST));
        }

        /** Answers that scroll sideways themselves keep a finger that moves across. */
        private boolean isOverPictures(@NonNull MotionEvent e) {
            return shown != null && shown.isShown() && (shown.canScrollHorizontally(1) || shown.canScrollHorizontally(-1))
                && e.getY() + getScrollY() >= choices.getTop();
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
                    if (!isOverPictures(e) && across > Math.abs(e.getY() - downY) && across > ViewConfiguration.get(getContext()).getScaledTouchSlop()) {
                        getParent().requestDisallowInterceptTouchEvent(false);
                    }
                }
            }
            return super.dispatchTouchEvent(e);
        }
    }
}
