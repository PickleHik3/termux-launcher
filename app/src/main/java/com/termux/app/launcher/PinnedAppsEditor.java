package com.termux.app.launcher;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.widget.NestedScrollView;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDragHandleView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipDrawable;
import com.google.android.material.shape.MaterialShapeDrawable;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.termux.R;
import com.termux.app.launcher.data.LauncherAppDataProvider;
import com.termux.app.launcher.data.LauncherConfigRepository;
import com.termux.app.launcher.data.LauncherUsageStatsStore;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.launcher.model.PinnedAppItem;
import com.termux.app.launcher.model.PinnedFolderItem;
import com.termux.app.launcher.model.PinnedItem;
import com.termux.app.material.M3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Self-contained, modern "Edit pinned apps" bottom sheet that can be shown from anywhere with just
 * a {@link Context} (the dock long-press and the Settings "Default apps" entry both use it). It
 * reads/writes pinned apps via {@link LauncherConfigRepository}, sources apps + icons from
 * {@link LauncherAppDataProvider}, and surfaces a "Most used" quick-pin section from
 * {@link LauncherUsageStatsStore}. On save it persists to the repository and invokes {@code onSaved}
 * so a live dock (if any) can refresh.
 */
public final class PinnedAppsEditor {

    /**
     * What the editor tells the first-run tour: that it came up, and what it left behind.
     *
     * <p>Separate from {@code onSaved}, which is the dock asking to re-render: the editor writes
     * the pinned list on every change, so {@code onSaved} runs several times while one editor is
     * open, and a lesson about pinning an app has to know when the user is finished rather than
     * when the list last moved.
     */
    public interface Listener {
        /** The editor is in front of the user. */
        default void onPinEditorOpened() {}

        /**
         * The editor has gone, however it was dismissed — Done, Close, or a swipe off the sheet.
         *
         * @param saved whether the editor wrote the pinned list while it was open
         * @param pinnedCount how many pins it left in the dock
         */
        default void onPinEditorClosed(boolean saved, int pinnedCount) {}
    }

    private static final int MOST_USED_COUNT = 6;

    private final Context context;
    @Nullable private final Runnable onSaved;
    @Nullable private final Listener listener;
    /** Whether this editor has written the pinned list at all. */
    private boolean wrote;
    private final LauncherConfigRepository repository;
    private final LauncherUsageStatsStore usageStats;

    private final float density;
    private final int colorText;
    private final int colorSubtle;
    private final int colorAccent;

    private List<LauncherAppEntry> allApps = new ArrayList<>();
    private final Map<String, LauncherAppEntry> appByStableId = new LinkedHashMap<>();

    /**
     * The pins as Done will save them, and the only record of what is pinned: the order list,
     * the ticks in the apps list and the most-used chips are all drawn from it.
     */
    private final List<PinnedItem> orderedSelected = new ArrayList<>();
    /** Redraws the ticks and chips after the order list drops a row; set once the sheet is built. */
    @Nullable private Runnable refreshChecklist;

    private final boolean[] folderMode = new boolean[] {false};

    private PinnedAppsEditor(@NonNull Context context, @Nullable Runnable onSaved,
                             @Nullable Listener listener) {
        this.context = context;
        this.onSaved = onSaved;
        this.listener = listener;
        this.repository = LauncherConfigRepository.getInstance(context);
        this.usageStats = LauncherUsageStatsStore.getInstance(context);
        this.density = context.getResources().getDisplayMetrics().density;
        this.colorText = M3.onSurface(context);
        this.colorSubtle = M3.onSurfaceVariant(context);
        this.colorAccent = M3.primary(context);
    }

    /** Builds and shows the editor. Loads the app list (async if needed) before presenting. */
    public static void show(@NonNull Context context, @Nullable Runnable onSaved) {
        show(context, onSaved, null);
    }

    /** The same editor, watched: the dock passes the tour's listener, Settings passes none. */
    public static void show(@NonNull Context context, @Nullable Runnable onSaved,
                            @Nullable Listener listener) {
        new PinnedAppsEditor(context, onSaved, listener).open();
    }

    private void open() {
        LauncherAppDataProvider provider = LauncherAppDataProvider.getInstance(context);
        List<LauncherAppEntry> apps = provider.getAllApps();
        if (apps != null && !apps.isEmpty()) {
            bind(apps);
            buildAndShow();
        } else {
            Handler main = new Handler(Looper.getMainLooper());
            provider.warmAsync(() -> main.post(() -> {
                bind(provider.getAllApps());
                buildAndShow();
            }));
        }
    }

    private void bind(@Nullable List<LauncherAppEntry> apps) {
        allApps = apps == null ? new ArrayList<>() : new ArrayList<>(apps);
        appByStableId.clear();
        for (LauncherAppEntry entry : allApps) {
            appByStableId.put(entry.appRef.stableId(), entry);
        }
        orderedSelected.clear();
        Set<String> seen = new LinkedHashSet<>();
        for (PinnedItem item : repository.loadPinnedItems()) {
            String stable = stableIdForPinnedItem(item);
            if (stable == null || !seen.add(stable)) continue;
            orderedSelected.add(clonePinnedItem(item));
        }
    }

    // ---- UI ----------------------------------------------------------------

    private void buildAndShow() {
        final BottomSheetDialog dialog = new BottomSheetDialog(context);
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(16), dp(20), dp(16));
        root.addView(new BottomSheetDragHandleView(context), new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        root.addView(textView(context.getString(R.string.pinned_editor_title),
            com.google.android.material.R.attr.textAppearanceHeadlineSmall, colorText, false));
        TextView subtitle = textView(
            context.getString(R.string.pinned_editor_subtitle),
            com.google.android.material.R.attr.textAppearanceBodyMedium, colorSubtle, false);
        subtitle.setPadding(0, dp(6), 0, dp(16));
        root.addView(subtitle);

        root.addView(sectionHeader(context.getString(R.string.pinned_editor_order)));

        final PinnedOrderAdapter orderAdapter = new PinnedOrderAdapter();
        RecyclerView orderedRecycler = new RecyclerView(context);
        orderedRecycler.setLayoutManager(new LinearLayoutManager(context));
        orderedRecycler.setAdapter(orderAdapter);
        orderedRecycler.setOverScrollMode(View.OVER_SCROLL_NEVER);
        orderedRecycler.setClipToPadding(false);
        orderedRecycler.setPadding(0, dp(4), 0, dp(4));
        orderedRecycler.setBackground(listSurface());
        // The list scrolls on its own, like the apps list below it. As a nested-scrolling child it
        // handed the movement it could not use, a pull down at its top, up to the bottom sheet,
        // which read that as a pull to dismiss and closed the editor mid-scroll.
        orderedRecycler.setNestedScrollingEnabled(false);
        orderedRecycler.setOnTouchListener((v, e) -> {
            v.getParent().requestDisallowInterceptTouchEvent(true);
            return false;
        });

        ItemTouchHelper touchHelper = new ItemTouchHelper(new ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP | ItemTouchHelper.DOWN, ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT) {
            @Override
            public boolean onMove(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder vh, @NonNull RecyclerView.ViewHolder target) {
                int from = vh.getAdapterPosition();
                int to = target.getAdapterPosition();
                if (from < 0 || to < 0 || from >= orderedSelected.size() || to >= orderedSelected.size()) return false;
                Collections.swap(orderedSelected, from, to);
                orderAdapter.notifyItemMoved(from, to);
                persistImmediate();
                return true;
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder vh, int direction) {
                int pos = vh.getAdapterPosition();
                if (pos < 0 || pos >= orderedSelected.size()) return;
                removeAt(pos, orderAdapter);
            }
        });
        touchHelper.attachToRecyclerView(orderedRecycler);
        orderAdapter.touchHelper = touchHelper;
        root.addView(orderedRecycler, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(160)));

        // Most used section.
        final List<LauncherAppEntry> mostUsed = computeMostUsed();
        final LinearLayout mostUsedRow = new LinearLayout(context);
        TextView mostUsedHeader = sectionHeader(context.getString(R.string.pinned_editor_most_used));
        mostUsedHeader.setPadding(0, dp(18), 0, dp(8));
        if (!mostUsed.isEmpty()) {
            root.addView(mostUsedHeader);
            mostUsedRow.setOrientation(LinearLayout.HORIZONTAL);
            HorizontalScrollView scroller = new HorizontalScrollView(context);
            scroller.setHorizontalScrollBarEnabled(false);
            scroller.addView(mostUsedRow);
            root.addView(scroller, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        root.addView(sectionHeader(context.getString(R.string.pinned_editor_apps), dp(18)));

        final TextInputLayout searchLayout = new TextInputLayout(context);
        final TextInputEditText searchInput = new TextInputEditText(searchLayout.getContext());
        searchInput.setHint(R.string.launcher_search_apps);
        searchInput.setSingleLine(true);
        searchLayout.addView(searchInput, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        searchParams.setMargins(0, 0, 0, dp(10));
        root.addView(searchLayout, searchParams);

        final List<LauncherAppEntry> filtered = new ArrayList<>(allApps);
        final ListView listView = new ListView(context);
        final AppsAdapter appsAdapter = new AppsAdapter(filtered);
        listView.setDivider(null);
        listView.setDividerHeight(0);
        listView.setSelector(android.R.color.transparent);
        listView.setClipToPadding(false);
        listView.setPadding(0, dp(6), 0, dp(6));
        listView.setBackground(listSurface());
        listView.setAdapter(appsAdapter);
        listView.setOnTouchListener((v, e) -> {
            v.getParent().requestDisallowInterceptTouchEvent(true);
            return false;
        });
        final Runnable[] refreshAll = new Runnable[1];
        listView.setOnItemClickListener((parent, view, position, id) -> {
            if (position < 0 || position >= filtered.size()) return;
            toggleApp(filtered.get(position));
            refreshAll[0].run();
        });
        root.addView(listView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(250)));

        // Every change to the pins redraws every view of them. A row removed from the order list
        // animates out on its own, so it refreshes only the ticks and chips; anything else
        // rebinds the order list too.
        refreshChecklist = () -> {
            appsAdapter.notifyDataSetChanged();
            rebuildMostUsedChips(mostUsedRow, mostUsed, refreshAll[0]);
        };
        refreshAll[0] = () -> {
            orderAdapter.notifyDataSetChanged();
            refreshChecklist.run();
        };
        rebuildMostUsedChips(mostUsedRow, mostUsed, refreshAll[0]);

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {
                String q = s.toString().trim().toLowerCase(Locale.US);
                filtered.clear();
                for (LauncherAppEntry entry : allApps) {
                    if (q.isEmpty() || matches(entry, q)) filtered.add(entry);
                }
                appsAdapter.notifyDataSetChanged();
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        // Action buttons.
        LinearLayout buttons = new LinearLayout(context);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.CENTER_VERTICAL);

        final MaterialButton folderAction = new MaterialButton(context, null,
            com.google.android.material.R.attr.materialIconButtonFilledTonalStyle);
        folderAction.setIconResource(R.drawable.ic_create_new_folder_24);
        folderAction.setContentDescription(context.getString(R.string.pinned_editor_create_folder));
        folderAction.setCheckable(true);

        MaterialButton cancel = textButton(context.getString(R.string.action_sheet_close));
        cancel.setOnClickListener(v -> dialog.dismiss());
        final MaterialButton save = new MaterialButton(context);
        save.setText(R.string.pinned_editor_done);

        final Runnable refreshFolderUi = () -> {
            save.setText(folderMode[0] ? R.string.pinned_editor_create : R.string.pinned_editor_done);
            folderAction.setChecked(folderMode[0]);
        };
        folderAction.setOnClickListener(v -> {
            folderMode[0] = !folderMode[0];
            refreshFolderUi.run();
        });
        refreshFolderUi.run();

        save.setOnClickListener(v -> {
            persist();
            dialog.dismiss();
            if (onSaved != null) onSaved.run();
        });

        LinearLayout.LayoutParams folderParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        folderParams.setMargins(0, 0, dp(12), 0);
        buttons.addView(folderAction, folderParams);
        buttons.addView(new View(context), new LinearLayout.LayoutParams(0, 0, 1f));
        buttons.addView(cancel);
        buttons.addView(save);
        root.addView(buttons, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Scrollable, because the sheet is squeezed above the keyboard while the search field has
        // focus, and a fixed column then pushed the field and the APPS list off the bottom: the
        // user typed into a box they could not see and tapped rows that were not where they looked.
        NestedScrollView scroller = new NestedScrollView(context);
        scroller.setFillViewport(true);
        scroller.addView(root, new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        dialog.setContentView(scroller);
        dialog.getBehavior().setSkipCollapsed(true);
        dialog.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        // One dismiss path for every way out of the sheet, so the tour is told once whether the
        // user tapped Done, tapped Close or swiped the sheet away.
        dialog.setOnDismissListener(dismissed -> {
            if (listener != null) listener.onPinEditorClosed(wrote, orderedSelected.size());
        });
        dialog.show();
        if (listener != null) listener.onPinEditorOpened();
    }

    private void rebuildMostUsedChips(@NonNull LinearLayout row, @NonNull List<LauncherAppEntry> mostUsed, @NonNull Runnable refreshAll) {
        row.removeAllViews();
        for (LauncherAppEntry entry : mostUsed) {
            boolean pinned = isPinned(entry);
            Chip chip = new Chip(context);
            chip.setChipDrawable(ChipDrawable.createFromAttributes(context, null, 0,
                com.google.android.material.R.style.Widget_Material3_Chip_Filter));
            chip.setText(entry.label);
            chip.setSingleLine(true);
            chip.setCheckable(true);
            chip.setChecked(pinned);
            chip.setCheckedIconVisible(false);
            Drawable chipArtwork = LauncherAppDataProvider.artworkFor(context, entry);
            if (chipArtwork != null) {
                chip.setChipIcon(chipArtwork);
                chip.setChipIconVisible(true);
                chip.setChipIconSize(dp(24));
            }
            chip.setOnClickListener(v -> {
                toggleApp(entry);
                refreshAll.run();
            });

            LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            chipParams.setMargins(0, 0, dp(10), 0);
            row.addView(chip, chipParams);
        }
    }

    // ---- selection / persistence ------------------------------------------

    private void toggleApp(@NonNull LauncherAppEntry entry) {
        if (isPinned(entry)) {
            removePinnedByStableId(orderedSelected, entry.appRef.stableId());
        } else {
            orderedSelected.add(new PinnedAppItem(entry.appRef.copy()));
        }
        persistImmediate();
    }

    private void removeAt(int pos, @NonNull PinnedOrderAdapter adapter) {
        orderedSelected.remove(pos);
        adapter.notifyItemRemoved(pos);
        if (refreshChecklist != null) refreshChecklist.run();
        persistImmediate();
    }

    /** Whether the app is one of the pins Done will save — what its tick and chip show. */
    private boolean isPinned(@NonNull LauncherAppEntry entry) {
        String stable = entry.appRef.stableId();
        for (PinnedItem item : orderedSelected) {
            if (stable.equals(stableIdForPinnedItem(item))) return true;
        }
        return false;
    }

    private void persistImmediate() {
        if (folderMode[0]) return;
        persist();
        if (onSaved != null) onSaved.run();
    }

    private void persist() {
        wrote = true;
        List<PinnedItem> result = new ArrayList<>();
        if (folderMode[0]) {
            // Collapse all selected app pins into one folder, preserving existing folders.
            PinnedFolderItem folder = new PinnedFolderItem(newFolderId(), context.getString(R.string.folder_unnamed));
            for (PinnedItem item : orderedSelected) {
                if (item instanceof PinnedFolderItem) {
                    result.add(clonePinnedItem(item));
                } else if (item instanceof PinnedAppItem) {
                    PinnedAppItem app = (PinnedAppItem) item;
                    folder.apps.add(new PinnedAppItem(app.appRef.copy()));
                }
            }
            if (!folder.apps.isEmpty()) result.add(folder);
        } else {
            for (PinnedItem item : orderedSelected) {
                if (item != null) result.add(clonePinnedItem(item));
            }
        }
        repository.savePinnedItems(result);
    }

    private String newFolderId() {
        // Avoids java.util.UUID (deterministic-friendly) — id only needs to be unique per save.
        return "f" + Long.toHexString(System.currentTimeMillis()) + Integer.toHexString(orderedSelected.size());
    }

    @NonNull
    private List<LauncherAppEntry> computeMostUsed() {
        List<LauncherAppEntry> candidates = new ArrayList<>();
        for (LauncherAppEntry entry : allApps) {
            if (!isPinned(entry)) candidates.add(entry);
        }
        List<LauncherAppEntry> ranked = usageStats.rankForAz(candidates);
        if (ranked.size() > MOST_USED_COUNT) {
            return new ArrayList<>(ranked.subList(0, MOST_USED_COUNT));
        }
        return ranked;
    }

    private boolean matches(@NonNull LauncherAppEntry entry, @NonNull String lowerQuery) {
        return entry.labelLower.contains(lowerQuery)
            || entry.packageLower.contains(lowerQuery)
            || entry.labelNormalized.contains(lowerQuery);
    }

    // ---- adapters ----------------------------------------------------------

    /** Full apps checklist (icon + label + checkbox). */
    private final class AppsAdapter extends BaseAdapter {
        private final List<LauncherAppEntry> items;

        AppsAdapter(@NonNull List<LauncherAppEntry> items) {
            this.items = items;
        }

        @Override public int getCount() { return items.size(); }
        @Override public Object getItem(int position) { return items.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override
        public View getView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
            LinearLayout row;
            if (convertView instanceof LinearLayout) {
                row = (LinearLayout) convertView;
            } else {
                row = appRow();
            }
            LauncherAppEntry entry = items.get(position);
            ImageView icon = (ImageView) row.getChildAt(0);
            TextView label = (TextView) row.getChildAt(1);
            MaterialCheckBox check = (MaterialCheckBox) row.getChildAt(2);
            icon.setImageDrawable(LauncherAppDataProvider.artworkFor(context, entry));
            label.setText(entry.label);
            check.setChecked(isPinned(entry));
            row.setBackground(check.isChecked() ? M3.surface(context,
                com.google.android.material.R.attr.shapeAppearanceCornerMedium,
                M3.color(context, com.google.android.material.R.attr.colorSecondaryContainer,
                    com.google.android.material.R.color.m3_sys_color_dark_secondary_container))
                : null);
            return row;
        }

        private LinearLayout appRow() {
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(dp(52));
            row.setPadding(dp(12), dp(4), dp(12), dp(4));
            ImageView icon = new ImageView(context);
            row.addView(icon, new LinearLayout.LayoutParams(dp(30), dp(30)));
            TextView label = new TextView(context);
            M3.textAppearance(label, com.google.android.material.R.attr.textAppearanceBodyLarge);
            label.setTextColor(colorText);
            label.setSingleLine(true);
            label.setPaddingRelative(dp(14), 0, dp(8), 0);
            row.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            MaterialCheckBox check = new MaterialCheckBox(context);
            check.setClickable(false);
            check.setFocusable(false);
            row.addView(check, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return row;
        }
    }

    /** Pinned order list (icon + label + drag handle + delete), drag-to-reorder & swipe-to-delete. */
    private final class PinnedOrderAdapter extends RecyclerView.Adapter<PinnedOrderAdapter.Holder> {
        @Nullable ItemTouchHelper touchHelper;

        final class Holder extends RecyclerView.ViewHolder {
            final ImageView dragHandle;
            final ImageView icon;
            final TextView label;
            final MaterialButton delete;

            Holder(@NonNull LinearLayout row) {
                super(row);
                dragHandle = (ImageView) row.getChildAt(0);
                icon = (ImageView) row.getChildAt(1);
                label = (TextView) row.getChildAt(2);
                delete = (MaterialButton) row.getChildAt(3);
            }
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(dp(48));
            row.setPadding(dp(10), dp(2), dp(10), dp(2));
            row.setLayoutParams(new RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            ImageView handle = new ImageView(context);
            handle.setImageResource(R.drawable.ic_rl_drag_grip);
            handle.setColorFilter(colorSubtle);
            row.addView(handle, new LinearLayout.LayoutParams(dp(24), dp(24)));

            ImageView icon = new ImageView(context);
            LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(28), dp(28));
            iconParams.setMargins(dp(8), 0, 0, 0);
            row.addView(icon, iconParams);

            TextView label = new TextView(context);
            M3.textAppearance(label, com.google.android.material.R.attr.textAppearanceBodyLarge);
            label.setTextColor(colorText);
            label.setSingleLine(true);
            label.setPaddingRelative(dp(12), 0, dp(8), 0);
            row.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            MaterialButton delete = new MaterialButton(context, null,
                com.google.android.material.R.attr.materialIconButtonStyle);
            delete.setIconResource(R.drawable.ic_delete_sweep_24);
            delete.setIconTint(ColorStateList.valueOf(colorSubtle));
            delete.setContentDescription(context.getString(R.string.pinned_editor_remove));
            row.addView(delete, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            return new Holder(row);
        }

        @SuppressWarnings("ClickableViewAccessibility")
        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            PinnedItem item = orderedSelected.get(position);
            holder.icon.setImageDrawable(iconForPinned(item));
            holder.label.setText(labelForPinned(item));
            holder.delete.setOnClickListener(v -> {
                int pos = holder.getAdapterPosition();
                if (pos >= 0 && pos < orderedSelected.size()) removeAt(pos, this);
            });
            holder.dragHandle.setOnTouchListener((v, event) -> {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN && touchHelper != null) {
                    touchHelper.startDrag(holder);
                }
                return false;
            });
        }

        @Override
        public int getItemCount() {
            return orderedSelected.size();
        }
    }

    // ---- helpers -----------------------------------------------------------

    @Nullable
    private Drawable iconForPinned(@NonNull PinnedItem item) {
        if (item instanceof PinnedAppItem) {
            LauncherAppEntry entry = appByStableId.get(((PinnedAppItem) item).appRef.stableId());
            return LauncherAppDataProvider.artworkFor(context, entry);
        }
        Drawable folder = ContextCompat.getDrawable(context, R.drawable.ic_folder_24);
        if (folder != null) folder.setTint(colorAccent);
        return folder;
    }

    @NonNull
    private String labelForPinned(@NonNull PinnedItem item) {
        if (item instanceof PinnedAppItem) {
            LauncherAppEntry entry = appByStableId.get(((PinnedAppItem) item).appRef.stableId());
            if (entry != null) return entry.label;
            AppRef ref = ((PinnedAppItem) item).appRef;
            // Every Linux app has the same package: its file's name tells it from the others.
            return com.termux.app.x11.X11Apps.isLinuxApp(ref)
                ? com.termux.app.x11.X11Apps.desktopFileNameOf(com.termux.app.x11.X11Apps.desktopId(ref))
                : ref.packageName;
        }
        if (item instanceof PinnedFolderItem) {
            String title = ((PinnedFolderItem) item).title;
            return title == null || title.isEmpty() ? context.getString(R.string.folder_unnamed) : title;
        }
        return "";
    }

    private TextView sectionHeader(@NonNull String text) {
        return sectionHeader(text, 0);
    }

    private TextView sectionHeader(@NonNull String text, int topPad) {
        TextView header = textView(text,
            com.google.android.material.R.attr.textAppearanceTitleSmall, colorText, true);
        header.setPadding(0, topPad, 0, dp(8));
        return header;
    }

    private TextView textView(@NonNull String text, int textAppearanceAttr, int color,
                              boolean allCaps) {
        TextView tv = new TextView(context);
        tv.setText(text);
        M3.textAppearance(tv, textAppearanceAttr);
        tv.setTextColor(color);
        tv.setAllCaps(allCaps);
        return tv;
    }

    /** The grouped-list surface the pinned order and the apps list sit on. */
    @NonNull
    private MaterialShapeDrawable listSurface() {
        return M3.surface(context, com.google.android.material.R.attr.shapeAppearanceCornerLarge,
            M3.surfaceContainer(context));
    }

    @NonNull
    private MaterialButton textButton(@NonNull String text) {
        MaterialButton button = new MaterialButton(context, null,
            androidx.appcompat.R.attr.borderlessButtonStyle);
        button.setText(text);
        return button;
    }

    private int dp(int value) {
        return Math.round(value * density);
    }

    @Nullable
    private static String stableIdForPinnedItem(@Nullable PinnedItem item) {
        if (item instanceof PinnedAppItem) return ((PinnedAppItem) item).appRef.stableId();
        if (item instanceof PinnedFolderItem) return "folder:" + ((PinnedFolderItem) item).id;
        return null;
    }

    private static void removePinnedByStableId(@NonNull List<PinnedItem> items, @NonNull String stableId) {
        for (int i = items.size() - 1; i >= 0; i--) {
            if (stableId.equals(stableIdForPinnedItem(items.get(i)))) items.remove(i);
        }
    }

    @NonNull
    private static PinnedItem clonePinnedItem(@NonNull PinnedItem item) {
        if (item instanceof PinnedAppItem) {
            PinnedAppItem app = (PinnedAppItem) item;
            return new PinnedAppItem(app.appRef.copy(), app.iconOverride);
        }
        if (item instanceof PinnedFolderItem) {
            PinnedFolderItem folder = (PinnedFolderItem) item;
            PinnedFolderItem copy = folder.emptyCopy(folder.id);
            for (PinnedAppItem folderApp : folder.apps) {
                copy.apps.add(new PinnedAppItem(
                    folderApp.appRef.copy(), folderApp.iconOverride));
            }
            return copy;
        }
        return item;
    }
}
