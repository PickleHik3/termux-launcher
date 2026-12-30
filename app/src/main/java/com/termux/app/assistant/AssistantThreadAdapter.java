package com.termux.app.assistant;

import android.content.Context;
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
import androidx.annotation.StringRes;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.termux.R;
import com.termux.app.assistant.agent.tools.PlanTool;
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

        /** Types {@code command} at the prompt of a terminal of the user's, and goes there; they press Enter. */
        default void typeInTerminal(@NonNull String command) {
        }

        /** The share button of the answer {@code messageId}, whose words are {@code text}, was tapped. */
        void share(@NonNull View at, long messageId, @NonNull String text);

        /** The user holds a message of their own; {@code messageId} 0 for one sent into an answer. */
        default void onHeld(@NonNull View at, long messageId, @NonNull String text) {
        }

        /** Puts the picture at {@code path} in {@code view}. */
        default void showPicture(@NonNull ImageView view, @NonNull String path) {
        }

        void retry(long messageId);

        /** A message its model does not have yet goes back to the field. */
        default void takeBack(@NonNull String text) {
        }

        /** Apply on a settings card: writes its changes. */
        default void applyCard(long messageId) {
        }

        /** Undo on an applied settings card: puts the old values back. */
        default void undoCard(long messageId) {
        }

        /** Not now on an offered settings card: it stays in the thread as "Not applied"; nothing is written. */
        default void declineCard(long messageId) {
        }

        /** Goes to the chat a waiting question waits for. */
        default void openChat(long chatId) {
        }

        /** Goes to the chat of an agent the open one gave work to; Back comes back. */
        default void openAgent(long chatId) {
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

    /**
     * Keeps the row with {@code key} where it is while what a line of it opens comes or goes; {@code whole}: a thread
     * at its end brings as much of it into view as there is room for.
     */
    interface InPlace {
        void keep(@NonNull String key, @NonNull Runnable change, boolean whole);
    }

    private static final float USER_MAX_FRACTION = 0.84f;
    /** Words that stand with no bubble are this far in from the thread's edge, dp. */
    private static final int ANSWER_INSET_DP = AssistantRail.TEXT_INSET_DP;
    /** Where the words beside an icon begin, on a line with no card, dp. */
    private static final int BESIDE_ICON_DP = AssistantRail.WORDS_DP;
    /** The corners of a bubble, of a card's end, and of either where it stands close to the next of its answer, dp. */
    static final int BUBBLE_DP = 20;
    private static final int CARD_DP = 16, CLOSE_DP = 6;
    /** Between what stands close together, dp. */
    private static final int CLOSE_GAP_DP = 3;
    /** Between an answer and what stands under it, the face at work or what can be done with it, dp: it ends where it was. */
    private static final int UNDER_ANSWER_DP = 4;
    /** Around a bubble's words, dp. */
    private static final int WORDS_SIDE_DP = 14, WORDS_OVER_DP = 9;
    /** A card's icon, where it begins and the room after it, and where that puts the words, dp. */
    private static final int CARD_ICON_DP = 20, CARD_START_DP = 12, CARD_AFTER_ICON_DP = 10,
        CARD_WORDS_DP = CARD_START_DP + CARD_ICON_DP + CARD_AFTER_ICON_DP;
    /** The room the small face stands in, dp. */
    static final int FACE_ROOM_WIDE_DP = 52, FACE_ROOM_HIGH_DP = 44;
    /** The face's bubble stands this far within its row, over and under it, dp. */
    static final int FACE_GROUND_IN_DP = 2;
    /** As many of a working answer's steps are shown. */
    private static final int LIVE_STEPS = 3;
    /** An app's icon on a summary's card, dp. */
    static final int APP_ICON_DP = 28;

    private final Actions actions;
    private final InPlace inPlace;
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

    /** What its row shows; there is one. */
    @Nullable private AssistantTerminalWindow terminal;

    void setTerminal(@NonNull AssistantTerminalWindow terminal) {
        this.terminal = terminal;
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

    /** The name of step {@code index} of an answer ({@link AssistantThreadRide#name}). */
    @NonNull
    static String pieceOf(long messageId, int index) {
        return "m" + messageId + "#" + index;
    }

    /** Whether some of what is shown goes away with {@code next}: a row, or the steps of one that is done. */
    boolean loses(@NonNull List<AssistantRows.Row> next) {
        int at = 0;
        for (AssistantRows.Row row : rows) {
            while (at < next.size() && !next.get(at).key.equals(row.key)) at++;
            if (at == next.size()) return true;
            if (row.jobLive && !next.get(at).jobLive || row.unfolded && !next.get(at).unfolded) return true;
        }
        return false;
    }

    @NonNull
    String keyAt(int position) {
        return rows.get(position).key;
    }

    /** Where the row with {@code key} is, or -1. */
    int positionOf(@NonNull String key) {
        for (int i = 0; i < rows.size(); i++) if (rows.get(i).key.equals(key)) return i;
        return -1;
    }

    /** The row the open checklist of an answer at work stands in, or null. It is another one once the next steps begin. */
    @Nullable
    String openPlan() {
        for (int i = rows.size() - 1; i >= 0; i--) {
            AssistantRows.Row row = rows.get(i);
            if (row.plan != null) return expandedJobs.contains("p" + row.messageId) ? row.key : null;
        }
        return null;
    }

    /**
     * What the thread ends with that is read from its top, as a mark of its own: a summary of the
     * notifications. Null for anything else.
     */
    @Nullable
    String readAtEnd() {
        int last = lastRead();
        return last < 0 || !isSummary(rows.get(last)) ? null : "summary " + rows.get(last).messageId;
    }

    /** The last row there is something to read in: the face's own is none. */
    int lastRead() {
        int last = rows.size() - 1;
        return last >= 0 && rows.get(last).type == AssistantRows.Type.TAIL ? last - 1 : last;
    }

    /** The row {@link #readAtEnd()} starts with: the last, or the sentence over a summary's card. */
    int readFrom() {
        int last = lastRead();
        return last > 0 && isSummary(rows.get(last)) && rows.get(last - 1).messageId == rows.get(last).messageId
            ? last - 1 : last;
    }

    /** The row the small face stands on, or -1. */
    int facePosition() {
        for (int i = rows.size() - 1; i >= 0; i--) if (rows.get(i).face) return i;
        return -1;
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
            case USER: return new UserHolder(context, actions);
            case QUEUED: return new QueuedHolder(context, actions);
            case ANSWER: return new AnswerHolder(context, actions, inPlace, expandedThinking);
            case WAITING: return new StatusHolder(context, actions);
            case UNSURE: return StatusHolder.unsure(context);
            case ERROR: return new ErrorHolder(context, actions);
            case CARD: return new CardHolder(context, actions);
            case JOB: return new JobHolder(context, actions, inPlace, expandedJobs, fill -> {
                if (terminal != null) terminal.setGround(fill);
            });
            case MISSED: return new MissedHolder(context, actions);
            case TERMINAL: return new TerminalHolder(context);
            case TAIL: return new TailHolder(context, inPlace, expandedJobs);
            default: return new CutoffHolder(context);
        }
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        holder.setGrouped(isLaterInUserGroup(rows, position));
        AssistantRows.Row row = rows.get(position);
        // An answer and its steps are pieces of their own.
        if (row.type != AssistantRows.Type.ANSWER && row.type != AssistantRows.Type.JOB) AssistantThreadRide.name(holder.itemView, row.piece);
        holder.bind(row, palette);
    }

    /** Whether the row is a user message directly after another user message (no answer between). */
    static boolean isLaterInUserGroup(@NonNull List<AssistantRows.Row> list, int position) {
        return position > 0 && position < list.size()
            && list.get(position).type == AssistantRows.Type.USER
            && list.get(position - 1).type == AssistantRows.Type.USER;
    }

    /** The room the one terminal stands in while this row shows it. */
    private final class TerminalHolder extends Holder {
        TerminalHolder(@NonNull Context context) {
            super(new android.widget.FrameLayout(context));
        }

        @Override
        void bind(@NonNull AssistantRows.Row row, @NonNull AssistantUi.Palette p) {
            ViewGroup room = (ViewGroup) itemView;
            if (terminal == null) return;
            if (terminal.getParent() != room) {
                if (terminal.getParent() != null) ((ViewGroup) terminal.getParent()).removeView(terminal);
                room.addView(terminal);
            }
            int high = terminal.highPx();
            ViewGroup.LayoutParams lp = terminal.getLayoutParams();
            if (lp.height != high) {
                lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
                lp.height = high;
                terminal.setLayoutParams(lp);
            }
            terminal.setInk(p.onSurfaceVariant);
            float[] radii = corners(terminal, CARD_DP, row.starts, row.ends);
            // Its command's row says what ground they stand on.
            if (row.goesOn) java.util.Arrays.fill(radii, 0, 4, 0f);
            else terminal.setGround(p.stepLook);
            terminal.setCorners(radii);
        }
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

    /** The room over a row, dp: what is one answer stands close, what the user says a little further off. */
    static int roomAbove(@NonNull List<AssistantRows.Row> list, int position) {
        if (position == 0) return 0;
        if (isLaterInUserGroup(list, position)) return CLOSE_GAP_DP;
        AssistantRows.Row row = list.get(position), above = list.get(position - 1);
        if (row.type == AssistantRows.Type.QUEUED && above.type == AssistantRows.Type.QUEUED) return 4;
        if (row.goesOn) return above.opensUnder ? 0 : CLOSE_GAP_DP;
        if (row.type == AssistantRows.Type.TAIL) return above.type == AssistantRows.Type.USER ? 12 : UNDER_ANSWER_DP;
        return belongsToAbove(list, position) ? 8 : row.type == AssistantRows.Type.USER ? 16 : 12;
    }

    /** The room between rows. */
    static final class Gap extends RecyclerView.ItemDecoration {
        @Override
        public void getItemOffsets(@NonNull Rect outRect, @NonNull View view, @NonNull RecyclerView parent,
                                   @NonNull RecyclerView.State state) {
            int position = parent.getChildAdapterPosition(view);
            if (position < 0 || !(parent.getAdapter() instanceof AssistantThreadAdapter)) return;
            List<AssistantRows.Row> rows = ((AssistantThreadAdapter) parent.getAdapter()).rows;
            if (position < rows.size()) outRect.top = AssistantUi.dp(parent.getContext(), roomAbove(rows, position));
        }
    }

    /**
     * Gives {@code view} a ground in {@code fill} with an edge in {@code edge} (0 for none): round at its end by
     * {@code endDp}, and at its start by the bubble's corner where it begins or ends its answer.
     */
    private static void ground(@NonNull View view, int fill, int edge, int endDp, boolean starts, boolean ends) {
        ground(view, fill, edge, corners(view, endDp, starts, ends));
    }

    private static void ground(@NonNull View view, int fill, int edge, @NonNull float[] radii) {
        Context context = view.getContext();
        AssistantGround ground = view.getBackground() instanceof AssistantGround ? (AssistantGround) view.getBackground() : new AssistantGround();
        ground.wear(fill, edge, AssistantUi.dp(context, 1.5f), radii);
        if (view.getBackground() != ground) view.setBackground(ground);
    }

    @NonNull
    private static float[] corners(@NonNull View view, int endDp, boolean starts, boolean ends) {
        Context context = view.getContext();
        float end = AssistantUi.dp(context, endDp), top = AssistantUi.dp(context, starts ? BUBBLE_DP : CLOSE_DP),
            bottom = AssistantUi.dp(context, ends ? BUBBLE_DP : CLOSE_DP);
        float[] radii = new float[8];
        // The launcher's pages run left to right in every language.
        setRadii(radii, top, end, end, bottom);
        return radii;
    }

    /** A card's corners; {@code opens}: the terminal goes on from its lower end. */
    @NonNull
    private static float[] cardCorners(@NonNull View view, boolean starts, boolean ends, boolean opens) {
        float[] radii = corners(view, CARD_DP, starts, ends);
        if (opens) java.util.Arrays.fill(radii, 4, 8, 0f);
        return radii;
    }

    /** Where a finger lights {@code view}, in its own corners. */
    @NonNull
    private static android.graphics.drawable.Drawable pressed(@NonNull View view, @NonNull float[] radii) {
        GradientDrawable mask = AssistantUi.fill(android.graphics.Color.WHITE, 0f);
        mask.setCornerRadii(radii);
        return AssistantUi.ripple(view.getContext(), mask);
    }

    /**
     * The line that folds a part of an answer: an arrow, a few quiet words and, for steps, a mark in the colour of
     * each. What it opens stands under it.
     */
    private static final class FoldLine extends LinearLayout {
        private final ImageView chevron;
        private final TextView label;
        private final Marks marks;
        private boolean open;

        FoldLine(@NonNull Context context) {
            super(context);
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            setMinimumHeight(AssistantUi.dp(context, 40));
            setPaddingRelative(AssistantUi.dp(context, CARD_START_DP), 0, AssistantUi.dp(context, WORDS_SIDE_DP), 0);
            chevron = new ImageView(context);
            chevron.setImageResource(R.drawable.ic_assistant_chevron);
            chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LayoutParams cp = new LayoutParams(AssistantUi.dp(context, CARD_ICON_DP), AssistantUi.dp(context, CARD_ICON_DP));
            cp.setMarginEnd(AssistantUi.dp(context, CARD_AFTER_ICON_DP));
            addView(chevron, cp);
            label = AssistantUi.text(context);
            addView(label, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            marks = new Marks(context);
            LayoutParams mp = new LayoutParams(0, AssistantUi.dp(context, 6), 1f);
            mp.setMarginStart(AssistantUi.dp(context, 12));
            addView(marks, mp);
        }

        /** {@code says}: what the marks' colours say, for the ear. */
        void show(@NonNull String words, @Nullable String says, @NonNull int[] inks, boolean starts, boolean ends, boolean opens, @NonNull AssistantUi.Palette p) {
            AssistantUi.meta(label, p.onSurfaceVariant);
            chevron.setColorFilter(p.onSurfaceVariant);
            label.setText(words);
            label.setContentDescription(says == null ? null : words + ". " + says);
            marks.show(inks);
            float[] radii = cardCorners(this, starts, ends, opens);
            ground(this, p.stepLook, 0, radii);
            setForeground(pressed(this, radii));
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

    private static final int[] NO_MARKS = new int[0];

    /** A short bar for each folded step, in its colour, as many as there is room for. */
    private static final class Marks extends View {
        private static final int WIDE_DP = 12, GAP_DP = 3;
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private int[] inks = new int[0];

        Marks(@NonNull Context context) {
            super(context);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void show(@NonNull int[] inks) {
            if (java.util.Arrays.equals(this.inks, inks)) return;
            this.inks = inks;
            invalidate();
        }

        @Override
        protected void onDraw(@NonNull android.graphics.Canvas canvas) {
            int wide = AssistantUi.dp(getContext(), WIDE_DP), step = wide + AssistantUi.dp(getContext(), GAP_DP);
            float round = getHeight() / 2f;
            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            for (int i = 0; i < inks.length && i * step + wide <= getWidth(); i++) {
                int left = rtl ? getWidth() - i * step - wide : i * step;
                paint.setColor(inks[i]);
                canvas.drawRoundRect(left, 0, left + wide, getHeight(), round, round, paint);
            }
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
        private final AssistantPictures.Strip pictures;
        private final Actions actions;
        private boolean grouped;
        @Nullable private AssistantRows.Row row;

        UserHolder(@NonNull Context context, @NonNull Actions actions) {
            super(new LinearLayout(context));
            this.actions = actions;
            LinearLayout column = (LinearLayout) itemView;
            column.setOrientation(LinearLayout.VERTICAL);
            column.setGravity(Gravity.END);
            pictures = new AssistantPictures.Strip(context);
            column.addView(pictures, AssistantPictures.Strip.under(context));
            big = AssistantUi.dp(context, 20);
            small = AssistantUi.dp(context, 6);
            text = new CappedTextView(context);
            AssistantUi.body(text, 0);
            int h = AssistantUi.dp(context, 14);
            int v = AssistantUi.dp(context, 9);
            text.setPadding(h, v, h, v);
            text.setTextIsSelectable(false);
            text.setBackground(bubble);
            column.addView(text, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            text.setOnLongClickListener(held -> {
                if (row == null) return false;
                actions.onHeld(text, row.messageId, row.text);
                return true;
            });
            androidx.core.view.ViewCompat.replaceAccessibilityAction(text, androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_LONG_CLICK,
                context.getString(R.string.assistant_message_actions), null);
        }

        @Override
        void setGrouped(boolean grouped) {
            this.grouped = grouped;
        }

        @Override
        void bind(@NonNull AssistantRows.Row row, @NonNull AssistantUi.Palette p) {
            this.row = row;
            pictures.bind(row.pictures, actions::showPicture, p.surfaceHigh);
            // Close at its own side, where the next one stands: 20 20 6 20; later in a group 20 6 6 20.
            boolean rtl = AssistantRail.isRtl(itemView);
            if (rtl) setRadii(radii, grouped ? small : big, big, big, small);
            else setRadii(radii, big, grouped ? small : big, small, big);
            bubble.setCornerRadii(radii);
            bubble.setColor(p.primaryContainer);
            text.setTextColor(p.onPrimaryContainer);
            text.setText(row.text);
            text.setContentDescription(itemView.getContext().getString(R.string.assistant_you, row.text));
        }
    }

    /** What you sent while an answer is written: its colour is at the edge alone until its model has it, and an × that takes it back. */
    private static final class QueuedHolder extends Holder {
        private final TextView text;
        private final TextView when;
        private final ImageButton back;
        private final AssistantPictures.Strip pictures;
        private final Actions actions;
        private final GradientDrawable bubble = new GradientDrawable();
        @Nullable private AssistantRows.Row row;

        QueuedHolder(@NonNull Context context, @NonNull Actions actions) {
            super(new LinearLayout(context));
            LinearLayout column = (LinearLayout) itemView;
            column.setOrientation(LinearLayout.VERTICAL);
            column.setGravity(Gravity.END);
            this.actions = actions;
            pictures = new AssistantPictures.Strip(context);
            column.addView(pictures, AssistantPictures.Strip.under(context));
            text = new CappedTextView(context);
            AssistantUi.body(text, 0);
            int h = AssistantUi.dp(context, 14), v = AssistantUi.dp(context, 9);
            text.setPadding(h, v, h, v);
            float[] radii = new float[8];
            float big = AssistantUi.dp(context, 20);
            setRadii(radii, big, big, AssistantUi.dp(context, 6), big);
            bubble.setCornerRadii(radii);
            text.setBackground(bubble);
            column.addView(text, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout line = new LinearLayout(context);
            line.setGravity(Gravity.CENTER_VERTICAL);
            column.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            when = AssistantUi.text(context);
            when.setText(R.string.assistant_queued);
            line.addView(when, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            back = AssistantUi.iconButton(context, R.drawable.ic_assistant_close, R.string.assistant_queued_back, 0, 18f);
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(AssistantUi.dp(context, 48), AssistantUi.dp(context, 44));
            // The mark ends where the bubble does.
            bp.setMarginEnd(-AssistantUi.dp(context, 8));
            line.addView(back, bp);
            back.setOnClickListener(b -> {
                if (row != null) actions.takeBack(row.text);
            });
        }

        @Override
        void bind(@NonNull AssistantRows.Row row, @NonNull AssistantUi.Palette p) {
            this.row = row;
            Context context = itemView.getContext();
            pictures.bind(row.pictures, actions::showPicture, p.surfaceHigh);
            bubble.setColor(p.bubble);
            bubble.setStroke(AssistantUi.dp(context, 1.5f), androidx.core.graphics.ColorUtils.setAlphaComponent(p.primary, 150));
            text.setTextColor(p.onSurface);
            text.setText(row.text);
            text.setContentDescription(context.getString(R.string.assistant_you, row.text));
            AssistantUi.bodySmall(when, p.onSurfaceVariant);
            AssistantUi.tint(back, p.onSurfaceVariant);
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
        private final AssistantMarkdownViews.CodeActions codeActions;
        private final Set<Long> expanded;
        /** What it thought, in a card of its own over the words: the line that opens it, and the thoughts. */
        private final LinearLayout thinkingCard;
        private final FoldLine thinkingHeader;
        private final TextView thinkingText;
        private final View face;
        private String boundThinking = "";
        private AssistantRows.Row row;

        AnswerHolder(@NonNull Context context, @NonNull Actions actions, @NonNull InPlace inPlace, @NonNull Set<Long> expanded) {
            super(new LinearLayout(context));
            codeActions = new AssistantMarkdownViews.CodeActions() {
                @Override public void copy(@NonNull String code) { actions.copy(code); }
                @Override public void toTerminal(@NonNull String command) { actions.typeInTerminal(command); }
            };
            this.expanded = expanded;
            LinearLayout root = (LinearLayout) itemView;
            root.setOrientation(LinearLayout.VERTICAL);
            thinkingCard = new LinearLayout(context);
            thinkingCard.setOrientation(LinearLayout.VERTICAL);
            root.setClipChildren(false);
            thinkingHeader = new FoldLine(context);
            thinkingCard.addView(thinkingHeader, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
            thinkingText = AssistantUi.text(context);
            thinkingText.setPaddingRelative(AssistantUi.dp(context, CARD_WORDS_DP), 0, AssistantUi.dp(context, WORDS_SIDE_DP),
                AssistantUi.dp(context, 10));
            thinkingCard.addView(thinkingText, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
            root.addView(thinkingCard, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
            thinkingHeader.setOnClickListener(v -> {
                if (row == null) return;
                if (!expanded.remove(row.messageId)) expanded.add(row.messageId);
                inPlace.keep(row.key, () -> applyThinkingOpen(row), false);
            });
            column = new LinearLayout(context);
            column.setOrientation(LinearLayout.VERTICAL);
            int bh = AssistantUi.dp(context, WORDS_SIDE_DP);
            int bv = AssistantUi.dp(context, WORDS_OVER_DP);
            column.setPadding(bh, bv, bh, bv);
            root.addView(column, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
            actionsRow = new LinearLayout(context);
            actionsRow.setOrientation(LinearLayout.HORIZONTAL);
            actionsRow.setGravity(Gravity.CENTER_VERTICAL);
            face = new View(context);
            face.setId(R.id.assistant_face_room);
            LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(AssistantUi.dp(context, FACE_ROOM_WIDE_DP), AssistantUi.dp(context, FACE_ROOM_HIGH_DP));
            // Its bubble begins where the answer's does, and the first picture of a row without it a little further in.
            fp.setMarginStart(AssistantUi.dp(context, 4));
            actionsRow.addView(face, fp);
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
            ap.setMarginStart(-AssistantUi.dp(context, 4));
            ap.topMargin = AssistantUi.dp(context, UNDER_ANSWER_DP);
            root.addView(actionsRow, ap);
            copy.setOnClickListener(v -> {
                if (row != null) actions.copy(row.copies);
            });
            share.setOnClickListener(v -> {
                if (row != null) actions.share(share, row.messageId, row.copies);
            });
            retry.setOnClickListener(v -> {
                if (row != null) actions.retry(row.messageId);
            });
        }

        private void bindThinking(@NonNull AssistantRows.Row r, @NonNull AssistantUi.Palette p) {
            AssistantUi.setVisible(thinkingCard, r.hasThinking());
            if (!r.hasThinking()) {
                boundThinking = "";
                return;
            }
            boolean ends = r.ends && r.text.isEmpty();
            ground(thinkingCard, p.stepLook, 0, CARD_DP, r.starts, ends);
            thinkingHeader.show(thinkingLabel(thinkingHeader.getContext(), r), null, NO_MARKS, r.starts, ends, false, p);
            thinkingHeader.setBackground(null);
            AssistantUi.bodySmall(thinkingText, p.onSurfaceVariant);
            applyThinkingOpen(r);
        }

        /** Shows or hides the thinking text as the adapter's set says; the text is set only while open. */
        private void applyThinkingOpen(@NonNull AssistantRows.Row r) {
            Context c = thinkingHeader.getContext();
            boolean open = expanded.contains(r.messageId);
            thinkingHeader.setOpen(open);
            thinkingHeader.setContentDescription(c.getString(open ? R.string.assistant_thinking_hide
                : R.string.assistant_thinking_show));
            AssistantUi.setVisible(thinkingText, open);
            if (open && !r.thinking.equals(boundThinking)) {
                boundThinking = r.thinking;
                thinkingText.setText(r.thinking);
            }
        }

        /** The face left the row, and what stood beside it takes its place: not at once, for the face is there still. */
        private void buttonsFrom(int px) {
            for (int i = 1; i < actionsRow.getChildCount(); i++) {
                View button = actionsRow.getChildAt(i);
                button.animate().cancel();
                button.setTranslationX(px);
                if (px != 0) button.animate().translationX(0f).setDuration(AssistantThreadRide.MS).setInterpolator(AssistantChatFace.CURVE);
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
            boolean leaves = row != null && row.key.equals(r.key) && row.face && !r.face && r.hasActions();
            boolean another = row == null || !row.key.equals(r.key) || r.face;
            row = r;
            if (leaves || another) buttonsFrom(leaves ? AssistantUi.dp(itemView.getContext(), FACE_ROOM_WIDE_DP + 4) : 0);
            AssistantThreadRide.name(thinkingCard, "t" + r.piece);
            AssistantThreadRide.name(column, r.piece);
            AssistantThreadRide.name(actionsRow, "b" + r.messageId);
            bindThinking(r, p);
            AssistantUi.setVisible(column, !r.text.isEmpty());
            if (!r.text.isEmpty()) {
                AssistantMarkdownViews.bind(column, AssistantMarkdown.parse(r.text), p, r.inFold, codeActions);
                ground(column, p.bubble, 0, BUBBLE_DP, r.starts && !r.hasThinking(), r.ends);
            }
            LinearLayout.LayoutParams under = (LinearLayout.LayoutParams) column.getLayoutParams();
            int gap = r.hasThinking() ? AssistantUi.dp(itemView.getContext(), CLOSE_GAP_DP) : 0;
            if (under.topMargin != gap) {
                under.topMargin = gap;
                column.setLayoutParams(under);
            }
            boolean hasSpeed = !r.streaming && r.durationMs > 0L;
            AssistantUi.setVisible(actionsRow, r.hasActions());
            AssistantUi.setVisible(face, r.face);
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
            AssistantUi.setVisible(action, what != Conversation.Waits.What.MODEL && what != Conversation.Waits.What.THIS_ANSWER);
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
                case THIS_ANSWER:
                    text.setText(R.string.assistant_waiting_this);
                    break;
                default:
                    text.setText(R.string.assistant_waiting);
            }
        }
    }

    // ------------------------------------------------------------------------------- error

    /** That an answer failed, as a quiet line. What can be done about the newest is in the field ({@link AssistantNoticeView}). */
    private static final class ErrorHolder extends Holder {
        private final ImageView icon;
        private final TextView said;
        /** Where the field no longer asks it, as under an answer. */
        private final ImageButton retry;
        @Nullable private AssistantRows.Row row;

        ErrorHolder(@NonNull Context context, @NonNull Actions actions) {
            super(new LinearLayout(context));
            LinearLayout root = (LinearLayout) itemView;
            root.setOrientation(LinearLayout.VERTICAL);
            LinearLayout line = new LinearLayout(context);
            root.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            icon = new ImageView(context);
            icon.setImageResource(R.drawable.ic_assistant_error);
            icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            int size = AssistantUi.dp(context, AssistantRail.ICON_DP);
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(size, size);
            ip.setMarginStart(AssistantUi.dp(context, AssistantRail.ICON_START_DP));
            ip.setMarginEnd(AssistantUi.dp(context, BESIDE_ICON_DP - AssistantRail.ICON_START_DP - AssistantRail.ICON_DP));
            line.addView(icon, ip);
            said = AssistantUi.text(context);
            line.addView(said, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            retry = AssistantUi.iconButton(context, R.drawable.ic_assistant_refresh, R.string.assistant_try_again, 0, 20f);
            int touch = AssistantUi.dp(context, 40), pad = AssistantUi.dp(context, 10);
            retry.setPadding(pad, pad, pad, pad);
            retry.setMinimumWidth(touch);
            retry.setMinimumHeight(touch);
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(touch, touch);
            // Its picture under the words.
            rp.setMarginStart(AssistantUi.dp(context, BESIDE_ICON_DP) - pad);
            root.addView(retry, rp);
            retry.setOnClickListener(v -> {
                if (row != null) actions.retry(row.messageId);
            });
        }

        @Override
        void bind(@NonNull AssistantRows.Row r, @NonNull AssistantUi.Palette p) {
            Context context = itemView.getContext();
            AssistantRows.ErrorKind kind = r.error == null ? AssistantRows.ErrorKind.OTHER : r.error;
            AssistantUi.bodySmall(said, p.onSurfaceVariant);
            String title = context.getString(AssistantRows.errorTitle(kind));
            // The field no longer has it once it stands here: the server's own words and the way to ask again are the line's.
            String words = kind == AssistantRows.ErrorKind.SAID || kind == AssistantRows.ErrorKind.AGENT ? AssistantMessage.serverWords(r.text) : "";
            row = r;
            AssistantUi.setVisible(retry, r.retry);
            AssistantUi.tint(retry, p.onSurfaceVariant);
            said.setText(words.isEmpty() ? title : title + "\n" + words);
            icon.setColorFilter(p.error);
            // Beside the first line, however large the words are.
            icon.setTranslationY((said.getLineHeight() - AssistantUi.dp(context, AssistantRail.ICON_DP)) / 2f);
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
            apply = AssistantUi.pill(context);
            apply.setText(R.string.assistant_card_apply);
            apply.setOnClickListener(x -> {
                if (row != null) actions.applyCard(row.messageId);
            });
            notNow = AssistantUi.pill(context);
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
                AssistantUi.outline(notNow, p);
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
                MaterialButton button = AssistantUi.pill(context);
                AssistantUi.outline(button, p);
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
        private final MaterialButton allow;
        private AssistantRows.Row row;

        MissedHolder(@NonNull Context context, @NonNull Actions actions) {
            super(new FrameLayout(context));
            this.actions = actions;
            card = new LinearLayout(context);
            card.setOrientation(LinearLayout.VERTICAL);
            heading = AssistantUi.text(context);
            card.addView(heading, wide());
            allow = AssistantUi.pill(context);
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
            if (summary) {
                GradientDrawable bg = AssistantUi.fill(p.surfaceHigh, AssistantUi.dp(context, 24));
                bg.setStroke(AssistantUi.dp(context, 1), p.outlineVariant);
                card.setBackground(bg);
            } else {
                card.setBackground(null);
            }
            // An app's row is pressed over the card's whole width.
            int side = asks ? AssistantUi.dp(context, ANSWER_INSET_DP) : 0, ends = AssistantUi.dp(context, summary ? 6 : 0);
            card.setPadding(side, ends, side, ends);
            AssistantUi.setVisible(heading, asks);
            AssistantUi.setVisible(allow, !summary && !asks);
            AssistantUi.setVisible(apps, summary);
            if (asks) {
                // What it asked and nobody answered; while it can be answered the field asks.
                AssistantUi.body(heading, p.onSurface);
                heading.setText(r.text);
            } else if (!summary) {
                AssistantUi.outline(allow, p);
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

    /**
     * What an answer does, a card for each step in the colour of what it does: the newest of one at work, and
     * afterwards all of them, each opening to all of it and what it printed. {@link AssistantRows#FOLDS_FROM} or
     * more in a row are one line that opens to those; one that lost something stands under that line all the same.
     * The step the user is asked about is no part of it: the field asks ({@link AssistantAskView}).
     */
    private static final class JobHolder extends Holder {
        private final LinearLayout column;
        private final LinearLayout steps;
        private final FoldLine fold;
        /** The way to where it worked. */
        private final MaterialButton open;
        /** Told the ground of its last card, which the terminal goes on from. */
        private final java.util.function.IntConsumer under;
        private final Actions actions;
        private final InPlace inPlace;
        private final Set<String> expanded;
        private AssistantRows.Row row;
        private AssistantUi.Palette palette;

        JobHolder(@NonNull Context context, @NonNull Actions actions, @NonNull InPlace inPlace, @NonNull Set<String> expanded,
                  @NonNull java.util.function.IntConsumer under) {
            super(new FrameLayout(context));
            this.under = under;
            this.actions = actions;
            this.inPlace = inPlace;
            this.expanded = expanded;
            ((ViewGroup) itemView).setClipChildren(false);
            column = new LinearLayout(context);
            column.setOrientation(LinearLayout.VERTICAL);
            column.setClipChildren(false);
            fold = new FoldLine(context);
            fold.setOnClickListener(v -> {
                if (row == null) return;
                if (row.folds) actions.unfold(row, !row.unfolded);
                else toggle(row.key);
            });
            column.addView(fold, wide());
            steps = new LinearLayout(context);
            steps.setOrientation(LinearLayout.VERTICAL);
            steps.setClipChildren(false);
            column.addView(steps, wide());
            open = small(context);
            open.setOnClickListener(v -> {
                if (row != null && row.jobGoesTo != null) actions.goToWorkspace(row.jobGoesToPane);
                else actions.openTerminal();
            });
            column.addView(open, own());
            ((FrameLayout) itemView).addView(column, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            column.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        }

        private static LinearLayout.LayoutParams wide() {
            return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }

        private static LinearLayout.LayoutParams own() {
            return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }

        /** A small filled button; what is touched is as tall as a finger. */
        private static MaterialButton small(@NonNull Context context) {
            MaterialButton b = AssistantUi.pill(context);
            int inset = AssistantUi.dp(context, 5), side = AssistantUi.dp(context, 14);
            b.setInsetTop(inset);
            b.setInsetBottom(inset);
            b.setPadding(side, 0, side, 0);
            b.setTextSize(14f);
            return b;
        }

        @Override
        void bind(@NonNull AssistantRows.Row r, @NonNull AssistantUi.Palette p) {
            row = r;
            palette = p;
            Context context = itemView.getContext();
            AssistantJob job = r.job;
            if (job == null || job.last() == null) return;
            boolean asking = r.asks();
            AssistantThreadRide.name(fold, "f" + r.piece);
            AssistantThreadRide.name(open, "o" + r.piece);

            // Under a folded answer's line the steps are not folded once more.
            boolean folds = r.folds || !r.jobLive && !r.inFold && job.steps.size() >= AssistantRows.FOLDS_FROM;
            boolean unfolded = r.folds ? r.unfolded : folds && expanded.contains(r.key);
            // The newest are enough to follow it by, beside the agents that are not done; all of them are there once it is done.
            int count = job.steps.size() - (asking ? 1 : 0), newest = count;
            for (int i = count - 1, works = 0; r.jobLive && i >= 0 && works < LIVE_STEPS; i--) {
                if (job.steps.get(i).kind == AssistantJob.Kind.PLAN || r.work.containsKey(i)) continue;
                works++;
                newest = i;
            }
            int shown = 0;
            boolean looksIn = unfolded || r.inFold;
            // The way to the terminal stands under the newest step: where it is not seen yet, that one opens to it, whatever it was.
            boolean leads = r.jobOpens && r.jobGoesTo == null && !looksIn;
            for (int i = 0; i < count; i++) {
                AssistantJob.Step step = job.steps.get(i);
                boolean plan = step.kind == AssistantJob.Kind.PLAN;
                boolean stands = r.jobLive ? !plan && (i >= newest || step.loses() || r.work.containsKey(i))
                    : r.folds ? !unfolded && step.loses() : !folds || unfolded || step.loses();
                if (!stands || plan && r.planElsewhere) continue;
                if (steps.getChildCount() == shown) steps.addView(new StepView(context), under(context));
                StepView view = (StepView) steps.getChildAt(shown++);
                AssistantThreadRide.name(view, pieceOf(r.messageId, r.jobStep - job.steps.size() + i));
                boolean typed = step.kind == AssistantJob.Kind.COMMAND || step.kind == AssistantJob.Kind.PROGRAM;
                boolean runs = r.jobLive && step.state == AssistantJob.State.RUNNING;
                boolean shows = r.jobLive && typed && r.jobShows;
                String key = r.key + "#" + i;
                boolean isOpen = !r.jobLive && expanded.contains(key);
                // An agent's line leads to its chat, and says what it does there now.
                Conversation.Work work = r.work.get(i);
                // One that was not started has none.
                view.agent(work != null ? saysOf(work) : step.kind == AssistantJob.Kind.AGENT && step.failed() ? R.string.assistant_inbox_failed : 0, step.chat > 0L);
                view.show(step, p, runs || work == Conversation.Work.WORKS, runs && !r.jobTaken, isOpen, leads && !r.jobLive && i == count - 1, shows,
                    step.chat > 0L ? () -> actions.openAgent(step.chat) : r.jobLive ? shows ? actions::showTerminal : null : () -> toggle(key));
                looksIn |= isOpen;
            }
            if (steps.getChildCount() > shown) steps.removeViews(shown, steps.getChildCount() - shown);
            AssistantUi.setVisible(steps, shown > 0);

            AssistantUi.setVisible(fold, folds);
            if (folds) {
                int[] inks = inks(job, p, !unfolded);
                int told = inks.length == 0 ? job.counted() : inks.length;
                fold.show(job.ran() == 0 ? context.getString(R.string.assistant_job_refused)
                    : context.getResources().getQuantityString(R.plurals.assistant_job_steps, told, told), touched(job, p) ? context.getString(R.string.assistant_step_own) : null, inks, r.starts, r.ends && shown == 0, r.opensUnder && shown == 0, p);
                fold.setOpen(unfolded);
            }
            for (int i = 0; i < shown; i++) {
                ((StepView) steps.getChildAt(i)).stand(r.starts && !folds && i == 0, r.ends && i == shown - 1, r.opensUnder && i == shown - 1);
                LinearLayout.LayoutParams at = (LinearLayout.LayoutParams) steps.getChildAt(i).getLayoutParams();
                int gap = i == 0 && !folds ? 0 : AssistantUi.dp(context, CLOSE_GAP_DP);
                if (at.topMargin == gap) continue;
                at.topMargin = gap;
                steps.getChildAt(i).setLayoutParams(at);
            }

            if (r.opensUnder) under.accept(shown == 0 ? p.stepLook : ((StepView) steps.getChildAt(shown - 1)).fill);

            // An open terminal has it itself.
            boolean opens = !asking && (r.jobGoesTo != null || r.jobOpens && !r.jobLive && !r.opensUnder && looksIn);
            AssistantUi.setVisible(open, opens);
            open.setText(r.jobGoesTo != null ? context.getString(R.string.assistant_job_go, r.jobGoesTo) : context.getString(R.string.assistant_job_open));
            open.setBackgroundTintList(android.content.res.ColorStateList.valueOf(p.secondaryContainer));
            open.setTextColor(p.onSecondaryContainer);
        }

        /** Whether a step in it touched something of the user's; one that lost something stands on its own and says so. */
        private static boolean touched(@NonNull AssistantJob job, @NonNull AssistantUi.Palette p) {
            for (AssistantJob.Step step : job.steps) if (AssistantStepLook.of(step, p).says == R.string.assistant_step_own) return true;
            return false;
        }

        /** The colour of each step a fold tells of; {@code apart}: those that lost something stand on their own. */
        @NonNull
        private static int[] inks(@NonNull AssistantJob job, @NonNull AssistantUi.Palette p, boolean apart) {
            int[] inks = new int[job.steps.size()];
            int n = 0;
            for (AssistantJob.Step step : job.steps) {
                if (step.kind != AssistantJob.Kind.PLAN && !(apart && step.loses())) inks[n++] = AssistantStepLook.of(step, p).ink;
            }
            return java.util.Arrays.copyOf(inks, n);
        }

        /** Opens or closes what has {@code key} in this row. */
        private void toggle(@NonNull String key) {
            if (row == null) return;
            if (!expanded.remove(key)) expanded.add(key);
            inPlace.keep(row.key, () -> bind(row, palette), false);
        }

        private static LinearLayout.LayoutParams under(@NonNull Context context) {
            LinearLayout.LayoutParams p = wide();
            p.topMargin = AssistantUi.dp(context, CLOSE_GAP_DP);
            return p;
        }

        /**
         * One step, a card: its line, and under it what it printed and how it ended. Shown again it keeps its views,
         * so a finger or the focus on the line stays there.
         */
        private static final class StepView extends LinearLayout {
            private static final int OUTPUT_LINES = 12;
            /** Of a program that still runs. */
            private static final int LIVE_LINES = 4;
            private final StepLine line;
            private final TextView printed;
            private final TextView state;
            private AssistantStepLook look;
            private boolean refused;
            private int says;
            private boolean leadsToChat;
            /** What it stands on, which what opens under it goes on with. */
            private int fill;

            StepView(@NonNull Context context) {
                super(context);
                setOrientation(VERTICAL);
                line = new StepLine(context);
                addView(line, wide());
                printed = AssistantUi.mono(context, 12f);
                state = AssistantUi.text(context);
                addView(printed, wide());
                addView(state, wide());
            }

            /** What the agent the next {@link #show} is about does now, 0 for nothing; {@code there}: a tap goes to its chat. */
            void agent(@StringRes int says, boolean there) {
                this.says = says;
                leadsToChat = there;
            }

            /**
             * @param live it runs now
             * @param bare what it prints is seen nowhere else: the end of that stands under it
             * @param leads something else opens with it
             * @param shows a tap opens the terminal, not the step
             */
            void show(@NonNull AssistantJob.Step step, @NonNull AssistantUi.Palette p, boolean live, boolean bare, boolean open,
                      boolean leads, boolean shows, @Nullable Runnable tap) {
                look = AssistantStepLook.of(step, p);
                int in = AssistantUi.dp(getContext(), CARD_WORDS_DP), end = AssistantUi.dp(getContext(), WORDS_SIDE_DP),
                    under = AssistantUi.dp(getContext(), 8);
                printed.setPaddingRelative(in, 0, end, under);
                state.setPaddingRelative(in, 0, end, under);
                refused = step.state == AssistantJob.State.REFUSED;
                fill = refused ? p.bubble : look.fill;
                String output = refused ? "" : step.output.trim();
                boolean longer = !step.builds() && step.command.trim().indexOf('\n') >= 0;
                line.agent(says, leadsToChat);
                line.show(step, look, p, live, open, leadsToChat || leads || longer || !output.isEmpty() || step.failed()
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

            /** Where it stands in its answer. One that never ran has its colour at the edge alone, on a ground like the answer's. */
            void stand(boolean starts, boolean ends, boolean opens) {
                float[] radii = cardCorners(this, starts, ends, opens);
                ground(this, fill,
                    refused ? androidx.core.graphics.ColorUtils.setAlphaComponent(look.ink, 150) : 0, radii);
                line.setBackground(pressed(this, radii));
            }
        }

        /**
         * What a step does as an icon, its first line, two while it runs, or all of it once open, and how long it took.
         * Of one that touches what the user has there are more lines to read without opening it.
         */
        private static final class StepLine extends LinearLayout {
            private static final int HEIGHT_DP = 40, TOLD_LINES = 6;
            /** One that was done sooner says nothing of its time. */
            private static final long LEAST_MS = 100L;
            private final ImageView icon;
            private final LinearLayout words;
            private final TextView time;
            /** It runs: turning where its time will be. */
            private final android.widget.ProgressBar runs;
            private boolean shows;
            private boolean opens;
            private boolean open;
            private int says;
            private boolean leadsToChat;

            StepLine(@NonNull Context context) {
                super(context);
                setBaselineAligned(false);
                icon = new ImageView(context);
                int size = AssistantUi.dp(context, CARD_ICON_DP);
                LayoutParams ip = new LayoutParams(size, size);
                ip.setMarginEnd(AssistantUi.dp(context, CARD_AFTER_ICON_DP));
                addView(icon, ip);
                words = new LinearLayout(context);
                words.setOrientation(VERTICAL);
                addView(words, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
                time = AssistantUi.text(context);
                time.setTextSize(13f);
                time.setFontFeatureSettings("tnum");
                time.setIncludeFontPadding(false);
                time.setGravity(android.view.Gravity.CENTER_VERTICAL);
                LayoutParams tp = own();
                tp.setMarginStart(AssistantUi.dp(context, 12));
                addView(time, tp);
                runs = new android.widget.ProgressBar(context);
                runs.setIndeterminate(true);
                runs.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                LayoutParams rp = new LayoutParams(AssistantUi.dp(context, 14), AssistantUi.dp(context, 14));
                rp.setMarginStart(AssistantUi.dp(context, 12));
                addView(runs, rp);
            }

            /** As {@link StepView#agent}. */
            void agent(@StringRes int says, boolean there) {
                this.says = says;
                leadsToChat = there;
            }

            /**
             * @param more there is more than its line shows, besides what may not fit
             * @param shows the tap opens the terminal, which there is however little the line says
             */
            void show(@NonNull AssistantJob.Step step, @NonNull AssistantStepLook look, @NonNull AssistantUi.Palette p, boolean live, boolean open,
                      boolean more, boolean shows, @Nullable Runnable toggle) {
                Context context = getContext();
                icon.setImageResource(look.icon);
                icon.setColorFilter(look.ink);
                icon.setImportantForAccessibility(look.says == 0 ? View.IMPORTANT_FOR_ACCESSIBILITY_NO : View.IMPORTANT_FOR_ACCESSIBILITY_YES);
                icon.setContentDescription(look.says == 0 ? null : context.getString(look.says));
                AssistantUi.setVisible(runs, live);
                runs.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(look.ink));
                String command = step.command.trim();
                // Each pane it sets up has its line; of anything else the first one names it.
                boolean panes = step.builds() && !open, plan = step.kind == AssistantJob.Kind.PLAN, told = look.says != 0 && !panes;
                String[] lines = command.split("\n", panes ? -1 : 2);
                int count = panes ? lines.length : 1;
                if (words.getChildCount() > count) words.removeViews(count, words.getChildCount() - count);
                while (words.getChildCount() < count) {
                    TextView line = AssistantUi.mono(context, 13f);
                    // As much room over its letters as under them, or they stand high in the card.
                    line.setIncludeFontPadding(false);
                    words.addView(line, wide());
                }
                for (int i = 0; i < count; i++) {
                    TextView line = (TextView) words.getChildAt(i);
                    line.setTypeface(step.kind == AssistantJob.Kind.SETTING || step.kind == AssistantJob.Kind.PHONE || step.kind == AssistantJob.Kind.AGENT || plan ? android.graphics.Typeface.DEFAULT : android.graphics.Typeface.MONOSPACE);
                    line.setTextColor(p.onSurface);
                    line.setMaxLines(open ? Integer.MAX_VALUE : told ? TOLD_LINES : live && !panes && !plan ? 2 : 1);
                    line.setEllipsize(open ? null : android.text.TextUtils.TruncateAt.END);
                    if (step.kind == AssistantJob.Kind.AGENT) agentLine(line, lines, says == 0 ? "" : context.getString(says),
                        says == R.string.assistant_chat_asks ? p.primary : says == R.string.assistant_inbox_failed ? p.error : 0, p);
                    else if (panes) line.setText((i + 1) + "  " + lines[i]);
                    else if (plan && open) line.setText(checklist(context, command, p));
                    else if (open || told || live && !plan) AssistantAskView.words(step, line);
                    else line.setText(lines[0]);
                }
                // The icon stands beside the first line, however large the words are.
                int high = ((TextView) words.getChildAt(0)).getLineHeight();
                int of = AssistantUi.dp(context, CARD_ICON_DP), first = Math.max(high, of);
                int over = Math.max(AssistantUi.dp(context, 6), (AssistantUi.dp(context, HEIGHT_DP) - first) / 2);
                setPaddingRelative(AssistantUi.dp(context, CARD_START_DP), over, AssistantUi.dp(context, WORDS_SIDE_DP), over);
                words.setPadding(0, (first - high) / 2, 0, (first - high) / 2);
                time.setMinHeight(first);
                icon.setTranslationY((first - of) / 2f);
                runs.setTranslationY((first - AssistantUi.dp(context, 14)) / 2f);
                boolean timed = !live && step.tookMs >= LEAST_MS && (step.kind == AssistantJob.Kind.COMMAND || step.kind == AssistantJob.Kind.PROGRAM);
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

            @Override
            public void onInitializeAccessibilityNodeInfo(@NonNull AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(info);
                if (leadsToChat) sayTap(this, info, R.string.assistant_agent_open);
                else if (shows) sayTap(this, info, R.string.assistant_job_show_terminal);
                else sayTap(this, info, open);
            }

            @Override
            protected void onLayout(boolean changed, int l, int t, int r, int b) {
                super.onLayout(changed, l, t, r, b);
                // A tap on a line that did not fit opens the rest of it.
                if (hasOnClickListeners()) setClickable(opens || isCut());
            }

            /**
             * Who it is, and under that what it does now, or else what it was given.
             *
             * @param marked the colour in which the list of chats marks what it says; 0 where that needs no look
             */
            private static void agentLine(@NonNull TextView line, @NonNull String[] lines, @NonNull String says, int marked,
                                          @NonNull AssistantUi.Palette p) {
                String under = !says.isEmpty() ? says : lines.length > 1 ? lines[1].trim().split("\n", 2)[0] : "";
                line.setMaxLines(under.isEmpty() ? 1 : 2);
                android.text.SpannableStringBuilder out = new android.text.SpannableStringBuilder(lines[0]);
                if (!under.isEmpty()) {
                    int from = out.append('\n').length();
                    out.append(under).setSpan(new android.text.style.ForegroundColorSpan(marked != 0 ? marked : p.onSurfaceVariant), from, out.length(),
                        android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    if (marked != 0) out.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), from, out.length(),
                        android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                line.setText(out);
            }

            private boolean isCut() {
                for (int i = 0; i < words.getChildCount(); i++) {
                    android.text.Layout text = ((TextView) words.getChildAt(i)).getLayout();
                    if (text != null && text.getLineCount() > 0 && text.getEllipsisCount(text.getLineCount() - 1) > 0) return true;
                }
                return false;
            }
        }
    }

    @StringRes
    private static int saysOf(@NonNull Conversation.Work work) {
        switch (work) {
            case ASKS: return R.string.assistant_chat_asks;
            case WAITS: return R.string.assistant_chat_waits;
            case STOPPED: return R.string.assistant_stopped;
            case FAILED: return R.string.assistant_inbox_failed;
            default: return R.string.assistant_chat_works;
        }
    }

    // ------------------------------------------------------------------------------- tail

    /**
     * What the chat ends with while an answer is written, or where nothing else has room for the face: that, and
     * beside it what the answer waits for, or the step of the checklist it is at, which opens to all of them.
     */
    private static final class TailHolder extends Holder {
        /** What the face's bubble goes round. */
        private final LinearLayout line;
        private final TextView says;
        private final Set<String> expanded;
        @Nullable private AssistantRows.Row row;
        private AssistantUi.Palette palette;

        TailHolder(@NonNull Context context, @NonNull InPlace inPlace, @NonNull Set<String> expanded) {
            super(new LinearLayout(context));
            this.expanded = expanded;
            line = new LinearLayout(context) {
                @Override
                public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
                    super.onInitializeAccessibilityNodeInfo(info);
                    if (row != null && row.plan != null) sayTap(this, info, expanded.contains(key(row)));
                }
            };
            line.setId(R.id.assistant_face_ground);
            ((LinearLayout) itemView).addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            View face = new View(context);
            face.setId(R.id.assistant_face_room);
            line.addView(face, new LinearLayout.LayoutParams(AssistantUi.dp(context, FACE_ROOM_WIDE_DP), AssistantUi.dp(context, FACE_ROOM_HIGH_DP)));
            says = new TextView(context);
            says.setMinHeight(AssistantUi.dp(context, FACE_ROOM_HIGH_DP));
            says.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            int in = AssistantUi.dp(context, FACE_GROUND_IN_DP);
            line.setBackground(AssistantUi.ripple(context, new android.graphics.drawable.InsetDrawable(
                AssistantUi.fill(android.graphics.Color.WHITE, AssistantUi.dp(context, BUBBLE_DP)), 0, in, 0, in)));
            // The inset is the light's, not the line's.
            line.setPadding(0, 0, 0, 0);
            line.setOnClickListener(v -> {
                if (row == null || row.plan == null) return;
                String key = key(row);
                if (!expanded.remove(key)) expanded.add(key);
                inPlace.keep(row.key, () -> bind(row, palette), expanded.contains(key));
            });
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            line.addView(says, sp);
        }

        @NonNull
        private static String key(@NonNull AssistantRows.Row row) {
            return "p" + row.messageId;
        }

        @Override
        void bind(@NonNull AssistantRows.Row r, @NonNull AssistantUi.Palette p) {
            row = r;
            palette = p;
            Context context = itemView.getContext();
            boolean plan = r.plan != null, open = plan && expanded.contains(key(r));
            AssistantUi.bodySmall(says, plan ? p.onSurface : p.onSurfaceVariant);
            AssistantUi.setVisible(says, plan || !r.text.isEmpty());
            says.setMaxLines(open ? Integer.MAX_VALUE : 1);
            says.setEllipsize(open ? null : android.text.TextUtils.TruncateAt.END);
            // Its first line stands beside the middle of the face; the room between lines is all under that.
            android.graphics.Paint.FontMetricsInt font = says.getPaint().getFontMetricsInt();
            int room = AssistantUi.dp(context, FACE_ROOM_HIGH_DP), over = Math.max(0, (room - (font.descent - font.ascent)) / 2);
            says.setPaddingRelative(AssistantUi.dp(context, 2), over, AssistantUi.dp(context, WORDS_SIDE_DP),
                Math.max(AssistantUi.dp(context, WORDS_OVER_DP), room - over - says.getLineHeight()));
            AssistantUi.setText(says, open ? checklist(context, r.plan.command.trim(), p) : plan ? r.plan.command.trim().split("\n", 2)[0] : r.text);
            line.setClickable(plan);
            line.setFocusable(plan);
        }
    }

    /** How far it is, without the step's name, which is in the list; then each step beside its mark, the one at hand brightest. */
    private static CharSequence checklist(@NonNull Context context, @NonNull String plan, @NonNull AssistantUi.Palette p) {
        android.text.SpannableStringBuilder out = new android.text.SpannableStringBuilder();
        int in = AssistantUi.dp(context, 22), whole = android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE;
        for (String each : plan.split("\n")) {
            int from = out.length();
            if (from == 0) {
                out.append(each, 0, each.indexOf(' ') < 0 ? each.length() : each.indexOf(' '));
                continue;
            }
            out.append('\n').append(each);
            from++;
            out.setSpan(new android.text.style.LeadingMarginSpan.Standard(0, in), from, out.length(), whole);
            out.setSpan(new android.text.style.TabStopSpan.Standard(in), from, out.length(), whole);
            boolean now = each.charAt(0) == PlanTool.MARKS.charAt(1);
            if (!now) out.setSpan(new android.text.style.ForegroundColorSpan(p.onSurfaceVariant), from, out.length(), whole);
        }
        return out;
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
