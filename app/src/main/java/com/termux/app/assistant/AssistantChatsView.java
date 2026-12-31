package com.termux.app.assistant;

import android.content.Context;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.os.Parcelable;
import android.text.Editable;
import android.text.InputType;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.termux.R;
import com.termux.app.assistant.cursor.CursorView;
import com.termux.app.controlbar.DockAssistant;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * What stands on the Chats card ({@link AssistantChatsCard}): every chat, first those that ask, work or have just ended,
 * and under the list, at the thumb, the search and a new chat. A chat that is held is selected, and more with a tap each;
 * the older ones have a page of their own in the same place.
 */
final class AssistantChatsView extends LinearLayout {

    interface Listener {
        /** The way back out of the selecting, or of the older chats. */
        void onBack();

        void onNewChat();

        void onOpen(long chatId);

        /** {@code title}: the first one's. */
        void onDelete(@NonNull List<Long> chatIds, @NonNull String title);

        void onHistory();

        void onQuery(@NonNull String query);

        /** The search took or lost the focus: the launcher's keyboard follows. */
        void onSearchFocused(boolean focused);

        /** The list is as tall as something else now. */
        void onResized();

        @NonNull AssistantInboxRow.Actions inbox();
    }

    static final class Data {
        @NonNull final List<AssistantChatGroups.Item> items;
        /** What a chat says under its title: that it waits, or the line the search found. */
        @NonNull final Map<Long, CharSequence> says;
        final boolean anyChats;
        @NonNull final String query;
        /** The older chats, not the newest. */
        final boolean history;

        Data(@NonNull List<AssistantChatGroups.Item> items, @NonNull Map<Long, CharSequence> says, boolean anyChats, @NonNull String query, boolean history) {
            this.items = items;
            this.says = says;
            this.anyChats = anyChats;
            this.query = query;
            this.history = history;
        }
    }

    private static final long SEARCH_DEBOUNCE_MS = 150L;
    /** A row stands so far in from the card's sides, and what is in it so far in from its own; its mark, and the room after that, dp. */
    static final int ROW_SIDE_DP = 8, ROW_PAD_DP = 12, ROW_CORNER_DP = 18, MARK_DP = 22, AFTER_MARK_DP = 14;
    static final int ONE_LINE_DP = 50, TWO_LINES_DP = 62;
    private static final int FOOT_DP = 46;
    /** The other page's rows come in from this far aside, dp, in so long. */
    private static final int PAGE_SHIFT_DP = 32;
    private static final long TURN_MS = 220L;
    private static final Object MARKS = new Object();

    private final Handler main = new Handler(Looper.getMainLooper());
    private final AssistantUi.Palette palette;
    private final Listener listener;
    /** Over the list while chats are selected, and over the older ones. */
    private final LinearLayout bar;
    private final ImageButton back;
    private final TextView title;
    /** Deletes the selected chats, or with none selected all the older ones. */
    private final ImageButton trash;
    private final LinearLayout searchBox;
    private final EditText search;
    private final ImageButton clear;
    private final FrameLayout body;
    private final RecyclerView list;
    private final LinearLayout empty;
    private final TextView emptyTitle, emptyBody;
    private final ListAdapter adapter = new ListAdapter();
    @Nullable private Data data;
    private long currentChatId = -1;
    /** The selected chats and their titles; a search may leave some of them out of sight. Empty while none are being selected. */
    private final Map<Long, String> selected = new LinkedHashMap<>();
    /** Where the list stood when the older ones took its place. */
    @Nullable private Parcelable leftAt;
    private boolean suppressQuery;
    private final Runnable queryRunnable;

    AssistantChatsView(@NonNull Context context, @NonNull AssistantUi.Palette p, @NonNull Listener listener) {
        super(context);
        palette = p;
        this.listener = listener;
        queryRunnable = () -> listener.onQuery(query());
        setOrientation(VERTICAL);
        // Focus with nowhere to go, as when a card over this one closes, stays here: in the search it would bring the keyboard up.
        setFocusableInTouchMode(true);
        setDescendantFocusability(FOCUS_BEFORE_DESCENDANTS);
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) setDefaultFocusHighlightEnabled(false);

        bar = new LinearLayout(context);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        int barPad = AssistantUi.dp(context, 7);
        bar.setPadding(barPad, AssistantUi.dp(context, 6), barPad, 0);
        int size = AssistantUi.dp(context, 48);
        back = AssistantUi.iconButton(context, R.drawable.ic_assistant_back, R.string.assistant_back, p.onSurface, 22f);
        bar.addView(back, new LayoutParams(size, size));
        title = AssistantUi.text(context);
        AssistantUi.typeWeight(title, 16.5f, 22f, 600, p.onSurface);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        ViewCompat.setAccessibilityHeading(title, true);
        LayoutParams tp = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tp.setMarginStart(AssistantUi.dp(context, 2));
        bar.addView(title, tp);
        trash = AssistantUi.iconButton(context, R.drawable.ic_symbol_delete, R.string.assistant_delete, p.onSurface, 22f);
        bar.addView(trash, new LayoutParams(size, size));
        bar.setVisibility(GONE);
        addView(bar, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        body = new FrameLayout(context);
        list = new RecyclerView(context);
        list.setLayoutManager(new LinearLayoutManager(context));
        list.setAdapter(adapter);
        list.setItemAnimator(null);
        list.setClipToPadding(false);
        list.setPadding(0, AssistantUi.dp(context, 10), 0, AssistantUi.dp(context, 2));
        list.setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);
        list.setVerticalFadingEdgeEnabled(true);
        list.setFadingEdgeLength(AssistantUi.dp(context, 18));
        new ItemTouchHelper(new Aside()).attachToRecyclerView(list);
        body.addView(list, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        empty = new LinearLayout(context);
        empty.setOrientation(VERTICAL);
        int around = AssistantUi.dp(context, 32);
        empty.setPadding(around, AssistantUi.dp(context, 30), around, AssistantUi.dp(context, 24));
        emptyTitle = AssistantUi.text(context);
        AssistantUi.row(emptyTitle, p.onSurface);
        emptyTitle.setGravity(Gravity.CENTER);
        empty.addView(emptyTitle, wide());
        emptyBody = AssistantUi.text(context);
        AssistantUi.rowSmall(emptyBody, p.onSurfaceVariant);
        emptyBody.setGravity(Gravity.CENTER);
        LayoutParams bp = wide();
        bp.topMargin = AssistantUi.dp(context, 6);
        empty.addView(emptyBody, bp);
        empty.setVisibility(GONE);
        body.addView(empty, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        addView(body, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        int high = AssistantUi.dp(context, FOOT_DP), in = AssistantUi.dp(context, 10);
        LinearLayout foot = new LinearLayout(context);
        foot.setPadding(in, AssistantUi.dp(context, 8), in, in);
        searchBox = new LinearLayout(context);
        searchBox.setGravity(Gravity.CENTER_VERTICAL);
        searchBox.setBackground(AssistantUi.fill(p.fill(), high / 2f));
        searchBox.setPaddingRelative(AssistantUi.dp(context, 14), 0, 0, 0);
        ImageView mark = new ImageView(context);
        mark.setImageResource(R.drawable.ic_assistant_search);
        mark.setColorFilter(p.onSurfaceVariant);
        mark.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        searchBox.addView(mark, new LayoutParams(AssistantUi.dp(context, 20), AssistantUi.dp(context, 20)));
        search = new EditText(context);
        search.setBackground(null);
        AssistantUi.row(search, p.onSurface);
        search.setHint(R.string.assistant_search_hint);
        search.setHintTextColor(p.onSurfaceVariant);
        search.setSingleLine(true);
        search.setShowSoftInputOnFocus(false);
        search.setInputType(InputType.TYPE_CLASS_TEXT);
        search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        search.setPaddingRelative(AssistantUi.dp(context, 10), 0, 0, 0);
        searchBox.addView(search, new LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        clear = AssistantUi.iconButton(context, R.drawable.ic_assistant_close, R.string.assistant_search_clear, p.onSurfaceVariant, 20f);
        clear.setVisibility(GONE);
        searchBox.addView(clear, new LayoutParams(high, high));
        foot.addView(searchBox, new LayoutParams(0, high, 1f));
        ImageButton begins = AssistantUi.iconButton(context, R.drawable.ic_assistant_add, R.string.assistant_new_chat, p.onPrimary, 24f, FOOT_DP);
        begins.setTooltipText(context.getString(R.string.assistant_new_chat));
        begins.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(
            androidx.core.graphics.ColorUtils.setAlphaComponent(p.onPrimary, 51)), AssistantUi.disc(p.primary), null));
        LayoutParams np = new LayoutParams(high, high);
        np.setMarginStart(AssistantUi.dp(context, 8));
        foot.addView(begins, np);
        addView(foot, wide());

        back.setOnClickListener(v -> listener.onBack());
        begins.setOnClickListener(v -> listener.onNewChat());
        trash.setOnClickListener(v -> {
            Map<Long, String> chats = isSelecting() ? selected : listed();
            if (!chats.isEmpty()) listener.onDelete(new ArrayList<>(chats.keySet()), chats.values().iterator().next());
        });
        clear.setOnClickListener(v -> search.setText(""));
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) {
                AssistantUi.setVisible(clear, s.length() > 0);
                if (suppressQuery) return;
                main.removeCallbacks(queryRunnable);
                main.postDelayed(queryRunnable, SEARCH_DEBOUNCE_MS);
            }
        });
        search.setOnFocusChangeListener((v, focused) -> {
            // It stays as tall as it was while what is typed changes the list.
            setMinimumHeight(focused ? getHeight() : 0);
            listener.onSearchFocused(focused);
        });
        search.setOnClickListener(v -> listener.onSearchFocused(true));
    }

    @NonNull
    private static LayoutParams wide() {
        return new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    @Override
    protected void onDetachedFromWindow() {
        main.removeCallbacks(queryRunnable);
        super.onDetachedFromWindow();
    }

    /** The search field. It is typed into with the launcher's keyboard, never the phone's. */
    @NonNull EditText search() { return search; }

    void resetSearch() {
        suppressQuery = true;
        search.setText("");
        suppressQuery = false;
        search.clearFocus();
    }

    @NonNull
    String query() {
        return search.getText().toString().trim();
    }

    // ------------------------------------------------------------------------------- selecting

    boolean isSelecting() {
        return !selected.isEmpty();
    }

    void stopSelecting() {
        if (selected.isEmpty()) return;
        selected.clear();
        marksChanged();
    }

    /** A chat is selected, or no longer; with the last one let go the selecting ends. */
    private void toggle(@NonNull AssistantChat chat) {
        if (selected.remove(chat.id) == null) selected.put(chat.id, displayTitle(chat));
        marksChanged();
    }

    private void marksChanged() {
        dressBar();
        adapter.notifyItemRangeChanged(0, adapter.getItemCount(), MARKS);
    }

    private void dressBar() {
        Context context = getContext();
        boolean selecting = isSelecting(), history = data != null && data.history, was = bar.getVisibility() == VISIBLE;
        if (selecting || history) {
            title.setText(selecting ? context.getResources().getQuantityString(R.plurals.assistant_chats_selected, selected.size(), selected.size())
                : context.getString(R.string.assistant_history));
            back.setImageResource(selecting ? R.drawable.ic_assistant_close : R.drawable.ic_assistant_back);
            back.setContentDescription(context.getString(selecting ? R.string.assistant_select_stop : R.string.assistant_back));
            // While the older chats are searched it would be unclear whether it clears them all or what was found.
            AssistantUi.setVisible(trash, selecting || data.query.isEmpty() && !data.items.isEmpty());
            trash.setContentDescription(context.getString(selecting ? R.string.assistant_delete : R.string.assistant_history_clear));
        }
        AssistantUi.setVisible(bar, selecting || history);
        if (was != (selecting || history)) listener.onResized();
    }

    // ------------------------------------------------------------------------------- the list

    /** The chats the list shows and their titles, in its order. */
    @NonNull
    private Map<Long, String> listed() {
        Map<Long, String> chats = new LinkedHashMap<>();
        for (AssistantChatGroups.Item item : adapter.items) if (item.chat != null) chats.put(item.chat.id, displayTitle(item.chat));
        return chats;
    }

    void bind(@NonNull Data next, long currentChat) {
        boolean turned = data != null && data.history != next.history;
        LinearLayoutManager rows = (LinearLayoutManager) list.getLayoutManager();
        if (turned && next.history) leftAt = rows.onSaveInstanceState();
        // Undo brings the History row back under the edge of a list that stands at its end.
        boolean toHistory = !turned && !adapter.items.isEmpty() && !list.canScrollVertically(1) && !endsInHistory(adapter.items) && endsInHistory(next.items);
        data = next;
        currentChatId = currentChat;
        adapter.items = next.items;
        if (!next.anyChats) selected.clear();
        adapter.notifyDataSetChanged();
        if (turned) turnTo(rows, next.history);
        else if (toHistory) rows.scrollToPosition(next.items.size() - 1);
        boolean hasRows = !next.items.isEmpty();
        // With no chat to look for its place is kept: the button beside it stays where it is.
        searchBox.setVisibility(next.anyChats ? VISIBLE : INVISIBLE);
        AssistantUi.setVisible(list, hasRows);
        AssistantUi.setVisible(empty, !hasRows);
        if (!hasRows) {
            Context context = getContext();
            if (!next.query.isEmpty()) {
                String q = next.query.length() > 24 ? next.query.substring(0, 24) + "…" : next.query;
                emptyTitle.setText(context.getString(R.string.assistant_no_results_title, q));
                emptyBody.setText(R.string.assistant_no_results_body);
            } else {
                emptyTitle.setText(R.string.assistant_no_chats_title);
                emptyBody.setText(R.string.assistant_no_chats_body);
            }
        }
        dressBar();
        listener.onResized();
    }

    private static boolean endsInHistory(@NonNull List<AssistantChatGroups.Item> items) {
        return !items.isEmpty() && items.get(items.size() - 1).older > 0;
    }

    /** The other page is in: its rows come from the side it lies on, and the list stands where it was left. */
    private void turnTo(@NonNull LinearLayoutManager rows, boolean history) {
        if (history) rows.scrollToPositionWithOffset(0, 0);
        else if (leftAt != null) rows.onRestoreInstanceState(leftAt);
        int shift = AssistantUi.dp(this, PAGE_SHIFT_DP);
        body.animate().cancel();
        body.setAlpha(0f);
        body.setTranslationX(com.termux.app.ReducedMotion.isEnabled(getContext()) ? 0f : history ? shift : -shift);
        body.animate().alpha(1f).translationX(0f).setDuration(TURN_MS).setInterpolator(new DecelerateInterpolator()).start();
    }

    // ------------------------------------------------------------------------------- its rows

    private static final int LINE = 0, CHAT = 1, HISTORY = 2, WAITS = 3;

    private final class ListAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        List<AssistantChatGroups.Item> items = Collections.emptyList();

        @Override public int getItemCount() {
            return items.size();
        }

        @Override public int getItemViewType(int position) {
            AssistantChatGroups.Item item = items.get(position);
            return item.isLine() ? LINE : item.chat != null ? CHAT : item.waits != null ? WAITS : HISTORY;
        }

        @NonNull @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Context context = parent.getContext();
            if (viewType == LINE) {
                View line = new View(context);
                line.setBackgroundColor(palette.hair());
                RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, AssistantUi.dp(context, 1)));
                int side = AssistantUi.dp(context, ROW_SIDE_DP + ROW_PAD_DP), over = AssistantUi.dp(context, 6);
                lp.setMargins(side, over, side, over);
                line.setLayoutParams(lp);
                return new RecyclerView.ViewHolder(line) { };
            }
            return viewType == CHAT ? new RowHolder(context) : viewType == WAITS ? new InboxHolder(context) : new HistoryHolder(context);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            AssistantChatGroups.Item item = items.get(position);
            if (holder instanceof RowHolder) ((RowHolder) holder).bind(item.chat, item.does);
            else if (holder instanceof InboxHolder) ((InboxHolder) holder).bind(item.waits);
            else if (holder instanceof HistoryHolder) ((HistoryHolder) holder).bind(item.older);
        }
    }

    /** One that waits for the user. */
    private final class InboxHolder extends RecyclerView.ViewHolder {
        InboxHolder(@NonNull Context context) {
            super(new AssistantInboxRow(context, listener.inbox()));
            itemView.setLayoutParams(rowParams(context));
        }

        void bind(@NonNull AssistantInboxRow.Shown shown) {
            ((AssistantInboxRow) itemView).bind(shown, palette);
            // It leads away from what is being selected.
            itemView.setEnabled(!isSelecting());
            itemView.setAlpha(isSelecting() ? 0.38f : 1f);
            itemView.setTranslationX(0f);
        }
    }

    /** A row that waits goes off the list to either side. */
    private final class Aside extends ItemTouchHelper.SimpleCallback {
        Aside() {
            super(0, ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT);
        }

        @Override public int getSwipeDirs(@NonNull RecyclerView in, @NonNull RecyclerView.ViewHolder holder) {
            return holder instanceof InboxHolder && !isSelecting() ? super.getSwipeDirs(in, holder) : 0;
        }

        @Override public boolean onMove(@NonNull RecyclerView in, @NonNull RecyclerView.ViewHolder moved, @NonNull RecyclerView.ViewHolder over) {
            return false;
        }

        @Override public void onSwiped(@NonNull RecyclerView.ViewHolder holder, int direction) {
            AssistantInbox.Row row = ((AssistantInboxRow) holder.itemView).row();
            if (row != null) listener.inbox().remove(row);
        }

        @Override public void onChildDraw(@NonNull android.graphics.Canvas canvas, @NonNull RecyclerView in, @NonNull RecyclerView.ViewHolder holder,
                                          float dx, float dy, int state, boolean held) {
            super.onChildDraw(canvas, in, holder, dx, dy, state, held);
            holder.itemView.setAlpha(1f - Math.min(1f, Math.abs(dx) / Math.max(1, holder.itemView.getWidth())));
        }

        @Override public void clearView(@NonNull RecyclerView in, @NonNull RecyclerView.ViewHolder holder) {
            super.clearView(in, holder);
            holder.itemView.setAlpha(isSelecting() ? 0.38f : 1f);
        }
    }

    /** The last row of the list: how many older chats there are, and the way to them. */
    private final class HistoryHolder extends RecyclerView.ViewHolder {
        private final TextView count;

        HistoryHolder(@NonNull Context context) {
            super(row(context, ONE_LINE_DP));
            LinearLayout row = (LinearLayout) itemView;
            ImageView icon = new ImageView(context);
            icon.setImageResource(R.drawable.ic_assistant_chats);
            icon.setColorFilter(palette.onSurfaceVariant);
            row.addView(icon, markParams(context));
            TextView name = AssistantUi.text(context);
            AssistantUi.row(name, palette.onSurface);
            name.setText(R.string.assistant_history);
            name.setSingleLine(true);
            row.addView(name);
            count = AssistantUi.text(context);
            AssistantUi.rowSmall(count, palette.onSurfaceVariant);
            count.setSingleLine(true);
            count.setEllipsize(TextUtils.TruncateAt.END);
            count.setGravity(Gravity.END);
            LayoutParams cp = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            cp.setMarginStart(AssistantUi.dp(context, 12));
            row.addView(count, cp);
            ImageView chevron = new ImageView(context);
            chevron.setImageResource(R.drawable.ic_assistant_chevron);
            chevron.setRotation(-90f);
            chevron.setColorFilter(palette.onSurfaceVariant);
            LayoutParams vp = new LayoutParams(AssistantUi.dp(context, 18), AssistantUi.dp(context, 18));
            vp.setMarginStart(AssistantUi.dp(context, 4));
            row.addView(chevron, vp);
            row.setOnClickListener(v -> listener.onHistory());
        }

        void bind(int older) {
            count.setText(getResources().getQuantityString(R.plurals.assistant_history_older, older, older));
            // It leads away from what is being selected.
            itemView.setEnabled(!isSelecting());
            itemView.setAlpha(isSelecting() ? 0.38f : 1f);
        }
    }

    @NonNull
    private static LinearLayout row(@NonNull Context context, int highDp) {
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int side = AssistantUi.dp(context, ROW_PAD_DP), over = AssistantUi.dp(context, 7);
        row.setPadding(side, over, side, over);
        row.setMinimumHeight(AssistantUi.dp(context, highDp));
        row.setLayoutParams(rowParams(context));
        row.setForeground(AssistantUi.lineRipple(context, ROW_CORNER_DP));
        return row;
    }

    @NonNull
    private static RecyclerView.LayoutParams rowParams(@NonNull Context context) {
        RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        int side = AssistantUi.dp(context, ROW_SIDE_DP);
        lp.setMargins(side, 0, side, 0);
        return lp;
    }

    /** The room before a row's words, where a chat's mark stands: the titles are under one another with and without one. */
    @NonNull
    static LayoutParams markParams(@NonNull Context context) {
        LayoutParams lp = new LayoutParams(AssistantUi.dp(context, MARK_DP), AssistantUi.dp(context, MARK_DP));
        lp.setMarginEnd(AssistantUi.dp(context, AFTER_MARK_DP));
        return lp;
    }

    private final class RowHolder extends RecyclerView.ViewHolder {
        /** That it works; and while chats are selected, whether it is. */
        private final CursorView works;
        private final ImageView mark;
        private final TextView titleView, day, says;
        private AssistantChat chat;

        RowHolder(@NonNull Context context) {
            super(row(context, ONE_LINE_DP));
            LinearLayout row = (LinearLayout) itemView;
            FrameLayout marks = new FrameLayout(context);
            works = new CursorView(context, MARK_DP);
            marks.addView(works);
            mark = new ImageView(context);
            marks.addView(mark);
            row.addView(marks, markParams(context));
            LinearLayout words = new LinearLayout(context);
            words.setOrientation(LinearLayout.VERTICAL);
            row.addView(words, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            titleView = AssistantUi.text(context);
            AssistantUi.row(titleView, palette.onSurface);
            titleView.setSingleLine(true);
            titleView.setEllipsize(TextUtils.TruncateAt.END);
            words.addView(titleView, wide());
            says = AssistantUi.text(context);
            AssistantUi.rowSmall(says, palette.onSurfaceVariant);
            says.setSingleLine(true);
            says.setEllipsize(TextUtils.TruncateAt.END);
            words.addView(says, wide());
            day = AssistantUi.text(context);
            AssistantUi.rowSmall(day, palette.onSurfaceVariant);
            day.setSingleLine(true);
            LayoutParams dp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dp.setMarginStart(AssistantUi.dp(context, 12));
            row.addView(day, dp);
            row.setOnClickListener(v1 -> {
                if (chat == null) return;
                if (isSelecting()) toggle(chat);
                else listener.onOpen(chat.id);
            });
            row.setOnLongClickListener(v1 -> {
                if (chat == null) return false;
                toggle(chat);
                return true;
            });
            ViewCompat.replaceAccessibilityAction(row, AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_LONG_CLICK,
                context.getString(R.string.assistant_select), null);
        }

        void bind(@NonNull AssistantChat c, @Nullable String does) {
            chat = c;
            Context context = itemView.getContext();
            boolean chosen = selected.containsKey(c.id), current = c.id == currentChatId;
            AssistantUi.setVisible(mark, isSelecting());
            mark.setImageResource(chosen ? R.drawable.ic_symbol_check_circle : R.drawable.ic_symbol_radio_unchecked);
            mark.setColorFilter(chosen ? palette.primary : palette.onSurfaceVariant);
            AssistantUi.setVisible(works, does != null && !isSelecting());
            if (does != null) works.show(DockAssistant.State.WORKS, palette.primary);
            itemView.setSelected(chosen);
            // While chats are selected the filled rows are those, not the one that is open.
            itemView.setBackground((isSelecting() ? chosen : current) ? AssistantUi.fill(palette.fill(), AssistantUi.dp(context, ROW_CORNER_DP)) : null);
            titleView.setText(AssistantChatsView.highlight(displayTitle(c), data == null ? "" : data.query, palette.primary));
            CharSequence under = does != null ? does : data == null ? null : data.says.get(c.id);
            AssistantUi.setVisible(says, under != null && under.length() > 0);
            says.setText(under);
            itemView.setMinimumHeight(AssistantUi.dp(context, says.getVisibility() == VISIBLE ? TWO_LINES_DP : ONE_LINE_DP));
            AssistantUi.setVisible(day, does == null);
            day.setText(AssistantChatGroups.timeLabel(c.updatedMs, System.currentTimeMillis(), TimeZone.getDefault(), Locale.getDefault(),
                android.text.format.DateFormat.is24HourFormat(context), context.getString(R.string.assistant_group_yesterday)));
            itemView.setContentDescription(displayTitle(c) + ", " + (does != null ? context.getString(R.string.assistant_chat_works) : day.getText())
                + (says.getVisibility() == VISIBLE ? ", " + under : "") + (current ? ", " + context.getString(R.string.assistant_current_chat) : ""));
        }
    }

    @NonNull
    private String displayTitle(@NonNull AssistantChat chat) {
        return chat.title.isEmpty() ? getContext().getString(R.string.assistant_chat_title_new) : chat.title;
    }

    /** The first match of {@code query} in {@code text} in primary and semibold; case-insensitive. */
    @NonNull
    static CharSequence highlight(@NonNull String text, @NonNull String query, int color) {
        if (query.isEmpty()) return text;
        int at = text.toLowerCase(Locale.ROOT).indexOf(query.toLowerCase(Locale.ROOT));
        if (at < 0) return text;
        SpannableString s = new SpannableString(text);
        s.setSpan(new ForegroundColorSpan(color), at, at + query.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        s.setSpan(new StyleSpan(Typeface.BOLD), at, at + query.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        return s;
    }

    /** A preview line for a search result: the line holding the match, with "…" before it when cut. */
    @NonNull
    static String matchLine(@NonNull String text, @NonNull String query) {
        String plain = AssistantMarkdown.plain(text);
        int at = plain.toLowerCase(Locale.ROOT).indexOf(query.toLowerCase(Locale.ROOT));
        if (at < 0) return plain;
        int start = Math.max(0, at - 24);
        return (start > 0 ? "…" : "") + plain.substring(start);
    }
}
