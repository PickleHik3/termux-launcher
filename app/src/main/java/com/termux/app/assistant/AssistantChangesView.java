package com.termux.app.assistant;

import android.annotation.SuppressLint;
import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.NestedScrollView;

import com.termux.R;

import java.io.File;
import java.util.Collections;
import java.util.List;

/**
 * All an answer changed, in the chat's place: a card for each file with the lines that came and went, and the way back.
 * The field under it says what is to be changed about that (ADR 0099).
 */
@SuppressLint("ViewConstructor")
final class AssistantChangesView extends NestedScrollView {

    interface Listener {
        /** A file goes back to what it was before the answer, or to what the answer made of it. */
        void swap(long messageId, @NonNull AssistantJob.Change change);

        void open(@NonNull File file);

        void held(@NonNull View at, @NonNull File file);
    }

    private static final int GAP_DP = 8, HEAD_DP = 46, SIDE_DP = 16, UNDER_DP = 8;

    private final Listener listener;
    private final LinearLayout column;
    private long messageId;
    private List<AssistantJob.Change> shown = Collections.emptyList();
    @Nullable private AssistantUi.Palette palette;

    AssistantChangesView(@NonNull Context context, @NonNull Listener listener) {
        super(context);
        this.listener = listener;
        setClipToPadding(false);
        setOverScrollMode(OVER_SCROLL_NEVER);
        setVerticalScrollBarEnabled(false);
        setVerticalFadingEdgeEnabled(true);
        setFadingEdgeLength(AssistantUi.dp(context, 32));
        column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        addView(column, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /** How tall all of it is, as last measured, px. */
    int wholePx() { return getPaddingTop() + column.getMeasuredHeight() + getPaddingBottom(); }

    /** The answer whose changes they are. */
    long messageId() { return messageId; }

    /** Shows {@code changes}; {@code from}: the file whose card is to be seen, null to stay where it is. */
    void show(long messageId, @NonNull List<AssistantJob.Change> changes, @Nullable String from, @NonNull AssistantUi.Palette p) {
        if (this.messageId != messageId || !changes.equals(shown) || p != palette) {
            this.messageId = messageId;
            shown = changes;
            palette = p;
            column.removeAllViews();
            for (AssistantJob.Change each : changes) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (column.getChildCount() > 0) lp.topMargin = AssistantUi.dp(this, GAP_DP);
                column.addView(card(each, AssistantFilesView.name(each, changes), p), lp);
            }
        }
        if (from == null) return;
        int at = 0;
        for (int i = 0; i < changes.size(); i++) if (changes.get(i).path.equals(from)) at = i;
        View card = column.getChildAt(at);
        post(() -> scrollTo(0, card.getTop()));
    }

    @NonNull
    private View card(@NonNull AssistantJob.Change change, @NonNull String name, @NonNull AssistantUi.Palette p) {
        Context c = getContext();
        File file = new File(change.path);
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(AssistantUi.fill(p.stepLook, AssistantUi.dp(c, AssistantThreadAdapter.BUBBLE_DP)));
        card.setClipToOutline(true);
        LinearLayout head = new LinearLayout(c);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setMinimumHeight(AssistantUi.dp(c, HEAD_DP));
        head.setPaddingRelative(AssistantUi.dp(c, SIDE_DP), 0, AssistantUi.dp(c, change.turns().isEmpty() ? SIDE_DP : 4), 0);
        TextView named = AssistantUi.text(c), count = AssistantUi.text(c);
        AssistantUi.type(named, 15f, 20f, false, p.onSurface);
        named.setSingleLine(true);
        named.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        named.setText(name);
        head.addView(named, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        AssistantUi.type(count, 13f, 18f, false, p.onSurfaceVariant);
        count.setText(AssistantFilesView.count(c, change, p));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.setMarginStart(AssistantUi.dp(c, 8));
        head.addView(count, cp);
        if (!change.turns().isEmpty()) {
            ImageButton back = AssistantUi.iconButton(c, R.drawable.ic_rl_undo, R.string.assistant_skill_put_back, p.onSurface, 18f, HEAD_DP);
            // The same arrow the other way round.
            if (change.isUndone()) back.setScaleX(-1f);
            back.setContentDescription(c.getString(change.isUndone() ? R.string.assistant_card_apply : R.string.assistant_skill_put_back) + ", " + name);
            back.setTooltipText(back.getContentDescription());
            back.setOnClickListener(v -> listener.swap(messageId, change));
            head.addView(back);
        }
        boolean opens = AssistantFiles.opens(c, file);
        if (opens) {
            head.setOnClickListener(v -> listener.open(file));
            head.setBackground(AssistantUi.ripple(c, new android.graphics.drawable.ColorDrawable(android.graphics.Color.WHITE)));
        }
        head.setOnLongClickListener(v -> {
            listener.held(head, file);
            return true;
        });
        head.setContentDescription(name + ", " + count.getText());
        card.addView(head);
        if (change.diff.isEmpty()) return card;
        int side = AssistantUi.dp(c, SIDE_DP);
        AssistantDiffView diff = new AssistantDiffView(c, side, side);
        diff.show(change.diff, p);
        LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dp.bottomMargin = AssistantUi.dp(c, UNDER_DP);
        card.addView(diff, dp);
        return card;
    }
}
