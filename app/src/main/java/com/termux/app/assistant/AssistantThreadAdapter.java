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

        /** All of the card of work {@code row} is shown, or it folds to its title. */
        default void unfold(@NonNull AssistantRows.Row row, boolean unfold) {
        }

        /** The file step {@code step} of the answer changed goes back to what it was, or to what the step made of it when it is there already. */
        default void swapEarlier(long messageId, int step) {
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
    /** The corners of a bubble and a card, and of either where it stands close to the next of its answer, dp. */
    static final int BUBBLE_DP = 20;
    private static final int CLOSE_DP = 6;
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

    /** Step {@code index} of an answer, from 0. */
    @NonNull
    static String pieceOf(long messageId, int index) {
        return "m" + messageId + "#" + index;
    }

    /** What the names of an answer's cards of work begin with ({@link AssistantThreadRide#name}). */
    @NonNull
    static String workOf(long messageId) {
        return "w" + messageId + ".";
    }

    /** Whether some of what is shown goes away with {@code next}: a row, or the steps of one that is done. */
    boolean loses(@NonNull List<AssistantRows.Row> next) {
        int at = 0;
        for (AssistantRows.Row row : rows) {
            while (at < next.size() && !next.get(at).key.equals(row.key)) at++;
            if (at == next.size()) return true;
            if (row.standing() > next.get(at).standing()) return true;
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
            case JOB: return new JobHolder(new AssistantWorkView(context, actions, inPlace, expandedJobs, expandedThinking, fill -> {
                if (terminal != null) terminal.setGround(fill);
            }));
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
            float[] radii = corners(terminal, row.starts, row.ends, false);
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

    static void ground(@NonNull View view, int fill, @NonNull float[] radii) {
        AssistantGround ground = view.getBackground() instanceof AssistantGround ? (AssistantGround) view.getBackground() : new AssistantGround();
        ground.wear(fill, radii);
        if (view.getBackground() != ground) view.setBackground(ground);
    }

    /** The corners of a bubble or a card, smaller where it stands close to another of its answer; {@code opens}: the terminal goes on from its lower end. */
    @NonNull
    static float[] corners(@NonNull View view, boolean starts, boolean ends, boolean opens) {
        float top = AssistantUi.dp(view.getContext(), starts ? BUBBLE_DP : CLOSE_DP),
            bottom = opens ? 0f : AssistantUi.dp(view.getContext(), ends ? BUBBLE_DP : CLOSE_DP);
        float[] radii = new float[8];
        setRadii(radii, top, top, bottom, bottom);
        return radii;
    }

    /** Where a finger lights {@code view}, in its own corners. */
    @NonNull
    static android.graphics.drawable.Drawable pressed(@NonNull View view, @NonNull float[] radii) {
        GradientDrawable mask = AssistantUi.fill(android.graphics.Color.WHITE, 0f);
        mask.setCornerRadii(radii);
        return AssistantUi.ripple(view.getContext(), mask);
    }

    /**
     * The line that folds a part of an answer: an arrow and a few quiet words. What it opens stands under it.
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
            setPaddingRelative(AssistantUi.dp(context, CARD_START_DP), 0, AssistantUi.dp(context, WORDS_SIDE_DP), 0);
            chevron = new ImageView(context);
            chevron.setImageResource(R.drawable.ic_assistant_chevron);
            chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LayoutParams cp = new LayoutParams(AssistantUi.dp(context, CARD_ICON_DP), AssistantUi.dp(context, CARD_ICON_DP));
            cp.setMarginEnd(AssistantUi.dp(context, CARD_AFTER_ICON_DP));
            addView(chevron, cp);
            label = AssistantUi.text(context);
            addView(label, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        void show(@NonNull String words, boolean starts, boolean ends, @NonNull AssistantUi.Palette p) {
            AssistantUi.meta(label, p.onSurfaceVariant);
            chevron.setColorFilter(p.onSurfaceVariant);
            label.setText(words);
            float[] radii = corners(this, starts, ends, false);
            ground(this, p.stepLook, radii);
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

    /** What a tap on {@code view} does, for who hears the page; nothing where a tap does nothing. */
    static void sayTap(@NonNull View view, @NonNull AccessibilityNodeInfo info, boolean open) {
        sayTap(view, info, open ? R.string.assistant_job_hide : R.string.assistant_job_show);
    }

    static void sayTap(@NonNull View view, @NonNull AccessibilityNodeInfo info, @androidx.annotation.StringRes int what) {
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
            ground(thinkingCard, p.stepLook, corners(thinkingCard, r.starts, ends, false));
            thinkingHeader.show(thinkingLabel(thinkingHeader.getContext(), r), r.starts, ends, p);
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
                AssistantMarkdownViews.bind(column, AssistantMarkdown.parse(r.text), p, false, codeActions);
                ground(column, p.bubble, corners(column, r.starts && !r.hasThinking(), r.ends, false));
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

    // ------------------------------------------------------------------------------ work

    /** What an answer did, as one card ({@link AssistantWorkView}). */
    private static final class JobHolder extends Holder {
        private final AssistantWorkView card;

        JobHolder(@NonNull AssistantWorkView card) {
            super(new FrameLayout(card.getContext()));
            this.card = card;
            ((ViewGroup) itemView).setClipChildren(false);
            ((FrameLayout) itemView).addView(card, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        @Override
        void bind(@NonNull AssistantRows.Row r, @NonNull AssistantUi.Palette p) {
            AssistantThreadRide.name(card, workOf(r.messageId) + r.piece);
            card.show(r, p);
        }
    }

    /** That it thought, and for how long. */
    static String thinkingLabel(@NonNull Context c, @NonNull AssistantRows.Row r) {
        if (r.thinkingLive) return c.getString(R.string.assistant_thinking_live);
        // The time was lost (the process died mid-thought).
        if (r.thinkingMs < 0L) return c.getString(R.string.assistant_thought);
        return c.getString(R.string.assistant_thought_for, AssistantSpeed.timeWithUnit(r.thinkingMs,
            c.getString(R.string.assistant_speed_seconds)));
    }

    @StringRes
    static int saysOf(@NonNull Conversation.Work work) {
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
    static CharSequence checklist(@NonNull Context context, @NonNull String plan, @NonNull AssistantUi.Palette p) {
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
