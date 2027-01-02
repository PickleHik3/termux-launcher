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

        /** The user holds an answer, or tapped what opens its menu. */
        default void onAnswer(@NonNull Held held) {
        }

        /** Words of an answer go to the field, to be asked about. */
        default void askAbout(@NonNull String words) {
        }

        /** What the answer {@code messageId} thought is to be seen, or no more. */
        default void toggleThoughts(long messageId) {
        }

        /** The user holds a message of their own; {@code messageId} 0 for one sent into an answer. */
        default void onHeld(@NonNull View at, long messageId, @NonNull String text) {
        }

        /** Puts the picture at {@code path} in {@code view}. */
        default void showPicture(@NonNull ImageView view, @NonNull String path) {
        }

        /** The same for one larger than a message's: its shorter side is at least {@code leastPx} long where the file has that much. */
        default void showPicture(@NonNull ImageView view, @NonNull String path, int leastPx) {
        }

        /** The picture that {@code said} names in an answer that worked at {@code made}, null for none that is there. */
        @Nullable default java.io.File pictureNamed(@NonNull String said, @NonNull java.util.Collection<String> made) {
            return null;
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

        /** Put everything back on the newest card: all the chat changed of the launcher. */
        default void undoChat(long messageId) {
        }

        /** Where the user can give the launcher notification access, for the dots a card switched on. */
        default void allowDots() {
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

        /** The file that {@code said} names in an answer that worked at {@code made}, null for none that is there. */
        @Nullable default java.io.File fileNamed(@NonNull String said, @NonNull java.util.Collection<String> made) {
            return null;
        }

        /** All that the answer {@code messageId} changed, from the file at {@code path} on. */
        default void showChanges(long messageId, @NonNull String path) {
        }

        /** What else can be done with a file is wanted. */
        default void onFile(@NonNull View at, @NonNull java.io.File file) {
        }

        /** Shows a file in the user's app for it. */
        default void openFile(@NonNull java.io.File file) {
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
     * Keeps the row with {@code key} where it is while what a line of it opens comes or goes.
     */
    interface InPlace {
        void keep(@NonNull String key, @NonNull Runnable change);
    }

    /** As wide as a bubble gets, dp; in a wide thread this part of it. */
    private static final float BUBBLE_WIDE_DP = 330f, BUBBLE_WIDE = .8f;
    /** Words that stand with no bubble are this far in from the thread's edge, dp. */
    private static final int ANSWER_INSET_DP = AssistantRail.TEXT_INSET_DP;
    /** Where the words beside an icon begin, on a line with no card, dp. */
    private static final int BESIDE_ICON_DP = AssistantRail.WORDS_DP;
    /** The corners of a bubble and a card, the one a bubble has at the side of who says it, and those of a line that folds, dp. */
    static final int BUBBLE_DP = 22, PILL_DP = 18;
    private static final int OWN_DP = 8;
    /** Between what is of one answer, and between two bubbles of the user's, dp. */
    private static final int CLOSE_GAP_DP = 8, SAME_GAP_DP = 4;
    /** The room over what the user says. */
    static final int ASKED_GAP_DP = 16;
    /** Around a bubble's words, dp. */
    static final int WORDS_SIDE_DP = 16, WORDS_OVER_DP = 10;
    /** A card's icon, where it begins and the room after it, and where that puts the words, dp. */
    private static final int CARD_ICON_DP = 20, CARD_START_DP = 12, CARD_AFTER_ICON_DP = 10,
        CARD_WORDS_DP = CARD_START_DP + CARD_ICON_DP + CARD_AFTER_ICON_DP;
    /** A line that folds: from its words to its edge, from its arrow to that, the arrow, and between the two, dp. */
    static final int FOLD_SIDE_DP = 14, FOLD_END_DP = 11, FOLD_SIGN_DP = 18, FOLD_GAP_DP = 6;
    /** An app's icon on a summary's card, dp. */
    static final int APP_ICON_DP = 28;

    private final Actions actions;
    private final InPlace inPlace;
    private AssistantUi.Palette palette;
    private List<AssistantRows.Row> rows = new ArrayList<>();
    /** Answers whose thinking is seen; not saved, so a chat opens with every one closed. */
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

    @NonNull Set<Long> openThoughts() {
        return expandedThinking;
    }

    /** Shows what the answer {@code messageId} thought, or no more; the row they are in, null for none. */
    @Nullable
    AssistantRows.Row toggleThoughts(long messageId) {
        AssistantRows.Row has = null;
        for (int i = 0; has == null && i < rows.size(); i++) {
            if (rows.get(i).messageId == messageId && rows.get(i).hasThinking()) {
                has = rows.get(i);
                notifyItemChanged(i);
            }
        }
        // Open in a folded card is not seen: they are asked for, not sent away.
        boolean unseen = has != null && has.foldsThoughts();
        if (unseen || !expandedThinking.remove(messageId)) expandedThinking.add(messageId);
        return has;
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

    /**
     * Where the thread stands at the last question: at the first of those asked one right after the other, and at what
     * {@link #leadsIn} to it, if that is there; -1 with none.
     */
    int asked() {
        int at = questionBefore(rows.size());
        while (at > 0 && isQuestion(at - 1)) at--;
        return at > 0 && leadsIn(at - 1) ? at - 1 : at;
    }

    /** The last question over {@code position}, or -1. */
    int questionBefore(int position) {
        int at = Math.min(position, rows.size()) - 1;
        while (at >= 0 && rows.get(at).type != AssistantRows.Type.USER) at--;
        return at;
    }

    /** The question {@code position} is part of: that itself, or for what the user chose in an answer the one that answer is to. */
    int askedBy(int position) {
        while (position >= 0 && rows.get(position).picked) position = questionBefore(position);
        return position;
    }

    boolean isQuestion(int position) {
        return rows.get(position).type == AssistantRows.Type.USER;
    }

    /** Whether it is part of what the user says under it: the line of the day, or what they were to choose. */
    boolean leadsIn(int position) {
        return rows.get(position).type == AssistantRows.Type.DAY || rows.get(position).asks;
    }

    /** The question at {@code position} in one line. */
    @NonNull
    String questionAt(@NonNull Context context, int position) {
        String line = rows.get(position).text.trim().replaceAll("\\s+", " ");
        return line.isEmpty() ? context.getString(R.string.assistant_picture) : line;
    }

    /** The questions by their keys, the newest first. */
    @NonNull
    java.util.Map<String, String> questions(@NonNull Context context) {
        java.util.Map<String, String> all = new java.util.LinkedHashMap<>();
        for (int at = questionBefore(rows.size()); at >= 0; at = questionBefore(at)) {
            if (!rows.get(at).picked) all.put(rows.get(at).key, questionAt(context, at));
        }
        return all;
    }

    /** The room over the row at {@code position}, px. */
    int gapPx(@NonNull Context context, int position) {
        return AssistantUi.dp(context, roomAbove(rows, position));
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
            case ANSWER: return new AnswerHolder(context, actions, expandedThinking);
            case WAITING: return new StatusHolder(context, actions);
            case ERROR: return new ErrorHolder(context, actions);
            case CARD: return new CardHolder(context, actions);
            case JOB: return new JobHolder(new AssistantWorkView(context, actions, inPlace, expandedJobs, expandedThinking, fill -> {
                if (terminal != null) terminal.setGround(fill);
            }));
            case MISSED: return new MissedHolder(context, actions);
            case TERMINAL: return new TerminalHolder(context);
            case DAY: return new DayHolder(context);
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
            float[] radii = corners(terminal, false, false);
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
        if (isLaterInUserGroup(list, position)) return SAME_GAP_DP;
        AssistantRows.Row row = list.get(position), above = list.get(position - 1);
        if (row.type == AssistantRows.Type.QUEUED && above.type == AssistantRows.Type.QUEUED) return 4;
        if (row.goesOn) return above.opensUnder ? 0 : CLOSE_GAP_DP;
        return belongsToAbove(list, position) ? 8 : row.type == AssistantRows.Type.USER || row.asks ? ASKED_GAP_DP : 12;
    }

    /** What the answer {@code messageId} changed; empty for nothing. */
    @NonNull
    List<AssistantJob.Change> changesOf(long messageId) {
        for (AssistantRows.Row row : rows) if (row.messageId == messageId && !row.changes.isEmpty()) return row.changes;
        return java.util.Collections.emptyList();
    }

    /** The room between rows. */
    static final class Gap extends RecyclerView.ItemDecoration {
        @Override
        public void getItemOffsets(@NonNull Rect outRect, @NonNull View view, @NonNull RecyclerView parent,
                                   @NonNull RecyclerView.State state) {
            int position = parent.getChildAdapterPosition(view);
            if (position < 0 || !(parent.getAdapter() instanceof AssistantThreadAdapter)) return;
            List<AssistantRows.Row> rows = ((AssistantThreadAdapter) parent.getAdapter()).rows;
            if (position >= rows.size()) return;
            outRect.top = AssistantUi.dp(parent.getContext(), roomAbove(rows, position));
            // In the Dock a button stands at the thread's lower corner: beside what an answer ends with, else under it.
            if (!((AssistantThreadAdapter) parent.getAdapter()).palette.plain || position != rows.size() - 1) return;
            AssistantRows.Row last = rows.get(position);
            if (!leavesCorner(last)) outRect.bottom = AssistantUi.dp(parent.getContext(), UNDER_LAST_DP);
            // The steps' one line ends before it, however long the command in it is.
            else if (!last.hasActions()) {
                int side = AssistantUi.dp(parent.getContext(), CORNER_DP - 9);
                if (AssistantRail.isRtl(parent)) outRect.left = side;
                else outRect.right = side;
            }
        }
    }

    /** The room the button at the thread's lower corner takes in the Dock, beside what stands there; and under it all, as high as it reaches. */
    static final int CORNER_DP = 40, UNDER_LAST_DP = 50;

    private static boolean leavesCorner(@NonNull AssistantRows.Row last) {
        return last.hasActions() || last.type == AssistantRows.Type.JOB && last.hides();
    }

    static void ground(@NonNull View view, int fill, @NonNull float[] radii) {
        AssistantGround ground = view.getBackground() instanceof AssistantGround ? (AssistantGround) view.getBackground() : new AssistantGround();
        ground.wear(fill, radii);
        if (view.getBackground() != ground) view.setBackground(ground);
    }

    /** The corners of a card, or of the pill that is {@code folded}; {@code opens}: the terminal goes on from its lower end. */
    @NonNull
    static float[] corners(@NonNull View view, boolean folded, boolean opens) {
        float all = AssistantUi.dp(view.getContext(), folded ? PILL_DP : BUBBLE_DP), bottom = opens ? 0f : all;
        float[] radii = new float[8];
        setRadii(radii, all, all, bottom, bottom);
        return radii;
    }

    /** The corners of a bubble, with the one at the side of who says it, the {@code end} for the user; {@code later}: under another of theirs. */
    @NonNull
    private static float[] bubble(@NonNull View view, boolean end, boolean later) {
        float big = AssistantUi.dp(view.getContext(), BUBBLE_DP), own = AssistantUi.dp(view.getContext(), OWN_DP), over = later ? own : big;
        float[] radii = new float[8];
        if (end != AssistantRail.isRtl(view)) setRadii(radii, big, over, own, big);
        else setRadii(radii, over, big, big, own);
        return radii;
    }

    /** What a bubble is measured with where {@code widthSpec} is offered. */
    static int bubbleWidth(@NonNull View view, int widthSpec) {
        if (View.MeasureSpec.getMode(widthSpec) == View.MeasureSpec.UNSPECIFIED) return widthSpec;
        int offered = View.MeasureSpec.getSize(widthSpec);
        return View.MeasureSpec.makeMeasureSpec(Math.min(offered, Math.max(AssistantUi.dp(view.getContext(), BUBBLE_WIDE_DP), Math.round(offered * BUBBLE_WIDE))),
            View.MeasureSpec.AT_MOST);
    }

    /** {@code view} is as wide as what stands on it, or as the thread. */
    static void wrap(@NonNull View view, boolean wraps) {
        ViewGroup.LayoutParams lp = view.getLayoutParams();
        int wide = wraps ? ViewGroup.LayoutParams.WRAP_CONTENT : ViewGroup.LayoutParams.MATCH_PARENT;
        if (lp == null || lp.width == wide) return;
        lp.width = wide;
        view.setLayoutParams(lp);
    }

    /** Where a finger lights {@code view}, in its own corners. */
    @NonNull
    static android.graphics.drawable.Drawable pressed(@NonNull View view, @NonNull float[] radii) {
        GradientDrawable mask = AssistantUi.fill(android.graphics.Color.WHITE, 0f);
        mask.setCornerRadii(radii);
        return AssistantUi.ripple(view.getContext(), mask);
    }

    /** The line that folds a part of an answer: a few quiet words and an arrow. What it opens stands under it. */
    private static final class FoldLine extends LinearLayout {
        private final ImageView chevron;
        private final TextView label;
        private boolean open;

        FoldLine(@NonNull Context context) {
            super(context);
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            setMinimumHeight(AssistantUi.dp(context, 2 * PILL_DP));
            setPaddingRelative(AssistantUi.dp(context, FOLD_SIDE_DP), 0, AssistantUi.dp(context, FOLD_END_DP), 0);
            label = AssistantUi.text(context);
            addView(label, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            chevron = new ImageView(context);
            chevron.setImageResource(R.drawable.ic_assistant_chevron);
            chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LayoutParams cp = new LayoutParams(AssistantUi.dp(context, FOLD_SIGN_DP), AssistantUi.dp(context, FOLD_SIGN_DP));
            cp.setMarginStart(AssistantUi.dp(context, FOLD_GAP_DP));
            addView(chevron, cp);
        }

        void show(@NonNull String words, boolean open, @NonNull AssistantUi.Palette p) {
            setPaddingRelative(p.plain && !open ? 0 : AssistantUi.dp(getContext(), FOLD_SIDE_DP), 0, AssistantUi.dp(getContext(), FOLD_END_DP), 0);
            AssistantUi.rowSmall(label, p.onSurfaceVariant);
            chevron.setColorFilter(p.onSurfaceVariant);
            label.setText(words);
            float[] radii = corners(this, !open, false);
            if (open) java.util.Arrays.fill(radii, 4, 8, 0f);
            setBackground(pressed(this, radii));
            chevron.setRotation(open ? 180f : 0f);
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

    /** Words that are no wider than a bubble gets. */
    private static final class CappedTextView extends TextView {
        /** It is as wide as the thread: it has no bubble. */
        boolean wide;

        CappedTextView(Context context) {
            super(context);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            super.onMeasure(wide ? widthMeasureSpec : bubbleWidth(this, widthMeasureSpec), heightMeasureSpec);
        }
    }

    /** A question that is read as a heading is no longer than this; of more, a pasted log, the letters are smaller. */
    private static final int HEADING_MOST = 90;

    private static final class UserHolder extends Holder {
        private final CappedTextView text;
        private final GradientDrawable bubble = new GradientDrawable();
        private final AssistantAttachments.Strip pictures;
        private final Actions actions;
        private boolean grouped;
        @Nullable private AssistantRows.Row row;

        UserHolder(@NonNull Context context, @NonNull Actions actions) {
            super(new LinearLayout(context));
            this.actions = actions;
            LinearLayout column = (LinearLayout) itemView;
            column.setOrientation(LinearLayout.VERTICAL);
            column.setGravity(Gravity.END);
            pictures = new AssistantAttachments.Strip(context);
            column.addView(pictures, AssistantAttachments.Strip.under(context));
            text = new CappedTextView(context);
            AssistantUi.body(text, 0);
            int h = AssistantUi.dp(context, WORDS_SIDE_DP), v = AssistantUi.dp(context, WORDS_OVER_DP);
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
            pictures.bind(row.pictures, actions::showPicture, actions::openFile, p);
            bubble.setCornerRadii(bubble(itemView, true, grouped));
            bubble.setColor(p.plain ? android.graphics.Color.TRANSPARENT : p.primary);
            dress(p);
            text.setText(row.text);
            text.setContentDescription(itemView.getContext().getString(R.string.assistant_you, row.text));
        }

        /** In the bubble, or read as a text the heading of its answer. */
        private void dress(@NonNull AssistantUi.Palette p) {
            Context c = itemView.getContext();
            int side = p.plain ? 0 : AssistantUi.dp(c, WORDS_SIDE_DP), over = p.plain ? 0 : AssistantUi.dp(c, WORDS_OVER_DP);
            text.wide = p.plain;
            text.setPadding(side, over, side, over);
            ((LinearLayout) itemView).setGravity(p.plain ? Gravity.START : Gravity.END);
            if (!p.plain) {
                AssistantUi.body(text, p.onPrimary);
                text.setTypeface(android.graphics.Typeface.DEFAULT);
                return;
            }
            boolean heading = row != null && row.text.length() <= HEADING_MOST;
            AssistantUi.serif(text, heading ? 25f : 19f, heading ? 32f : 26f, p.onSurface);
        }
    }

    /** What you sent while an answer is written: its colour is at the edge alone until its model has it, and an × that takes it back. */
    private static final class QueuedHolder extends Holder {
        private final TextView text;
        private final TextView when;
        private final ImageButton back;
        private final AssistantAttachments.Strip pictures;
        private final Actions actions;
        private final GradientDrawable bubble = new GradientDrawable();
        @Nullable private AssistantRows.Row row;

        QueuedHolder(@NonNull Context context, @NonNull Actions actions) {
            super(new LinearLayout(context));
            LinearLayout column = (LinearLayout) itemView;
            column.setOrientation(LinearLayout.VERTICAL);
            column.setGravity(Gravity.END);
            this.actions = actions;
            pictures = new AssistantAttachments.Strip(context);
            column.addView(pictures, AssistantAttachments.Strip.under(context));
            text = new CappedTextView(context);
            AssistantUi.body(text, 0);
            int h = AssistantUi.dp(context, WORDS_SIDE_DP), v = AssistantUi.dp(context, WORDS_OVER_DP);
            text.setPadding(h, v, h, v);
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
            pictures.bind(row.pictures, actions::showPicture, actions::openFile, p);
            bubble.setCornerRadii(bubble(itemView, true, false));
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

    /** What the user holds of an answer, or whose menu they opened: where, which of its words, and how those are selected in place. */
    static final class Held {
        /** The answer, whole. */
        @NonNull final AssistantRows.Row answer;
        @NonNull final AssistantPopupCard.Anchor at;
        /** The block they hold; empty for none. */
        @NonNull final String words;
        /** Null while the words still come. */
        @Nullable final Runnable select;

        Held(@NonNull AssistantRows.Row answer, @NonNull AssistantPopupCard.Anchor at, @NonNull String words, @Nullable Runnable select) {
            this.answer = answer;
            this.at = at;
            this.words = words;
            this.select = select;
        }
    }

    /** Ends the selecting in every answer that is not at this place of the list. */
    static void stopSelecting(@NonNull RecyclerView thread, float x, float y) {
        for (int i = 0; i < thread.getChildCount(); i++) {
            View child = thread.getChildAt(i);
            RecyclerView.ViewHolder holder = thread.getChildViewHolder(child);
            if (!(holder instanceof AnswerHolder)) continue;
            AssistantAnswerBubble bubble = ((AnswerHolder) holder).bubble;
            float in = x - child.getX() - bubble.getX(), down = y - child.getY() - bubble.getY();
            if (in < 0f || down < 0f || in > bubble.getWidth() || down > bubble.getHeight()) bubble.stopSelecting();
        }
    }

    private static final class AnswerHolder extends Holder {
        private final AssistantAnswerBubble bubble;
        private final AssistantMarkdownViews.CodeActions codeActions;
        private final Actions actions;
        private final Set<Long> expanded;
        /** The files it changed, and what it ends with: how long it took, Copy, and its menu. */
        private final AssistantFilesView made;
        private static final int END_DP = 40;
        private final LinearLayout end;
        private final TextView took;
        private final ImageButton copy, more;
        /** What it thought, in a card of its own over the words while it is open: the line that closes it, and the thoughts. */
        private final LinearLayout thinkingCard;
        private final FoldLine thinkingHeader;
        private final TextView thinkingText;
        private List<AssistantMarkdown.Block> blocks = new ArrayList<>();
        private AssistantRows.Row row;
        private AssistantUi.Palette palette;

        AnswerHolder(@NonNull Context context, @NonNull Actions actions, @NonNull Set<Long> expanded) {
            super(new LinearLayout(context));
            this.actions = actions;
            this.expanded = expanded;
            codeActions = new AssistantMarkdownViews.CodeActions() {
                @Override public void copy(@NonNull String code) { actions.copy(code); }
                @Override public void toTerminal(@NonNull String command) { actions.typeInTerminal(command); }
                @Override public void open(@NonNull java.io.File file) { actions.openFile(file); }

                /** One that is still to be written may be named before it is there. */
                @Nullable @Override public java.io.File file(@NonNull String said) {
                    return row == null || row.streaming ? null : actions.fileNamed(said, paths(row.changes));
                }

                @Nullable @Override public java.io.File picture(@NonNull String said) {
                    return row == null ? null : actions.pictureNamed(said, paths(row.changes));
                }
                @Override public void show(@NonNull ImageView view, @NonNull String path, int leastPx) { actions.showPicture(view, path, leastPx); }
                @Override public boolean isWriting() { return row != null && row.streaming; }
            };
            LinearLayout root = (LinearLayout) itemView;
            root.setOrientation(LinearLayout.VERTICAL);
            root.setClipChildren(false);
            thinkingCard = new LinearLayout(context);
            thinkingCard.setOrientation(LinearLayout.VERTICAL);
            thinkingHeader = new FoldLine(context);
            thinkingCard.addView(thinkingHeader, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
            thinkingText = AssistantUi.text(context);
            thinkingText.setPaddingRelative(AssistantUi.dp(context, FOLD_SIDE_DP), 0, AssistantUi.dp(context, FOLD_SIDE_DP),
                AssistantUi.dp(context, 10));
            thinkingCard.addView(thinkingText, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
            root.addView(thinkingCard, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
            thinkingHeader.setOnClickListener(v -> {
                if (row != null) actions.toggleThoughts(row.messageId);
            });
            bubble = new AssistantAnswerBubble(context, new AssistantAnswerBubble.Touched() {
                @Override public void held(int block, float x, float y) { open(block, AssistantPopupCard.Anchor.of(bubble, x, y)); }
                @Override public void ask(@NonNull String words) { actions.askAbout(words); }
            });
            root.addView(bubble, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            made = new AssistantFilesView(context, new AssistantFilesView.Actions() {
                @Override public void show(@NonNull String path) {
                    if (row != null) actions.showChanges(row.messageId, path);
                }
                @Override public void held(@NonNull View at, @NonNull java.io.File file) { actions.onFile(at, file); }
            });
            // It is pushed under the screen's edges.
            LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            int out = AssistantUi.dp(context, AssistantChatView.SIDE_DP);
            mp.setMarginStart(-out);
            mp.setMarginEnd(-out);
            made.setPadding(out, 0, out, 0);
            root.addView(made, mp);
            end = new LinearLayout(context);
            end.setGravity(Gravity.CENTER_VERTICAL);
            took = AssistantUi.text(context);
            took.setSingleLine(true);
            took.setPaddingRelative(AssistantUi.dp(context, FOLD_SIDE_DP), 0, 0, 0);
            end.addView(took, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            copy = AssistantUi.iconButton(context, R.drawable.ic_assistant_copy, R.string.assistant_copy, 0, 17f, END_DP);
            more = AssistantUi.iconButton(context, R.drawable.ic_assistant_more, R.string.assistant_answer_actions, 0, 20f, END_DP);
            end.addView(copy);
            end.addView(more);
            LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            // The dots end near where the thread does.
            ep.setMarginEnd(-AssistantUi.dp(context, 9));
            root.addView(end, ep);
            copy.setOnClickListener(v -> {
                if (row != null) actions.copy(row.copies);
            });
            more.setOnClickListener(v -> open(-1, AssistantPopupCard.Anchor.of(more)));
        }

        private void open(int block, @NonNull AssistantPopupCard.Anchor at) {
            if (row == null) return;
            AssistantRows.Row shown = row;
            boolean held = block >= 0 && block < blocks.size();
            actions.onAnswer(new Held(shown.whole(), at, held ? blocks.get(block).said() : "", shown.streaming || blocks.isEmpty() ? null : () -> {
                if (row == shown) bubble.select(blocks, block, palette);
            }));
        }

        /** {@code stands}: something of the answer is over {@code view}. */
        private void over(@NonNull View view, boolean stands) {
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) view.getLayoutParams();
            int gap = stands ? AssistantUi.dp(itemView.getContext(), CLOSE_GAP_DP) : 0;
            if (lp.topMargin == gap) return;
            lp.topMargin = gap;
            view.setLayoutParams(lp);
        }

        @NonNull
        private static List<String> paths(@NonNull List<AssistantJob.Change> changes) {
            List<String> paths = new ArrayList<>();
            for (AssistantJob.Change each : changes) paths.add(each.path);
            return paths;
        }

        private void bindThinking(@NonNull AssistantRows.Row r, @NonNull AssistantUi.Palette p) {
            boolean open = r.hasThinking() && expanded.contains(r.messageId), stands = open || r.hasOnlyThoughts();
            AssistantUi.setVisible(thinkingCard, stands);
            if (!stands) return;
            Context c = thinkingHeader.getContext();
            wrap(thinkingCard, !open);
            wrap(thinkingHeader, !open);
            ground(thinkingCard, p.plain && !open ? android.graphics.Color.TRANSPARENT : p.stepLook, corners(thinkingCard, !open, false));
            thinkingHeader.show(thinkingLabel(c, r), open, p);
            thinkingHeader.setContentDescription(c.getString(open ? R.string.assistant_thinking_hide : R.string.assistant_thinking_show));
            AssistantUi.bodySmall(thinkingText, p.onSurfaceVariant);
            AssistantUi.setVisible(thinkingText, open);
            if (open) AssistantUi.setText(thinkingText, r.thinking);
        }

        /** What an answer ends with: that it was stopped, how long it took, Copy and its menu. */
        private void bindEnd(@NonNull AssistantRows.Row r, @NonNull AssistantUi.Palette p) {
            Context c = end.getContext();
            boolean ends = r.hasActions(), timed = r.durationMs > 0L;
            AssistantUi.setVisible(end, ends);
            if (!ends) return;
            String time = timed ? AssistantSpeed.timeWithUnit(r.durationMs, c.getString(R.string.assistant_speed_seconds)) : "",
                spoken = timed ? c.getString(R.string.assistant_speed_desc_time, AssistantSpeed.spokenSeconds(r.durationMs)) : "";
            if (r.stopped) {
                String stopped = c.getString(R.string.assistant_stopped);
                time = timed ? c.getString(R.string.assistant_speed_both, stopped, time) : stopped;
                spoken = timed ? stopped + ", " + spoken : stopped;
            }
            AssistantUi.rowSmall(took, p.onSurfaceVariant);
            took.setPaddingRelative(p.plain ? 0 : AssistantUi.dp(c, FOLD_SIDE_DP), 0, 0, 0);
            LinearLayout.LayoutParams ep = (LinearLayout.LayoutParams) end.getLayoutParams();
            // In the Dock the button that opens the page is beside them.
            int after = AssistantUi.dp(c, p.plain ? CORNER_DP - 9 : -9);
            if (ep.getMarginEnd() != after) {
                ep.setMarginEnd(after);
                end.setLayoutParams(ep);
            }
            AssistantUi.setText(took, time);
            took.setContentDescription(spoken);
            AssistantUi.setVisible(copy, r.copyShare);
            AssistantUi.tint(copy, p.onSurfaceVariant);
            AssistantUi.tint(more, p.onSurfaceVariant);
        }

        @Override
        void bind(@NonNull AssistantRows.Row r, @NonNull AssistantUi.Palette p) {
            if (row == null || !row.key.equals(r.key) || !row.text.equals(r.text)) bubble.stopSelecting();
            row = r;
            palette = p;
            AssistantThreadRide.name(thinkingCard, "t" + r.piece);
            AssistantThreadRide.name(bubble, r.piece);
            AssistantThreadRide.name(made, "f" + r.piece);
            AssistantThreadRide.name(end, "e" + r.piece);
            blocks = AssistantMarkdown.parse(r.text);
            boolean says = !blocks.isEmpty();
            AssistantUi.setVisible(bubble, says);
            if (!bubble.isSelecting()) AssistantUi.setVisible(bubble.column, says);
            bindEnd(r, p);
            bindThinking(r, p);
            boolean thoughts = thinkingCard.getVisibility() == View.VISIBLE;
            boolean files = r.hasActions() && !r.changes.isEmpty();
            AssistantUi.setVisible(made, files);
            if (files) made.show(r.changes, p);
            if (says) AssistantMarkdownViews.bind(bubble.column, blocks, p, false, codeActions);
            ground(bubble, p.plain ? android.graphics.Color.TRANSPARENT : p.bubble, bubble(bubble, false, false));
            bubble.setPlain(p.plain);
            over(bubble, thoughts);
            over(made, thoughts || says);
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

        StatusHolder(@NonNull Context context, @NonNull Actions actions) {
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
                if (now == null) return;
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
        /** More changes than these stand on a line each, and so many lines before the rest waits for a tap. */
        private static final int LARGE_MOST = 3, LINES_MOST = 8;
        private final LinearLayout card;
        private final LinearLayout lines;
        private final ButtonRow buttons;
        private final MaterialButton apply;
        private final MaterialButton notNow;
        private final LinearLayout result;
        private final TextView caption;
        private final MaterialButton undo;
        /** What stayed as it was when the rest went back, and what could not go back. */
        private final TextView left;
        private final MaterialButton undoChat;
        private final LinearLayout links;
        private final Actions actions;
        private AssistantRows.Row row;
        /** The answer whose card shows all of its lines, however many. */
        private long whole;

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
            left = AssistantUi.text(context);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = AssistantUi.dp(context, 8);
            card.addView(left, lp);
            undoChat = AssistantUi.pill(context);
            undoChat.setText(R.string.assistant_card_undo_chat);
            undoChat.setOnClickListener(x -> {
                if (row != null) actions.undoChat(row.messageId);
            });
            LinearLayout.LayoutParams up = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            up.topMargin = AssistantUi.dp(context, 4);
            card.addView(undoChat, up);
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

        /** The card's names for the lines {@code ids}. */
        @NonNull
        private static String names(@NonNull Context context, @NonNull SettingsCard c, @NonNull List<String> ids) {
            List<String> names = new ArrayList<>();
            for (String id : ids) {
                String title = id;
                for (SettingsCard.Item item : c.items) if (item.id.equals(id)) title = item.title;
                names.add(AssistantChanges.nameOf(context, id, title));
            }
            return String.join(", ", names);
        }

        @Override
        void bind(@NonNull AssistantRows.Row r, @NonNull AssistantUi.Palette p) {
            row = r;
            SettingsCard c = r.card;
            Context context = itemView.getContext();
            GradientDrawable bg = AssistantUi.fill(p.bubble, AssistantUi.dp(context, BUBBLE_DP));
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
            List<SettingsCard.Item> moved = new ArrayList<>();
            int asked = 0;
            for (SettingsCard.Item item : c.items) {
                if (!item.moved()) continue;
                moved.add(item);
                if (!item.along) asked++;
            }
            // Many changes are read as a list, a line each; the first of them where they are more than a screen holds.
            boolean list = asked > LARGE_MOST;
            int shown = moved.size() <= LINES_MOST + 1 || whole == r.messageId ? moved.size() : LINES_MOST;
            for (int i = 0; i < shown; i++) {
                SettingsCard.Item item = moved.get(i);
                if (list || item.along || item.isPart()) addAlong(context, p, item, i == 0, !item.along && !list);
                else addChange(context, p, item, i == 0);
                if (c.isMissing(item)) addMissing(context, p);
            }
            if (shown < moved.size()) addMore(context, p, moved.size() - shown);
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
            String stays = (c.left.isEmpty() ? "" : context.getString(R.string.assistant_card_left, names(context, c, c.left)))
                + (c.left.isEmpty() || c.failed.isEmpty() ? "" : "\n")
                + (c.failed.isEmpty() ? "" : context.getString(R.string.launcher_state_not_back, names(context, c, c.failed)));
            AssistantUi.setVisible(left, !stays.isEmpty());
            AssistantUi.type(left, 13f, 18f, false, p.onSurfaceVariant);
            left.setText(stays);
            AssistantUi.setVisible(undoChat, r.putsAllBack);
            if (r.putsAllBack) AssistantUi.outline(undoChat, p);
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
            name.setText(AssistantChanges.nameOf(context, item.id, item.title));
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
            TextView to = AssistantUi.text(context);
            AssistantUi.typeWeight(to, 22f, 28f, 600, p.onSurface);
            addValues(change, p, item, from, to, 10, 18);
            to.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
            cp.topMargin = AssistantUi.dp(context, 12);
            lines.addView(change, cp);
        }

        /**
         * One on one line: its name, and at the end its old value, an arrow and the new one. A part of the launcher, as the Dock,
         * is its name alone; {@code alone}: it stands as the large ones do, with their sign.
         */
        private void addAlong(@NonNull Context context, @NonNull AssistantUi.Palette p,
                              @NonNull SettingsCard.Item item, boolean first, boolean alone) {
            LinearLayout line = new LinearLayout(context);
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.setGravity(Gravity.CENTER_VERTICAL);
            if (alone) {
                ImageView glyph = new ImageView(context);
                glyph.setImageResource(R.drawable.ic_assistant_sliders);
                glyph.setColorFilter(p.primary);
                LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(AssistantUi.dp(context, 20), AssistantUi.dp(context, 20));
                gp.setMarginEnd(AssistantUi.dp(context, 10));
                line.addView(glyph, gp);
            }
            TextView name = AssistantUi.text(context);
            if (alone) AssistantUi.typeWeight(name, 16f, 22f, 600, p.onSurface);
            else AssistantUi.type(name, 14f, 20f, false, item.isPart() ? p.onSurface : p.onSurfaceVariant);
            name.setText(AssistantChanges.nameOf(context, item.id, item.title));
            LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            line.addView(name, np);
            if (!item.isPart()) {
                np.setMarginEnd(AssistantUi.dp(context, 12));
                TextView from = AssistantUi.text(context);
                AssistantUi.type(from, 14f, 20f, false, p.onSurfaceVariant);
                TextView to = AssistantUi.text(context);
                AssistantUi.type(to, 14f, 20f, true, p.onSurface);
                addValues(line, p, item, from, to, 6, 14);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
            if (!first) lp.topMargin = AssistantUi.dp(context, alone ? 12 : 8);
            lines.addView(line, lp);
        }

        /** The rest of a long list, at a tap. */
        private void addMore(@NonNull Context context, @NonNull AssistantUi.Palette p, int count) {
            TextView more = AssistantUi.text(context);
            AssistantUi.type(more, 14f, 20f, false, p.primary);
            more.setText(context.getString(R.string.assistant_card_more, count));
            more.setGravity(Gravity.CENTER_VERTICAL);
            more.setMinHeight(AssistantUi.dp(context, 48));
            more.setBackgroundResource(AssistantUi.selectable(context));
            more.setOnClickListener(x -> {
                AssistantRows.Row all = row;
                if (all == null) return;
                whole = all.messageId;
                bind(all, p);
            });
            lines.addView(more, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        /** The dots that are on show nothing yet: a line that says so and opens Android's page for it. */
        private void addMissing(@NonNull Context context, @NonNull AssistantUi.Palette p) {
            LinearLayout line = new LinearLayout(context);
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.setMinimumHeight(AssistantUi.dp(context, 48));
            line.setPadding(0, AssistantUi.dp(context, 8), 0, AssistantUi.dp(context, 8));
            TextView words = AssistantUi.text(context);
            AssistantUi.type(words, 14f, 20f, false, p.primary);
            words.setText(R.string.assistant_card_dots_access);
            line.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            ImageView opens = new ImageView(context);
            opens.setImageResource(R.drawable.ic_assistant_chevron);
            opens.setRotation(-90f);
            opens.setColorFilter(p.primary);
            LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(AssistantUi.dp(context, 20), AssistantUi.dp(context, 20));
            op.setMarginStart(AssistantUi.dp(context, 8));
            line.addView(opens, op);
            line.setBackgroundResource(AssistantUi.selectable(context));
            line.setOnClickListener(x -> actions.allowDots());
            lines.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        /** The old value struck through, an arrow, the new value. */
        private static void addValues(@NonNull LinearLayout line, @NonNull AssistantUi.Palette p, @NonNull SettingsCard.Item item,
                                      @NonNull TextView from, @NonNull TextView to, int gapDp, int arrowDp) {
            Context context = line.getContext();
            from.setPaintFlags(from.getPaintFlags() | android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);
            from.setText(TrmxSettings.valueOf(context, item.id, item.oldValue, item.oldLabel));
            to.setText(TrmxSettings.valueOf(context, item.id, item.newValue, item.newLabel));
            ImageView arrow = new ImageView(context);
            arrow.setImageResource(R.drawable.ic_assistant_arrow_end);
            arrow.setColorFilter(p.onSurfaceVariant);
            int gap = AssistantUi.dp(context, gapDp);
            line.addView(from, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(AssistantUi.dp(context, arrowDp), AssistantUi.dp(context, arrowDp));
            ap.setMarginStart(gap);
            ap.setMarginEnd(gap);
            line.addView(arrow, ap);
            line.addView(to, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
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
                GradientDrawable bg = AssistantUi.fill(p.bubble, AssistantUi.dp(context, BUBBLE_DP));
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

    /** The day what stands under it was said. */
    private static final class DayHolder extends Holder {
        DayHolder(@NonNull Context context) {
            super(AssistantUi.text(context));
            ((TextView) itemView).setGravity(Gravity.CENTER_HORIZONTAL);
            androidx.core.view.ViewCompat.setAccessibilityHeading(itemView, true);
        }

        @Override
        void bind(@NonNull AssistantRows.Row row, @NonNull AssistantUi.Palette p) {
            AssistantUi.meta((TextView) itemView, p.onSurfaceVariant);
            ((TextView) itemView).setText(row.text);
        }
    }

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
