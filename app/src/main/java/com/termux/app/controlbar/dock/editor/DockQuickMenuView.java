package com.termux.app.controlbar.dock.editor;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.termux.R;
import com.termux.app.chrome.surface.PhysicalSurface;
import com.termux.app.chrome.surface.PhysicalSurfaceViews;
import com.termux.app.controlbar.ControlBar;
import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.controlbar.dock.DockBlock;
import com.termux.app.controlbar.dock.edit.DockPickerCatalogue;
import com.termux.app.controlbar.dock.edit.DockPickerCatalogue.Entry;
import com.termux.app.controlbar.dock.edit.DockPickerCatalogue.Page;
import com.termux.app.launcher.home.HomeHoldMenu;
import com.termux.app.window.WindowLayer;
import com.termux.app.editmode.add.DockTable;
import com.termux.app.editmode.add.DockTableAdapter;
import com.termux.app.things.AddItem;
import com.termux.app.window.WindowLayers;

import java.util.ArrayList;
import java.util.List;

/**
 * Quick add's menu (spec "Quick add"): a small card on the physical surface in the EDITOR layer,
 * anchored where it was opened (a held empty Dock cell, or the Dock card's Add), dressed as the Home
 * hold menu is. It shows the short list; Extra keys › and Custom… turn the same card to their page
 * with a Back row at its top. Extra keys is the Add sheet's table of key caps under a search field
 * ({@link DockTable}, {@link DockTableAdapter}), wide enough for four caps across. A pick closes the
 * card and goes to the owner; a touch outside closes it with nothing picked.
 */
@SuppressLint("ViewConstructor")
final class DockQuickMenuView extends FrameLayout {

    /** The surface's width, dp, as the Home hold menu's. */
    private static final float WIDTH_DP = 240f;
    private static final float GAP_DP = 8f;
    /** Extra keys' width, dp: four caps across inside the card's own padding. */
    static final float KEYS_WIDTH_DP = DockTable.MIN_CAP_DP * 4 + 2 * PhysicalSurface.Menu.PAD_DP;
    private static final float SEARCH_RADIUS_DP = 12f;
    private static final float SEARCH_HEIGHT_DP = 44f;
    private static final float SEARCH_SP = 14f;
    /** The tallest the card grows before its rows scroll (Extra keys is long), dp. */
    private static final float MAX_HEIGHT_DP = 420f;
    /** A group header's room above it (the menu's own padding) and below it. */
    private static final float HEADER_TOP_DP = PhysicalSurface.Menu.PAD_DP;
    private static final float HEADER_BOTTOM_DP = 4f;

    /** What the card tells its owner. */
    interface Listener {
        /** {@code entry} was picked; the card has closed. */
        void onPick(@NonNull Entry entry);

        /** The card closed with nothing picked. */
        void onDismiss();

        /** The search field is about to show the system keyboard: take its hold first. */
        default void onSystemImeRequested() { }
    }

    @NonNull private final Listener mListener;
    @NonNull private final List<Entry> mEntries;
    @NonNull private final PhysicalSurface.Spec mSpec;
    @NonNull private final LinearLayout mCard;
    @NonNull private final ScrollView mScroll;
    @NonNull private final LinearLayout mRows;
    @NonNull private final EditText mSearch;
    @NonNull private final RecyclerView mTable;
    @NonNull private final TextView mEmpty;
    @NonNull private final DockTableAdapter mCaps;
    /** Every entry of every page as the table's items: the one search rule looks through them. */
    @NonNull private final List<AddItem> mItems = new ArrayList<>();
    @NonNull private final int[] mInsets;
    private final float mDensity;
    @NonNull private Page mPage = Page.TOP;
    private float mRawX;
    private float mRawY;
    private boolean mPicked;

    DockQuickMenuView(@NonNull Context context, @NonNull List<Entry> entries, float cornerPx,
                      @NonNull Listener listener) {
        super(context);
        mListener = listener;
        mEntries = entries;
        mDensity = context.getResources().getDisplayMetrics().density;
        mSpec = PhysicalSurfaceViews.spec(context, PhysicalSurface.Level.RAISED);
        mCard = new LinearLayout(context);
        mCard.setOrientation(LinearLayout.VERTICAL);
        mCard.setClickable(true);
        mInsets = PhysicalSurfaceViews.dress(mCard, mSpec, cornerPx, px(PhysicalSurface.Menu.PAD_DP));
        mScroll = new ScrollView(context);
        mScroll.setVerticalScrollBarEnabled(false);
        mRows = new LinearLayout(context);
        mRows.setOrientation(LinearLayout.VERTICAL);
        mScroll.addView(mRows, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        mCard.addView(mScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        mSearch = new EditText(context);
        mSearch.setSingleLine(true);
        mSearch.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        mSearch.setHint(R.string.add_search_dock);
        mSearch.setContentDescription(context.getString(R.string.add_search_dock));
        mSearch.setTextColor(mSpec.ink);
        mSearch.setHintTextColor((mSpec.ink & 0x00FFFFFF) | (0x99 << 24));
        mSearch.setTextSize(TypedValue.COMPLEX_UNIT_SP, SEARCH_SP);
        GradientDrawable field = new GradientDrawable();
        field.setColor((mSpec.ink & 0x00FFFFFF) | (0x1F << 24));
        field.setCornerRadius(px(SEARCH_RADIUS_DP));
        mSearch.setBackground(field);
        mSearch.setPaddingRelative(px(PhysicalSurface.Menu.ROW_START_DP), 0, px(PhysicalSurface.Menu.ROW_START_DP), 0);
        // Every path that shows the system keyboard asks the host first.
        mSearch.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) mListener.onSystemImeRequested();
            return false;
        });
        mSearch.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH) return false;
            hideIme();
            return true;
        });
        mSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) {
                fillTable();
            }
        });
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, px(SEARCH_HEIGHT_DP));
        searchParams.topMargin = px(HEADER_BOTTOM_DP);
        searchParams.bottomMargin = px(HEADER_BOTTOM_DP);
        mCard.addView(mSearch, searchParams);
        for (Entry entry : entries) {
            mItems.add(new AddItem(AddItem.KIND_DOCK, entry.id, DockEditorCards.entryName(context, entry), entry,
                entry.group.name()));
        }
        mCaps = new DockTableAdapter(new com.termux.app.editmode.add.AddEntryAdapter.Listener() {
            @Override public void onPick(@NonNull AddItem item) {
                if (item.payload instanceof Entry) choose((Entry) item.payload);
            }

            @Override public void onHold(@NonNull AddItem item, float rawX, float rawY) { }
        }, item -> item.payload instanceof Entry ? glyphOf(getContext(), (Entry) item.payload) : null, mSpec.ink);
        mTable = new RecyclerView(context);
        DockTableAdapter.Grid grid = new DockTableAdapter.Grid(context);
        grid.setSpanSizeLookup(mCaps.spans(grid));
        mTable.setLayoutManager(grid);
        mTable.setAdapter(mCaps);
        mTable.setItemAnimator(null);
        mTable.setOverScrollMode(OVER_SCROLL_NEVER);
        mTable.setVerticalScrollBarEnabled(false);
        mCard.addView(mTable, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        mEmpty = new TextView(context);
        mEmpty.setText(R.string.add_dock_no_matches);
        mEmpty.setTextColor(mSpec.ink);
        mEmpty.setAlpha(0.7f);
        mEmpty.setTextSize(TypedValue.COMPLEX_UNIT_SP, SEARCH_SP);
        mEmpty.setPaddingRelative(px(PhysicalSurface.Menu.ROW_START_DP), px(HEADER_TOP_DP), 0, px(HEADER_TOP_DP));
        mCard.addView(mEmpty, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        addView(mCard, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START));
        setContentDescription(context.getString(R.string.dock_quick_description));
        // A touch outside the card closes it and goes no further.
        setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) dismiss();
            return true;
        });
        setOnClickListener(v -> dismiss());
        fill();
    }

    /** Builds the rows of the page shown now. */
    private void fill() {
        Context context = getContext();
        mRows.removeAllViews();
        boolean keys = mPage == Page.KEYS;
        mSearch.setVisibility(keys ? VISIBLE : GONE);
        if (!keys) {
            mTable.setVisibility(GONE);
            mEmpty.setVisibility(GONE);
        }
        boolean first = true;
        if (mPage != Page.TOP) {
            TextView back = PhysicalSurfaceViews.menuRow(context, mSpec,
                context.getString(R.string.dock_quick_back), glyph(context, R.drawable.ic_rl_chevron_left));
            back.setOnClickListener(v -> turnTo(Page.TOP));
            mRows.addView(back, PhysicalSurfaceViews.menuRowParams(context, true));
            mRows.addView(PhysicalSurfaceViews.divider(context, mSpec));
            first = true;
        }
        if (keys) {
            if (mSearch.getText().length() > 0) mSearch.setText("");
            fillTable();
            return;
        }
        for (Entry entry : DockPickerCatalogue.onPage(mEntries, mPage)) {
            TextView row = PhysicalSurfaceViews.menuRow(context, mSpec, DockEditorCards.entryName(context, entry),
                glyphOf(context, entry));
            row.setOnClickListener(v -> choose(entry));
            mRows.addView(row, PhysicalSurfaceViews.menuRowParams(context, first));
            first = false;
        }
    }

    /** The table's caps for the search now: the page's own, or every page's matches. */
    private void fillTable() {
        if (mPage != Page.KEYS) return;
        List<DockTable.Cell> cells = DockTable.pageCells(mItems, mSearch.getText().toString(), DockTable.PAGE_KEYS);
        mCaps.submit(cells);
        boolean none = cells.isEmpty();
        int table = none ? GONE : VISIBLE;
        int empty = none ? VISIBLE : GONE;
        if (mTable.getVisibility() != table) mTable.setVisibility(table);
        if (mEmpty.getVisibility() != empty) mEmpty.setVisibility(empty);
        if (isOpen()) place();
    }

    private void hideIme() {
        mSearch.clearFocus();
        InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(mSearch.getWindowToken(), 0);
    }

    private void choose(@NonNull Entry entry) {
        Page opens = entry.opens();
        if (opens != null) {
            turnTo(opens);
            return;
        }
        mPicked = true;
        close();
        mListener.onPick(entry);
    }

    /** Turns the card to {@code page}, keeping it where it was opened. */
    private void turnTo(@NonNull Page page) {
        if (page == mPage) return;
        if (page != Page.KEYS) hideIme();
        mPage = page;
        fill();
        mScroll.scrollTo(0, 0);
        if (isOpen()) place();
    }

    /** A quick add entry's glyph in the surface's ink; null for a key, which reads by its words. */
    @Nullable
    static Drawable glyphOf(@NonNull Context context, @NonNull Entry entry) {
        switch (entry.id) {
            case DockPickerCatalogue.PAGE_KEYS: return glyph(context, R.drawable.ic_ms_keyboard);
            case DockPickerCatalogue.PAGE_CUSTOM: return glyph(context, R.drawable.ic_rl_edit);
            case DockPickerCatalogue.FORM_MACRO: return glyph(context, R.drawable.ic_ms_keyboard_command_key);
            case DockPickerCatalogue.FORM_TEXT: return glyph(context, R.drawable.ic_ms_text_fields);
            case DockPickerCatalogue.FORM_APP: return glyph(context, R.drawable.ic_ms_apps);
            default: break;
        }
        if (entry.block == DockBlock.PINNED_APPS) return glyph(context, R.drawable.ic_rl_apps);
        if (entry.block != null) return glyph(context, R.drawable.ic_rl_home);
        if (entry.button != null && entry.button.tap().kind() == DockAct.Kind.ACTION) {
            Drawable tool = ControlBar.toolGlyph(context, entry.button.tap());
            return tool == null ? null : tool.mutate();
        }
        return null;
    }

    @Nullable
    private static Drawable glyph(@NonNull Context context, @DrawableRes int id) {
        Drawable drawable = ContextCompat.getDrawable(context, id);
        return drawable == null ? null : drawable.mutate();
    }

    /**
     * Opens the card in the EDITOR layer of {@code root}'s window, in front of the Dock editor's overlay and cards, its corner at ({@code rawX},
     * {@code rawY}), screen pixels. False when there is no editor layer.
     */
    boolean show(@NonNull View root, float rawX, float rawY) {
        ViewGroup host = editorHost(root);
        if (host == null || host.getWidth() <= 0 || host.getHeight() <= 0) return false;
        mRawX = rawX;
        mRawY = rawY;
        if (getParent() == null) {
            host.addView(this, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        }
        place();
        return true;
    }

    @Nullable
    private ViewGroup editorHost(@NonNull View root) {
        if (getParent() instanceof ViewGroup) return (ViewGroup) getParent();
        return WindowLayers.host(id -> root.getRootView().findViewById(id), WindowLayer.EDITOR);
    }

    /** Places the card at the press, inside its host, as tall as its rows up to the cap. */
    private void place() {
        ViewGroup host = getParent() instanceof ViewGroup ? (ViewGroup) getParent() : null;
        if (host == null) return;
        int[] at = new int[2];
        host.getLocationOnScreen(at);
        int gap = px(GAP_DP);
        int wanted = px(mPage == Page.KEYS ? Math.max(WIDTH_DP, KEYS_WIDTH_DP) : WIDTH_DP);
        int width = Math.min(wanted, Math.max(0, host.getWidth() - 2 * gap));
        int cardWidth = width + mInsets[0] + mInsets[2];
        int tallest = Math.max(0, Math.min(px(MAX_HEIGHT_DP), host.getHeight() - 2 * gap));
        mCard.measure(MeasureSpec.makeMeasureSpec(cardWidth, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        int height = Math.min(tallest, Math.max(0, mCard.getMeasuredHeight() - mInsets[1] - mInsets[3]));
        int[] corner = HomeHoldMenu.place(mRawX - at[0], mRawY - at[1], width, height,
            host.getWidth(), host.getHeight(), gap);
        LayoutParams params = (LayoutParams) mCard.getLayoutParams();
        int cardHeight = height + mInsets[1] + mInsets[3];
        int left = corner[0] - mInsets[0];
        int top = corner[1] - mInsets[1];
        if (params.width == cardWidth && params.height == cardHeight && params.leftMargin == left
            && params.topMargin == top) {
            return;
        }
        params.width = cardWidth;
        params.height = cardHeight;
        params.leftMargin = left;
        params.topMargin = top;
        mCard.setLayoutParams(params);
    }

    /** The keyboard shows or goes: the card stays inside what is left of the host, above it. */
    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (isOpen() && oldh > 0) post(this::place);
    }

    boolean isOpen() {
        return getParent() != null;
    }

    /** Takes the card away with nothing picked; false when it was not up. */
    boolean dismiss() {
        if (!close()) return false;
        if (!mPicked) mListener.onDismiss();
        return true;
    }

    private boolean close() {
        ViewGroup parent = getParent() instanceof ViewGroup ? (ViewGroup) getParent() : null;
        if (parent == null) return false;
        hideIme();
        parent.removeView(this);
        return true;
    }

    private int px(float dp) {
        return Math.round(dp * mDensity);
    }

    /** The rows' words on the page shown now, top to bottom (Back and headers included), for tests. */
    @VisibleForTesting
    @NonNull
    List<CharSequence> rowWords() {
        List<CharSequence> out = new ArrayList<>();
        for (int i = 0; i < mRows.getChildCount(); i++) {
            View child = mRows.getChildAt(i);
            if (child instanceof TextView) out.add(((TextView) child).getText());
        }
        return out;
    }

    /** Taps the row reading {@code words}, for tests; false when none does. */
    @VisibleForTesting
    boolean tapRow(@NonNull CharSequence words) {
        for (int i = 0; i < mRows.getChildCount(); i++) {
            View child = mRows.getChildAt(i);
            if (child instanceof TextView && words.toString().contentEquals(((TextView) child).getText())
                && child.isClickable()) {
                return child.performClick();
            }
        }
        return false;
    }

    /** The search field, for tests. */
    @VisibleForTesting
    @NonNull
    EditText searchField() {
        return mSearch;
    }

    /** The table of caps, for tests. */
    @VisibleForTesting
    @NonNull
    RecyclerView table() {
        return mTable;
    }

    /** The one plain line a search with no match shows, for tests. */
    @VisibleForTesting
    @NonNull
    TextView emptyLine() {
        return mEmpty;
    }

    @VisibleForTesting
    @NonNull
    Page page() {
        return mPage;
    }
}
