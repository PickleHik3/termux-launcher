package com.termux.app.editmode.add;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;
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

        /**
         * A screen point carried over edit mode's miniature as the desktop's own point, into
         * {@code out}; false where it is off the picture (a release there places nothing). The
         * identity where the desktop is drawn at full size.
         */
        default boolean toDesktop(float rawX, float rawY, @NonNull float[] out) {
            out[0] = rawX;
            out[1] = rawY;
            return true;
        }
    }

    private final Host mHost;
    /** What adds pages as steps of edit mode's Undo, asked before any other target while it is registered. */
    @Nullable private AddTarget mPagesTarget;
    /** The entry a hold carried out of the sheet, and the target that has it under the finger. */
    @Nullable private AddItem mCarried;
    @Nullable private AddTarget mCarryTarget;
    /** The targets a carry is offered to, in order, worked out once when the hold begins. */
    private final List<AddTarget> mCarryOrder = new ArrayList<>();
    @Nullable private View mGhost;
    private final int[] mViewLocation = new int[2];
    /** Whether the widget catalogue has arrived since the Widgets section was last opened. */
    private boolean mWidgetsLoaded;
    /** A refusal from Home said in the sheet while it is open, else as edit mode's notice. */
    private final java.util.function.Consumer<String> mNotices = this::say;

    private void say(@NonNull String message) {
        WidgetPickerSheetView view = mView;
        if (view != null && view.isOpen()) view.showNotice(message);
        else mHost.notice(message);
    }

    @Nullable private WidgetPickerSheetView mView;
    @Nullable private AddEntryAdapter mEntries;
    /** The list's layout: one entry a line. */
    @Nullable private androidx.recyclerview.widget.RecyclerView.LayoutManager mLinear;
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

    /**
     * What adds a Home page or a Workspace as a step of edit mode's Undo; null leaves it to the
     * things that take pages themselves.
     */
    public void setPagesTarget(@Nullable AddTarget target) {
        mPagesTarget = target;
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
        // A section the sheet does not offer here (the Dock's, while adding): the first one.
        if (!mSections.contains(mSection)) mSection = mSections.get(0);
        view.setAddMode(true);
        buildChips(view);
        view.setSheetGlass(mHost.glass());
        view.setTitleText(view.getContext().getString(replacing == null ? R.string.add_sheet_title
            : R.string.add_sheet_replace_title));
        view.setReducedMotion(false);
        WidgetAddSource widgets = mHost.widgets();
        if (widgets != null) widgets.noticesTo(mNotices);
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
        endCarry();
        // The list is made anew for each visit: kept, its tiles would hold the wallpaper's frames.
        mShelfWidgets.clear();
        mShelfFrame = null;
        mShelfFlow = null;
        mShelfSearch = null;
        mShelfChips = null;
        mShelfChipScroll = null;
        mShelfChipsShown = null;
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
            else widgetNotice();
        });
        view.setOnCloseListener(this::released);
        view.setOnInked(this::inkEntries);
        layer.addView(view, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        AddEntryAdapter.Listener entryListener = new AddEntryAdapter.Listener() {
            @Override public void onPick(@NonNull AddItem item) {
                pick(item);
            }

            @Override public void onHold(@NonNull AddItem item, float rawX, float rawY) {
                hold(item, rawX, rawY);
            }
        };
        mEntries = new AddEntryAdapter(entryListener, mHost::iconOf);
        mLinear = view.list().getLayoutManager();
        mView = view;
        return view;
    }

    /** The sheet has closed, however: nothing is loading and the Look is no longer followed. */
    private void released() {
        endCarry();
        // A close that a reopen overtook (open() closes the old sheet first) lets go of nothing.
        if (mView == null || !mView.isOpen()) {
            for (AddTarget target : orderedTargets()) target.sheetClosed();
        }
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
        com.termux.app.editmode.ChipFit.even(bar, false);
        for (AddSheetPolicy.Section section : mSections) {
            MaterialButton chip = new MaterialButton(context, null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle);
            chip.setText(sectionName(context, section));
            chip.setMinWidth(0);
            chip.setMinimumWidth(0);
            // The outlined button's 24dp sides leave a quarter-row chip half its width for text.
            int side = Math.round(CHIP_SIDE_PADDING_DP * context.getResources().getDisplayMetrics().density);
            chip.setPaddingRelative(side, chip.getPaddingTop(), side, chip.getPaddingBottom());
            // Four chips share the row: a long word or a large font shrinks to fit, never clips.
            com.termux.app.editmode.ChipFit.apply(chip, CHIP_MIN_SP, CHIP_MAX_SP);
            chip.setOnClickListener(v -> showSection(section));
            chip.setTag(section);
            mChipInk = WidgetPickerSheetView.themeInk(chip.getTextColors());
            mChipOutline = WidgetPickerSheetView.themeInk(chip.getStrokeColor());
            mChips.add(chip);
            bar.addView(chip, new android.widget.LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
    }

    /** A chip's own ink and outline, as the theme has them. */
    @androidx.annotation.ColorInt private int mChipInk, mChipOutline;
    /** How strong the chips are that are not chosen. */
    private static final int CHIP_REST_ALPHA = 0xB3;

    /** The chips and the entries stand on the sheet's glass: they are written in what reads there. */
    private void inkEntries() {
        WidgetPickerSheetView view = mView;
        if (view == null) return;
        for (MaterialButton chip : mChips) {
            int alpha = chip.getTag() == mSection ? 0xFF : CHIP_REST_ALPHA;
            chip.setTextColor(view.ink(androidx.core.graphics.ColorUtils.setAlphaComponent(mChipInk, alpha)));
            chip.setStrokeColor(android.content.res.ColorStateList.valueOf(
                androidx.core.graphics.ColorUtils.setAlphaComponent(mChipOutline, alpha)));
        }
        if (mEntries != null) {
            mEntries.setInk(view.ink(com.termux.app.material.M3.onSurface(view.getContext())));
        }
    }

    /** The section chips' text sizes: they start at the Material button's 14sp and shrink to 9sp. */
    private static final int CHIP_MAX_SP = 14;
    private static final int CHIP_MIN_SP = 9;
    /** The section chips' side padding: enough to clear the outline's curve. */
    private static final int CHIP_SIDE_PADDING_DP = 8;

    private static int sectionName(@NonNull AddSheetPolicy.Section section) {
        switch (section) {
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
        view.setSearchHint(view.getContext().getString(AddSheetPolicy.searchHint(section)));
        view.setSearchShown(AddSheetPolicy.searchable(section));
        for (MaterialButton chip : mChips) {
            chip.setChecked(chip.getTag() == section);
        }
        inkEntries();
        WidgetAddSource widgets = mHost.widgets();
        if (widgets != null && mWidgetCatalogue) widgets.cancelCatalog();
        if (section == AddSheetPolicy.Section.WIDGETS && widgets != null) {
            mWidgetCatalogue = true;
            mWidgetsLoaded = false;
            view.hideNotice();
            layoutOf(view, mLinear);
            view.list().setAdapter(view.adapter());
            view.adapter().setPreviewLoader(widgets.previews());
            // A row is live when some place takes it: the question a pick asks.
            view.adapter().setFitPredicate(item -> targetFor(widgetItem(item)) != null);
            view.adapter().setQuery(mQuery);
            view.showLoading();
            widgets.loadCatalog(mReplacing, new WidgetAddSource.Catalog() {
                @Override public void onSections(@NonNull List<WidgetAppGroup> sections) {
                    if (mSection == AddSheetPolicy.Section.WIDGETS) view.showSections(sections);
                }

                @Override public void onGroups(@NonNull List<WidgetAppGroup> groups) {
                    if (mSection != AddSheetPolicy.Section.WIDGETS) return;
                    view.showCatalog(groups);
                    mWidgetsLoaded = true;
                    mWidgetsEmpty = groups.isEmpty();
                    widgetNotice();
                }
            });
            return;
        }
        mWidgetCatalogue = false;
        layoutOf(view, mLinear);
        view.list().setAdapter(mEntries);
        showEntries();
    }

    /** Puts {@code layout} on the list when it is not already there. */
    private static void layoutOf(@NonNull WidgetPickerSheetView view,
                                 @Nullable androidx.recyclerview.widget.RecyclerView.LayoutManager layout) {
        if (layout != null && view.list().getLayoutManager() != layout) view.list().setLayoutManager(layout);
    }

    /** Whether the catalogue that arrived holds no widget at all. */
    private boolean mWidgetsEmpty;

    /**
     * The Widgets section's line once the catalogue is in: why the list is empty (no widgets, a
     * search that found nothing, nothing that fits the place or the grid), or none.
     */
    private void widgetNotice() {
        WidgetPickerSheetView view = mView;
        if (view == null || mSection != AddSheetPolicy.Section.WIDGETS || !mWidgetsLoaded) return;
        Context context = view.getContext();
        WidgetPickerAdapter adapter = view.adapter();
        if (mWidgetsEmpty) {
            view.showNotice(context.getString(R.string.widget_picker_empty));
        } else if (adapter.searchFoundNothing()) {
            view.showNotice(context.getString(R.string.widget_picker_no_matches));
        } else if (!adapter.anyProviderFits()) {
            view.showNotice(context.getString(mReplacing != null ? R.string.add_nothing_fits
                : R.string.widget_picker_grid_full));
        } else {
            view.hideNotice();
        }
    }

    /** The line for a search that found nothing, in the section's own words. */
    @androidx.annotation.StringRes
    static int noMatchesText(@NonNull AddSheetPolicy.Section section) {
        switch (section) {
            case APPS: return R.string.add_apps_no_matches;
            case PAGES: return R.string.add_pages_no_matches;
            default: return R.string.widget_picker_no_matches;
        }
    }

    private void showEntries() {
        WidgetPickerSheetView view = mView;
        AddEntryAdapter entries = mEntries;
        if (view == null || entries == null) return;
        Context context = view.getContext();
        String query = AddSheetPolicy.searchable(mSection) ? mQuery : "";
        List<AddItem> items = AddSheetPolicy.filter(itemsOf(mSection, context), query);
        List<AddItem> placeable = new ArrayList<>(items.size());
        for (AddItem item : items) if (targetFor(item) != null) placeable.add(item);
        entries.submit(placeable);
        if (mSection == AddSheetPolicy.Section.WIDGETS) {
            view.showNotice(context.getString(R.string.add_widgets_unavailable));
        } else if (placeable.isEmpty()) {
            view.showNotice(context.getString(query.isEmpty() ? R.string.add_nothing_fits
                : noMatchesText(mSection)));
        } else {
            view.hideNotice();
        }
    }

    @NonNull
    private List<AddItem> itemsOf(@NonNull AddSheetPolicy.Section section, @NonNull Context context) {
        switch (section) {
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
        if (mPagesTarget != null) out.add(mPagesTarget);
        ThingProvider owner = mHost.providerOf(mContextThing);
        if (owner instanceof AddTarget) out.add((AddTarget) owner);
        for (ThingProvider provider : mHost.providers()) {
            if (provider instanceof AddTarget && !out.contains(provider)) out.add((AddTarget) provider);
        }
        return out;
    }

    private void pick(@NonNull AddItem item) {
        AddTarget target = targetFor(item);
        if (target == null) {
            Context context = mHost.context();
            mNotices.accept(context.getString(R.string.add_nothing_fits));
            return;
        }
        String placed = target.place(item, mReplacing);
        if (placed == null) {
            // A pick the target finishes in a form of its own: the sheet steps aside for the form.
            if (target.handedOn() && mView != null) mView.close();
            return;
        }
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
        float[] point = mPoint;
        if (!mHost.toDesktop(rawX, rawY, point)) point = new float[] {rawX, rawY};
        if (!widgets.beginCarry(item, card, point[0], point[1])) return;
        View pane = widgets.carryTarget();
        // The pane reads the finger in the desktop's own coordinates: each event is carried
        // through the miniature, and a release off the picture is a cancel (it places nothing).
        view.forwardCarryTo(event -> {
            float[] at = mPoint;
            boolean in = mHost.toDesktop(event.getRawX(), event.getRawY(), at);
            int action = event.getActionMasked();
            if (!in && action == MotionEvent.ACTION_UP) action = MotionEvent.ACTION_CANCEL;
            MotionEvent mapped = MotionEvent.obtain(event.getDownTime(), event.getEventTime(), action,
                at[0], at[1], event.getMetaState());
            pane.getLocationOnScreen(mPaneAt);
            mapped.offsetLocation(-mPaneAt[0], -mPaneAt[1]);
            pane.dispatchTouchEvent(mapped);
            mapped.recycle();
        });
    }

    @NonNull private final float[] mPoint = new float[2];
    @NonNull private final int[] mPaneAt = new int[2];

    // ---------------------------------------------------------------- carrying an entry

    /**
     * A hold on a Dock entry or an app: the sheet steps aside and the entry follows the finger to
     * the place under it (the Dock, Home), the way a widget is carried. A page has no place to be
     * carried to, and replace mode keeps the replaced thing's place: there a hold is a tap.
     */
    private void hold(@NonNull AddItem item, float rawX, float rawY) {
        WidgetPickerSheetView view = mView;
        if (view == null || mReplacing != null || AddItem.KIND_PAGE.equals(item.kind)
            || targetFor(item) == null) {
            pick(item);
            return;
        }
        endCarry();
        mCarried = item;
        carryOrder(mCarryOrder);
        showGhost(view, item);
        view.forwardCarryTo(this::carryEvent);
        carryBegan(item);
        carryMove(rawX, rawY);
    }

    /**
     * The carried entry's picture goes over the whole of edit mode, not inside the sheet or the
     * table it came from: it follows the finger out of them and onto its place.
     */
    private void showGhost(@NonNull ViewGroup fallback, @NonNull AddItem item) {
        ViewGroup layer = mHost.layer();
        ViewGroup parent = layer != null ? layer : fallback;
        android.widget.TextView ghost = ghost(parent.getContext(), item);
        mGhost = ghost;
        parent.addView(ghost);
    }

    /** The widget held on the shelf; its place there stands faint until it is let go. */
    @Nullable private DockShelfFlow.WidgetTile mLiftedWidget;
    /** Where on the lifted widget the finger holds it, px; NaN for a picture held by its middle. */
    private float mGrabX = Float.NaN;
    private float mGrabY = Float.NaN;

    /**
     * A widget comes off the shelf at the size it will stand on the Dock, held at the same part of it as in
     * its tile, so it is under the finger from the first moment.
     */
    private void liftWidget(@NonNull ViewGroup fallback, @NonNull AddTarget target, @NonNull AddItem item,
                            @NonNull DockShelfFlow.WidgetTile widget, float rawX, float rawY) {
        ViewGroup layer = mHost.layer();
        ViewGroup parent = layer != null ? layer : fallback;
        android.graphics.Picture own = target.picture(item, 0);
        android.graphics.Picture picture = own != null ? own : widget.face.picture();
        // The tile itself comes up, on its glass and over a shadow, so it reads on any wallpaper.
        DockShelfFlow.WidgetFace ghost = new DockShelfFlow.WidgetFace(parent.getContext(), picture, target.pictureInk());
        ghost.setGlass(target.pictureGround(DockShelfFlow.WidgetTile.CORNER_DP
            * parent.getResources().getDisplayMetrics().density, widget.face::leftPx));
        ghost.lift();
        ghost.setLayoutParams(new FrameLayout.LayoutParams(picture.getWidth(), picture.getHeight()));
        ghost.setVisibility(View.INVISIBLE);
        widget.face.getLocationOnScreen(mViewLocation);
        android.graphics.RectF stood = new android.graphics.RectF();
        widget.face.pictureBounds(stood);
        mGrabX = held(rawX - mViewLocation[0] - stood.left, stood.width(), picture.getWidth());
        mGrabY = held(rawY - mViewLocation[1] - stood.top, stood.height(), picture.getHeight());
        mLiftedWidth = picture.getWidth();
        mLiftedWidget = widget;
        widget.setAlpha(DockShelfFlow.STANDS_ALPHA);
        mGhost = ghost;
        parent.addView(ghost);
    }

    /** {@code at} of {@code size} as the same share of {@code next}. */
    private static float held(float at, float size, float next) {
        return size <= 0f ? next / 2f : Math.max(0f, Math.min(1f, at / size)) * next;
    }

    /** How wide what was lifted off the shelf is, px. */
    private float mLiftedWidth;

    private void carryEvent(@NonNull MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                carryMove(event.getRawX(), event.getRawY());
                break;
            case MotionEvent.ACTION_UP:
                carryDrop(event.getRawX(), event.getRawY());
                break;
            case MotionEvent.ACTION_CANCEL:
                endCarry();
                break;
            default:
                break;
        }
    }

    /** The targets a carry is offered to: those in front first, the one behind them (Home) last. */
    private void carryOrder(@NonNull List<AddTarget> out) {
        List<AddTarget> ordered = orderedTargets();
        out.clear();
        for (AddTarget target : ordered) if (!target.behind()) out.add(target);
        for (AddTarget target : ordered) if (target.behind()) out.add(target);
    }

    /** The targets are told as it is picked up: the Dock shows where it can go before the finger is there. */
    private void carryBegan(@NonNull AddItem item) {
        for (AddTarget target : mCarryOrder) if (target.canPlace(item, null)) target.carryBegan(item);
    }

    private void carryMove(float rawX, float rawY) {
        AddItem item = mCarried;
        if (item == null) return;
        AddTarget over = null;
        // Targets measure the desktop: the finger is carried through edit mode's miniature, and off
        // the picture no target is under it.
        float[] at = mPoint;
        boolean onPicture = mHost.toDesktop(middleX(rawX), rawY, at);
        // The order is the hold's; whether each still takes the entry is asked live.
        for (int i = 0; onPicture && i < mCarryOrder.size(); i++) {
            AddTarget target = mCarryOrder.get(i);
            if (target.canPlace(item, null) && target.carryOver(item, at[0], at[1])) {
                over = target;
                break;
            }
        }
        if (mCarryTarget != null && mCarryTarget != over) mCarryTarget.carryLeft(item);
        mCarryTarget = over;
        View ghost = mGhost;
        if (ghost == null || !(ghost.getParent() instanceof View)) return;
        // The picture stays under the finger all the way; over a target the target also marks
        // where it would land.
        ghost.setVisibility(View.VISIBLE);
        ((View) ghost.getParent()).getLocationOnScreen(mViewLocation);
        ghost.setTranslationX(rawX - mViewLocation[0] - (Float.isNaN(mGrabX) ? ghost.getWidth() / 2f : mGrabX));
        ghost.setTranslationY(rawY - mViewLocation[1] - (Float.isNaN(mGrabY) ? ghost.getHeight() / 2f : mGrabY));
    }

    /** The middle of what is carried, across: where it lands is read from there, wherever it is held. */
    private float middleX(float rawX) {
        return mLiftedWidget == null || Float.isNaN(mGrabX) ? rawX : rawX - mGrabX + mLiftedWidth / 2f;
    }

    private void carryDrop(float rawX, float rawY) {
        // The place is the one under the finger as it lifts, not the last one a move reached.
        carryMove(rawX, rawY);
        AddItem item = mCarried;
        AddTarget target = mCarryTarget;
        mCarryTarget = null;
        float[] at = mPoint;
        boolean onPicture = mHost.toDesktop(middleX(rawX), rawY, at);
        String placed = item == null || target == null || !onPicture ? null : target.dropAt(item, at[0], at[1]);
        endCarry();
        if (placed != null && target.picksDropped()) mHost.select(placed);
    }

    /** The carry is over, however: the target lets go of what it showed and the picture goes. */
    private void endCarry() {
        AddItem item = mCarried;
        AddTarget target = mCarryTarget;
        mCarried = null;
        mCarryTarget = null;
        if (item != null && target != null) target.carryLeft(item);
        // Every one that was told of the pick-up, whether or not the finger ever stood over it.
        if (item != null) for (AddTarget told : mCarryOrder) told.carryEnded(item);
        mCarryOrder.clear();
        if (mLiftedWidget != null) mLiftedWidget.setAlpha(1f);
        mLiftedWidget = null;
        mGrabX = Float.NaN;
        mGrabY = Float.NaN;
        View ghost = mGhost;
        mGhost = null;
        if (ghost != null && ghost.getParent() instanceof ViewGroup) {
            ((ViewGroup) ghost.getParent()).removeView(ghost);
        }
    }

    /** The carried entry's picture: its icon and name on a raised pill. */
    @NonNull
    private android.widget.TextView ghost(@NonNull Context context, @NonNull AddItem item) {
        float density = context.getResources().getDisplayMetrics().density;
        android.widget.TextView ghost = new android.widget.TextView(context);
        ghost.setText(item.label);
        ghost.setSingleLine(true);
        ghost.setTextColor(EditSurfaceLook.ink(context));
        int padH = Math.round(16 * density);
        int padV = Math.round(8 * density);
        ghost.setPadding(padH, padV, padH, padV);
        ghost.setGravity(android.view.Gravity.CENTER_VERTICAL);
        ghost.setCompoundDrawablePadding(Math.round(8 * density));
        Drawable icon = mHost.iconOf(item);
        if (icon != null) {
            Drawable.ConstantState state = icon.getConstantState();
            Drawable shown = state != null ? state.newDrawable().mutate() : icon;
            int size = Math.round(24 * density);
            shown.setBounds(0, 0, size, size);
            ghost.setCompoundDrawablesRelative(shown, null, null, null);
        }
        ghost.setBackground(EditSurfaceLook.raisedPill(context, false, 24 * density));
        ghost.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        ghost.setVisibility(View.INVISIBLE);
        return ghost;
    }

    // ---------------------------------------------------------------- Arrange's shelf

    /** What the table's search field holds. */
    @NonNull private String mShelfQuery = "";
    /** Where the chosen section is kept between visits: one small file of the table's own. */
    private static final String TABLE_PREFS = "dock_table";
    private static final String KEY_SECTION = "section";

    @Nullable
    private String keptSection() {
        return mHost.context().getSharedPreferences(TABLE_PREFS, Context.MODE_PRIVATE).getString(KEY_SECTION, null);
    }

    /** Shows the section {@code group}, kept for the next visit; the table is drawn again. */
    private void chooseSection(@NonNull String group) {
        if (!group.equals(keptSection())) {
            mHost.context().getSharedPreferences(TABLE_PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_SECTION, group).remove("folded").apply();
        }
        // Drawn again even when it was chosen already: a tap toggles a checkable chip off by itself.
        refreshShelf();
    }

    /**
     * The Dock's target: the provider that owns the Dock when it takes picks, else the one provider
     * that takes a Dock entry ({@code entries}, the Add sheet's Dock part). The thing named Dock is
     * edit mode's own, so its owner is never the Dock editor that places the entries.
     */
    @Nullable
    private AddTarget dockTarget(@NonNull List<AddItem> entries) {
        ThingProvider owner = mHost.providerOf(com.termux.app.things.ThingIds.DOCK);
        if (owner instanceof AddTarget) return (AddTarget) owner;
        for (ThingProvider provider : mHost.providers()) {
            if (!(provider instanceof AddTarget)) continue;
            for (int i = 0; i < entries.size(); i++) {
                if (AddItem.KIND_DOCK.equals(entries.get(i).kind)
                    && ((AddTarget) provider).canPlace(entries.get(i), null)) {
                    return (AddTarget) provider;
                }
            }
        }
        return null;
    }

    @Nullable
    private AddTarget dockTarget() {
        return dockTarget(mHost.dockItems());
    }

    /**
     * The Layout tab's table: a search field, then the Dock's catalogue section by section in one
     * fixed grid ({@link DockShelfFlow}). A tap on a heading folds its section. A tap on a tile
     * places it at the aimed cell or the first free place; a hold then drag carries it onto the
     * board; a swipe scrolls the sheet and places nothing. A kind that stands once and stands
     * and may not go in again is greyed and does neither. The caller puts the returned frame in a scroll.
     */
    @NonNull
    @Override
    public View shelf(@NonNull Context context) {
        DockShelf.Frame frame = new DockShelf.Frame(context);
        android.widget.LinearLayout column = new android.widget.LinearLayout(context);
        column.setOrientation(android.widget.LinearLayout.VERTICAL);
        // The editor's one search bar (SearchBar), the field inside it.
        com.google.android.material.textfield.TextInputLayout bar = SearchBar.box(context);
        android.widget.EditText search = new com.google.android.material.textfield.TextInputEditText(bar.getContext());
        search.setHint(R.string.edit_mode_list_search);
        search.setSingleLine(true);
        search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
            | android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        search.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 15);
        search.setTextColor(EditSurfaceLook.ink(context));
        search.setHintTextColor(DockShelfFlow.muted(EditSurfaceLook.ink(context)));
        // The system keyboard is the host's to hand over, and to take back.
        // Inert until tapped: a Tab or D-pad pass does not raise the keyboard.
        search.setFocusable(true);
        search.setFocusableInTouchMode(false);
        search.setOnTouchListener((view, event) -> {
            if (event.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) view.setFocusableInTouchMode(true);
            return false;
        });
        search.setOnFocusChangeListener((view, focused) -> {
            if (!focused) view.setFocusableInTouchMode(false);
            mHost.searchFocus(focused ? view : null);
        });
        search.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) { }
            @Override public void afterTextChanged(android.text.Editable text) {
                String query = text.toString();
                if (query.equals(mShelfQuery)) return;
                boolean searched = shelfSearching();
                mShelfQuery = query;
                refreshShelf();
                if (searched != shelfSearching() && mShelfSearching != null) mShelfSearching.run();
            }
        });
        bar.addView(search, new android.widget.LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        column.addView(bar, new android.widget.LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        // A chip per section, one section shown at a time; the row scrolls sideways when they do not fit.
        float density = context.getResources().getDisplayMetrics().density;
        android.widget.HorizontalScrollView chipScroll = new android.widget.HorizontalScrollView(context);
        chipScroll.setHorizontalScrollBarEnabled(false);
        chipScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        chipScroll.setClipToPadding(false);
        android.widget.LinearLayout chips = new android.widget.LinearLayout(context);
        chips.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        chipScroll.addView(chips, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        android.widget.LinearLayout.LayoutParams chipsAt = new android.widget.LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chipsAt.topMargin = Math.round(SHELF_GAP_DP * density);
        chipsAt.bottomMargin = Math.round(SHELF_GAP_DP * density);
        column.addView(chipScroll, chipsAt);
        DockShelfFlow flow = new DockShelfFlow(context);
        flow.setOnWidths(this::refreshShelfPictures);
        column.addView(flow, new android.widget.LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        frame.addView(column, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        mShelfFrame = frame;
        mShelfFlow = flow;
        mShelfSearch = search;
        mShelfChips = chips;
        mShelfChipScroll = chipScroll;
        mShelfChipsShown = null;
        mShelfQuery = "";
        refreshShelf();
        return frame;
    }

    @Override
    public boolean shelfSearching() {
        return !mShelfQuery.trim().isEmpty();
    }

    @Override
    public void clearShelfSearch() {
        if (mShelfSearch != null && mShelfSearch.length() > 0) mShelfSearch.setText("");
    }

    @Override
    public void onShelfSearching(@Nullable Runnable told) {
        mShelfSearching = told;
    }

    /** Told when a search of the table begins or ends. */
    @Nullable private Runnable mShelfSearching;
    @Nullable private android.widget.EditText mShelfSearch;
    @Nullable private android.widget.LinearLayout mShelfChips;
    @Nullable private View mShelfChipScroll;
    /** The sections the chips stand for now: rebuilt only when they change. */
    @Nullable private List<String> mShelfChipsShown;
    /** The air above and below the chip row, dp. */
    private static final int SHELF_GAP_DP = 8;
    @Nullable private DockShelf.Frame mShelfFrame;
    @Nullable private DockShelfFlow mShelfFlow;
    /** Where the finger went down on a tile, screen px: a hold carries from there. */
    private float mShelfDownX;
    private float mShelfDownY;
    private boolean mShelfMoved;

    /**
     * The chip row: a chip per section, {@code section} checked. Rebuilt only when the sections
     * change; hidden while a search spans them all.
     */
    private void showChips(@NonNull Context context, @NonNull List<String> sections, @Nullable String section,
                           boolean searching) {
        android.widget.LinearLayout chips = mShelfChips;
        View scroll = mShelfChipScroll;
        if (chips == null || scroll == null) return;
        int want = searching || sections.size() < 2 ? View.GONE : View.VISIBLE;
        if (scroll.getVisibility() != want) scroll.setVisibility(want);
        if (!sections.equals(mShelfChipsShown)) {
            mShelfChipsShown = new ArrayList<>(sections);
            chips.removeAllViews();
            int gap = Math.round(CHIP_GAP_DP * context.getResources().getDisplayMetrics().density);
            for (String group : sections) {
                MaterialButton chip = new MaterialButton(context, null,
                    com.google.android.material.R.attr.materialButtonOutlinedStyle);
                chip.setText(DockShelf.chipName(context, group));
                chip.setCheckable(true);
                chip.setMinWidth(0);
                chip.setMinimumWidth(0);
                int side = Math.round(CHIP_SIDE_PADDING_DP * 2 * context.getResources().getDisplayMetrics().density);
                chip.setPaddingRelative(side, chip.getPaddingTop(), side, chip.getPaddingBottom());
                chip.setTag(group);
                chip.setOnClickListener(view -> chooseSection(group));
                android.widget.LinearLayout.LayoutParams at = new android.widget.LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (chips.getChildCount() > 0) at.setMarginStart(gap);
                chips.addView(chip, at);
            }
        }
        for (int i = 0; i < chips.getChildCount(); i++) {
            MaterialButton chip = (MaterialButton) chips.getChildAt(i);
            boolean chosen = chip.getTag().equals(section);
            if (chip.isChecked() != chosen) chip.setChecked(chosen);
            chip.setAlpha(chosen ? 1f : 0.7f);
        }
    }

    /** The air between two chips, dp. */
    private static final int CHIP_GAP_DP = 8;

    /** The shelf's tiles again, for the Dock in front now (a page swiped, the keyboard preview, a change). */
    @Override
    public void refreshShelf() {
        DockShelfFlow flow = mShelfFlow;
        DockShelf.Frame frame = mShelfFrame;
        if (flow == null || frame == null) return;
        Context context = mHost.context();
        List<AddItem> offered = mHost.dockItems();
        AddTarget target = dockTarget(offered);
        List<AddItem> items = target == null ? Collections.<AddItem>emptyList() : target.shelfItems(context);
        if (items == null) items = offered;
        // A sub-page (Tap, Swipe up): the target says what it offers and takes the tap.
        boolean picks = target != null && target.tablePicks();
        java.util.function.Predicate<AddItem> placeable = item -> target != null
            && (picks ? target.tableOffers(item) : target.canPlace(item, null));
        boolean searching = shelfSearching();
        // What this phone cannot show is no offer; a search still finds it and says what is missing.
        java.util.function.Predicate<AddItem> offers = picks || searching ? placeable
            : item -> placeable.test(item) && target.unavailable(context, item) == null;
        List<String> suggested = picks || target == null ? Collections.<String>emptyList() : target.suggested();
        List<String> sections = DockShelf.sections(items, offers, suggested);
        String section = DockShelf.shown(sections, keptSection());
        showChips(context, sections, section, searching);
        List<DockTable.Cell> cells = DockShelf.SUGGESTED.equals(section) && !searching
            ? DockShelf.cells(DockShelf.suggested(items, offers, suggested), offers)
            : DockShelf.cells(items, offers, mShelfQuery, section);
        flow.removeAllViews();
        mShelfWidgets.clear();
        if (searching && cells.isEmpty()) flow.addView(DockShelfFlow.noMatches(context, mShelfQuery.trim()));
        boolean widgetRow = false;
        for (DockTable.Cell cell : cells) {
            AddItem item = cell.item;
            if (item == null) {
                String group = cell.group == null ? "" : cell.group;
                flow.addView(DockShelfFlow.heading(context, DockShelf.groupName(context, group)));
                continue;
            }
            android.graphics.Picture picture = picks || target == null ? null : target.picture(item, 0);
            if (widgetRow && picture == null) flow.addView(DockShelfFlow.rowEnd(context));
            widgetRow = picture != null;
            Drawable glyph = picture != null ? null : mHost.iconOf(item);
            if (glyph == null && picture == null) glyph = com.termux.app.controlbar.dock.editor.DockAddEntries.glyphOf(context, item);
            if (glyph != null && AddItem.KIND_DOCK.equals(item.kind)) {
                glyph = glyph.mutate();
                glyph.setTint(com.termux.app.surfaces.EditSurfaceLook.ink(context));
            }
            View tile;
            if (picture != null) {
                DockShelfFlow.WidgetTile widget = new DockShelfFlow.WidgetTile(context, picture, target.pictureInk(),
                    item.label, DockShelf.widgetSpan(item.key), DockShelf.widgetGrows(item.key));
                widget.face.show(picture, 0);
                ground(target, widget);
                mShelfWidgets.put(item, widget);
                tile = widget;
            } else {
                tile = DockShelfFlow.tile(context, glyph, item.label);
            }
            boolean stands = !picks && target != null && target.stands(item);
            String unavailable = picks || target == null ? null : target.unavailable(context, item);
            if (unavailable != null) {
                // Greyed, as a tile that stands is; a tap says what is missing instead of placing it.
                tile.setAlpha(DockShelfFlow.STANDS_ALPHA);
                tile.setContentDescription(item.label + ". " + unavailable);
                tile.setOnClickListener(view -> mNotices.accept(unavailable));
            } else if (picks) {
                tile.setContentDescription(item.label);
                tile.setOnClickListener(view -> {
                    target.tablePick(item);
                    refreshShelf();
                });
            } else if (stands) {
                // Greyed; a tap shows where it is instead of adding another.
                tile.setAlpha(DockShelfFlow.STANDS_ALPHA);
                tile.setContentDescription(context.getString(R.string.dock_shelf_stands, item.label));
                tile.setOnClickListener(view -> target.showStanding(item));
            } else {
                tile.setContentDescription(item.label);
                tile.setOnTouchListener((view, event) -> {
                    int action = event.getActionMasked();
                    if (action == android.view.MotionEvent.ACTION_DOWN) {
                        mShelfDownX = event.getRawX();
                        mShelfDownY = event.getRawY();
                        mShelfMoved = false;
                        return false;
                    }
                    if (action == android.view.MotionEvent.ACTION_MOVE && !mShelfMoved) {
                        float slop = android.view.ViewConfiguration.get(context).getScaledTouchSlop();
                        if (Math.hypot(event.getRawX() - mShelfDownX, event.getRawY() - mShelfDownY) > slop) {
                            // A swipe, not a hold: the tile neither adds nor carries.
                            mShelfMoved = true;
                            view.cancelLongPress();
                            view.setPressed(false);
                        }
                    }
                    // The rest of a swipe is not the tile's: no click when the finger lifts.
                    return mShelfMoved;
                });
                tile.setOnClickListener(view -> shelfPick(item));
                tile.setOnLongClickListener(view -> {
                    shelfHold(frame, item, mShelfDownX, mShelfDownY);
                    return true;
                });
            }
            flow.addView(tile);
        }
    }

    /** The widgets the shelf shows now, each as the Dock draws it. */
    private final java.util.Map<AddItem, DockShelfFlow.WidgetTile> mShelfWidgets = new java.util.LinkedHashMap<>();

    @Override
    public void refreshShelfPictures() {
        // Not under a finger that carries one: the Dock is showing where it would land.
        AddTarget target = mCarried != null || mShelfWidgets.isEmpty() ? null : dockTarget();
        if (target == null) return;
        for (java.util.Map.Entry<AddItem, DockShelfFlow.WidgetTile> each : mShelfWidgets.entrySet()) {
            DockShelfFlow.WidgetFace face = each.getValue().face;
            android.graphics.Picture picture = target.picture(each.getKey(),
                DockShelf.widgetFills(each.getKey().key) ? face.getWidth() : 1);
            if (picture != null) face.show(picture, face.getWidth());
        }
        refreshShelfGrounds();
    }

    /** The wallpaper frame the widgets' glass shows landed or changed: each tile wears the one there now. */
    public void refreshShelfGrounds() {
        AddTarget target = mShelfWidgets.isEmpty() ? null : dockTarget();
        if (target == null) return;
        for (DockShelfFlow.WidgetTile each : mShelfWidgets.values()) ground(target, each);
    }

    private void ground(@NonNull AddTarget target, @NonNull DockShelfFlow.WidgetTile widget) {
        float radius = DockShelfFlow.WidgetTile.CORNER_DP * widget.getResources().getDisplayMetrics().density;
        widget.face.setGlass(target.pictureGround(radius, widget.face::leftPx));
    }

    /** The shelf's tile views now, for a test. */
    @androidx.annotation.VisibleForTesting
    @Nullable
    ViewGroup shelfFlowForTest() {
        return mShelfFlow;
    }

    /** A tap on a tile: it is placed, flashes once where it landed and is not selected. */
    private void shelfPick(@NonNull AddItem item) {
        AddTarget target = dockTarget();
        if (target == null || !target.canPlace(item, null)) {
            mNotices.accept(mHost.context().getString(R.string.add_nothing_fits));
            return;
        }
        String placed = target.place(item, null);
        if (placed != null) target.tablePlaced(placed);
        // A number button now offers its next number, a block that stands once is dimmed.
        refreshShelf();
    }

    private void shelfHold(@NonNull DockShelf.Frame frame, @NonNull AddItem item, float rawX, float rawY) {
        AddTarget target = dockTarget();
        if (target == null || !target.canPlace(item, null)) {
            shelfPick(item);
            return;
        }
        endCarry();
        mCarried = item;
        mCarryOrder.clear();
        mCarryOrder.add(target);
        // Its picture follows the finger out of the table; over the board the Dock marks where it would land.
        DockShelfFlow.WidgetTile widget = mShelfWidgets.get(item);
        if (widget != null) liftWidget(frame, target, item, widget, rawX, rawY);
        else showGhost(frame, item);
        frame.forwardCarryTo(this::carryEvent);
        carryBegan(item);
        carryMove(rawX, rawY);
    }

    @androidx.annotation.VisibleForTesting
    void shelfHoldForTest(@NonNull View shelf, @NonNull AddItem item, float rawX, float rawY) {
        shelfHold((DockShelf.Frame) shelf, item, rawX, rawY);
    }

    @androidx.annotation.VisibleForTesting
    @Nullable
    AddItem carriedForTest() {
        return mCarried;
    }

    @androidx.annotation.VisibleForTesting
    @Nullable
    WidgetPickerSheetView viewForTest() {
        return mView;
    }

    @androidx.annotation.VisibleForTesting
    void holdForTest(@NonNull AddItem item, float rawX, float rawY) {
        hold(item, rawX, rawY);
    }

    @androidx.annotation.VisibleForTesting
    void pickForTest(@NonNull AddItem item) {
        pick(item);
    }
}
