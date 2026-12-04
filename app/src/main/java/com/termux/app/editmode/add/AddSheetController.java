package com.termux.app.editmode.add;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.button.MaterialButton;
import com.termux.R;
import com.termux.app.editmode.EditModeController;
import com.termux.app.launcher.widget.WidgetAddSource;
import com.termux.app.launcher.widget.WidgetAppGroup;
import com.termux.app.launcher.widget.WidgetPickerAdapter;
import com.termux.app.launcher.widget.WidgetPickerSheetView;
import com.termux.app.launcher.widget.WidgetProviderItem;
import com.termux.app.surfaces.EditSurfaceLook;
import com.termux.app.things.AddItem;
import com.termux.app.things.AddTarget;
import com.termux.app.things.Thing;
import com.termux.app.things.ThingProvider;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The one Add sheet: widgets, Dock buttons, apps and pages in one list of sections with a search.
 * It opens on the section that fits the selection (or the replaced thing), a tap adds, and a
 * hold carries a widget onto the page; in replace mode it keeps the replaced thing's place, size
 * and row by handing the pick to the target with {@code replacing}. The sheet is the widget
 * picker's own shell (slide, scrim, glass, search) living in edit mode's layer, so it shows from
 * any page, Home or a Workspace.
 */
public final class AddSheetController implements EditModeController.AddSheet {

    /** What the sheet needs from the activity. */
    public interface Host {
        @NonNull Context context();

        /** Edit mode's layer; null while there is none (the sheet does nothing). */
        @Nullable ViewGroup layer();

        @Nullable EditSurfaceLook.Glass glass();

        /** Home's widget pane, or null where there is none (then Widgets shows an unavailable note). */
        @Nullable WidgetAddSource widgets();

        /** The Dock's catalogue for the bar in front, one entry each. */
        @NonNull List<AddItem> dockItems();

        /** Every app, by name. */
        @NonNull List<AddItem> apps();

        @Nullable Drawable iconOf(@NonNull AddItem item);

        @NonNull List<ThingProvider> providers();

        @Nullable ThingProvider providerOf(@Nullable String thingId);

        /** Selects the thing a pick made. */
        void select(@NonNull String thingId);

        /** The system keyboard for the search field (its owner), or let go with null. */
        void searchFocus(@Nullable View editor);

        /** Told when the Look changes while the sheet is open, so the glass is asked for again; null stops. */
        void listenLook(@Nullable Runnable changed);

        /** A line in the sheet's own words (a pick that could not be placed). */
        default void notice(@NonNull String message) { }
    }

    private final Host mHost;
    /** Extra targets beyond the providers that implement {@link AddTarget} (the pages view, for one). */
    private final List<AddTarget> mExtraTargets = new ArrayList<>();

    @Nullable private WidgetPickerSheetView mView;
    @Nullable private AddEntryAdapter mEntries;
    @Nullable private String mReplacing;
    @Nullable private String mContextThing;
    @NonNull private AddSheetPolicy.Section mSection = AddSheetPolicy.Section.WIDGETS;
    @NonNull private String mQuery = "";
    @NonNull private List<AddSheetPolicy.Section> mSections = Collections.emptyList();
    private final List<MaterialButton> mChips = new ArrayList<>();
    private boolean mWidgetCatalogue;
    private final Runnable mLookChanged = () -> {
        if (mView != null) mView.redress();
    };

    public AddSheetController(@NonNull Host host) {
        mHost = host;
    }

    /** A target that is not a registered provider; the sheet asks it as it asks the others. */
    public void addTarget(@NonNull AddTarget target) {
        if (!mExtraTargets.contains(target)) mExtraTargets.add(target);
    }

    public boolean isOpen() {
        return mView != null && mView.isOpen();
    }

    @Override
    public void open(@Nullable Thing selected, @Nullable String replacing) {
        ViewGroup layer = mHost.layer();
        if (layer == null) return;
        WidgetPickerSheetView view = ensureView(layer);
        mReplacing = replacing;
        mContextThing = replacing != null ? replacing : selected == null ? null : selected.id;
        mQuery = "";
        if (view.isOpen()) view.close();
        mSections = AddSheetPolicy.sections(replacing);
        mSection = replacing != null ? mSections.get(0)
            : AddSheetPolicy.opening(selected == null ? null : selected.id, selected == null ? null : selected.kind);
        view.setAddMode(true);
        buildChips(view);
        view.setSheetGlass(mHost.glass());
        view.setTitleText(view.getContext().getString(replacing == null ? R.string.add_sheet_title
            : R.string.add_sheet_replace_title));
        view.setReducedMotion(false);
        view.open();
        mHost.listenLook(mLookChanged);
        showSection(mSection);
    }

    @Override
    public boolean back() {
        if (!isOpen()) return false;
        mView.close();
        return true;
    }

    @Override
    public void close() {
        if (mView == null) return;
        WidgetAddSource widgets = mHost.widgets();
        if (widgets != null) widgets.cancelCatalog();
        mView.closeImmediate();
        mHost.listenLook(null);
    }

    // ---------------------------------------------------------------- the view

    @NonNull
    private WidgetPickerSheetView ensureView(@NonNull ViewGroup layer) {
        if (mView != null && mView.getParent() == layer) return mView;
        if (mView != null && mView.getParent() instanceof ViewGroup) {
            ((ViewGroup) mView.getParent()).removeView(mView);
        }
        WidgetPickerSheetView view = new WidgetPickerSheetView(mHost.context(),
            new WidgetPickerAdapter.Listener() {
                @Override public void onProviderSelected(@NonNull WidgetProviderItem item) {
                    pick(widgetItem(item));
                }

                @Override public void onProviderHeld(@NonNull WidgetProviderItem item, @NonNull View card,
                                                     float rawX, float rawY) {
                    carry(item, card, rawX, rawY);
                }
            });
        view.setSearchFocusListener(mHost::searchFocus);
        view.setQueryListener(query -> {
            mQuery = query;
            if (mSection != AddSheetPolicy.Section.WIDGETS) showEntries();
        });
        view.setOnCloseListener(this::released);
        layer.addView(view, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        mEntries = new AddEntryAdapter(this::pick, mHost::iconOf);
        mView = view;
        return view;
    }

    /** The sheet has closed, however: nothing is loading and the Look is no longer followed. */
    private void released() {
        WidgetAddSource widgets = mHost.widgets();
        if (widgets != null) widgets.cancelCatalog();
        mHost.listenLook(null);
    }

    private void buildChips(@NonNull WidgetPickerSheetView view) {
        ViewGroup bar = view.sectionBar();
        bar.removeAllViews();
        mChips.clear();
        Context context = view.getContext();
        // A single section needs no chip row.
        bar.setVisibility(mSections.size() > 1 ? View.VISIBLE : View.GONE);
        for (AddSheetPolicy.Section section : mSections) {
            MaterialButton chip = new MaterialButton(context, null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle);
            chip.setText(sectionName(context, section));
            chip.setSingleLine(true);
            chip.setMinWidth(0);
            chip.setMinimumWidth(0);
            chip.setOnClickListener(v -> showSection(section));
            chip.setTag(section);
            mChips.add(chip);
            bar.addView(chip, new android.widget.LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
    }

    private static int sectionName(@NonNull AddSheetPolicy.Section section) {
        switch (section) {
            case DOCK: return R.string.add_section_dock;
            case APPS: return R.string.add_section_apps;
            case PAGES: return R.string.add_section_pages;
            default: return R.string.add_section_widgets;
        }
    }

    @NonNull
    private static String sectionName(@NonNull Context context, @NonNull AddSheetPolicy.Section section) {
        return context.getString(sectionName(section));
    }

    private void showSection(@NonNull AddSheetPolicy.Section section) {
        WidgetPickerSheetView view = mView;
        if (view == null) return;
        mSection = section;
        for (MaterialButton chip : mChips) {
            chip.setChecked(chip.getTag() == section);
            chip.setAlpha(chip.getTag() == section ? 1f : 0.7f);
        }
        WidgetAddSource widgets = mHost.widgets();
        if (widgets != null && mWidgetCatalogue) widgets.cancelCatalog();
        if (section == AddSheetPolicy.Section.WIDGETS && widgets != null) {
            mWidgetCatalogue = true;
            view.hideNotice();
            view.list().setAdapter(view.adapter());
            view.adapter().setPreviewLoader(widgets.previews());
            view.adapter().setFitPredicate(item -> widgets.fits(item, mReplacing));
            view.adapter().setQuery(mQuery);
            view.showLoading();
            widgets.loadCatalog(mReplacing, new WidgetAddSource.Catalog() {
                @Override public void onSections(@NonNull List<WidgetAppGroup> sections) {
                    if (mSection == AddSheetPolicy.Section.WIDGETS) view.showSections(sections);
                }

                @Override public void onGroups(@NonNull List<WidgetAppGroup> groups) {
                    if (mSection != AddSheetPolicy.Section.WIDGETS) return;
                    view.showCatalog(groups);
                    view.hideNotice();
                    if (groups.isEmpty()) {
                        view.showNotice(view.getContext().getString(R.string.add_nothing_fits));
                    }
                }
            });
            return;
        }
        mWidgetCatalogue = false;
        view.list().setAdapter(mEntries);
        showEntries();
    }

    private void showEntries() {
        WidgetPickerSheetView view = mView;
        AddEntryAdapter entries = mEntries;
        if (view == null || entries == null) return;
        Context context = view.getContext();
        List<AddItem> items = AddSheetPolicy.filter(itemsOf(mSection, context), mQuery);
        List<AddItem> placeable = new ArrayList<>(items.size());
        for (AddItem item : items) if (targetFor(item) != null) placeable.add(item);
        entries.submit(placeable);
        if (mSection == AddSheetPolicy.Section.WIDGETS) {
            view.showNotice(context.getString(R.string.add_widgets_unavailable));
        } else if (placeable.isEmpty()) {
            view.showNotice(context.getString(mQuery.isEmpty() ? R.string.add_nothing_fits
                : R.string.widget_picker_no_matches));
        } else {
            view.hideNotice();
        }
    }

    @NonNull
    private List<AddItem> itemsOf(@NonNull AddSheetPolicy.Section section, @NonNull Context context) {
        switch (section) {
            case DOCK: return mHost.dockItems();
            case APPS: return mHost.apps();
            case PAGES:
                List<AddItem> pages = new ArrayList<>(2);
                pages.add(new AddItem(AddItem.KIND_PAGE, AddSheetPolicy.PAGE_HOME,
                    context.getString(R.string.add_page_home), null));
                pages.add(new AddItem(AddItem.KIND_PAGE, AddSheetPolicy.PAGE_WORKSPACE,
                    context.getString(R.string.add_page_workspace), null));
                return pages;
            default: return Collections.emptyList();
        }
    }

    // ---------------------------------------------------------------- placing

    @NonNull
    private static AddItem widgetItem(@NonNull WidgetProviderItem item) {
        String key = item.builtinKind != null ? "builtin:" + item.builtinKind
            : item.info != null ? item.info.provider.flattenToString() + "#" + item.profileSerial
            : item.label;
        return new AddItem(AddItem.KIND_WIDGET, key, item.label, item);
    }

    /**
     * The target that takes {@code item}: the one that owns the thing the sheet was opened on
     * first (a Dock selected offers its entries to the Dock), then the others in turn; null when
     * none can.
     */
    @Nullable
    AddTarget targetFor(@NonNull AddItem item) {
        List<AddTarget> ordered = orderedTargets();
        for (AddTarget target : ordered) {
            if (target.canPlace(item, mReplacing)) return target;
        }
        return null;
    }

    @NonNull
    private List<AddTarget> orderedTargets() {
        List<AddTarget> out = new ArrayList<>();
        ThingProvider owner = mHost.providerOf(mContextThing);
        if (owner instanceof AddTarget) out.add((AddTarget) owner);
        for (ThingProvider provider : mHost.providers()) {
            if (provider instanceof AddTarget && !out.contains(provider)) out.add((AddTarget) provider);
        }
        for (AddTarget target : mExtraTargets) if (!out.contains(target)) out.add(target);
        return out;
    }

    private void pick(@NonNull AddItem item) {
        AddTarget target = targetFor(item);
        if (target == null) {
            Context context = mHost.context();
            mHost.notice(context.getString(R.string.add_nothing_fits));
            return;
        }
        String placed = target.place(item, mReplacing);
        if (placed == null) return;
        if (mView != null) mView.close();
        mHost.select(placed);
    }

    /** A hold on a widget row: carried onto the page when Home is in front, else it is a tap. */
    private void carry(@NonNull WidgetProviderItem item, @NonNull View card, float rawX, float rawY) {
        WidgetAddSource widgets = mHost.widgets();
        WidgetPickerSheetView view = mView;
        if (widgets == null || view == null || mReplacing != null || !widgets.canCarry()) {
            pick(widgetItem(item));
            return;
        }
        if (!widgets.beginCarry(item, card, rawX, rawY)) return;
        view.forwardCarryTo(widgets.carryTarget());
    }
}
