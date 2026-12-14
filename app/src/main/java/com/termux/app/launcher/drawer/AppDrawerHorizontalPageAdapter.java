package com.termux.app.launcher.drawer;

import android.view.View;
import android.view.ViewGroup;
import android.widget.GridLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.termux.app.SuggestionBarView;
import com.termux.app.launcher.model.LauncherAppEntry;

import java.util.ArrayList;
import java.util.List;

/** Full-viewport page items whose cells are bound row-major from one result list. */
public final class AppDrawerHorizontalPageAdapter
    extends RecyclerView.Adapter<AppDrawerHorizontalPageAdapter.PageHolder> {

    @Nullable private SuggestionBarView mDock;
    @NonNull private List<LauncherAppEntry> mEntries = new ArrayList<>();
    @NonNull private List<AppDrawerItem> mItems = new ArrayList<>();
    @Nullable private AppDrawerHorizontalGridMetrics mMetrics;
    @NonNull private AppDrawerAppCellView.ClickGate mClickGate =
        AppDrawerAppCellView.ALLOW_CLICKS;
    @Nullable private AppDrawerDragController mDragController;
    private boolean mPickupEnabled;
    /** The item index the arrow keys are on, or -1. */
    private int mHighlightedPosition = AppDrawerSearchSelection.NONE;
    /** Something a bind reads changed with no rebind yet; the next submission rebinds for it. */
    private boolean mRebindOwed;
    /** The Dock's {@code cellLookRevision} the pages were last bound at. */
    private int mBoundLook = Integer.MIN_VALUE;

    public AppDrawerHorizontalPageAdapter(@Nullable SuggestionBarView dock) {
        mDock = dock;
        setHasStableIds(false);
    }

    /** The same Dock with the same look, as every open hands it over, rebinds nothing. */
    public void setDock(@Nullable SuggestionBarView dock) {
        if (mDock == dock && mBoundLook == AppDrawerSameList.lookOf(dock)) return;
        mDock = dock;
        rebindAll();
    }

    private void rebindAll() {
        mRebindOwed = false;
        mBoundLook = AppDrawerSameList.lookOf(mDock);
        notifyDataSetChanged();
    }

    public void setClickGate(@NonNull AppDrawerAppCellView.ClickGate clickGate) {
        mClickGate = clickGate;
    }

    public void setDragController(@Nullable AppDrawerDragController controller) {
        mDragController = controller;
        rebindAll();
    }

    /** Set immediately before a list submission, so the submission remains the sole rebind. */
    public void setPickupEnabled(boolean enabled) {
        if (mPickupEnabled == enabled) return;
        mPickupEnabled = enabled;
        mRebindOwed = true;
    }

    public void setMetrics(@NonNull AppDrawerHorizontalGridMetrics metrics) {
        if (metrics.equals(mMetrics)) return;
        mMetrics = metrics;
        rebindAll();
    }

    @Nullable
    public AppDrawerHorizontalGridMetrics getMetrics() {
        return mMetrics;
    }

    /** Sets the highlight ahead of a list submission, which is the sole rebind and so draws it. */
    public void presetHighlight(int position) {
        if (mHighlightedPosition == position) return;
        mHighlightedPosition = position;
        mRebindOwed = true;
    }

    /** Moves the highlight, rebinding only the page(s) holding the old and new items. */
    public void moveHighlight(int position) {
        int old = mHighlightedPosition;
        if (old == position) return;
        mHighlightedPosition = position;
        int oldPage = pageOf(old);
        int newPage = pageOf(position);
        if (oldPage >= 0) notifyItemChanged(oldPage);
        if (newPage >= 0 && newPage != oldPage) notifyItemChanged(newPage);
    }

    /** The page an item index sits on, or -1 for none or out of range. */
    public int pageOf(int position) {
        if (position < 0 || position >= mItems.size()) return -1;
        return position / Math.max(1, itemsPerPage());
    }

    public void submit(@NonNull List<LauncherAppEntry> entries) {
        submitItems(AppDrawerItemComposer.appsOnly(entries));
    }

    /**
     * The pages already showing these rows as they would bind now stay as they are; only a page
     * holding a folder binds again, since a folder keeps its place while its apps change.
     */
    public void submitItems(@NonNull List<AppDrawerItem> items) {
        boolean repeat = !mRebindOwed && mBoundLook == AppDrawerSameList.lookOf(mDock)
            && AppDrawerSameList.rows(mItems, items);
        mItems = new ArrayList<>(items);
        mEntries = new ArrayList<>();
        for (AppDrawerItem item : items) if (item.app != null) mEntries.add(item.app);
        if (!repeat) {
            rebindAll();
            return;
        }
        int last = -1;
        for (int i = 0; i < mItems.size(); i++) {
            if (mItems.get(i).kind != AppDrawerItem.Kind.FOLDER) continue;
            int page = pageOf(i);
            if (page != last) notifyItemChanged(page);
            last = page;
        }
    }

    @NonNull
    public List<LauncherAppEntry> entries() {
        return mEntries;
    }

    @Nullable
    public LauncherAppEntry entryAt(int position) {
        return position >= 0 && position < mEntries.size() ? mEntries.get(position) : null;
    }

    /** The composed rows as bound, for drop-position resolution during a drag. */
    @NonNull public List<AppDrawerItem> items() {
        return mItems;
    }

    @Nullable public AppDrawerItem itemAt(int position) {
        return position >= 0 && position < mItems.size() ? mItems.get(position) : null;
    }

    @Nullable
    public AppDrawerItem itemOnPageByStableId(int page, @NonNull String stableId) {
        int capacity = itemsPerPage();
        int start = AppDrawerPageModel.startForPage(page, mItems.size(), capacity);
        int end = AppDrawerPageModel.endForPage(page, mItems.size(), capacity);
        for (int i = start; i < end; i++) {
            AppDrawerItem item = mItems.get(i);
            if (stableId.equals(item.stableId)) return item;
        }
        return null;
    }

    public int itemsPerPage() {
        return mMetrics == null ? 1 : mMetrics.itemsPerPage;
    }

    @Override
    public int getItemCount() {
        return AppDrawerPageModel.pageCount(mItems.size(), itemsPerPage());
    }

    @NonNull
    @Override
    public PageHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        GridLayout page = new GridLayout(parent.getContext());
        page.setAlignmentMode(GridLayout.ALIGN_BOUNDS);
        page.setUseDefaultMargins(false);
        // Cells never borrow pixels from the pill or page-dot bands. Drag feedback is rendered by
        // AppDrawerDragOverlayView, outside this clipped production page.
        page.setClipChildren(true);
        page.setClipToPadding(true);
        page.setLayoutParams(new RecyclerView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return new PageHolder(page);
    }

    @Override
    public void onBindViewHolder(@NonNull PageHolder holder, int pagePosition) {
        AppDrawerHorizontalGridMetrics metrics = mMetrics;
        int columns = metrics == null ? AppDrawerGridMetrics.MIN_COLUMNS : metrics.columns;
        int rows = metrics == null ? 1 : metrics.rows;
        int capacity = Math.max(1, columns * rows);
        int pageWidth = metrics == null ? ViewGroup.LayoutParams.MATCH_PARENT
            : Math.max(1, Math.round(metrics.usablePageWidthPx));
        int pageHeight = metrics == null ? ViewGroup.LayoutParams.MATCH_PARENT
            : Math.max(1, Math.round(metrics.usablePageHeightPx));
        ViewGroup.LayoutParams rootParams = holder.page.getLayoutParams();
        if (rootParams.width != pageWidth || rootParams.height != pageHeight) {
            rootParams.width = pageWidth;
            rootParams.height = pageHeight;
            holder.page.setLayoutParams(rootParams);
        }
        // A recycled page may hold cells placed for a larger grid. GridLayout checks every
        // child's spec against a new count, so a shrink throws until the cells are re-placed:
        // drop the counts, re-place the cells below, then set the new counts.
        boolean regrid = holder.page.getColumnCount() != columns
            || holder.page.getRowCount() != rows;
        if (regrid) {
            holder.page.setColumnCount(GridLayout.UNDEFINED);
            holder.page.setRowCount(GridLayout.UNDEFINED);
        }
        holder.ensureCapacity(capacity);

        int start = AppDrawerPageModel.startForPage(pagePosition, mItems.size(), capacity);
        int end = AppDrawerPageModel.endForPage(pagePosition, mItems.size(), capacity);
        int cellWidth = metrics == null ? 1 : Math.max(1, Math.round(metrics.cellWidthPx));
        int cellHeight = metrics == null ? 1 : Math.max(1, Math.round(metrics.rowHeightPx));
        for (int i = 0; i < holder.cells.size(); i++) {
            AppDrawerAppCellView cell = holder.cells.get(i);
            // FILL alignment carried in the specs themselves (not via setGravity, which would
            // rewrite them and defeat the equality check below).
            GridLayout.Spec rowSpec = GridLayout.spec(i / columns, GridLayout.FILL);
            GridLayout.Spec columnSpec = GridLayout.spec(i % columns, GridLayout.FILL);
            GridLayout.LayoutParams params =
                cell.getLayoutParams() instanceof GridLayout.LayoutParams
                    ? (GridLayout.LayoutParams) cell.getLayoutParams() : null;
            // Unconditional setLayoutParams here re-ran GridLayout's constraint solver twenty
            // times per page bind; a recycled page almost always keeps its exact grid geometry.
            if (params == null || params.width != cellWidth || params.height != cellHeight
                || !rowSpec.equals(params.rowSpec) || !columnSpec.equals(params.columnSpec)) {
                params = new GridLayout.LayoutParams(rowSpec, columnSpec);
                params.width = cellWidth;
                params.height = cellHeight;
                cell.setLayoutParams(params);
            }
            int entryIndex = start + i;
            if (entryIndex < end) {
                AppDrawerItem item = mItems.get(entryIndex);
                boolean wantsFolder = item.kind == AppDrawerItem.Kind.FOLDER;
                if (wantsFolder != (cell instanceof AppDrawerFolderCellView)) {
                    int cellIndex = i;
                    holder.page.removeView(cell);
                    cell.unbind();
                    cell = wantsFolder ? new AppDrawerFolderCellView(holder.page.getContext())
                        : new AppDrawerAppCellView(holder.page.getContext());
                    holder.cells.set(cellIndex, cell);
                    holder.page.addView(cell, cellIndex);
                    cell.setLayoutParams(params);
                }
                cell.setVisibility(View.VISIBLE);
                cell.setClickable(true);
                if (wantsFolder) ((AppDrawerFolderCellView) cell).bindFolder(mDock, item.folder,
                    metrics, mClickGate, mPickupEnabled ? mDragController : null);
                else cell.bind(mDock, item.app, metrics == null ? 0 : Math.round(metrics.iconPx),
                    metrics == null ? 0 : Math.round(metrics.rowHeightPx), mClickGate,
                    mPickupEnabled ? mDragController : null);
                if (mPickupEnabled && mDragController != null) mDragController.bindTarget(cell, item);
                cell.setScrubAppearance('\0', '\0', 0f);
                cell.setKeyboardHighlight(entryIndex == mHighlightedPosition);
            } else {
                cell.unbind();
                cell.setClickable(false);
                cell.setVisibility(View.INVISIBLE);
            }
        }
        if (regrid) {
            holder.page.setColumnCount(columns);
            holder.page.setRowCount(rows);
        }
        prefetchPage(pagePosition + 1, capacity, metrics);
    }

    /**
     * Renders the next page's icons on the worker while this one is on screen, so a swipe lands on
     * a page that binds from the cache rather than one that fades in.
     */
    private void prefetchPage(int page, int capacity,
                              @Nullable AppDrawerHorizontalGridMetrics metrics) {
        SuggestionBarView dock = mDock;
        if (dock == null || metrics == null || metrics.iconPx <= 0f) return;
        // Past the last page the model clamps back onto it, which is the page just bound.
        if (page >= AppDrawerPageModel.pageCount(mItems.size(), capacity)) return;
        int start = AppDrawerPageModel.startForPage(page, mItems.size(), capacity);
        int end = AppDrawerPageModel.endForPage(page, mItems.size(), capacity);
        if (start >= end) return;
        List<LauncherAppEntry> upcoming = new ArrayList<>(end - start);
        for (int i = start; i < end; i++) {
            LauncherAppEntry app = mItems.get(i).app;
            if (app != null) upcoming.add(app);
        }
        dock.prefetchRenderedIcons(upcoming, Math.round(metrics.iconPx));
    }

    @Override
    public void onViewRecycled(@NonNull PageHolder holder) {
        super.onViewRecycled(holder);
        holder.unbindAll();
    }

    @Nullable
    public View pageZeroIcon(@NonNull RecyclerView pager) {
        RecyclerView.ViewHolder holder = pager.findViewHolderForAdapterPosition(0);
        if (!(holder instanceof PageHolder)) return null;
        PageHolder page = (PageHolder) holder;
        return page.cells.isEmpty() || mItems.isEmpty() ? null : page.cells.get(0).icon;
    }

    /** The icon of the cell showing item {@code position}, or null when its page is not bound. */
    @Nullable
    public View iconAt(@NonNull RecyclerView pager, int position) {
        int page = pageOf(position);
        if (page < 0) return null;
        RecyclerView.ViewHolder holder = pager.findViewHolderForAdapterPosition(page);
        if (!(holder instanceof PageHolder)) return null;
        PageHolder pageHolder = (PageHolder) holder;
        int cell = position % Math.max(1, itemsPerPage());
        return cell < pageHolder.cells.size() ? pageHolder.cells.get(cell).icon : null;
    }

    public static final class PageHolder extends RecyclerView.ViewHolder {
        @NonNull public final GridLayout page;
        @NonNull public final List<AppDrawerAppCellView> cells = new ArrayList<>();

        PageHolder(@NonNull GridLayout page) {
            super(page);
            this.page = page;
        }

        void ensureCapacity(int capacity) {
            while (cells.size() < capacity) {
                AppDrawerAppCellView cell = new AppDrawerAppCellView(page.getContext());
                cells.add(cell);
                page.addView(cell);
            }
            while (cells.size() > capacity) {
                AppDrawerAppCellView cell = cells.remove(cells.size() - 1);
                cell.unbind();
                page.removeView(cell);
            }
        }

        void unbindAll() {
            for (AppDrawerAppCellView cell : cells) cell.unbind();
        }
    }
}
