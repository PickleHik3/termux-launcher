package com.termux.app.controlbar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.model.ControlBarTool;
import com.termux.app.controlbar.dock.model.PinnedLook;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

/**
 * What the views of one Dock read: the Dock's own and the top spot's ({@link ControlBarView#topSpot}).
 * {@link ControlBar} writes a value into its {@link Slot} once; the slot hands it to every view
 * standing now, and a view that attaches later is handed every written slot, so a late top spot
 * starts where the Dock is. A new value for both views is one more {@code slot(...)} line here.
 * What only the bottom Dock reads (search results, apps per page, form, fold, sheet, typing,
 * staging, the page) stays a plain call on that view. The pinned apps go to both views by their
 * own call ({@link ControlBar#refreshPinnedApps}), each with icons of its own.
 */
final class DockFeed {

    /** A step every view of the Dock takes, for an event that is not a value (a press ends, icons reload). */
    interface EachView {
        void on(@NonNull ControlBarView view);
    }

    /** One value the views read: stored here, applied to each view by one function. */
    final class Slot<T> {
        @NonNull private final BiConsumer<ControlBarView, T> mApply;
        @Nullable private final Supplier<T> mSource;
        @Nullable private T mValue;
        private boolean mWritten;
        /** How many views took this slot at attach, for the parity test. */
        int attached;

        private Slot(@NonNull BiConsumer<ControlBarView, T> apply, @Nullable Supplier<T> source) {
            mApply = apply;
            mSource = source;
        }

        /** Stores {@code value} and hands it to every view. */
        void set(@Nullable T value) {
            mValue = value;
            mWritten = true;
            for (int i = 0; i < mViews.size(); i++) mApply.accept(mViews.get(i), value);
        }

        /** Stores {@code value} for a view that attaches, handing it to no view now (the defaults). */
        void keep(@Nullable T value) {
            mValue = value;
            mWritten = true;
        }

        /** A slot with a source reads it again: the value is the source's as of now. */
        void refresh() {
            if (mSource != null) set(mSource.get());
        }

        /** The value last written, or the source's now. */
        @Nullable
        T value() {
            return mSource != null ? mSource.get() : mValue;
        }

        private void attach(@NonNull ControlBarView view) {
            if (mSource == null && !mWritten) return;
            attached++;
            mApply.accept(view, mSource != null ? mSource.get() : mValue);
        }
    }

    /** The inks a page's face asks for; the top spot's own where the Dock stands on something it does not. */
    static final class Inks {
        final int ink;
        final int topInk;
        final int accent;

        Inks(int ink, int topInk, int accent) {
            this.ink = ink;
            this.topInk = topInk;
            this.accent = accent;
        }
    }

    /** The tint correction layers under those inks: the Dock's and the top spot's. */
    static final class Tints {
        final int dock;
        final int top;

        Tints(int dock, int top) {
            this.dock = dock;
            this.top = top;
        }
    }

    /** Where App buttons' icons come from. */
    static final class Art {
        @Nullable final DockButtonArt.Source source;
        @Nullable final DockButtonArt.Catalogue catalogue;

        Art(@Nullable DockButtonArt.Source source, @Nullable DockButtonArt.Catalogue catalogue) {
            this.source = source;
            this.catalogue = catalogue;
        }
    }

    /** The Pinned apps' Icon size, as a share of the deck's own icon, and their Spacing in dp. */
    static final class AppIconLook {
        final float scale;
        final int gapDp;

        AppIconLook(float scale, int gapDp) {
            this.scale = scale;
            this.gapDp = gapDp;
        }
    }

    /** Whether the reading slot is on, and which view holds a reading to show it. */
    static final class Reading {
        final boolean slotShown;
        final boolean dockHolds;
        final boolean topHolds;

        Reading(boolean slotShown, boolean dockHolds, boolean topHolds) {
            this.slotShown = slotShown;
            this.dockHolds = dockHolds;
            this.topHolds = topHolds;
        }
    }

    @NonNull private final List<ControlBarView> mViews = new ArrayList<>(2);
    @NonNull private final List<Slot<?>> mSlots = new ArrayList<>();

    // A view takes these at attach in the order declared here, then the slots the constructor
    // makes (inks, tint, keyTarget, litTools, modes, reading). The whole attach is one call: no frame
    // falls between two slots.
    final Slot<ReadingDetails> readingDetails = slot(ControlBarView::setReadingDetails);
    final Slot<DockWeather> dockWeather = slot(ControlBarView::setDockWeather);
    /** The layout in front's Reflection and Background, for apps in its top row; the Dock's own go with its rows. */
    final Slot<PinnedLook> topPinnedLook = slot((view, look) -> {
        if (view.topSpot() != null && look != null) view.setPinnedLook(look);
    });
    /** The top spot draws the top row as the Dock draws any row; the Dock's own rows are its form's. */
    final Slot<DockButtonRows> topButtonRows = slot((view, rows) -> {
        if (view.topSpot() != null && rows != null && !rows.equals(view.buttonRows())) {
            if (this.topMoves) view.moveButtonRows(rows);
            else view.setButtonRows(rows);
        }
    });
    /** The top row being set differs by an item that came or went on its own ({@link ControlBarView#moveButtonRows}). */
    boolean topMoves;
    final Slot<Inks> inks;
    final Slot<Tints> tint;
    final Slot<String> clockFace = slot(ControlBarView::setClockFace);
    final Slot<String> navigationLook = slot(ControlBarView::setNavigationLook);
    /** The Dock's deck and the top spot's, when Pinned apps stand in the top row, wear one look. */
    final Slot<AppIconLook> appIconLook = slot((view, look) -> view.setAppIconLook(look.scale, look.gapDp));
    final Slot<ControlBarView.PaneIcons> paneIcons = slot(ControlBarView::setPaneIcons);
    final Slot<ControlBarRows> rows = slot(ControlBarView::setRows);
    final Slot<DockNotes> notes = slot(ControlBarView::setDockNotes);
    final Slot<ReadingGlyphs> glyphs = slot(ControlBarView::setReadingGlyphs);
    final Slot<Boolean> fahrenheit = slot((view, on) -> {
        view.setFahrenheit(on);
        view.invalidate();
    });
    final Slot<Art> art = slot((view, a) -> view.setButtonArtSource(a.source, a.catalogue));
    final Slot<Boolean> keyTarget;
    /** Whether Go to Display has somewhere to go: the Display place, or a display pane open. */
    final Slot<Boolean> displayOpen = slot(ControlBarView::setDisplayOpen);
    final Slot<Set<ControlBarTool>> litTools;
    /** The modes the buttons turn on and off (Fit panes, Auto tile, navigation, the trackpad). */
    final Slot<DockModes> modes;
    /** Button hints: a hold says what a button does. */
    final Slot<Boolean> hints = slot(ControlBarView::setHints);
    /** Button names: a small name under each icon button. */
    final Slot<Boolean> names = slot(ControlBarView::setNames);
    final Slot<Boolean> overviewTap = slot(ControlBarView::setOverviewTapEnabled);
    final Slot<Boolean> quickReplyEnabled = slot(ControlBarView::setQuickReplyEnabled);
    /** A swipe on the Dock, or on its top row, moves the screen; and whether the screen goes with the finger. */
    final Slot<Boolean> swipeNavigates = slot(ControlBarView::setSwipeNavigates);
    final Slot<Boolean> swipeFollows = slot(ControlBarView::setSwipeFollows);
    final Slot<DockButtonLook.State[]> modifierLooks = slot((view, looks) -> {
        for (int i = 0; i < looks.length; i++) view.setModifierLook(i, looks[i]);
    });
    final Slot<Set<String>> dotPackages = slot(ControlBarView::setDotPackages);
    /** The Assistant's model, for its item, and how many wait for the user's answer. */
    final Slot<DockModel> dockModel = slot((view, model) -> view.setDockModel(model == null ? DockModel.UNKNOWN : model));
    final Slot<Integer> chatsWait = slot((view, waiting) -> view.setChatsWait(waiting == null ? 0 : waiting));
    /** What the Assistant's widget shows. */
    final Slot<DockAssistant> assistant = slot((view, now) -> view.setAssistant(now == null ? DockAssistant.REST : now));
    /** What each view shows of the slot: the Dock when it holds a reading, the top spot when its row does. */
    final Slot<Reading> reading;
    /** Whether the top spot stands on screen; the Dock has no such state. */
    final Slot<Boolean> topShown = slot((view, shown) -> {
        TopSpot spot = view.topSpot();
        if (spot != null) spot.show(shown);
    });

    /**
     * {@code inkSource}, {@code tintSource}, {@code keyTargetSource}, {@code litToolsSource} and
     * {@code modesSource} are read afresh by a view that attaches and by {@link Slot#refresh}: their values are the
     * host's and the pane's to say, not ones a setter keeps.
     */
    DockFeed(@NonNull Supplier<Inks> inkSource, @NonNull Supplier<Tints> tintSource,
             @NonNull Supplier<Boolean> keyTargetSource, @NonNull Supplier<Set<ControlBarTool>> litToolsSource,
             @NonNull Supplier<DockModes> modesSource) {
        inks = slot((view, i) -> view.setInks(view.topSpot() == null ? i.ink : i.topInk, i.accent), inkSource);
        tint = slot((view, t) -> view.setTint(view.topSpot() == null ? t.dock : t.top), tintSource);
        keyTarget = slot(ControlBarView::setKeyTarget, keyTargetSource);
        litTools = slot(ControlBarView::setLitTools, litToolsSource);
        modes = slot(ControlBarView::setModes, modesSource);
        // The glyphs object is shared: only the bar showing it sets its values, so the top spot
        // takes the glyphs again after each reading.
        reading = slot((view, r) -> {
            if (view.topSpot() == null) {
                view.setReading(r.slotShown && r.dockHolds);
                return;
            }
            view.setReading(r.slotShown && r.topHolds);
            ReadingGlyphs g = glyphs.mValue;
            if (g != null) view.setReadingGlyphs(g);
        });
    }

    private <T> Slot<T> slot(@NonNull BiConsumer<ControlBarView, T> apply) {
        return slot(apply, null);
    }

    private <T> Slot<T> slot(@NonNull BiConsumer<ControlBarView, T> apply, @Nullable Supplier<T> source) {
        Slot<T> slot = new Slot<>(apply, source);
        mSlots.add(slot);
        return slot;
    }

    /** Every slot, in the order a view takes them. */
    @NonNull
    List<Slot<?>> slots() {
        return mSlots;
    }

    /** The Dock's own view: it stands from the start, and reads each value as it is written. */
    void add(@NonNull ControlBarView view) {
        if (!mViews.contains(view)) mViews.add(view);
    }

    /** A view that comes late: every value written so far is handed to it, then it reads the rest as written. */
    void attach(@NonNull ControlBarView view) {
        add(view);
        for (int i = 0; i < mSlots.size(); i++) mSlots.get(i).attach(view);
    }

    /** An event for every view. */
    void each(@NonNull EachView step) {
        for (int i = 0; i < mViews.size(); i++) step.on(mViews.get(i));
    }

    /** A crossing's frame: the ink as blended now, not kept. A top spot in an ink of its own keeps it to the landing. */
    void showInk(int ink) {
        boolean own = topInksItself();
        for (int i = 0; i < mViews.size(); i++) if (!own || mViews.get(i).topSpot() == null) mViews.get(i).setInk(ink);
    }

    /** A crossing's frame: the tint layer as blended now, not kept; as {@link #showInk}. */
    void showTint(int tint) {
        boolean own = topInksItself();
        for (int i = 0; i < mViews.size(); i++) if (!own || mViews.get(i).topSpot() == null) mViews.get(i).setTint(tint);
    }

    private boolean topInksItself() {
        Inks now = inks.mValue;
        return now != null && now.topInk != now.ink;
    }
}
