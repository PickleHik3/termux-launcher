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

import com.google.android.material.button.MaterialButton;
import com.termux.R;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * The Chats list (sheet 05): back, title, New chat, a search field, and the newest chats in day groups. A row
 * at its end leads to the older ones on the History page, which is this list again with a trash can for New
 * chat. A long press selects chats to delete together. It is a second child of the page's pane and slides
 * over the chat, so it keeps the pane's glass.
 */
final class AssistantChatsView extends FrameLayout {

    interface Listener {
        void onBack();

        void onNewChat();

        void onOpen(long chatId);

        /** Asks whether to delete {@code chatIds}, never none; {@code title} is the first one's. */
        void onDelete(@NonNull List<Long> chatIds, @NonNull String title);

        void onHistory();

        void onQuery(@NonNull String query);

        /** What the rows that wait for the user do. */
        @NonNull AssistantInboxRow.Actions inbox();
    }

    /** What the list shows; built off the main thread. */
    static final class Data {
        @NonNull final List<AssistantChatGroups.Item> items;
        @NonNull final Map<Long, CharSequence> previews;
        /** What a chat does now, in a word; none for a chat at rest. */
        @NonNull final Map<Long, String> states;
        final boolean anyChats;
        @NonNull final String query;
        /** The History page, not the list of the newest. */
        final boolean history;

        Data(@NonNull List<AssistantChatGroups.Item> items, @NonNull Map<Long, CharSequence> previews,
             @NonNull Map<Long, String> states, boolean anyChats, @NonNull String query, boolean history) {
            this.history = history;
            this.items = items;
            this.previews = previews;
            this.states = states;
            this.anyChats = anyChats;
            this.query = query;
        }
    }

    private static final long SEARCH_DEBOUNCE_MS = 150L;
    /** The row's inset, the mark before a chat that can be selected and the room after it, dp. */
    private static final int ROW_PAD_DP = 16, ROW_CORNER_DP = 16, MARK_DP = 22, AFTER_MARK_DP = 14;
    private static final long MARKS_MS = 160L;
    /** The History page comes in from this far aside, dp. */
    private static final int PAGE_SHIFT_DP = 32;
    private static final Object MARKS = new Object();

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ImageButton back;
    private final TextView title;
    private final ImageButton newChat;
    /** Deletes the selected chats, or on the History page all it lists. */
    private final ImageButton trash;
    private final LinearLayout searchBox;
    private final EditText search;
    private final ImageButton clear;
    private final FrameLayout body;
    private final RecyclerView list;
    private final LinearLayout empty;
    private final TextView emptyTitle;
    private final TextView emptyBody;
    private final MaterialButton emptyNew;
    private final ListAdapter adapter = new ListAdapter();
    private AssistantUi.Palette palette;
    @Nullable private Listener listener;
    @Nullable private Data data;
    private long currentChatId = -1;
    /** The selected chats and their titles; a search may leave some of them out of sight. Empty while none are being selected. */
    private final Map<Long, String> selected = new LinkedHashMap<>();
    /** Where the list stood when the History page took its place. */
    @Nullable private Parcelable leftAt;
    private boolean suppressQuery;
    private final Runnable queryRunnable = new Runnable() {
        @Override public void run() {
            if (listener != null) listener.onQuery(search.getText().toString().trim());
        }
    };

    AssistantChatsView(@NonNull Context context, @NonNull AssistantUi.Palette palette) {
        super(context);
        this.palette = palette;
        setClickable(true);
        // Focus with nowhere to go, as when a card over the list closes, stays with the list: in the search it would
        // bring the keyboard up.
        setFocusableInTouchMode(true);
        setDescendantFocusability(FOCUS_BEFORE_DESCENDANTS);
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) setDefaultFocusHighlightEnabled(false);
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        addView(column, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        int size = AssistantUi.dp(context, 48);
        LinearLayout bar = new LinearLayout(context);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        int barPad = AssistantUi.dp(context, 4);
        bar.setPadding(barPad, barPad, barPad, barPad);
        back = AssistantUi.iconButton(context, R.drawable.ic_assistant_back, R.string.assistant_back, 0, 24f);
        bar.addView(back, new LinearLayout.LayoutParams(size, size));
        title = AssistantUi.text(context);
        title.setText(R.string.assistant_chats_title);
        title.setSingleLine(true);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tp.setMarginStart(AssistantUi.dp(context, 4));
        bar.addView(title, tp);
        newChat = AssistantUi.iconButton(context, R.drawable.ic_assistant_add, R.string.assistant_new_chat, 0, 24f);
        bar.addView(newChat, new LinearLayout.LayoutParams(size, size));
        trash = AssistantUi.iconButton(context, R.drawable.ic_symbol_delete, R.string.assistant_delete, 0, 24f);
        trash.setVisibility(GONE);
        bar.addView(trash, new LinearLayout.LayoutParams(size, size));
        column.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            AssistantUi.dp(context, 56)));

        searchBox = new LinearLayout(context);
        searchBox.setOrientation(LinearLayout.HORIZONTAL);
        searchBox.setGravity(Gravity.CENTER_VERTICAL);
        searchBox.setPaddingRelative(AssistantUi.dp(context, 16), 0, AssistantUi.dp(context, 4), 0);
        ImageView searchIcon = new ImageView(context);
        searchIcon.setImageResource(R.drawable.ic_assistant_search);
        searchIcon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        searchBox.addView(searchIcon, new LinearLayout.LayoutParams(AssistantUi.dp(context, 24), AssistantUi.dp(context, 24)));
        search = new EditText(context);
        search.setBackground(null);
        search.setHint(R.string.assistant_search_hint);
        search.setSingleLine(true);
        search.setShowSoftInputOnFocus(false);
        search.setInputType(InputType.TYPE_CLASS_TEXT);
        search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        search.setPaddingRelative(AssistantUi.dp(context, 12), 0, 0, 0);
        searchBox.addView(search, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        clear = AssistantUi.iconButton(context, R.drawable.ic_assistant_close, R.string.assistant_search_clear, 0, 20f);
        clear.setVisibility(GONE);
        searchBox.addView(clear, new LinearLayout.LayoutParams(size, size));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, size);
        int inset = AssistantUi.dp(context, 12);
        sp.setMargins(inset, AssistantUi.dp(context, 8), inset, 0);
        column.addView(searchBox, sp);

        body = new FrameLayout(context);
        list = new RecyclerView(context);
        list.setLayoutManager(new LinearLayoutManager(context));
        list.setAdapter(adapter);
        list.setItemAnimator(null);
        list.setClipToPadding(false);
        list.setPadding(0, 0, 0, AssistantUi.dp(context, 8));
        new ItemTouchHelper(new Aside()).attachToRecyclerView(list);
        body.addView(list, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        empty = new LinearLayout(context);
        empty.setOrientation(LinearLayout.VERTICAL);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(AssistantUi.dp(context, 32), 0, AssistantUi.dp(context, 32), 0);
        emptyTitle = AssistantUi.text(context);
        emptyTitle.setGravity(Gravity.CENTER);
        emptyBody = AssistantUi.text(context);
        emptyBody.setGravity(Gravity.CENTER);
        empty.addView(emptyTitle);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.topMargin = AssistantUi.dp(context, 8);
        empty.addView(emptyBody, bp);
        emptyNew = new MaterialButton(context);
        emptyNew.setText(R.string.assistant_new_chat);
        emptyNew.setMinHeight(AssistantUi.dp(context, 40));
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        np.topMargin = AssistantUi.dp(context, 16);
        empty.addView(emptyNew, np);
        empty.setVisibility(GONE);
        body.addView(empty, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        column.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        back.setOnClickListener(v -> {
            if (listener != null) listener.onBack();
        });
        newChat.setOnClickListener(v -> {
            if (listener != null) listener.onNewChat();
        });
        emptyNew.setOnClickListener(v -> {
            if (listener != null) listener.onNewChat();
        });
        trash.setOnClickListener(v -> {
            Map<Long, String> chats = isSelecting() ? selected : listed();
            if (listener != null && !chats.isEmpty()) listener.onDelete(new ArrayList<>(chats.keySet()), chats.values().iterator().next());
        });
        clear.setOnClickListener(v -> search.setText(""));
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) {
                clear.setVisibility(s.length() > 0 ? VISIBLE : GONE);
                if (suppressQuery) return;
                main.removeCallbacks(queryRunnable);
                main.postDelayed(queryRunnable, SEARCH_DEBOUNCE_MS);
            }
        });
        search.setOnFocusChangeListener((v, focused) -> {
            if (listener instanceof ImeListener) ((ImeListener) listener).onSearchFocused(focused);
        });
        applyPalette(palette);
    }

    /** A listener that also hears of the search field taking focus, for the keyboard gate. */
    interface ImeListener extends Listener {
        void onSearchFocused(boolean focused);
    }

    /** The search field. It is typed into with the launcher's keyboard, never the phone's. */
    @NonNull EditText search() { return search; }

    /** Whether the search field is the one holding focus on screen. */
    boolean isSearchTyping() {
        return search.hasFocus() && isShown();
    }

    void setListener(@Nullable Listener listener) {
        this.listener = listener;
    }

    void applyPalette(@NonNull AssistantUi.Palette p) {
        palette = p;
        AssistantUi.tint(back, p.onSurface);
        AssistantUi.tint(newChat, p.onSurface);
        AssistantUi.tint(trash, p.onSurface);
        AssistantUi.tint(clear, p.onSurfaceVariant);
        AssistantUi.type(title, 22f, 28f, false, p.onSurface);
        AssistantUi.body(search, p.onSurface);
        search.setHintTextColor(p.onSurfaceVariant);
        searchBox.setBackground(AssistantUi.fill(p.surfaceHigh, AssistantUi.dp(this, 24)));
        ((ImageView) searchBox.getChildAt(0)).setColorFilter(p.onSurfaceVariant);
        emptyNew.setBackgroundTintList(android.content.res.ColorStateList.valueOf(p.secondaryContainer));
        emptyNew.setTextColor(p.onSecondaryContainer);
        adapter.notifyDataSetChanged();
        if (data != null) bind(data, currentChatId);
    }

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

    /** The list is about to open: on the newest chats, whatever it was left with. */
    void startOver() {
        resetSearch();
        selected.clear();
        leftAt = null;
        if (data != null && data.history) {
            data = null;
            adapter.items = Collections.emptyList();
            adapter.notifyDataSetChanged();
        }
        dressBar();
    }

    boolean isSelecting() {
        return !selected.isEmpty();
    }

    void stopSelecting() {
        if (selected.isEmpty()) return;
        selected.clear();
        marksChanged(true);
    }

    /** A chat is selected, or no longer; with the last one let go the selecting ends. */
    private void toggle(@NonNull AssistantChat chat) {
        boolean before = isSelecting();
        if (selected.remove(chat.id) == null) selected.put(chat.id, displayTitle(chat));
        marksChanged(before != isSelecting());
    }

    /** The rows show what is selected; {@code slide}: the marks come in or go. */
    private void marksChanged(boolean slide) {
        dressBar();
        adapter.notifyItemRangeChanged(0, adapter.getItemCount(), MARKS);
        for (int i = 0; slide && i < list.getChildCount(); i++) {
            RecyclerView.ViewHolder holder = list.getChildViewHolder(list.getChildAt(i));
            if (holder instanceof RowHolder) ((RowHolder) holder).slideMarks();
        }
    }

    private void dressBar() {
        Context context = getContext();
        boolean selecting = isSelecting(), history = data != null && data.history;
        title.setText(selecting ? context.getResources().getQuantityString(R.plurals.assistant_chats_selected, selected.size(), selected.size())
            : context.getString(history ? R.string.assistant_history : R.string.assistant_chats_title));
        back.setImageResource(selecting ? R.drawable.ic_assistant_close : R.drawable.ic_assistant_back);
        back.setContentDescription(context.getString(selecting ? R.string.assistant_select_stop : R.string.assistant_back));
        AssistantUi.setVisible(newChat, !selecting && !history);
        // While the older chats are searched it would be unclear whether it clears them all or what was found.
        AssistantUi.setVisible(trash, selecting || history && data.query.isEmpty() && !data.items.isEmpty());
        trash.setContentDescription(context.getString(selecting ? R.string.assistant_delete : R.string.assistant_history_clear));
    }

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
        dressBar();
        adapter.notifyDataSetChanged();
        if (turned) turnTo(rows, next.history);
        else if (toHistory) rows.scrollToPosition(next.items.size() - 1);
        boolean hasRows = !next.items.isEmpty();
        boolean searching = !next.query.isEmpty();
        AssistantUi.setVisible(searchBox, next.anyChats);
        AssistantUi.setVisible(list, hasRows);
        AssistantUi.setVisible(empty, !hasRows);
        if (!hasRows) {
            Context context = getContext();
            AssistantUi.label(emptyTitle, palette.onSurface);
            AssistantUi.bodySmall(emptyBody, palette.onSurfaceVariant);
            if (searching) {
                String q = next.query.length() > 24 ? next.query.substring(0, 24) + "…" : next.query;
                emptyTitle.setText(context.getString(R.string.assistant_no_results_title, q));
                emptyBody.setText(R.string.assistant_no_results_body);
            } else {
                emptyTitle.setText(R.string.assistant_no_chats_title);
                emptyBody.setText(R.string.assistant_no_chats_body);
            }
            AssistantUi.setVisible(emptyNew, !searching);
        }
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
        body.setTranslationX(history ? shift : -shift);
        body.animate().alpha(1f).translationX(0f).setDuration(AssistantPageController.CHATS_SLIDE_MS)
            .setInterpolator(new DecelerateInterpolator()).start();
    }

    // ---------------------------------------------------------------------------- adapter

    private final class ListAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        List<AssistantChatGroups.Item> items = Collections.emptyList();

        @Override public int getItemCount() {
            return items.size();
        }

        @Override public int getItemViewType(int position) {
            AssistantChatGroups.Item item = items.get(position);
            return item.header != null ? 0 : item.chat != null ? 1 : item.waits != null ? 3 : 2;
        }

        @NonNull @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Context context = parent.getContext();
            if (viewType == 0) {
                TextView header = AssistantUi.text(context);
                header.setGravity(Gravity.CENTER_VERTICAL);
                RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    AssistantUi.dp(context, 40));
                lp.setMargins(AssistantUi.dp(context, 20), AssistantUi.dp(context, 8), AssistantUi.dp(context, 20), 0);
                header.setLayoutParams(lp);
                return new RecyclerView.ViewHolder(header) { };
            }
            return viewType == 1 ? new RowHolder(context) : viewType == 3 ? new InboxHolder(context) : new HistoryHolder(context);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            AssistantChatGroups.Item item = items.get(position);
            if (item.header != null) {
                TextView header = (TextView) holder.itemView;
                AssistantUi.labelSmall(header, palette.primary);
                header.setText(item.header.label);
            } else if (item.chat != null && holder instanceof RowHolder) {
                ((RowHolder) holder).bind(item.chat);
            } else if (item.waits != null && holder instanceof InboxHolder) {
                ((InboxHolder) holder).bind(item.waits);
            } else if (holder instanceof HistoryHolder) {
                ((HistoryHolder) holder).bind(item.older);
            }
        }
    }

    /** One that waits for the user. */
    private final class InboxHolder extends RecyclerView.ViewHolder {
        InboxHolder(@NonNull Context context) {
            super(new AssistantInboxRow(context, java.util.Objects.requireNonNull(listener).inbox()));
            itemView.setLayoutParams(rowParams(context));
        }

        void bind(@NonNull AssistantInboxRow.Shown shown) {
            ((AssistantInboxRow) itemView).bind(shown, AssistantChatGroups.timeLabel(shown.row.sinceMs, System.currentTimeMillis(),
                TimeZone.getDefault(), Locale.getDefault(), android.text.format.DateFormat.is24HourFormat(getContext())), palette);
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
            if (row != null && listener != null) listener.inbox().remove(row);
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
        private final ImageView icon;
        private final TextView name;
        private final TextView count;
        private final ImageView chevron;

        HistoryHolder(@NonNull Context context) {
            super(new LinearLayout(context));
            LinearLayout row = (LinearLayout) itemView;
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(AssistantUi.dp(context, ROW_PAD_DP), 0, AssistantUi.dp(context, ROW_PAD_DP), 0);
            row.setMinimumHeight(AssistantUi.dp(context, 56));
            row.setLayoutParams(rowParams(context));
            row.setBackground(AssistantUi.lineRipple(context, ROW_CORNER_DP));
            icon = new ImageView(context);
            icon.setImageResource(R.drawable.ic_assistant_chats);
            row.addView(icon, markParams(context));
            name = AssistantUi.text(context);
            name.setText(R.string.assistant_history);
            name.setSingleLine(true);
            row.addView(name, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            count = AssistantUi.text(context);
            count.setSingleLine(true);
            count.setEllipsize(TextUtils.TruncateAt.END);
            count.setGravity(Gravity.END);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            cp.setMarginStart(AssistantUi.dp(context, 12));
            row.addView(count, cp);
            chevron = new ImageView(context);
            chevron.setImageResource(R.drawable.ic_assistant_chevron);
            chevron.setRotation(-90f);
            LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(AssistantUi.dp(context, 18), AssistantUi.dp(context, 18));
            vp.setMarginStart(AssistantUi.dp(context, 4));
            row.addView(chevron, vp);
            row.setOnClickListener(v -> {
                if (listener != null) listener.onHistory();
            });
        }

        void bind(int older) {
            AssistantUi.label(name, palette.onSurface);
            AssistantUi.meta(count, palette.onSurfaceVariant);
            count.setText(getResources().getQuantityString(R.plurals.assistant_history_older, older, older));
            icon.setColorFilter(palette.onSurfaceVariant);
            chevron.setColorFilter(palette.onSurfaceVariant);
            // It leads away from what is being selected.
            itemView.setEnabled(!isSelecting());
            itemView.setAlpha(isSelecting() ? 0.38f : 1f);
        }
    }

    @NonNull
    private static RecyclerView.LayoutParams rowParams(@NonNull Context context) {
        RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT);
        int side = AssistantUi.dp(context, 4);
        lp.setMargins(side, 0, side, 0);
        return lp;
    }

    /** What stands before a row's words: a chat's mark, the History row's clock. */
    @NonNull
    private static LinearLayout.LayoutParams markParams(@NonNull Context context) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(AssistantUi.dp(context, MARK_DP), AssistantUi.dp(context, MARK_DP));
        lp.setMarginEnd(AssistantUi.dp(context, AFTER_MARK_DP));
        return lp;
    }

    private final class RowHolder extends RecyclerView.ViewHolder {
        /** Whether the chat is selected; there only while chats are being selected. */
        private final ImageView mark;
        private final TextView titleView;
        private final TextView time;
        private final TextView preview;
        private AssistantChat chat;

        RowHolder(@NonNull Context context) {
            super(new LinearLayout(context));
            LinearLayout row = (LinearLayout) itemView;
            row.setGravity(Gravity.CENTER_VERTICAL);
            int h = AssistantUi.dp(context, ROW_PAD_DP);
            int v = AssistantUi.dp(context, 12);
            row.setPadding(h, v, h, v);
            row.setMinimumHeight(AssistantUi.dp(context, 72));
            row.setLayoutParams(rowParams(context));
            mark = new ImageView(context);
            row.addView(mark, markParams(context));
            LinearLayout words = new LinearLayout(context);
            words.setOrientation(LinearLayout.VERTICAL);
            // Sliding, the words pass over the mark's place, outside of what holds them.
            words.setClipChildren(false);
            row.setClipChildren(false);
            row.setForeground(AssistantUi.lineRipple(context, ROW_CORNER_DP));
            row.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            LinearLayout top = new LinearLayout(context);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);
            titleView = AssistantUi.text(context);
            titleView.setSingleLine(true);
            titleView.setEllipsize(TextUtils.TruncateAt.END);
            top.addView(titleView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            time = AssistantUi.text(context);
            time.setSingleLine(true);
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
            tp.setMarginStart(AssistantUi.dp(context, 12));
            top.addView(time, tp);
            words.addView(top);
            preview = AssistantUi.text(context);
            preview.setSingleLine(true);
            preview.setEllipsize(TextUtils.TruncateAt.END);
            words.addView(preview, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
            row.setOnClickListener(v1 -> {
                if (chat == null) return;
                if (isSelecting()) toggle(chat);
                else if (listener != null) listener.onOpen(chat.id);
            });
            row.setOnLongClickListener(v1 -> {
                if (chat == null) return false;
                toggle(chat);
                return true;
            });
            ViewCompat.replaceAccessibilityAction(row, AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_LONG_CLICK,
                context.getString(R.string.assistant_select), null);
        }

        /**
         * The words make room for the mark as it appears, or go back over its place. The time stays where it is;
         * on the way back a long title starts over it, so it shows as the title leaves.
         */
        void slideMarks() {
            int way = AssistantUi.dp(itemView, MARK_DP + AFTER_MARK_DP) * (itemView.getLayoutDirection() == LAYOUT_DIRECTION_RTL ? -1 : 1);
            for (View moved : new View[] {titleView, preview}) {
                moved.setTranslationX(isSelecting() ? -way : way);
                moved.animate().translationX(0f).setDuration(MARKS_MS).setInterpolator(new DecelerateInterpolator()).start();
            }
            View shown = isSelecting() ? mark : time;
            shown.setAlpha(0f);
            shown.animate().alpha(1f).setDuration(MARKS_MS).start();
        }

        void bind(@NonNull AssistantChat c) {
            chat = c;
            Data d = data;
            boolean chosen = selected.containsKey(c.id);
            // While chats are selected the filled rows are those, not the one that is open.
            boolean current = isSelecting() ? chosen : c.id == currentChatId;
            Context context = itemView.getContext();
            AssistantUi.setVisible(mark, isSelecting());
            mark.setImageResource(chosen ? R.drawable.ic_symbol_check_circle : R.drawable.ic_symbol_radio_unchecked);
            mark.setColorFilter(chosen ? palette.primary : palette.onSurfaceVariant);
            itemView.setSelected(chosen);
            itemView.setBackground(current ? AssistantUi.fill(palette.secondaryContainer, AssistantUi.dp(context, ROW_CORNER_DP)) : null);
            int inkVariant = current ? palette.onSecondaryContainer : palette.onSurfaceVariant;
            AssistantUi.label(titleView, palette.onSurface);
            AssistantUi.meta(time, inkVariant);
            AssistantUi.bodySmall(preview, inkVariant);
            String query = d == null ? "" : d.query;
            titleView.setText(highlight(displayTitle(c), query));
            time.setText(AssistantChatGroups.timeLabel(c.updatedMs, System.currentTimeMillis(), TimeZone.getDefault(),
                Locale.getDefault(), android.text.format.DateFormat.is24HourFormat(context)));
            CharSequence text = d == null ? null : d.previews.get(c.id);
            String state = d == null ? null : d.states.get(c.id);
            if (state != null) {
                SpannableString said = new SpannableString(state);
                if (!current) said.setSpan(new ForegroundColorSpan(palette.primary), 0, state.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                said.setSpan(new StyleSpan(Typeface.BOLD), 0, state.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                text = text == null || text.length() == 0 ? said : TextUtils.concat(said, "  ·  ", text);
            }
            preview.setText(text == null ? "" : text);
            String description = displayTitle(c) + ", " + time.getText() + (text == null ? "" : ", " + text);
            itemView.setContentDescription(c.id == currentChatId
                ? description + ", " + context.getString(R.string.assistant_current_chat) : description);
        }

        @NonNull
        private CharSequence highlight(@NonNull String text, @NonNull String query) {
            return AssistantChatsView.highlight(text, query, palette.primary);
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
