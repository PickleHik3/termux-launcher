package com.termux.app.launcher.drawer;

import android.graphics.Color;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.termux.app.launcher.AppShelf;
import com.termux.app.launcher.icon.AsyncIconBinder;
import com.termux.app.launcher.model.LauncherAppEntry;

import java.util.ArrayList;
import java.util.List;

/**
 * The drawer grid's cells: an icon over a single-line label, bound to one {@link LauncherAppEntry}.
 *
 * <p>Every visual and behavioural decision is delegated to the dock rather than reproduced here.
 * The artwork comes from {@link AppShelf#bindRenderedIcon} — the same rendered, byte-budgeted
 * cache the dock draws from, so a drawer cell and a dock icon of the same pixel size are literally
 * one drawable, rendered on the worker and faded in when it is not held yet — the label colour
 * from {@link AppShelf#drawerTextColor()}, the tap from
 * {@link AppShelf#launchEntryFromDrawer} and the long press from
 * {@link AppShelf#bindDrawerAppContextLongPress}. A cell that owned any of those would be
 * the second copy that drifts: the dock's launch ladder alone carries the clone-profile branch, the
 * activity fallbacks, the launch transition and the usage recording.
 *
 * <p>Cells are built in code, like every other launcher surface in this app
 * ({@code AppShelf#createEntryButton}, {@code #createPopupEntryButton}) — inflating an XML
 * cell per row would put a parser on the scroll path for a two-view layout.
 *
 * <p>The dock reference is nullable so the grid can be measured and driven without one; a cell then
 * renders as its label alone, which is what the Robolectric harness sees.
 */
public final class AppDrawerAppsAdapter extends RecyclerView.Adapter<AppDrawerAppsAdapter.Cell> {

    /** Label size, in sp. Small enough that two words of an app name still fit a 84dp cell. */
    public static final float LABEL_TEXT_SP = 11f;

    /** Where a search-result row's category line comes from; null hides the line. */
    public interface CategoryLabelLookup {
        @Nullable CharSequence categoryLabelFor(@NonNull LauncherAppEntry entry);
    }

    private static final char[] NO_LETTERS = new char[0];
    static final int VIEW_TYPE_APP = 0;
    private static final int VIEW_TYPE_FOLDER = 1;
    private static final int VIEW_TYPE_SEARCH_ROW = 2;

    @Nullable private AppShelf mShelf;
    @NonNull private List<LauncherAppEntry> mEntries = new ArrayList<>();
    @NonNull private List<AppDrawerItem> mItems = new ArrayList<>();
    /**
     * The section index's per-position letters, cached parallel to {@link #mEntries}. The scrub's
     * per-frame walk goes from an attached child's adapter position to its letter through this array
     * rather than through an entry lookup and a normalisation, sixty times a second per visible cell.
     */
    @NonNull private char[] mPositionLetters = NO_LETTERS;
    @Nullable private AppDrawerGridMetrics mMetrics;
    @Nullable private AppDrawerDragController mDragController;
    private boolean mPickupEnabled;
    /** Something a bind reads changed with no rebind yet; the next submission rebinds for it. */
    private boolean mRebindOwed;
    /** The Dock's {@code cellLookRevision} the cells were last bound at. */
    private int mBoundLook = Integer.MIN_VALUE;
    @NonNull private AppDrawerAppCellView.ClickGate mClickGate = AppDrawerAppCellView.ALLOW_CLICKS;
    /** The letter under the finger, or 0. Written every frame of a scrub and never notified on. */
    private char mScrubLetter = '\0';
    private float mScrubStrength;
    /** True while the categories view type shows ranked results as rows instead of grid cells. */
    private boolean mSearchRowPresentation;
    @Nullable private CategoryLabelLookup mCategoryLookup;
    /** The position the arrow keys are on, or -1. */
    private int mHighlightedPosition = AppDrawerSearchSelection.NONE;
    private static final Object HIGHLIGHT_PAYLOAD = new Object();
    /** The glass a result row adds under a see-through sheet ({@link AppDrawerResultVeil}); 0 for none. */
    private int mResultVeil;
    /** The ink that reads on that veil; transparent for the card's own. */
    private int mResultInk;
    private static final Object VEIL_PAYLOAD = new Object();

    public AppDrawerAppsAdapter(@Nullable AppShelf shelf) {
        mShelf = shelf;
        // Positions are the ranked list's own order and change wholesale on every query, so stable
        // ids would claim a continuity that does not exist.
        setHasStableIds(false);
    }

    /**
     * The Dock the cells take their icons, tint and text colour from. Every open hands the same
     * Dock over again; the cells rebind only for another Dock or one whose look has changed.
     */
    public void setShelf(@Nullable AppShelf shelf) {
        if (mShelf == shelf && mBoundLook == AppDrawerSameList.lookOf(shelf)) return;
        mShelf = shelf;
        rebindAll();
    }

    public void setDragController(@Nullable AppDrawerDragController controller,
                                  @NonNull AppDrawerAppCellView.ClickGate clickGate) {
        mDragController = controller;
        mClickGate = clickGate;
        rebindAll();
    }

    /** Set immediately before a list submission, so the submission remains the sole rebind. */
    public void setPickupEnabled(boolean enabled) {
        if (mPickupEnabled == enabled) return;
        mPickupEnabled = enabled;
        mRebindOwed = true;
    }

    /**
     * Sets the highlight ahead of a list submission, which is the sole rebind and so draws it.
     */
    public void presetHighlight(int position) {
        if (mHighlightedPosition == position) return;
        mHighlightedPosition = position;
        mRebindOwed = true;
    }

    /** Every cell binds again, and the count the Dock's look stood at is noted for the next ask. */
    private void rebindAll() {
        mRebindOwed = false;
        mBoundLook = AppDrawerSameList.lookOf(mShelf);
        prefetchLeadingIcons();
        notifyDataSetChanged();
    }

    /**
     * True when the cells already show {@code next} with these letters as they would bind them
     * now: the list handed in again by an open, a close or a setting that changed nothing here.
     */
    private boolean shows(@NonNull List<AppDrawerItem> next, @NonNull char[] letters) {
        return !mRebindOwed && mBoundLook == AppDrawerSameList.lookOf(mShelf)
            && AppDrawerSameList.rows(mItems, next)
            && java.util.Arrays.equals(mPositionLetters, letters);
    }

    /** A folder keeps its place while its apps change, so a repeat still rebinds its folder rows. */
    private void rebindFolderRows() {
        for (int i = 0; i < mItems.size(); i++) {
            if (mItems.get(i).kind == AppDrawerItem.Kind.FOLDER) notifyItemChanged(i);
        }
    }

    /** Moves the highlight, rebinding only the old and new positions. */
    public void moveHighlight(int position) {
        int old = mHighlightedPosition;
        if (old == position) return;
        mHighlightedPosition = position;
        if (old >= 0 && old < mItems.size()) notifyItemChanged(old, HIGHLIGHT_PAYLOAD);
        if (position >= 0 && position < mItems.size()) notifyItemChanged(position, HIGHLIGHT_PAYLOAD);
    }

    /**
     * Replaces the visible list. Called with the full catalogue, sorted by label, for an empty query
     * and with the ranked results otherwise.
     */
    public void submit(@NonNull List<LauncherAppEntry> entries) {
        submit(entries, null);
    }

    /**
     * The same, with the section index built over the same list so the letters can be cached now
     * rather than recomputed per cell per frame during a scrub.
     */
    public void submit(@NonNull List<LauncherAppEntry> entries,
                       @Nullable AppDrawerSectionIndex index) {
        submitItems(AppDrawerItemComposer.appsOnly(entries), index);
    }

    public void submitItems(@NonNull List<AppDrawerItem> items) {
        submitItems(items, null);
    }

    public void submitItems(@NonNull List<AppDrawerItem> items,
                            @Nullable AppDrawerSectionIndex index) {
        char[] letters = index == null ? NO_LETTERS : index.copyPositionLetters();
        boolean repeat = shows(items, letters);
        mItems = new ArrayList<>(items);
        mEntries = new ArrayList<>();
        for (AppDrawerItem item : items) if (item.app != null) mEntries.add(item.app);
        mPositionLetters = letters;
        if (repeat) rebindFolderRows();
        else rebindAll();
    }

    /**
     * The letter of an adapter position, or {@code 0} outside the list or before an index was
     * submitted with it.
     */
    public char letterForPosition(int position) {
        if (position < 0 || position >= mPositionLetters.length) return '\0';
        return mPositionLetters[position];
    }

    /**
     * The current scrub, for cells bound while one is running.
     *
     * <p><b>Deliberately does not notify.</b> The per-frame writer is
     * {@code AppDrawerContentView}'s walk over the attached children; a notification here would
     * rebind 24-36 cells — rendered icons included — on every frame of a scrub. This exists for the
     * other write path: the auto-scroll binds fresh cells continuously while a finger runs down the
     * alphabet, and without the rule applied at the end of {@link #onBindViewHolder} every one of
     * them would arrive at full opacity and flash for a frame before the walk caught it.
     *
     * @param letter   the letter under the finger, or null when there is no scrub
     * @param strength 0 = no scrub, 1 = fully dimmed
     */
    public void setScrubState(@Nullable Character letter, float strength) {
        mScrubLetter = letter == null ? '\0' : letter;
        mScrubStrength = strength;
    }

    /**
     * Cell geometry. Re-binding every cell is correct rather than lazy: the icon is rendered at a
     * pixel size that has just changed, so every holder is stale.
     */
    public void setMetrics(@Nullable AppDrawerGridMetrics metrics) {
        // Every open re-resolves the same numbers; rebinding then would recycle every attached
        // cell for nothing.
        if (java.util.Objects.equals(mMetrics, metrics)) return;
        mMetrics = metrics;
        rebindAll();
    }

    /**
     * Renders the first screens' icons on the worker ahead of their binds, so the drawer's warm-up
     * and a fresh list leave them in the cache and the cells bind them at once, without a tile.
     */
    private void prefetchLeadingIcons() {
        AppShelf shelf = mShelf;
        AppDrawerGridMetrics metrics = mMetrics;
        if (shelf == null || metrics == null || metrics.iconPx <= 0f || mEntries.isEmpty()) return;
        shelf.prefetchRenderedIcons(
            mEntries.subList(0, Math.min(mEntries.size(), AsyncIconBinder.MAX_PREFETCH)),
            Math.max(1, Math.round(metrics.iconPx)));
    }

    @Nullable
    public AppDrawerGridMetrics getMetrics() {
        return mMetrics;
    }

    /** The composed rows as bound, for drop-position resolution during a drag. */
    @NonNull public List<AppDrawerItem> items() {
        return mItems;
    }

    @Nullable public AppDrawerItem itemAt(int position) {
        return position >= 0 && position < mItems.size() ? mItems.get(position) : null;
    }

    @Override
    public int getItemCount() {
        return mItems.size();
    }

    /**
     * The veil every search result's row wears ({@link AppDrawerResultVeil}) and the ink that reads
     * on it (transparent for the card's own), set where the drawer's glass is dressed; the rows on
     * screen take them at once, a change only.
     */
    public void setResultVeil(int veil, int ink) {
        if (mResultVeil == veil && mResultInk == ink) return;
        mResultVeil = veil;
        mResultInk = ink;
        if (mSearchRowPresentation && getItemCount() > 0) {
            notifyItemRangeChanged(0, getItemCount(), VEIL_PAYLOAD);
        }
    }

    /**
     * Switches the categories search presentation: ranked results as full-width rows with a
     * category line, instead of grid cells. A distinct view type, so pooled grid holders and row
     * holders can never be exchanged for one another.
     */
    public void setSearchRowPresentation(boolean rows, @Nullable CategoryLabelLookup lookup) {
        if (mSearchRowPresentation == rows && mCategoryLookup == lookup) return;
        mSearchRowPresentation = rows;
        mCategoryLookup = lookup;
        rebindAll();
    }

    @Override public int getItemViewType(int position) {
        if (mItems.get(position).kind == AppDrawerItem.Kind.FOLDER) return VIEW_TYPE_FOLDER;
        return mSearchRowPresentation ? VIEW_TYPE_SEARCH_ROW : VIEW_TYPE_APP;
    }

    @NonNull
    @Override
    public Cell onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        AppDrawerAppCellView root;
        switch (viewType) {
            case VIEW_TYPE_FOLDER:
                root = new AppDrawerFolderCellView(parent.getContext());
                break;
            case VIEW_TYPE_SEARCH_ROW:
                root = new AppDrawerSearchResultRowView(parent.getContext());
                break;
            default:
                root = new AppDrawerAppCellView(parent.getContext());
                break;
        }
        RecyclerView.LayoutParams params = new RecyclerView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (viewType == VIEW_TYPE_SEARCH_ROW) {
            float density = parent.getResources().getDisplayMetrics().density;
            params.leftMargin = Math.round(12f * density);
            params.rightMargin = params.leftMargin;
            params.bottomMargin = Math.round(6f * density);
        }
        root.setLayoutParams(params);
        return new Cell(root);
    }

    private void veil(@NonNull AppDrawerSearchResultRowView row) {
        int card = mShelf == null ? Color.WHITE : mShelf.drawerTextColor();
        row.setReadingVeil(mResultVeil, Color.alpha(mResultInk) == 0 ? card : mResultInk);
    }

    /** True when every queued payload is a highlight or veil change, so the row need not rebind. */
    private static boolean onlyLightPayloads(@NonNull List<Object> payloads) {
        for (Object payload : payloads) {
            if (payload != HIGHLIGHT_PAYLOAD && payload != VEIL_PAYLOAD) return false;
        }
        return true;
    }

    @Override
    public void onBindViewHolder(@NonNull Cell holder, int position,
                                 @NonNull List<Object> payloads) {
        if (!payloads.isEmpty() && onlyLightPayloads(payloads)) {
            // A highlight and a veil change can queue for the same row before a layout: apply each.
            for (Object payload : payloads) {
                if (payload == HIGHLIGHT_PAYLOAD) {
                    holder.cell.setKeyboardHighlight(position == mHighlightedPosition);
                } else if (holder.cell instanceof AppDrawerSearchResultRowView) {
                    veil((AppDrawerSearchResultRowView) holder.cell);
                }
            }
            return;
        }
        super.onBindViewHolder(holder, position, payloads);
    }

    @Override
    public void onBindViewHolder(@NonNull Cell holder, int position) {
        holder.cell.setKeyboardHighlight(position == mHighlightedPosition);
        AppDrawerItem item = mItems.get(position);
        AppDrawerGridMetrics metrics = mMetrics;
        if (item.kind == AppDrawerItem.Kind.FOLDER)
            ((AppDrawerFolderCellView) holder.cell).bindFolder(mShelf, item.folder, metrics,
                mClickGate, mPickupEnabled ? mDragController : null);
        else holder.cell.bind(mShelf, item.app, metrics, mClickGate,
            mPickupEnabled ? mDragController : null);
        if (mPickupEnabled && mDragController != null) mDragController.bindTarget(holder.cell, item);
        if (holder.cell instanceof AppDrawerSearchResultRowView && item.app != null) {
            CategoryLabelLookup lookup = mCategoryLookup;
            ((AppDrawerSearchResultRowView) holder.cell).setCategoryLabel(
                lookup == null ? null : lookup.categoryLabelFor(item.app));
            veil((AppDrawerSearchResultRowView) holder.cell);
        }

        // Last, and not optional. A cell the auto-scroll binds mid-scrub has to arrive already
        // dimmed; a cell bound with no scrub in progress is set to exactly 1 and 1, which is what
        // makes a holder taken from the pool at 0.28 alpha come back clean.
        applyScrubHighlight(holder, position);
    }

    private void applyScrubHighlight(@NonNull Cell holder, int position) {
        char letter = letterForPosition(position);
        holder.cell.setScrubAppearance(letter, mScrubLetter, mScrubStrength);
    }

    @Override
    public void onViewAttachedToWindow(@NonNull Cell holder) {
        super.onViewAttachedToWindow(holder);
        // The third write path, and the one a scrub upward depends on: a holder that left the
        // viewport moments ago comes back out of the recycler's view cache <em>without</em> being
        // rebound, so it would otherwise return wearing the appearance it had under the previous
        // letter — dim, while the letter it belongs to is the one under the finger.
        applyScrubHighlight(holder, holder.getAdapterPosition());
    }

    @Override
    public void onViewRecycled(@NonNull Cell holder) {
        super.onViewRecycled(holder);
        // A recycled cell must not keep a rendered icon alive, and must not answer a long press for
        // the app it used to show — the dock's gesture state is keyed by the view instance.
        holder.cell.unbind();
    }

    /** Icon over label. Held rather than looked up, so binding costs no {@code findViewById}. */
    public static final class Cell extends RecyclerView.ViewHolder {

        @NonNull public final ImageView icon;
        @NonNull public final TextView label;
        @NonNull final AppDrawerAppCellView cell;

        Cell(@NonNull AppDrawerAppCellView cell) {
            super(cell);
            this.cell = cell;
            this.icon = cell.icon;
            this.label = cell.label;
        }
    }
}
