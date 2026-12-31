package com.termux.app.assistant;

import android.content.Context;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.SpannableStringBuilder;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat;

import com.google.android.material.button.MaterialButton;
import com.termux.R;
import com.termux.app.terminal.AgentResume;

import java.util.Locale;

/**
 * A row of the Chats list that waits for the user (ADR 0085): a dot and the question, or a check and how it
 * went. A short command is answered here; a longer one, and one that is asked about each time, is read in
 * its chat. It goes sideways off the list, and a long press puts it off.
 */
final class AssistantInboxRow extends LinearLayout {

    interface Actions {
        void open(@NonNull AssistantInbox.Row row);

        void answer(@NonNull AssistantStatus.Asked asked, boolean run);

        void remove(@NonNull AssistantInbox.Row row);

        void putOff(@NonNull AssistantInbox.Row row, @NonNull AssistantInboxRow at);
    }

    /** A row and its chat's words. */
    static final class Shown {
        @NonNull final AssistantInbox.Row row;
        /** The chat's title, "" for one that has none yet and for a pane. */
        @NonNull final String title;
        /** What the chat's last answer says. */
        @Nullable final CharSequence preview;
        /** The Dock under the list has the question with its answers: it is the open chat's. */
        final boolean inDock;

        Shown(@NonNull AssistantInbox.Row row, @NonNull String title, @Nullable CharSequence preview, boolean inDock) {
            this.row = row;
            this.title = title;
            this.preview = preview;
            this.inDock = inDock;
        }
    }

    /** A command up to this long is read in the row, and answered there. */
    private static final int SHORT_CHARS = 72;
    /** Another question comes in the last one's place: a tap meant for that one does nothing yet. */
    private static final long READ_MS = 700L;
    private static final int PAD_DP = 16, OVER_DP = 18, MARK_DP = 22, AFTER_MARK_DP = 14, DOT_DP = 9;

    private final ImageView mark;
    private final TextView title, time, says;
    private final AssistantAnswerRow answers;
    private final MaterialButton run, refuse;
    private final ImageView chevron;
    @Nullable private Shown shown;
    private String asks = "";
    private long since;

    AssistantInboxRow(@NonNull Context context, @NonNull Actions actions) {
        super(context);
        int side = AssistantUi.dp(context, PAD_DP), over = AssistantUi.dp(context, OVER_DP);
        setPaddingRelative(side, over, side, over);
        setGravity(Gravity.CENTER_VERTICAL);
        mark = new ImageView(context);
        mark.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        LayoutParams mp = new LayoutParams(AssistantUi.dp(context, MARK_DP), AssistantUi.dp(context, MARK_DP));
        mp.setMarginEnd(AssistantUi.dp(context, AFTER_MARK_DP));
        mp.gravity = Gravity.TOP;
        addView(mark, mp);
        LinearLayout words = new LinearLayout(context);
        words.setOrientation(VERTICAL);
        LinearLayout top = new LinearLayout(context);
        top.setGravity(Gravity.CENTER_VERTICAL);
        title = AssistantUi.text(context);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        top.addView(title, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        time = AssistantUi.text(context);
        time.setSingleLine(true);
        LayoutParams tp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tp.setMarginStart(AssistantUi.dp(context, 12));
        top.addView(time, tp);
        words.addView(top);
        says = AssistantUi.text(context);
        says.setEllipsize(TextUtils.TruncateAt.END);
        words.addView(says, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        answers = new AssistantAnswerRow(context);
        refuse = AssistantUi.pill(context);
        refuse.setText(R.string.assistant_job_refuse);
        run = AssistantUi.pill(context);
        run.setText(R.string.assistant_job_run);
        answers.addView(refuse);
        answers.addView(run);
        LayoutParams ap = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ap.topMargin = AssistantUi.dp(context, 8);
        words.addView(answers, ap);
        addView(words, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        chevron = new ImageView(context);
        chevron.setImageResource(R.drawable.ic_assistant_chevron);
        chevron.setRotation(-90f);
        LayoutParams cp = new LayoutParams(AssistantUi.dp(context, 18), AssistantUi.dp(context, 18));
        cp.setMarginStart(AssistantUi.dp(context, 8));
        addView(chevron, cp);
        setForeground(AssistantUi.lineRipple(context, PAD_DP));
        setOnClickListener(v -> {
            if (shown != null) actions.open(shown.row);
        });
        setOnLongClickListener(v -> {
            if (shown != null) actions.putOff(shown.row, this);
            return shown != null;
        });
        run.setOnClickListener(v -> answer(actions, true));
        refuse.setOnClickListener(v -> answer(actions, false));
        ViewCompat.replaceAccessibilityAction(this, AccessibilityActionCompat.ACTION_LONG_CLICK, context.getString(R.string.assistant_inbox_later), null);
        ViewCompat.addAccessibilityAction(this, context.getString(R.string.assistant_inbox_remove), (v, a) -> {
            if (shown != null) actions.remove(shown.row);
            return shown != null;
        });
    }

    /** What its chat is called. */
    @NonNull
    String title() {
        return title.getText().toString();
    }

    private void answer(@NonNull Actions actions, boolean yes) {
        AssistantStatus.Asked asked = shown == null ? null : shown.row.asked;
        if (asked != null && SystemClock.uptimeMillis() - since >= READ_MS) actions.answer(asked, yes);
    }

    /** It goes sideways itself, so a swipe on it does not turn the page. */
    @Override
    public boolean canScrollHorizontally(int direction) {
        return isEnabled();
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        run.setEnabled(enabled);
        refuse.setEnabled(enabled);
    }

    @Nullable
    AssistantInbox.Row row() {
        return shown == null ? null : shown.row;
    }

    void bind(@NonNull Shown next, @NonNull String when, @NonNull AssistantUi.Palette p) {
        shown = next;
        AssistantInbox.Row row = next.row;
        Context c = getContext();
        String id = row.key() + row.what();
        if (!id.equals(asks)) {
            asks = id;
            since = SystemClock.uptimeMillis();
        }
        boolean failed = row.end != null && !AssistantMessage.STATE_COMPLETE.equals(row.end.state);
        if (row.needs) {
            mark.setImageDrawable(dot(p.primary));
            mark.clearColorFilter();
        } else {
            mark.setImageResource(failed ? R.drawable.ic_assistant_error : R.drawable.ic_rl_check);
            mark.setColorFilter(failed ? p.error : p.onSurfaceVariant);
        }
        AssistantUi.label(title, p.onSurface);
        AssistantUi.meta(time, p.onSurfaceVariant);
        AssistantUi.bodySmall(says, p.onSurfaceVariant);
        title.setText(name(c, next));
        time.setText(when);
        boolean here = !next.inDock && answeredHere(row);
        says.setSingleLine(!row.needs);
        // What is answered here is read whole here, at every text size.
        says.setMaxLines(here ? Integer.MAX_VALUE : row.needs ? 3 : 1);
        says.setText(words(c, next, p));
        AssistantUi.setVisible(answers, here);
        AssistantUi.setVisible(chevron, row.needs && !here && !next.inDock);
        chevron.setColorFilter(p.onSurfaceVariant);
        // As the question in the chat has it: red for the eye, words for the ear.
        boolean loses = row.asked != null && row.asked.what.loses();
        if (loses) AssistantUi.filledToLose(run, p);
        else AssistantUi.tonal(run, p);
        AssistantUi.tonal(refuse, p);
        setContentDescription(title.getText() + ", " + when + ", " + (loses ? c.getString(R.string.assistant_step_lose) + ". " : "") + says.getText());
    }

    private android.graphics.drawable.Drawable dot(int color) {
        android.graphics.drawable.GradientDrawable disc = AssistantUi.disc(color);
        int size = AssistantUi.dp(this, DOT_DP);
        disc.setSize(size, size);
        return disc;
    }

    /** Whether the row shows all there is to know before a yes. */
    @VisibleForTesting
    static boolean answeredHere(@NonNull AssistantInbox.Row row) {
        AssistantJob.Step what = row.asked == null ? null : row.asked.what;
        // One for a Workspace is asked with its name, in the chat.
        return what != null && !what.once && !what.usersOwn && what.workspace == null
            && (what.kind == AssistantJob.Kind.COMMAND || what.kind == AssistantJob.Kind.PROGRAM)
            && what.command.length() <= SHORT_CHARS && what.command.trim().indexOf('\n') < 0;
    }

    @NonNull
    static String name(@NonNull Context c, @NonNull Shown shown) {
        AssistantInbox.Pane pane = shown.row.pane;
        if (pane == null) return shown.title.isEmpty() ? c.getString(R.string.assistant_chat_title_new) : shown.title;
        AgentResume.Row known = AgentResume.forAgent(pane.agent);
        String agent = known != null ? known.displayName : pane.agent.substring(0, 1).toUpperCase(Locale.ROOT) + pane.agent.substring(1);
        String place = pane.workspaceName != null && !pane.workspaceName.isEmpty() ? pane.workspaceName
            : pane.workspace == 0 ? c.getString(R.string.assistant_inbox_on_home) : c.getString(R.string.assistant_inbox_workspace, pane.workspace);
        return agent + " · " + place;
    }

    @NonNull
    static CharSequence words(@NonNull Context c, @NonNull Shown shown, @NonNull AssistantUi.Palette p) {
        AssistantInbox.Row row = shown.row;
        if (row.asked != null) return asks(c, row.asked.what);
        String state = null;
        CharSequence then = shown.preview;
        if (row.pane != null) {
            state = row.pane.asks ? c.getString(R.string.assistant_chat_asks) : null;
            then = row.pane.name;
        } else if (row.end != null && AssistantMessage.STATE_ERROR.equals(row.end.state)) {
            state = c.getString(R.string.assistant_inbox_failed);
        } else if (row.end != null && AssistantMessage.STATE_STOPPED.equals(row.end.state)) {
            state = c.getString(R.string.assistant_inbox_stopped);
        }
        if (state == null) return then == null ? "" : then;
        SpannableString said = new SpannableString(state);
        said.setSpan(new ForegroundColorSpan(row.needs ? p.primary : p.error), 0, state.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        said.setSpan(new StyleSpan(Typeface.BOLD), 0, state.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        return then == null || then.length() == 0 ? said : TextUtils.concat(said, "  ·  ", then);
    }

    /** The question, with what it is about as it would be typed; the first line of a long one. */
    @NonNull
    static CharSequence asks(@NonNull Context c, @NonNull AssistantJob.Step what) {
        if (what.builds()) return c.getString(R.string.assistant_inbox_builds, what.workspace);
        if (what.kind == AssistantJob.Kind.CHOICE) return what.question();
        // Its own words say what it does.
        if (what.isAbroad() || what.kind == AssistantJob.Kind.AGENT) return c.getString(R.string.assistant_inbox_phone, what.command.trim().split("\n", 2)[0].trim());
        boolean changes = what.kind == AssistantJob.Kind.FILE || what.kind == AssistantJob.Kind.SETTING;
        String line = what.command.trim(), first = line.split("\n", 2)[0].trim();
        if (first.length() < line.length()) first += " …";
        String said = c.getString(changes ? R.string.assistant_inbox_changes : R.string.assistant_inbox_runs, first);
        SpannableStringBuilder out = new SpannableStringBuilder(said);
        int at = said.indexOf(first);
        if (at >= 0 && what.kind != AssistantJob.Kind.SETTING) {
            out.setSpan(new TypefaceSpan("monospace"), at, at + first.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return out;
    }
}
