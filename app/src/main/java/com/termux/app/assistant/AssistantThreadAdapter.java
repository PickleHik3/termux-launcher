package com.termux.app.assistant;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.termux.R;
import com.termux.app.fragments.settings.trmx.TrmxSettings;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The thread's rows (sheet 01): your message, an answer with its actions, the status lines, the
 * error row and the divider. An answer streaming in changes only its own row's text; rows that did
 * not change are not touched, so earlier answers are never rebuilt.
 */
final class AssistantThreadAdapter extends RecyclerView.Adapter<AssistantThreadAdapter.Holder> {

    /** What the row's buttons do. */
    interface Actions {
        void copy(@NonNull String text);

        void share(@NonNull String text);

        void retry(long messageId);

        void errorAction(@NonNull AssistantRows.Row row);

        void useE2b(@NonNull AssistantRows.Row row);

        /** Apply on a settings card: writes its changes. */
        default void applyCard(long messageId) {
        }

        /** Undo on an applied settings card: puts the old values back. */
        default void undoCard(long messageId) {
        }

        /** Not now on an offered settings card: it stays in the thread as "Not applied"; nothing is written. */
        default void declineCard(long messageId) {
        }

        /** The user's word on the command the answer asks about, its {@code step}th. */
        default void answerCommand(long messageId, int step, @NonNull AssistantApprovals.Answer answer) {
        }

        /** Goes to the chat a waiting question waits for. */
        default void openChat(long chatId) {
        }

        /** Stops the answer a waiting question waits for. */
        default void stopChat(long chatId) {
        }

        /** Shows the list of chats. */
        default void openChats() {
        }

        /** Goes to pane {@code pane} the chat worked in, 0 for the newest it set up. */
        default void goToWorkspace(int pane) {
        }

        /** All that {@code row}'s answer did before its last words is shown under it, or folds again. */
        default void unfold(@NonNull AssistantRows.Row row, boolean unfold) {
        }

        /** The chat's terminal opens in a Workspace. */
        default void openTerminal() {
        }

        /** The page's window opens on the terminal. */
        default void showTerminal() {
        }

        /** A row of the summary: what {@code app} posted last opens, as from the shade. */
        default void openNotification(@NonNull AssistantMissed.App app) {
        }

        /** The user's word on sending their notifications to the online service. */
        default void sendNotifications(long messageId, boolean sends) {
        }

        /** Where the user can let the summary have the notifications, for the answer {@code messageId}. */
        default void allowNotifications(long messageId, @NonNull AssistantMissed.Kind missing) {
        }

        /** Puts the icon of {@code packageName} in {@code view}. */
        default void showIcon(@NonNull ImageView view, @NonNull String packageName) {
        }

        /** A card's link: Settings search with {@code query} typed in. */
        default void openSettingsSearch(@NonNull String query) {
        }
    }

    /** Keeps the row with {@code key} where it is while what a line of it opens comes or goes. */
    interface InPlace {
        void keep(@NonNull String key, @NonNull Runnable change);
    }

    private static final float USER_MAX_FRACTION = 0.84f;
    /** An answer's text stands this far in from the thread's edge, dp. */
    private static final int ANSWER_INSET_DP = AssistantRail.TEXT_INSET_DP;
    /** Where a {@link FoldLine}'s words begin, and a step's beside its icon, dp. */
    private static final int BESIDE_ICON_DP = AssistantRail.WORDS_DP;
    /** As many of a working answer's steps are shown. */
    private static final int LIVE_STEPS = 3;
    /** An app's icon on a summary's card, dp. */
    static final int APP_ICON_DP = 28;

    private final Actions actions;
    private final InPlace inPlace;
    private final Asked asked = new Asked();
    private AssistantUi.Palette palette;
    private List<AssistantRows.Row> rows = new ArrayList<>();
    /** Answers whose thinking is open; not saved, so a chat opens with every one closed. */
    private final Set<Long> expandedThinking = new HashSet<>();
    /** The same for what they ran in the terminal. */
    private final Set<String> expandedJobs = new HashSet<>();

    AssistantThreadAdapter(@NonNull Actions actions, @NonNull AssistantUi.Palette palette, @NonNull InPlace inPlace) {
        this.actions = actions;
        this.inPlace = inPlace;
        this.palette = palette;
        setHasStableIds(true);
    }

    void setPalette(@NonNull AssistantUi.Palette palette) {
        this.palette = palette;
        notifyDataSetChanged();
    }

    /**
     * Shows {@code next}; only the rows that differ are told. What came or went between rows that stay is
     * told as that, so the list keeps the ones on screen where they are.
     */
    void submit(@NonNull List<AssistantRows.Row> next) {
        List<AssistantRows.Row> old = rows;
        rows = next;
        int shorter = Math.min(old.size(), next.size()), before = 0, after = 0;
        while (before < shorter && old.get(before).key.equals(next.get(before).key)) before++;
        while (after < shorter - before && old.get(old.size() - 1 - after).key.equals(next.get(next.size() - 1 - after).key)) after++;
        if (before == 0 && after == 0) {
            notifyDataSetChanged();
            return;
        }
        int gone = old.size() - before - after, come = next.size() - before - after;
        if (gone > 0) notifyItemRangeRemoved(before, gone);
        if (come > 0) notifyItemRangeInserted(before, come);
        for (int i = 0; i < before; i++) if (!old.get(i).equals(next.get(i))) notifyItemChanged(i);
        for (int i = next.size() - after; i < next.size(); i++) {
            if (!old.get(i - next.size() + old.size()).equals(next.get(i))) notifyItemChanged(i);
        }
    }

    /** Where the row with {@code key} is, or -1. */
    int positionOf(@NonNull String key) {
        for (int i = 0; i < rows.size(); i++) if (rows.get(i).key.equals(key)) return i;
        return -1;
    }

    /**
     * What the thread ends with that is read from its top, as a mark of its own: the command the user is
     * asked about, or a summary of the notifications. Null for anything else.
     */
    @Nullable
    String readAtEnd() {
        AssistantRows.Row last = rows.isEmpty() ? null : rows.get(rows.size() - 1);
        if (last == null) return null;
        if (isSummary(last)) return "summary " + last.messageId;
        if (!last.asks()) return null;
        return last.messageId + " " + last.jobStep;
    }

    /** The row {@link #readAtEnd()} starts with: the last, or the sentence over a summary's card. */
    int readFrom() {
        int last = rows.size() - 1;
        return last > 0 && isSummary(rows.get(last)) && rows.get(last - 1).messageId == rows.get(last).messageId
            ? last - 1 : last;
    }

    private static boolean isSummary(@NonNull AssistantRows.Row row) {
        return row.type == AssistantRows.Type.MISSED && row.missed != null && row.missed.kind == AssistantMissed.Kind.SUMMARY;
    }

    @Override
    public int getItemCount() {
        return rows.size();
    }

    @Override
    public long getItemId(int position) {
        return rows.get(position).key.hashCode();
    }

    @Override
    public int getItemViewType(int position) {
        return rows.get(position).type.ordinal();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        Context context = parent.getContext();
        AssistantRows.Type type = AssistantRows.Type.values()[viewType];
        switch (type) {
            case USER: return new UserHolder(context);
            case ANSWER: return new AnswerHolder(context, actions, inPlace, expandedThinking);
            case WAITING: return new StatusHolder(context, actions);
            case UNSURE: return StatusHolder.unsure(context);
            case ERROR: return new ErrorHolder(context, actions);
            case CARD: return new CardHolder(context, actions);
            case JOB: return new JobHolder(context, actions, inPlace, expandedJobs, asked);
            case MISSED: return new MissedHolder(context, actions);
            default: return new CutoffHolder(context);
        }
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        holder.setGrouped(isLaterInUserGroup(rows, position));
        holder.bind(rows.get(position), palette);
    }

    /** Whether the row is a user message directly after another user message (no answer between). */
    static boolean isLaterInUserGroup(@NonNull List<AssistantRows.Row> list, int position) {
        return position > 0 && position < list.size()
            && list.get(position).type == AssistantRows.Type.USER
            && list.get(position - 1).type == AssistantRows.Type.USER;
    }

    abstract static class Holder extends RecyclerView.ViewHolder {
        Holder(@NonNull View itemView) {
            super(itemView);
            itemView.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        /** Told before bind: the row is a later message of a run of user messages. */
        void setGrouped(boolean grouped) {
        }

        abstract void bind(@NonNull AssistantRows.Row row, @NonNull AssistantUi.Palette p);
    }

    /** Whether the row is the card of the sentence right above it, or the same answer going on. */
    private static boolean belongsToAbove(@NonNull List<AssistantRows.Row> list, int position) {
        if (position <= 0 || position >= list.size()) return false;
        AssistantRows.Row row = list.get(position);
        return row.goesOn || row.type == AssistantRows.Type.MISSED && list.get(position - 1).messageId == row.messageId;
    }

    /** Whether the row is steps with no card: only a step the user is asked about has one. */
    private static boolean isPlainSteps(@NonNull AssistantRows.Row row) {
        return row.job != null && !row.asks();
    }

    /** The room over a row, dp: 24 between messages, less within one. */
    static int roomAbove(@NonNull List<AssistantRows.Row> list, int position) {
        if (position == 0) return 0;
        if (isLaterInUserGroup(list, position)) return 2;
        if (!belongsToAbove(list, position)) return 24;
        AssistantRows.Row row = list.get(position), above = list.get(position - 1);
        // What a line opens, or folds away, comes right under it: the line has room of its own.
        if (above.folds) return 0;
        // Steps stand with the words that led to them, apart from the next ones; opened from a line they are one close list.
        if (isPlainSteps(row)) return row.inFold ? 0 : 2;
        return !isPlainSteps(above) || row.inFold != above.inFold ? 12 : row.inFold ? 4 : 8;
    }

    /** The room between rows, and the thin line beside the ones a folded answer opened. */
    static final class Gap extends RecyclerView.ItemDecoration {
        private final Paint rule = new Paint();

        @Override
        public void getItemOffsets(@NonNull Rect outRect, @NonNull View view, @NonNull RecyclerView parent,
                                   @NonNull RecyclerView.State state) {
            int position = parent.getChildAdapterPosition(view);
            if (position < 0 || !(parent.getAdapter() instanceof AssistantThreadAdapter)) return;
            List<AssistantRows.Row> rows = ((AssistantThreadAdapter) parent.getAdapter()).rows;
            if (position >= rows.size()) return;
            Context context = parent.getContext();
            outRect.top = AssistantUi.dp(context, roomAbove(rows, position));
            // Steps keep to the whole width: their marks stand on the thin line.
            if (!rows.get(position).inFold || rows.get(position).job != null) return;
            if (AssistantRail.isRtl(parent)) outRect.right = AssistantUi.dp(context, AssistantRail.ROW_INSET_DP);
            else outRect.left = AssistantUi.dp(context, AssistantRail.ROW_INSET_DP);
        }

        @Override
        public void onDraw(@NonNull Canvas canvas, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
            if (!(parent.getAdapter() instanceof AssistantThreadAdapter) || parent.getLayoutManager() == null) return;
            AssistantThreadAdapter adapter = (AssistantThreadAdapter) parent.getAdapter();
            for (int i = 0; i < parent.getChildCount(); i++) {
                View child = parent.getChildAt(i);
                int position = parent.getChildAdapterPosition(child);
                if (position < 0 || position >= adapter.rows.size() || !adapter.rows.get(position).inFold) continue;
                rule.setColor(AssistantRail.ruleColor(adapter.palette));
                AssistantRail.drawRule(canvas, rule, parent, parent.getPaddingLeft(), parent.getWidth() - parent.getPaddingRight(),
                    parent.getLayoutManager().getDecoratedTop(child), child.getBottom());
            }
        }
    }

    /**
     * The line that folds a part of an answer: an arrow and a few quiet words, with no box. What it opens
     * stands under it.
     */
    private static final class FoldLine extends LinearLayout {
        private final ImageView chevron;
        private final TextView label;
        private boolean open;

        FoldLine(@NonNull Context context) {
            super(context);
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            setMinimumHeight(AssistantUi.dp(context, 40));
            setPaddingRelative(AssistantUi.dp(context, ANSWER_INSET_DP - 3), 0, AssistantUi.dp(context, 12), 0);
            setBackground(AssistantUi.lineRipple(context));
            chevron = new ImageView(context);
            chevron.setImageResource(R.drawable.ic_assistant_chevron);
            chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LayoutParams cp = new LayoutParams(AssistantUi.dp(context, 18), AssistantUi.dp(context, 18));
            cp.setMarginEnd(AssistantUi.dp(context, BESIDE_ICON_DP - (ANSWER_INSET_DP - 3) - 18));
            addView(chevron, cp);
            label = AssistantUi.text(context);
            addView(label, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        void show(@NonNull String words, @NonNull AssistantUi.Palette p) {
            AssistantUi.meta(label, p.onSurfaceVariant);
            chevron.setColorFilter(p.onSurfaceVariant);
            label.setText(words);
        }

        void setOpen(boolean open) {
            chevron.setRotation(open ? 0f : -90f);
            this.open = open;
        }

        @Override
        public void onInitializeAccessibilityNodeInfo(@NonNull AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            sayTap(this, info, open);
        }
    }

    /** What a tap on {@code view} does, for who hears the page; nothing where a tap does nothing. */
    private static void sayTap(@NonNull View view, @NonNull AccessibilityNodeInfo info, boolean open) {
        sayTap(view, info, open ? R.string.assistant_job_hide : R.string.assistant_job_show);
    }

    private static void sayTap(@NonNull View view, @NonNull AccessibilityNodeInfo info, @androidx.annotation.StringRes int what) {
        if (!view.isClickable()) return;
        info.addAction(new AccessibilityNodeInfo.AccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, view.getContext().getString(what)));
    }

    // ------------------------------------------------------------------------------- you

    /** A text view that never grows wider than a fraction of the width it is offered. */
    private static final class CappedTextView extends TextView {
        CappedTextView(Context context) {
            super(context);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int offered = MeasureSpec.getSize(widthMeasureSpec);
            int cap = Math.round(offered * USER_MAX_FRACTION);
            int mode = MeasureSpec.getMode(widthMeasureSpec);
            if (mode == MeasureSpec.UNSPECIFIED) {
                super.onMeasure(widthMeasureSpec, heightMeasureSpec);
                return;
            }
            super.onMeasure(MeasureSpec.makeMeasureSpec(cap, MeasureSpec.AT_MOST), heightMeasureSpec);
        }
    }

    private static final class UserHolder extends Holder {
        private final TextView text;
        private final GradientDrawable bubble = new GradientDrawable();
        private final float[] radii = new float[8];
        private final float big;
        private final float small;
        private boolean grouped;

        UserHolder(@NonNull Context context) {
            super(new FrameLayout(context));
            big = AssistantUi.dp(context, 20);
            small = AssistantUi.dp(context, 6);
            text = new CappedTextView(context);
            AssistantUi.body(text, 0);
            int h = AssistantUi.dp(context, 14);
            int v = AssistantUi.dp(context, 9);
            text.setPadding(h, v, h, v);
            text.setTextIsSelectable(false);
            text.setBackground(bubble);
            ((FrameLayout) itemView).addView(text, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.END));
        }

        @Override
        void setGrouped(boolean grouped) {
            this.grouped = grouped;
        }

        @Override
        void bind(@NonNull AssistantRows.Row row, @NonNull AssistantUi.Palette p) {
            // Top-left, top-right, bottom-right, bottom-left: 20 20 6 20; later in a group 20 6 6 20.
            setRadii(radii, big, grouped ? small : big, small, big);
            bubble.setCornerRadii(radii);
            bubble.setColor(p.primaryContainer);
            text.setTextColor(p.onPrimaryContainer);
            text.setText(row.text);
            text.setContentDescription(itemView.getContext().getString(R.string.assistant_you, row.text));
        }
    }

    private static void setRadii(float[] out, float tl, float tr, float br, float bl) {
        out[0] = tl; out[1] = tl; out[2] = tr; out[3] = tr;
        out[4] = br; out[5] = br; out[6] = bl; out[7] = bl;
    }

    // ----------------------------------------------------------------------------- answer

    private static final class AnswerHolder extends Holder {
        private final LinearLayout column;
        private final LinearLayout actionsRow;
        private final TextView stopped;
        private final ImageButton copy;
        private final ImageButton share;
        private final ImageButton retry;
        private final TextView speed;
        private final Actions actions;
        private final Set<Long> expanded;
        private final FoldLine thinkingHeader;
        private final LinearLayout thinkingBody;
        private final View thinkingRule;
        private final TextView thinkingText;
        private String boundThinking = "";
        private AssistantRows.Row row;

        AnswerHolder(@NonNull Context context, @NonNull Actions actions, @NonNull InPlace inPlace, @NonNull Set<Long> expanded) {
            super(new LinearLayout(context));
            this.actions = actions;
            this.expanded = expanded;
            LinearLayout root = (LinearLayout) itemView;
            root.setOrientation(LinearLayout.VERTICAL);
            thinkingHeader = new FoldLine(context);
            root.addView(thinkingHeader, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
            thinkingBody = new LinearLayout(context);
            thinkingBody.setOrientation(LinearLayout.HORIZONTAL);
            thinkingRule = new View(context);
            thinkingBody.addView(thinkingRule, new LinearLayout.LayoutParams(AssistantUi.dp(context, AssistantRail.RULE_DP),
                ViewGroup.LayoutParams.MATCH_PARENT));
            thinkingText = AssistantUi.text(context);
            thinkingText.setPaddingRelative(AssistantUi.dp(context, AssistantRail.AFTER_RULE_DP), 0, 0, 0);
            thinkingBody.addView(thinkingText, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
            bp.setMarginStart(AssistantUi.dp(context, AssistantRail.RULE_START_DP));
            bp.bottomMargin = AssistantUi.dp(context, 8);
            root.addView(thinkingBody, bp);
            thinkingHeader.setOnClickListener(v -> {
                if (row == null) return;
                if (!expanded.remove(row.messageId)) expanded.add(row.messageId);
                inPlace.keep(row.key, () -> applyThinkingOpen(row));
            });
            column = new LinearLayout(context);
            column.setOrientation(LinearLayout.VERTICAL);
            // An answer stands straight on the page's sheet; only what the user says has a bubble.
            int bh = AssistantUi.dp(context, ANSWER_INSET_DP);
            int bv = AssistantUi.dp(context, 6);
            column.setPadding(bh, bv, bh, bv);
            root.addView(column, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
            actionsRow = new LinearLayout(context);
            actionsRow.setOrientation(LinearLayout.HORIZONTAL);
            actionsRow.setGravity(Gravity.CENTER_VERTICAL);
            stopped = AssistantUi.text(context);
            stopped.setText(R.string.assistant_stopped);
            stopped.setPaddingRelative(AssistantUi.dp(context, ANSWER_INSET_DP + 2), 0, AssistantUi.dp(context, 2), 0);
            actionsRow.addView(stopped, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
            copy = AssistantUi.iconButton(context, R.drawable.ic_assistant_copy, R.string.assistant_copy, 0, 20f);
            share = AssistantUi.iconButton(context, R.drawable.ic_assistant_share, R.string.assistant_share, 0, 20f);
            retry = AssistantUi.iconButton(context, R.drawable.ic_assistant_refresh, R.string.assistant_try_again, 0, 20f);
            int size = AssistantUi.dp(context, 40);
            int ipad = AssistantUi.dp(context, 10);
            copy.setPadding(ipad, ipad, ipad, ipad);
            share.setPadding(ipad, ipad, ipad, ipad);
            retry.setPadding(ipad, ipad, ipad, ipad);
            copy.setMinimumWidth(size);
            copy.setMinimumHeight(size);
            share.setMinimumWidth(size);
            share.setMinimumHeight(size);
            retry.setMinimumWidth(size);
            retry.setMinimumHeight(size);
            actionsRow.addView(copy, new LinearLayout.LayoutParams(size, size));
            actionsRow.addView(share, new LinearLayout.LayoutParams(size, size));
            actionsRow.addView(retry, new LinearLayout.LayoutParams(size, size));
            speed = AssistantUi.text(context);
            speed.setPaddingRelative(AssistantUi.dp(context, 8), 0, 0, 0);
            actionsRow.addView(speed, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
            ap.setMarginStart(-AssistantUi.dp(context, 2));
            root.addView(actionsRow, ap);
            copy.setOnClickListener(v -> {
                if (row != null) actions.copy(row.copies);
            });
            share.setOnClickListener(v -> {
                if (row != null) actions.share(row.copies);
            });
            retry.setOnClickListener(v -> {
                if (row != null) actions.retry(row.messageId);
            });
        }

        private void bindThinking(@NonNull AssistantRows.Row r, @NonNull AssistantUi.Palette p) {
            AssistantUi.setVisible(thinkingHeader, r.hasThinking());
            if (!r.hasThinking()) {
                AssistantUi.setVisible(thinkingBody, false);
                boundThinking = "";
                return;
            }
            thinkingHeader.show(thinkingLabel(thinkingHeader.getContext(), r), p);
            AssistantUi.bodySmall(thinkingText, p.onSurfaceVariant);
            thinkingRule.setBackgroundColor(AssistantRail.ruleColor(p));
            applyThinkingOpen(r);
        }

        /** Shows or hides the thinking text as the adapter's set says; the text is set only while open. */
        private void applyThinkingOpen(@NonNull AssistantRows.Row r) {
            Context c = thinkingHeader.getContext();
            boolean open = expanded.contains(r.messageId);
            thinkingHeader.setOpen(open);
            thinkingHeader.setContentDescription(c.getString(open ? R.string.assistant_thinking_hide
                : R.string.assistant_thinking_show));
            AssistantUi.setVisible(thinkingBody, open);
            if (open && !r.thinking.equals(boundThinking)) {
                boundThinking = r.thinking;
                thinkingText.setText(r.thinking);
            }
        }

        private static String thinkingLabel(@NonNull Context c, @NonNull AssistantRows.Row r) {
            if (r.thinkingLive) return c.getString(R.string.assistant_thinking_live);
            // The time was lost (the process died mid-thought).
            if (r.thinkingMs < 0L) return c.getString(R.string.assistant_thought);
            return c.getString(R.string.assistant_thought_for, AssistantSpeed.timeWithUnit(r.thinkingMs,
                c.getString(R.string.assistant_speed_seconds)));
        }

        private void bindSpeed(@NonNull AssistantRows.Row r) {
            Context c = speed.getContext();
            String time = AssistantSpeed.time(r.durationMs);
            String seconds = AssistantSpeed.isClock(r.durationMs) ? time
                : c.getString(R.string.assistant_speed_seconds, time);
            int tps = AssistantSpeed.tokensPerSecond(r.durationMs, r.ttftMs, r.tokens);
            if (tps > 0) {
                String tpsText = String.format(java.util.Locale.getDefault(), "%d", tps);
                speed.setText(c.getString(R.string.assistant_speed_both,
                    c.getString(R.string.assistant_speed_tps, tpsText), seconds));
                speed.setContentDescription(c.getString(R.string.assistant_speed_desc_both, tpsText,
                    AssistantSpeed.spokenSeconds(r.durationMs)));
            } else {
                speed.setText(seconds);
                speed.setContentDescription(c.getString(R.string.assistant_speed_desc_time,
                    AssistantSpeed.spokenSeconds(r.durationMs)));
            }
        }

        @Override
        void bind(@NonNull AssistantRows.Row r, @NonNull AssistantUi.Palette p) {
            row = r;
            bindThinking(r, p);
            AssistantUi.setVisible(column, !r.text.isEmpty());
            if (!r.text.isEmpty()) {
                AssistantMarkdownViews.bind(column, AssistantMarkdown.parse(r.text), p, r.inFold,
                    code -> actions.copy(code));
            }
            boolean hasSpeed = !r.streaming && r.durationMs > 0L;
            boolean any = !r.streaming && (r.stopped || r.copyShare || r.retry || hasSpeed);
            AssistantUi.setVisible(actionsRow, any);
            AssistantUi.meta(stopped, p.onSurfaceVariant);
            AssistantUi.setVisible(stopped, r.stopped);
            AssistantUi.setVisible(copy, r.copyShare);
            AssistantUi.setVisible(share, r.copyShare);
            AssistantUi.setVisible(retry, r.retry);
            AssistantUi.meta(speed, p.onSurfaceVariant);
            AssistantUi.setVisible(speed, hasSpeed);
            if (hasSpeed) bindSpeed(r);
            AssistantUi.tint(copy, p.onSurfaceVariant);
            AssistantUi.tint(share, p.onSurfaceVariant);
            AssistantUi.tint(retry, p.onSurfaceVariant);
            itemView.setContentDescription(null);
            itemView.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_NONE);
        }
    }

    // ------------------------------------------------------------------------------ status

    /** A question that is not answered yet says at the end what it waits for, and under it what can be done about that. */
    private static final class StatusHolder extends Holder {
        private final TextView text;
        private final TextView action;
        @Nullable private Conversation.Waits waits;

        /** The error's status row: the unsure mini alone; the error card under it says what went wrong. */
        static StatusHolder unsure(@NonNull Context context) {
            StatusHolder h = new StatusHolder(context, null);
            h.text.setVisibility(View.GONE);
            h.itemView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            return h;
        }

        StatusHolder(@NonNull Context context, @Nullable Actions actions) {
            super(new LinearLayout(context));
            LinearLayout row = (LinearLayout) itemView;
            row.setOrientation(LinearLayout.VERTICAL);
            row.setGravity(Gravity.END);
            text = AssistantUi.text(context);
            row.addView(text, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            text.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
            text.setMinHeight(AssistantUi.dp(context, 27));
            action = AssistantUi.text(context);
            row.addView(action, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            action.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
            action.setMinHeight(AssistantUi.dp(context, 48));
            AssistantUi.setVisible(action, false);
            action.setOnClickListener(v -> {
                Conversation.Waits now = waits;
                if (actions == null || now == null) return;
                switch (now.what) {
                    case ANSWER:
                        actions.stopChat(now.chatId);
                        break;
                    case USER:
                        actions.openChat(now.chatId);
                        break;
                    default:
                        actions.openChats();
                }
            });
        }

        @Override
        void bind(@NonNull AssistantRows.Row row, @NonNull AssistantUi.Palette p) {
            waits = row.waits;
            Conversation.Waits.What what = waits == null ? Conversation.Waits.What.MODEL : waits.what;
            AssistantUi.bodySmall(text, p.onSurfaceVariant);
            AssistantUi.bodySmall(action, p.primary);
            AssistantUi.setVisible(action, what != Conversation.Waits.What.MODEL);
            switch (what) {
                case ANSWER:
                    text.setText(row.text.isEmpty() ? text.getContext().getString(R.string.assistant_waiting_chat)
                        : text.getContext().getString(R.string.assistant_waiting_answer, row.text));
                    action.setText(R.string.assistant_waiting_stop);
                    break;
                case USER:
                    text.setText(R.string.assistant_waiting_elsewhere);
                    action.setText(R.string.assistant_waiting_open);
                    break;
                case PLACE:
                    text.setText(R.string.assistant_waiting_chat);
                    action.setText(R.string.assistant_waiting_chats);
                    break;
                default:
                    text.setText(R.string.assistant_waiting);
            }
        }
    }

    // ------------------------------------------------------------------------------- error

    private static final class ErrorHolder extends Holder {
        private final LinearLayout card;
        private final ImageView icon;
        private final TextView title;
        private final TextView body;
        private final MaterialButton main;
        private final MaterialButton alt;
        private final Actions actions;
        private AssistantRows.Row row;

        ErrorHolder(@NonNull Context context, @NonNull Actions actions) {
            super(new FrameLayout(context));
            this.actions = actions;
            card = new LinearLayout(context);
            card.setOrientation(LinearLayout.HORIZONTAL);
            int h = AssistantUi.dp(context, 16);
            int v = AssistantUi.dp(context, 12);
            card.setPadding(h, v, h, v);
            icon = new ImageView(context);
            icon.setImageResource(R.drawable.ic_assistant_error);
            icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(AssistantUi.dp(context, 20),
                AssistantUi.dp(context, 20));
            ip.setMarginEnd(AssistantUi.dp(context, 10));
            ip.topMargin = AssistantUi.dp(context, 0);
            card.addView(icon, ip);
            LinearLayout col = new LinearLayout(context);
            col.setOrientation(LinearLayout.VERTICAL);
            title = AssistantUi.text(context);
            body = AssistantUi.text(context);
            col.addView(title);
            col.addView(body);
            LinearLayout buttons = new LinearLayout(context);
            buttons.setOrientation(LinearLayout.HORIZONTAL);
            buttons.setGravity(Gravity.START);
            main = new MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
            alt = new MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
            LinearLayout.LayoutParams mainParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            mainParams.topMargin = AssistantUi.dp(context, 6);
            buttons.addView(main, mainParams);
            LinearLayout.LayoutParams altParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
            altParams.setMarginStart(AssistantUi.dp(context, 8));
            altParams.topMargin = mainParams.topMargin;
            buttons.addView(alt, altParams);
            col.addView(buttons);
            card.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            ((FrameLayout) itemView).addView(card, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
            card.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            main.setOnClickListener(v1 -> {
                if (row != null) actions.errorAction(row);
            });
            alt.setOnClickListener(v1 -> {
                if (row != null) actions.useE2b(row);
            });
        }

        @Override
        void bind(@NonNull AssistantRows.Row r, @NonNull AssistantUi.Palette p) {
            row = r;
            Context context = itemView.getContext();
            AssistantRows.ErrorKind kind = r.error == null ? AssistantRows.ErrorKind.OTHER : r.error;
            card.setBackground(AssistantUi.fill(p.errorContainer, AssistantUi.dp(context, 16)));
            AssistantUi.bodySmall(title, p.onErrorContainer);
            AssistantUi.bodySmall(body, p.onErrorContainer);
            title.setText(AssistantRows.errorTitle(kind));
            int bodyRes = AssistantRows.errorBody(kind, r.offerE2b);
            String said = kind == AssistantRows.ErrorKind.SAID ? AssistantMessage.serverWords(r.text) : "";
            AssistantUi.setVisible(body, bodyRes != 0 || !said.isEmpty());
            long liftsAt = AssistantRows.freeLimitLiftsAt(r);
            long now = System.currentTimeMillis();
            if (liftsAt > now) {
                // A time today, else a date: a limit that lifts tomorrow does not read as later today.
                body.setText(context.getString(R.string.assistant_error_free_limit_body_at,
                    android.text.format.DateUtils.formatSameDayTime(liftsAt, now,
                        java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT)));
            } else if (bodyRes != 0) {
                body.setText(bodyRes);
            } else {
                body.setText(said);
            }
            icon.setColorFilter(p.onErrorContainer);
            AssistantRows.ErrorAction action = AssistantRows.errorAction(kind);
            main.setText(action == AssistantRows.ErrorAction.CHOOSE_MODEL ? R.string.assistant_choose_model
                : R.string.assistant_try_again);
            main.setTextColor(p.onErrorContainer);
            main.setStrokeColor(android.content.res.ColorStateList.valueOf(p.onErrorContainer));
            AssistantUi.setVisible(main, r.retry || action == AssistantRows.ErrorAction.CHOOSE_MODEL);
            alt.setText(R.string.assistant_use_e2b);
            alt.setTextColor(p.onErrorContainer);
            alt.setStrokeColor(android.content.res.ColorStateList.valueOf(p.onErrorContainer));
            AssistantUi.setVisible(alt, r.offerE2b && r.retry);
        }
    }

    // ------------------------------------------------------------------------------ settings card

    /**
     * A settings answer as the canvas draws it: per change the setting's name and "old to new", then
     * Apply and Not now side by side (stacked when Not now would not fit), or the outcome
     * (Applied with Undo, Undone, Not applied) in the same 44 dp row; links draw as outline buttons.
     */
    private static final class CardHolder extends Holder {
        private final LinearLayout card;
        private final LinearLayout lines;
        private final ButtonRow buttons;
        private final MaterialButton apply;
        private final MaterialButton notNow;
        private final LinearLayout result;
        private final TextView caption;
        private final MaterialButton undo;
        private final LinearLayout links;
        private final Actions actions;
        private AssistantRows.Row row;

        CardHolder(@NonNull Context context, @NonNull Actions actions) {
            super(new FrameLayout(context));
            this.actions = actions;
            card = new LinearLayout(context);
            card.setOrientation(LinearLayout.VERTICAL);
            int h = AssistantUi.dp(context, 14);
            card.setPadding(h, AssistantUi.dp(context, 14), h, AssistantUi.dp(context, 12));
            lines = new LinearLayout(context);
            lines.setOrientation(LinearLayout.VERTICAL);
            card.addView(lines);
            buttons = new ButtonRow(context);
            apply = pill(context);
            apply.setText(R.string.assistant_card_apply);
            apply.setOnClickListener(x -> {
                if (row != null) actions.applyCard(row.messageId);
            });
            notNow = pill(context);
            notNow.setText(R.string.assistant_card_not_now);
            notNow.setOnClickListener(x -> {
                if (row != null) actions.declineCard(row.messageId);
            });
            buttons.addView(apply);
            buttons.addView(notNow);
            buttons.arrange(false);
            card.addView(buttons, rowParams(context));
            result = new LinearLayout(context);
            result.setOrientation(LinearLayout.HORIZONTAL);
            result.setGravity(Gravity.CENTER_VERTICAL);
            result.setMinimumHeight(AssistantUi.dp(context, 44));
            caption = AssistantUi.text(context);
            result.addView(caption, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            undo = new MaterialButton(context, null, android.R.attr.borderlessButtonStyle);
            undo.setAllCaps(false);
            undo.setText(R.string.assistant_card_undo);
            undo.setOnClickListener(x -> {
                if (row != null) actions.undoCard(row.messageId);
            });
            result.addView(undo, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
            card.addView(result, rowParams(context));
            links = new LinearLayout(context);
            links.setOrientation(LinearLayout.VERTICAL);
            card.addView(links, rowParams(context));
            ((FrameLayout) itemView).addView(card, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            card.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        }

        private static LinearLayout.LayoutParams rowParams(@NonNull Context context) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = AssistantUi.dp(context, 12);
            return lp;
        }

        /** A 44 dp pill; the caller colours it. */
        private static MaterialButton pill(@NonNull Context context) {
            MaterialButton b = new MaterialButton(context);
            b.setAllCaps(false);
            b.setMinWidth(0);
            b.setMinimumWidth(0);
            b.setMinHeight(AssistantUi.dp(context, 44));
            b.setMinimumHeight(AssistantUi.dp(context, 44));
            b.setInsetTop(0);
            b.setInsetBottom(0);
            b.setCornerRadius(AssistantUi.dp(context, 22));
            b.setMaxLines(1);
            b.setEllipsize(android.text.TextUtils.TruncateAt.END);
            return b;
        }

        private static void outline(@NonNull MaterialButton b, @NonNull AssistantUi.Palette p) {
            b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0));
            b.setStrokeWidth(AssistantUi.dp(b, 1));
            b.setStrokeColor(android.content.res.ColorStateList.valueOf(
                androidx.core.graphics.ColorUtils.setAlphaComponent(p.onSurface, 56)));
            b.setTextColor(p.onSurface);
            b.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
            b.setTextSize(15f);
        }

        @Override
        void bind(@NonNull AssistantRows.Row r, @NonNull AssistantUi.Palette p) {
            row = r;
            SettingsCard c = r.card;
            Context context = itemView.getContext();
            GradientDrawable bg = AssistantUi.fill(p.surfaceHigh, AssistantUi.dp(context, 24));
            bg.setStroke(AssistantUi.dp(context, 1), p.outlineVariant);
            card.setBackground(bg);
            lines.removeAllViews();
            links.removeAllViews();
            if (c == null) return;
            SettingsCard.State state = c.state();
            boolean changes = c.kind == SettingsCard.Kind.CHANGES;
            if (c.kind == SettingsCard.Kind.NO_MATCH) {
                TextView line = AssistantUi.text(context);
                AssistantUi.body(line, p.onSurface);
                line.setText(R.string.assistant_card_no_match);
                lines.addView(line);
            }
            boolean first = true;
            for (SettingsCard.Item item : c.items) {
                addChange(context, p, item, first);
                first = false;
            }
            boolean proposed = changes && state == SettingsCard.State.PROPOSED;
            AssistantUi.setVisible(buttons, proposed);
            if (proposed) {
                apply.setBackgroundTintList(android.content.res.ColorStateList.valueOf(p.primary));
                apply.setTextColor(p.onPrimary);
                apply.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                    android.graphics.Typeface.NORMAL));
                apply.setTextSize(15f);
                outline(notNow, p);
                buttons.arrange(buttons.needsStack(AssistantUi.dp(context, 8)));
            }
            AssistantUi.setVisible(result, changes && !proposed);
            if (changes && !proposed) {
                caption.setText(state == SettingsCard.State.UNDONE ? R.string.assistant_card_undone
                    : state == SettingsCard.State.CHANGED_SINCE ? R.string.assistant_card_changed_since
                    : state == SettingsCard.State.NOT_APPLIED ? R.string.assistant_card_not_applied
                    : R.string.assistant_card_applied);
                if (state == SettingsCard.State.NOT_APPLIED) {
                    AssistantUi.type(caption, 13f, 18f, false, p.onSurfaceVariant);
                } else {
                    AssistantUi.bodySmall(caption, state == SettingsCard.State.CHANGED_SINCE ? p.onSurface : p.success);
                }
                boolean showUndo = state == SettingsCard.State.APPLIED || state == SettingsCard.State.CHANGED_SINCE;
                AssistantUi.setVisible(undo, showUndo);
                undo.setEnabled(state == SettingsCard.State.APPLIED);
            }
            for (SettingsCard.Link link : c.links) {
                MaterialButton button = pill(context);
                outline(button, p);
                button.setGravity(Gravity.CENTER);
                int found = TrmxSettings.foundAs(link.id);
                String name = found == 0 ? link.title : context.getString(found);
                button.setText(name.isEmpty() ? context.getString(R.string.assistant_card_search_settings)
                    : context.getString(R.string.assistant_card_find_setting, name));
                button.setOnClickListener(x -> actions.openSettingsSearch(name.isEmpty() ? link.query : name));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
                if (links.getChildCount() > 0) lp.topMargin = AssistantUi.dp(context, 8);
                links.addView(button, lp);
            }
        }

        /** The setting's name on one line, then its old value struck through, an arrow and the new one. */
        private void addChange(@NonNull Context context, @NonNull AssistantUi.Palette p,
                               @NonNull SettingsCard.Item item, boolean first) {
            LinearLayout path = new LinearLayout(context);
            path.setOrientation(LinearLayout.HORIZONTAL);
            path.setGravity(Gravity.CENTER_VERTICAL);
            ImageView glyph = new ImageView(context);
            glyph.setImageResource(R.drawable.ic_assistant_sliders);
            glyph.setColorFilter(p.primary);
            path.addView(glyph, new LinearLayout.LayoutParams(AssistantUi.dp(context, 20), AssistantUi.dp(context, 20)));
            TextView name = AssistantUi.text(context);
            AssistantUi.type(name, 13f, 18f, false, p.onSurfaceVariant);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            name.setText(TrmxSettings.nameOf(context, item.id, item.title));
            LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            np.setMarginStart(AssistantUi.dp(context, 10));
            path.addView(name, np);
            LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
            if (!first) pp.topMargin = AssistantUi.dp(context, 12);
            lines.addView(path, pp);

            LinearLayout change = new LinearLayout(context);
            change.setOrientation(LinearLayout.HORIZONTAL);
            change.setGravity(Gravity.CENTER_VERTICAL);
            TextView from = AssistantUi.text(context);
            AssistantUi.type(from, 22f, 28f, true, p.onSurfaceVariant);
            from.setPaintFlags(from.getPaintFlags() | android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);
            from.setText(TrmxSettings.valueOf(context, item.id, item.oldValue, item.oldLabel));
            ImageView arrow = new ImageView(context);
            arrow.setImageResource(R.drawable.ic_assistant_arrow_end);
            arrow.setColorFilter(p.onSurfaceVariant);
            TextView to = AssistantUi.text(context);
            AssistantUi.typeWeight(to, 22f, 28f, 600, p.onSurface);
            to.setText(TrmxSettings.valueOf(context, item.id, item.newValue, item.newLabel));
            int gap = AssistantUi.dp(context, 10);
            change.addView(from, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(AssistantUi.dp(context, 18),
                AssistantUi.dp(context, 18));
            ap.setMarginStart(gap);
            ap.setMarginEnd(gap);
            change.addView(arrow, ap);
            change.addView(to, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
            cp.topMargin = AssistantUi.dp(context, 12);
            lines.addView(change, cp);
        }
    }

    // ------------------------------------------------------------------------------ notifications

    /**
     * What came while the user was away: a row for each app with what it wants, which opens it. Or, before
     * there is a summary, the question whether the notifications may be sent, or the way to allow it.
     */
    private static final class MissedHolder extends Holder {
        private final Actions actions;
        private final LinearLayout card;
        private final LinearLayout apps;
        private final TextView heading;
        private final TextView note;
        private final AssistantAnswerRow answers;
        private final MaterialButton send;
        private final MaterialButton keep;
        private final MaterialButton allow;
        private AssistantRows.Row row;

        MissedHolder(@NonNull Context context, @NonNull Actions actions) {
            super(new FrameLayout(context));
            this.actions = actions;
            card = new LinearLayout(context);
            card.setOrientation(LinearLayout.VERTICAL);
            heading = AssistantUi.text(context);
            card.addView(heading, wide());
            note = AssistantUi.text(context);
            LinearLayout.LayoutParams np = wide();
            np.topMargin = AssistantUi.dp(context, 6);
            card.addView(note, np);
            answers = new AssistantAnswerRow(context);
            send = CardHolder.pill(context);
            send.setText(R.string.assistant_missed_send);
            send.setOnClickListener(v -> actions.sendNotifications(row.messageId, true));
            keep = CardHolder.pill(context);
            keep.setText(R.string.assistant_missed_keep);
            keep.setOnClickListener(v -> actions.sendNotifications(row.messageId, false));
            answers.addView(send);
            answers.addView(keep);
            card.addView(answers, CardHolder.rowParams(context));
            allow = CardHolder.pill(context);
            allow.setOnClickListener(v -> actions.allowNotifications(row.messageId, row.missed.kind));
            card.addView(allow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
            apps = new LinearLayout(context);
            apps.setOrientation(LinearLayout.VERTICAL);
            card.addView(apps, wide());
            ((FrameLayout) itemView).addView(card, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            card.setClipToOutline(true);
        }

        private static LinearLayout.LayoutParams wide() {
            return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }

        @Override
        void bind(@NonNull AssistantRows.Row r, @NonNull AssistantUi.Palette p) {
            row = r;
            Context context = itemView.getContext();
            AssistantMissed missed = r.missed;
            if (missed == null) return;
            boolean summary = missed.kind == AssistantMissed.Kind.SUMMARY, asks = missed.kind == AssistantMissed.Kind.ASKS;
            if (summary || asks) {
                GradientDrawable bg = AssistantUi.fill(p.surfaceHigh, AssistantUi.dp(context, 24));
                bg.setStroke(AssistantUi.dp(context, 1), p.outlineVariant);
                card.setBackground(bg);
            } else {
                card.setBackground(null);
            }
            // An app's row is pressed over the card's whole width.
            int side = asks ? AssistantUi.dp(context, 14) : 0, ends = AssistantUi.dp(context, asks ? 14 : summary ? 6 : 0);
            card.setPadding(side, ends, side, ends);
            AssistantUi.setVisible(heading, asks);
            AssistantUi.setVisible(note, asks && r.retry);
            AssistantUi.setVisible(answers, asks && r.retry);
            AssistantUi.setVisible(allow, !summary && !asks);
            AssistantUi.setVisible(apps, summary);
            if (asks) {
                AssistantUi.typeWeight(heading, 16f, 22f, 600, p.onSurface);
                heading.setText(r.text);
                AssistantUi.bodySmall(note, p.onSurfaceVariant);
                note.setText(R.string.assistant_missed_ask_note);
                CardHolder.outline(send, p);
                CardHolder.outline(keep, p);
            } else if (!summary) {
                CardHolder.outline(allow, p);
                allow.setText(missed.kind == AssistantMissed.Kind.NO_ACCESS ? R.string.bw_signals_notifications_allow
                    : R.string.assistant_missed_change);
            }
            apps.removeAllViews();
            if (!summary) return;
            for (AssistantMissed.App app : missed.apps) apps.addView(appRow(context, p, app), wide());
            if (missed.others.isEmpty()) return;
            TextView more = AssistantUi.text(context);
            AssistantUi.type(more, 13f, 18f, false, p.onSurfaceVariant);
            more.setText(context.getResources().getQuantityString(R.plurals.assistant_missed_more, missed.others.size(),
                missed.others.size(), android.text.TextUtils.join(", ", missed.others)));
            int h = AssistantUi.dp(context, 14);
            more.setPadding(h, AssistantUi.dp(context, 6), h, AssistantUi.dp(context, 8));
            apps.addView(more, wide());
        }

        @NonNull
        private View appRow(@NonNull Context context, @NonNull AssistantUi.Palette p, @NonNull AssistantMissed.App app) {
            LinearLayout line = new LinearLayout(context);
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.setMinimumHeight(AssistantUi.dp(context, 48));
            android.util.TypedValue pressed = new android.util.TypedValue();
            if (context.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, pressed, true)) {
                line.setBackgroundResource(pressed.resourceId);
            }
            int h = AssistantUi.dp(context, 14), v = AssistantUi.dp(context, 6);
            line.setPadding(h, v, h, v);
            ImageView icon = new ImageView(context);
            icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            actions.showIcon(icon, app.packageName);
            line.addView(icon, new LinearLayout.LayoutParams(AssistantUi.dp(context, APP_ICON_DP), AssistantUi.dp(context, APP_ICON_DP)));
            LinearLayout words = new LinearLayout(context);
            words.setOrientation(LinearLayout.VERTICAL);
            TextView name = AssistantUi.text(context);
            AssistantUi.type(name, 13f, 18f, false, p.onSurfaceVariant);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            name.setText(app.name);
            words.addView(name);
            TextView says = AssistantUi.text(context);
            AssistantUi.type(says, 15f, 20f, false, p.onSurface);
            says.setMaxLines(2);
            says.setEllipsize(android.text.TextUtils.TruncateAt.END);
            says.setText(app.says());
            words.addView(says);
            LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            wp.setMarginStart(AssistantUi.dp(context, 12));
            line.addView(words, wp);
            line.setOnClickListener(x -> actions.openNotification(app));
            return line;
        }
    }

    // ------------------------------------------------------------------------------ terminal job

    /** The command asked about last, and since when. */
    private static final class Asked {
        /** The next command's card comes in the last one's place: taps meant for that one do nothing yet. */
        static final long READ_MS = 700L;
        private String command = "";
        private long since;

        void on(@NonNull AssistantRows.Row row, int step) {
            String next = row.messageId + " " + step;
            if (next.equals(command)) return;
            command = next;
            since = android.os.SystemClock.uptimeMillis();
        }
    }

    /**
     * What an answer does: the step it asks about on a card with the user's three answers, the one at
     * work with Open in Workspace, and afterwards a quiet line for each, which opens to all of it and
     * what it printed. {@link AssistantRows#FOLDS_FROM} of them or more, in a row, are one line that opens to those.
     */
    private static final class JobHolder extends Holder {
        private final LinearLayout card;
        private final TextView heading;
        /** What the user is asked about, whole however long: they must see all of it. */
        private final TextView command;
        private final AssistantAskFrame.Command block;
        private final StepColumn steps;
        private final TextView note;
        /** The note beside the heading, on a phone turned on its side: there is no line to spare for it. */
        private final TextView noteBeside;
        private final AssistantAnswerRow answers;
        private final MaterialButton run;
        private final MaterialButton refuse;
        private final MaterialButton allow;
        private final FoldLine fold;
        /** The way to where it worked. */
        private final MaterialButton open;
        private final Actions actions;
        private final InPlace inPlace;
        private final Set<String> expanded;
        private final Asked asked;
        private AssistantRows.Row row;
        private AssistantUi.Palette palette;
        /** The question the command block shows, which is read from its top. */
        private String asksAt = "";

        JobHolder(@NonNull Context context, @NonNull Actions actions, @NonNull InPlace inPlace, @NonNull Set<String> expanded,
                  @NonNull Asked asked) {
            super(new AssistantAskFrame(context));
            this.inPlace = inPlace;
            this.expanded = expanded;
            this.asked = asked;
            card = new LinearLayout(context);
            card.setOrientation(LinearLayout.VERTICAL);
            LinearLayout title = new LinearLayout(context);
            title.setGravity(Gravity.CENTER_VERTICAL);
            heading = AssistantUi.text(context);
            title.addView(heading, own());
            noteBeside = AssistantUi.text(context);
            noteBeside.setSingleLine();
            noteBeside.setEllipsize(android.text.TextUtils.TruncateAt.END);
            noteBeside.setGravity(Gravity.END);
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            bp.setMarginStart(AssistantUi.dp(context, 16));
            title.addView(noteBeside, bp);
            card.addView(title, wide());
            fold = new FoldLine(context);
            fold.setOnClickListener(v -> {
                if (row == null) return;
                if (row.folds) actions.unfold(row, !row.unfolded);
                else toggle(row.key);
            });
            card.addView(fold, own());
            command = mono(context, 14f);
            int side = AssistantUi.dp(context, 12), over = AssistantUi.dp(context, 10);
            command.setPadding(side, over, side, over);
            LinearLayout.LayoutParams cp = wide();
            cp.topMargin = AssistantUi.dp(context, 10);
            block = new AssistantAskFrame.Command(context, command);
            card.addView(block, cp);
            steps = new StepColumn(context);
            card.addView(steps, wide());
            note = AssistantUi.text(context);
            LinearLayout.LayoutParams np = wide();
            np.topMargin = AssistantUi.dp(context, 10);
            card.addView(note, np);
            answers = new AssistantAnswerRow(context);
            run = CardHolder.pill(context);
            run.setText(R.string.assistant_job_run);
            run.setOnClickListener(v -> answer(actions, AssistantApprovals.Answer.RUN));
            refuse = CardHolder.pill(context);
            refuse.setText(R.string.assistant_job_refuse);
            refuse.setOnClickListener(v -> answer(actions, AssistantApprovals.Answer.REFUSE));
            answers.addView(run);
            answers.addView(refuse);
            card.addView(answers, CardHolder.rowParams(context));
            allow = CardHolder.pill(context);
            allow.setText(R.string.assistant_job_allow_chat);
            allow.setOnClickListener(v -> answer(actions, AssistantApprovals.Answer.ALLOW_CHAT));
            answers.addView(allow);
            this.actions = actions;
            open = tonal(context);
            open.setOnClickListener(v -> {
                if (row != null && row.jobGoesTo != null) actions.goToWorkspace(row.jobGoesToPane);
                else actions.openTerminal();
            });
            card.addView(open, own());
            ((FrameLayout) itemView).addView(card, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            card.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        }

        /** A phone on its side has no room to spare above and under: the buttons and a line of the command must fit. */
        private void fit(boolean asking) {
            Context context = itemView.getContext();
            boolean low = context.getResources().getConfiguration().screenHeightDp < 480;
            int side = asking ? AssistantUi.dp(context, 14) : 0;
            card.setPadding(side, asking && low ? AssistantUi.dp(context, 8) : side, side,
                asking ? AssistantUi.dp(context, low ? 8 : 12) : 0);
            ViewGroup.MarginLayoutParams room = (ViewGroup.MarginLayoutParams) block.getLayoutParams();
            room.topMargin = AssistantUi.dp(context, low ? 6 : 10);
            block.setLayoutParams(room);
        }

        /** Puts the note where the screen has room for it. */
        private void placeNote(boolean shown) {
            android.content.res.Configuration screen = itemView.getResources().getConfiguration();
            boolean beside = screen.screenHeightDp < 480 && screen.screenWidthDp >= 600;
            AssistantUi.setVisible(note, shown && !beside);
            AssistantUi.setVisible(noteBeside, shown && beside);
        }

        private void answer(@NonNull Actions actions, @NonNull AssistantApprovals.Answer answer) {
            if (row == null || row.job == null || android.os.SystemClock.uptimeMillis() - asked.since < Asked.READ_MS) return;
            actions.answerCommand(row.messageId, row.jobStep, answer);
        }

        private static LinearLayout.LayoutParams wide() {
            return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }

        private static LinearLayout.LayoutParams own() {
            return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }

        /** A small filled button; what is touched is as tall as a finger. */
        private static MaterialButton tonal(@NonNull Context context) {
            MaterialButton b = CardHolder.pill(context);
            int inset = AssistantUi.dp(context, 5), side = AssistantUi.dp(context, 14);
            b.setInsetTop(inset);
            b.setInsetBottom(inset);
            b.setPadding(side, 0, side, 0);
            b.setTextSize(14f);
            b.setStateListAnimator(null);
            return b;
        }

        @Override
        void bind(@NonNull AssistantRows.Row r, @NonNull AssistantUi.Palette p) {
            row = r;
            palette = p;
            Context context = itemView.getContext();
            AssistantJob job = r.job;
            AssistantJob.Step last = job == null ? null : job.last();
            if (last == null) return;
            boolean asking = r.asks();
            if (asking) asked.on(r, r.jobStep);
            String key = r.key + "#" + r.jobStep;
            if (asking) {
                GradientDrawable bg = AssistantUi.fill(p.surfaceHigh, AssistantUi.dp(context, 24));
                bg.setStroke(AssistantUi.dp(context, 1), p.outlineVariant);
                card.setBackground(bg);
            } else {
                card.setBackground(null);
            }
            fit(asking);

            AssistantUi.setVisible(heading, asking);
            boolean changes = asking && (last.kind == AssistantJob.Kind.FILE || last.kind == AssistantJob.Kind.SETTING);
            // A change sends nothing new: the model wrote it.
            boolean noted = asking && !changes && !r.text.isEmpty();
            placeNote(noted);
            ((AssistantAskFrame) itemView).onTurned = () -> {
                fit(asking);
                placeNote(noted);
            };
            AssistantUi.setVisible(answers, asking);
            AssistantUi.setVisible(block, asking);
            ((AssistantAskFrame) itemView).asksAbout(asking ? block : null);
            if (asking) {
                // A setting is named as Settings names it, not as something typed.
                command.setTypeface(last.kind == AssistantJob.Kind.SETTING ? android.graphics.Typeface.DEFAULT : android.graphics.Typeface.MONOSPACE);
                command.setTextColor(p.onSurface);
                block.setBackground(AssistantUi.fill(p.surfaceHighest, AssistantUi.dp(context, 12)));
                if (!key.equals(asksAt)) block.scrollTo(0, 0);
                asksAt = key;
                show(last, command);
                AssistantUi.typeWeight(heading, 16f, 22f, 600, p.onSurface);
                run.setText(changes ? R.string.assistant_job_change : R.string.assistant_job_run);
                refuse.setText(changes ? R.string.assistant_job_refuse_change : R.string.assistant_job_refuse);
                heading.setText(last.kind == AssistantJob.Kind.SETTING ? context.getString(R.string.assistant_job_ask_setting)
                    : last.kind == AssistantJob.Kind.FILE ? context.getString(R.string.assistant_job_ask_file)
                    : last.kind == AssistantJob.Kind.PROGRAM ? context.getString(R.string.assistant_job_ask_command)
                    : last.workspace == null ? context.getString(R.string.assistant_job_ask)
                    : context.getString(last.builds() ? R.string.assistant_job_ask_build
                        : last.usersOwn ? R.string.assistant_job_ask_yours : R.string.assistant_job_ask_in, last.workspace));
                AssistantUi.bodySmall(note, p.onSurfaceVariant);
                note.setText(context.getString(R.string.assistant_job_sent, r.text));
                AssistantUi.bodySmall(noteBeside, p.onSurfaceVariant);
                noteBeside.setText(note.getText());
                run.setBackgroundTintList(android.content.res.ColorStateList.valueOf(p.primary));
                run.setTextColor(p.onPrimary);
                run.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
                run.setTextSize(15f);
                CardHolder.outline(refuse, p);
                CardHolder.outline(allow, p);
                AssistantUi.setVisible(allow, !last.once);
            }

            // Under a folded answer's line the steps are not folded once more.
            boolean folds = r.folds || !r.jobLive && !r.inFold && job.steps.size() >= AssistantRows.FOLDS_FROM;
            boolean unfolded = r.folds ? r.unfolded : folds && expanded.contains(r.key);
            AssistantUi.setVisible(fold, folds);
            if (folds) {
                int count = job.steps.size();
                fold.show(job.ran() == 0 ? context.getString(R.string.assistant_job_refused)
                    : context.getResources().getQuantityString(R.plurals.assistant_job_steps, count, count), p);
                fold.setOpen(unfolded);
            }

            // The newest are enough to follow it by; all of them are there once it is done.
            int works = !r.jobLive ? 0 : Math.min(asking ? LIVE_STEPS - 1 : LIVE_STEPS, job.steps.size() - (asking ? 1 : 0));
            boolean lines = !r.jobLive && (!folds || unfolded && !r.folds);
            boolean looksIn = unfolded || r.inFold;
            boolean marks = folds || r.inFold;
            // The way to the terminal stands under the newest step: where it is not seen yet, that one opens to it, whatever it was.
            boolean leads = r.jobOpens && r.jobGoesTo == null && !looksIn;
            // Under a folded answer's line the thin one goes on from row to row: the thread draws it.
            steps.show(works > 0 ? works : lines ? job.steps.size() : 0, marks, folds, p);
            for (int i = 0, from = job.steps.size() - (asking ? 1 : 0) - works; i < works; i++) {
                AssistantJob.Step step = job.steps.get(from + i);
                boolean typed = step.kind == AssistantJob.Kind.COMMAND || step.kind == AssistantJob.Kind.PROGRAM;
                boolean runs = step.state == AssistantJob.State.RUNNING;
                boolean shows = typed && r.jobShows;
                steps.at(i).show(step, p, false, runs, runs && !r.jobTaken, false, false, shows, shows ? actions::showTerminal : null);
            }
            for (int i = 0; lines && i < job.steps.size(); i++) {
                String step = r.key + "#" + i;
                boolean open = expanded.contains(step);
                steps.at(i).show(job.steps.get(i), p, marks, false, false, open, leads && i == job.steps.size() - 1, false, () -> toggle(step));
                looksIn |= open;
            }
            AssistantUi.setVisible(steps, steps.getChildCount() > 0);

            // While it works the window's header has it.
            boolean opens = !asking && (r.jobGoesTo != null || r.jobOpens && !r.jobLive && looksIn);
            AssistantUi.setVisible(open, opens);
            ((LinearLayout.LayoutParams) open.getLayoutParams()).setMarginStart(
                AssistantUi.dp(context, r.inFold ? AssistantRail.ROW_INSET_DP : folds ? ANSWER_INSET_DP : BESIDE_ICON_DP));
            open.setText(r.jobGoesTo != null ? context.getString(R.string.assistant_job_go, r.jobGoesTo) : context.getString(R.string.assistant_job_open));
            open.setBackgroundTintList(android.content.res.ColorStateList.valueOf(p.secondaryContainer));
            open.setTextColor(p.onSecondaryContainer);
        }

        /** Opens or closes what has {@code key} in this row. */
        private void toggle(@NonNull String key) {
            if (row == null) return;
            if (!expanded.remove(key)) expanded.add(key);
            inPlace.keep(row.key, () -> bind(row, palette));
        }

        /** The step's command, or its panes' under each other with their numbers, each line's rest under its command. */
        private static void show(@NonNull AssistantJob.Step step, @NonNull TextView in) {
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

        /** The steps under each other, each with a mark on the thin line where a {@link FoldLine} opened them. */
        private static final class StepColumn extends AssistantRail {
            StepColumn(@NonNull Context context) {
                super(context);
            }

            /** Has {@code count} steps, with their marks and the thin line itself or without. */
            void show(int count, boolean marks, boolean ruled, @NonNull AssistantUi.Palette p) {
                if (getChildCount() > count) removeViews(count, getChildCount() - count);
                while (getChildCount() < count) addView(new StepView(getContext()), wide());
                dress(marks, ruled, p);
            }

            @NonNull
            StepView at(int step) {
                return (StepView) getChildAt(step);
            }

            @Override
            float markIn(@NonNull View row) {
                return ((StepView) row).firstLine();
            }
        }

        /**
         * One step: its line, and under it what it printed and how it ended. Shown again it keeps its views, so
         * a finger or the focus on the line stays there.
         */
        private static final class StepView extends LinearLayout {
            private static final int OUTPUT_LINES = 12;
            /** Of a program that still runs. */
            private static final int LIVE_LINES = 4;
            private final StepLine line;
            private final TextView printed;
            private final TextView state;

            StepView(@NonNull Context context) {
                super(context);
                setOrientation(VERTICAL);
                line = new StepLine(context);
                addView(line, wide());
                printed = mono(context, 12f);
                state = AssistantUi.text(context);
                addView(printed, wide());
                addView(state, wide());
            }

            /** Where the middle of its first line is. */
            float firstLine() {
                return line.firstLine;
            }

            /**
             * @param marked it has a mark on a thin line, and so no icon
             * @param live it runs now
             * @param bare what it prints is seen nowhere else: the end of that stands under it
             * @param leads something else opens with it
             * @param shows a tap opens the terminal, not the step
             */
            void show(@NonNull AssistantJob.Step step, @NonNull AssistantUi.Palette p, boolean marked, boolean live, boolean bare, boolean open,
                      boolean leads, boolean shows, @Nullable Runnable tap) {
                int in = AssistantUi.dp(getContext(), marked ? ANSWER_INSET_DP : BESIDE_ICON_DP), under = AssistantUi.dp(getContext(), 6);
                printed.setPaddingRelative(in, 0, 0, under);
                state.setPaddingRelative(in, 0, 0, under);
                boolean refused = step.state == AssistantJob.State.REFUSED;
                String output = refused ? "" : step.output.trim();
                boolean longer = !step.builds() && step.command.trim().indexOf('\n') >= 0;
                line.show(step, p, marked, live, open, leads || longer || !output.isEmpty() || step.failed()
                    || step.state == AssistantJob.State.STOPPED, shows, tap);
                boolean prints = !output.isEmpty() && (open || bare && step.kind == AssistantJob.Kind.PROGRAM);
                AssistantUi.setVisible(printed, prints);
                if (prints) {
                    String[] lines = output.split("\n");
                    int from = Math.max(0, lines.length - (live ? LIVE_LINES : OUTPUT_LINES));
                    printed.setTextColor(p.onSurfaceVariant);
                    printed.setMaxLines(live ? LIVE_LINES : Integer.MAX_VALUE);
                    printed.setEllipsize(live ? android.text.TextUtils.TruncateAt.END : null);
                    printed.setText(String.join("\n", java.util.Arrays.asList(lines).subList(from, lines.length)));
                }
                // That one never ran is seen without opening it.
                String said = refused ? getContext().getString(R.string.assistant_job_refused)
                    : !open ? null : step.state == AssistantJob.State.STOPPED ? getContext().getString(R.string.assistant_stopped)
                    : step.failed() ? getContext().getString(R.string.assistant_job_failed, step.exitCode) : null;
                AssistantUi.setVisible(state, said != null);
                if (said == null) return;
                AssistantUi.meta(state, step.failed() ? p.error : p.onSurfaceVariant);
                state.setText(said);
            }
        }

        /** What kind a step is as an icon, its first line, two while it runs, or all of it once open, and how long it took. */
        private static final class StepLine extends LinearLayout {
            private static final int HEIGHT_DP = 36, MARKED_HEIGHT_DP = 30, ICON_DP = AssistantRail.ICON_DP;
            /** One that was done sooner says nothing of its time. */
            private static final long LEAST_MS = 100L;
            private final ImageView icon;
            private final LinearLayout words;
            private final TextView time;
            private float firstLine;
            private boolean shows;
            private boolean opens;
            private boolean open;

            StepLine(@NonNull Context context) {
                super(context);
                icon = new ImageView(context);
                icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                int size = AssistantUi.dp(context, ICON_DP);
                LayoutParams ip = new LayoutParams(size, size);
                ip.setMarginEnd(AssistantUi.dp(context, BESIDE_ICON_DP - AssistantRail.ICON_START_DP - ICON_DP));
                addView(icon, ip);
                words = new LinearLayout(context);
                words.setOrientation(VERTICAL);
                addView(words, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
                time = AssistantUi.text(context);
                time.setTextSize(13f);
                time.setFontFeatureSettings("tnum");
                LayoutParams tp = own();
                tp.setMarginStart(AssistantUi.dp(context, 12));
                addView(time, tp);
                setBackground(AssistantUi.lineRipple(context));
            }

            /**
             * @param more there is more than its line shows, besides what may not fit
             * @param shows the tap opens the terminal, which there is however little the line says
             */
            void show(@NonNull AssistantJob.Step step, @NonNull AssistantUi.Palette p, boolean marked, boolean live, boolean open,
                      boolean more, boolean shows, @Nullable Runnable toggle) {
                Context context = getContext();
                AssistantUi.setVisible(icon, !marked);
                icon.setImageResource(icon(step.kind));
                icon.setColorFilter(p.onSurfaceVariant);
                String command = step.command.trim();
                // Each pane it sets up has its line; of anything else the first one names it.
                boolean panes = step.builds() && !open;
                String[] lines = command.split("\n", panes ? -1 : 2);
                int count = panes ? lines.length : 1;
                if (words.getChildCount() > count) words.removeViews(count, words.getChildCount() - count);
                while (words.getChildCount() < count) words.addView(mono(context, 13f), wide());
                for (int i = 0; i < count; i++) {
                    TextView line = (TextView) words.getChildAt(i);
                    line.setTypeface(step.kind == AssistantJob.Kind.SETTING ? android.graphics.Typeface.DEFAULT : android.graphics.Typeface.MONOSPACE);
                    line.setTextColor(live || open ? p.onSurface : p.onSurfaceVariant);
                    line.setMaxLines(open ? Integer.MAX_VALUE : live && !panes ? 2 : 1);
                    line.setEllipsize(open ? null : android.text.TextUtils.TruncateAt.END);
                    if (panes) line.setText((i + 1) + "  " + lines[i]);
                    else if (open || live) JobHolder.show(step, line);
                    else line.setText(lines[0]);
                }
                // The icon stands beside the first line, however large the words are.
                int high = ((TextView) words.getChildAt(0)).getLineHeight();
                int over = Math.max(AssistantUi.dp(context, 4), (AssistantUi.dp(context, marked ? MARKED_HEIGHT_DP : HEIGHT_DP) - high) / 2);
                firstLine = over + high / 2f;
                setPaddingRelative(AssistantUi.dp(context, marked ? ANSWER_INSET_DP : AssistantRail.ICON_START_DP), over, AssistantUi.dp(context, 8), over);
                icon.setTranslationY((high - AssistantUi.dp(context, ICON_DP)) / 2f);
                boolean timed = step.tookMs >= LEAST_MS && (step.kind == AssistantJob.Kind.COMMAND || step.kind == AssistantJob.Kind.PROGRAM);
                AssistantUi.setVisible(time, timed);
                if (timed) {
                    time.setText(TerminalStep.time(step.tookMs));
                    time.setTextColor(p.onSurfaceVariant);
                }
                this.open = open;
                this.shows = shows;
                opens = toggle != null && (more || open || shows);
                setOnClickListener(toggle == null ? null : v -> toggle.run());
                setClickable(opens);
            }

            private static int icon(@NonNull AssistantJob.Kind kind) {
                switch (kind) {
                    case FILE: return R.drawable.ic_ms_description;
                    case SETTING: return R.drawable.ic_ms_tune;
                    case LOOK: return R.drawable.ic_ms_search;
                    default: return R.drawable.ic_ms_terminal;
                }
            }

            @Override
            public void onInitializeAccessibilityNodeInfo(@NonNull AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(info);
                if (shows) sayTap(this, info, R.string.assistant_job_show_terminal);
                else sayTap(this, info, open);
            }

            @Override
            protected void onLayout(boolean changed, int l, int t, int r, int b) {
                super.onLayout(changed, l, t, r, b);
                // A tap on a line that did not fit opens the rest of it.
                if (hasOnClickListeners()) setClickable(opens || isCut());
            }

            private boolean isCut() {
                for (int i = 0; i < words.getChildCount(); i++) {
                    android.text.Layout text = ((TextView) words.getChildAt(i)).getLayout();
                    if (text != null && text.getLineCount() > 0 && text.getEllipsisCount(text.getLineCount() - 1) > 0) return true;
                }
                return false;
            }
        }

        private static TextView mono(@NonNull Context context, float sp) {
            TextView v = AssistantUi.text(context);
            v.setTypeface(android.graphics.Typeface.MONOSPACE);
            v.setTextSize(sp);
            v.setTextDirection(View.TEXT_DIRECTION_LTR);
            return v;
        }
    }

    /** Apply and Not now: side by side at equal width, or stacked once Not now would be cut. */
    private static final class ButtonRow extends LinearLayout {
        ButtonRow(@NonNull Context context) {
            super(context);
        }

        /** Whether "Not now" does not fit half the card's width. */
        boolean needsStack(int gapPx) {
            View parent = (View) getParent();
            int width = parent == null ? 0 : parent.getWidth() - parent.getPaddingLeft() - parent.getPaddingRight();
            if (width <= 0 || getChildCount() < 2) return false;
            MaterialButton b = (MaterialButton) getChildAt(1);
            float need = b.getPaint().measureText(b.getText().toString()) + b.getPaddingLeft() + b.getPaddingRight();
            return need > (width - gapPx) / 2f;
        }

        void arrange(boolean stacked) {
            int want = stacked ? VERTICAL : HORIZONTAL;
            Context c = getContext();
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                int w = stacked ? ViewGroup.LayoutParams.MATCH_PARENT : 0;
                float weight = stacked ? 0f : 1f;
                int top = i > 0 && stacked ? AssistantUi.dp(c, 8) : 0;
                int start = i > 0 && !stacked ? AssistantUi.dp(c, 8) : 0;
                LayoutParams lp = (LayoutParams) child.getLayoutParams();
                if (lp == null) {
                    lp = new LayoutParams(w, ViewGroup.LayoutParams.WRAP_CONTENT, weight);
                    lp.topMargin = top;
                    lp.setMarginStart(start);
                    child.setLayoutParams(lp);
                } else if (lp.width != w || lp.weight != weight || lp.topMargin != top || lp.getMarginStart() != start) {
                    lp.width = w;
                    lp.weight = weight;
                    lp.topMargin = top;
                    lp.setMarginStart(start);
                    child.setLayoutParams(lp);
                }
            }
            if (getOrientation() != want) setOrientation(want);
        }
    }

    // ------------------------------------------------------------------------------ cut-off

    private static final class CutoffHolder extends Holder {
        private final View left;
        private final View right;
        private final TextView text;

        CutoffHolder(@NonNull Context context) {
            super(new LinearLayout(context));
            LinearLayout row = (LinearLayout) itemView;
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            left = new View(context);
            right = new View(context);
            text = AssistantUi.text(context);
            text.setText(R.string.assistant_cutoff);
            text.setGravity(Gravity.CENTER_HORIZONTAL);
            text.setMaxWidth(AssistantUi.dp(context, 290));
            int gap = AssistantUi.dp(context, 12);
            int min = AssistantUi.dp(context, 12);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 1, 1f);
            lp.setMarginEnd(gap);
            row.addView(left, lp);
            row.addView(text, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(0, 1, 1f);
            rp.setMarginStart(gap);
            row.addView(right, rp);
            left.setMinimumWidth(min);
            right.setMinimumWidth(min);
        }

        @Override
        void bind(@NonNull AssistantRows.Row row, @NonNull AssistantUi.Palette p) {
            AssistantUi.meta(text, p.onSurfaceVariant);
            left.setBackgroundColor(p.outlineVariant);
            right.setBackgroundColor(p.outlineVariant);
        }
    }
}
