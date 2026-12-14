package com.termux.app.launcher.drawer;

import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.termux.app.SuggestionBarView;
import com.termux.app.launcher.model.LauncherAppEntry;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Expanded row-major apps, bound through the exact common drawer cell implementation. */
public final class AppDrawerCategoryDetailAdapter
    extends RecyclerView.Adapter<AppDrawerCategoryDetailAdapter.Holder> {

    @Nullable private SuggestionBarView dock;
    @NonNull private List<LauncherAppEntry> entries = new ArrayList<>();
    @Nullable private AppDrawerCategoryGridMetrics metrics;
    @NonNull private AppDrawerAppCellView.ClickGate clickGate = AppDrawerAppCellView.ALLOW_CLICKS;
    @Nullable private AppDrawerCategoryChoiceListener categoryChoiceListener;
    @Nullable private AppDrawerPickupDelegate pickupDelegate;
    /** The Dock's {@code cellLookRevision} the cells were last bound at. */
    private int boundLook = Integer.MIN_VALUE;

    public AppDrawerCategoryDetailAdapter(@Nullable SuggestionBarView dock) {
        this.dock = dock;
        setHasStableIds(true);
    }
    /** The same Dock with the same look, as every open hands it over, rebinds nothing. */
    public void setDock(@Nullable SuggestionBarView dock) {
        if (this.dock == dock && boundLook == AppDrawerSameList.lookOf(dock)) return;
        this.dock = dock;
        rebindAll();
    }
    public void setMetrics(@NonNull AppDrawerCategoryGridMetrics metrics) {
        if (metrics.equals(this.metrics)) return;
        this.metrics = metrics;
        rebindAll();
    }
    private void rebindAll() {
        boundLook = AppDrawerSameList.lookOf(dock);
        notifyDataSetChanged();
    }
    public void setClickGate(@NonNull AppDrawerAppCellView.ClickGate clickGate) {
        this.clickGate = clickGate;
    }
    public void setCategoryChoiceListener(@Nullable AppDrawerCategoryChoiceListener listener) {
        this.categoryChoiceListener = listener;
    }
    /** The drawer's drag controller, so a long press that moves picks the app up for Home. */
    public void setPickupDelegate(@Nullable AppDrawerPickupDelegate delegate) {
        if (this.pickupDelegate == delegate) return;
        this.pickupDelegate = delegate;
        rebindAll();
    }
    /** Cells already showing these apps with the Dock's look stay bound. */
    public void submit(@NonNull List<LauncherAppEntry> entries) {
        boolean repeat = boundLook == AppDrawerSameList.lookOf(dock)
            && AppDrawerSameList.entries(this.entries, entries);
        this.entries = new ArrayList<>(entries);
        if (!repeat) rebindAll();
    }
    @NonNull public List<LauncherAppEntry> entries() { return entries; }
    @Override public int getItemCount() { return entries.size(); }
    @Override public long getItemId(int position) { return entries.get(position).appRef.stableId().hashCode(); }
    @NonNull @Override public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        AppDrawerAppCellView cell = new AppDrawerAppCellView(parent.getContext());
        cell.setLayoutParams(new RecyclerView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return new Holder(cell);
    }
    @Override public void onBindViewHolder(@NonNull Holder holder, int position) {
        AppDrawerCategoryGridMetrics current = metrics;
        if (current == null) { holder.cell.unbind(); return; }
        LauncherAppEntry entry = entries.get(position);
        holder.cell.bind(dock, entry, current.detailIconPx,
            Math.max(1, Math.round(current.expandedRowHeightPx)), clickGate, pickupDelegate, categoryChoiceListener);
    }
    @Override public void onViewRecycled(@NonNull Holder holder) {
        super.onViewRecycled(holder);
        holder.cell.unbind();
    }
    public void releaseAttached(@NonNull RecyclerView recycler) {
        for (int i = 0; i < recycler.getChildCount(); i++) {
            RecyclerView.ViewHolder holder = recycler.getChildViewHolder(recycler.getChildAt(i));
            if (holder instanceof Holder) ((Holder) holder).cell.unbind();
        }
        submit(Collections.emptyList());
    }
    public int positionOfStableId(@Nullable String stableId) {
        if (stableId == null) return -1;
        for (int i = 0; i < entries.size(); i++)
            if (stableId.equals(entries.get(i).appRef.stableId())) return i;
        return -1;
    }
    @Nullable public View iconAt(@NonNull RecyclerView recycler, int position) {
        RecyclerView.ViewHolder holder = recycler.findViewHolderForAdapterPosition(position);
        return holder instanceof Holder ? ((Holder) holder).cell.icon : null;
    }
    public static final class Holder extends RecyclerView.ViewHolder {
        @NonNull public final AppDrawerAppCellView cell;
        Holder(@NonNull AppDrawerAppCellView cell) { super(cell); this.cell = cell; }
    }
}
