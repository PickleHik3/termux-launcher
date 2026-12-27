package com.termux.app.controlbar.dock.editor;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.R;
import com.termux.app.controlbar.dock.DockBlock;
import com.termux.app.controlbar.dock.DockButton;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayoutKind;
import com.termux.app.controlbar.dock.edit.DockEdit;
import com.termux.app.controlbar.dock.edit.DockEditSession;
import com.termux.app.controlbar.dock.edit.DockPickerCatalogue;
import com.termux.app.controlbar.dock.edit.DockPlaces;
import com.termux.app.controlbar.dock.editor.DockEditorController.Card;
import com.termux.app.controlbar.dock.editor.DockEditorGestures.Drag;
import com.termux.app.controlbar.dock.editor.DockEditorGestures.Kind;
import com.termux.app.controlbar.dock.editor.DockEditorGestures.Selection;
import com.termux.app.controlbar.dock.editor.DockEditorGestures.Target;
import com.termux.app.controlbar.dock.editor.DockEditorStage.Geometry;
import com.termux.app.controlbar.dock.editor.DockEditorStage.Item;
import com.termux.app.journal.EditJournal;
import com.termux.app.things.AddItem;
import com.termux.app.things.AddTarget;
import com.termux.app.things.Thing;
import com.termux.app.things.ThingCard;
import com.termux.app.things.ThingIds;
import com.termux.app.things.ThingProvider;
import com.termux.app.window.WindowLayer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * The Dock as things in edit mode: its keys, buttons and blocks ({@code dock:<row>.<page>.<cell>})
 * and its rows ({@code dock:row:<n>}), edited the way widgets are on Home (spec "one edit mode",
 * board "The Dock"). It hosts the Dock editor's model ({@link DockEditorController}) for the visit:
 * the live Dock is the stage, edit mode's one touch owner sends the gestures here, the overlay
 * draws the rows, cells, rings and handles, and every step joins edit mode's one journal.
 *
 * <p>The layout edited is the one of the page in front (Home, Terminal, Linux apps; Linux apps
 * while it follows Terminal is Terminal's). The Dock's own card is edit mode's; this adds its grid
 * section ({@link #dockSection}). Cards for items and rows are {@link #itemCard} and {@link #rowCard}.
 */
public final class DockThings implements ThingProvider, AddTarget, DockEditorController.Screen,
    com.termux.app.editmode.DockBoard {

    /** The kind of a key, button or block in the Dock. */
    public static final String KIND_ITEM = "dock-item";
    /** The kind of a row of the Dock. */
    public static final String KIND_ROW = "dock-row";
    /** The corner handle's name in a {@link Handle}: width and, where the kind may be tall, height. */
    static final String HANDLE_CORNER = "corner";
    /** The top edge of the item picked on Edit Dock: its height. */
    static final String HANDLE_TOP = "top";
    private static final String ROW_PREFIX = ThingIds.DOCK_ITEM_PREFIX + "row:";
    /** A group: the rectangle's plate, taken by a cell of it that holds nothing. */
    public static final String KIND_GROUP = "dock-group";
    private static final String GROUP_PREFIX = ThingIds.DOCK_ITEM_PREFIX + "group:";

    /** What the Dock's things need from edit mode. */
    public interface EditMode {
        /** Selects exactly {@code ids} (the newest last); an empty list clears the selection. */
        void selectThings(@NonNull List<String> ids);

        /** The face the clock wears from two lines tall, a Clock widget face's key, or null. */
        @Nullable
        default String clockFace() {
            return null;
        }

        /** Gives the clock {@code face}, as one step of the visit (the clock card's Face row). */
        default void setClockFace(@NonNull String face) {
        }

        /** How the navigation item looks, a {@code dock.navigation_look} value, or null. */
        @Nullable
        default String navigationLook() {
            return null;
        }

        /** Gives the navigation item {@code look}, as one step of the visit (its card's Look row). */
        default void setNavigationLook(@NonNull String look) {
        }

        /**
         * The Dock's own look rows (Opacity, Blur) edit mode keeps, or null: the Dock card stands
         * them under Edit Dock. They are one view, moved into each rebuild of the card.
         */
        @Nullable
        default android.view.View lookRows() {
            return null;
        }

        /**
         * The Dock card's rows that edit mode keeps and the card ends with (Form, its side in landscape),
         * or null. One view, moved into each rebuild of the card, like {@link #lookRows}.
         */
        @Nullable
        default android.view.View appearanceRows() {
            return null;
        }

        /**
         * The Apps item's rows that edit mode keeps (Icon size, Spacing, Apps per page), or null.
         * One view, moved into each rebuild of the item's form.
         */
        @Nullable
        default android.view.View appsRows() {
            return null;
        }

        /** Adds the weather's place to {@code group}, a run of rows, and its credit under it in {@code column}. */
        default void addWeatherPlace(@NonNull android.content.Context context,
                                     @NonNull android.widget.LinearLayout column,
                                     @NonNull android.widget.LinearLayout group) {
        }

        /**
         * Has the microphone allowed, which Android asks for the sound's bars, and tells {@code answered}
         * whether it is: at once where it was before, else when Android's question is answered.
         */
        default void askMicrophone(@NonNull java.util.function.Consumer<Boolean> answered) {
            answered.accept(false);
        }

        /** The Dock card's Edit Dock row: the page that lays the Dock out. */
        default void openEditDock() {
        }
    }

    /** Makes the editor's host for one visit, or null when there is no Dock to arrange. */
    public interface Hosts {
        @Nullable LauncherDockEditorHost make();
    }

    @NonNull private final Hosts mHosts;
    @NonNull private final EditMode mEditMode;
    @Nullable private LauncherDockEditorHost mHost;
    @Nullable private DockEditorController mController;
    @Nullable private DockEditorOverlay mOverlay;
    @Nullable private DockEditorGestures mGestures;
    @Nullable private Runnable mChanged;
    private final int[] mAt = new int[2];
    /** The card holder up now (an item's, a row's or the Dock's) and what it was built from. */
    @Nullable private FrameLayout mHolder;
    @Nullable private Object mHolderShows;
    /** The readings and the form the card up was built with, read again when edit mode refreshes. */
    @Nullable private FrameLayout mDockHolder;
    /** The ids last handed to edit mode's selection, so a change of the model's selection is told once. */
    @NonNull private List<String> mPushed = Collections.emptyList();
    /** True while a drag edit mode drives here ends: a refusal is said at the drop point. */
    private boolean mDropping;
    private final Runnable mFrontChanged = this::followFront;
    /** Whether the layouts were linked when the layout edited was last chosen: a change chooses again. */
    private boolean mFollowedLinked;
    /**
     * The Workspace layout the head's Terminal or Display chose, shown in a Workspace whatever is in
     * front; null until one is chosen, when the layout in front is shown.
     */
    @Nullable private DockLayoutKind mChosen;
    /**
     * The geometry standing when the model's selection named a place the Dock had not laid out yet
     * (a step moved or resized the selected item): the selection is told to edit mode once the
     * Dock's next geometry lands, so it is not cleared for a thing that is not drawn yet.
     */
    @Nullable private Geometry mSelectionWaitsOn;
    /** When the last press on the Dock came down (a swipe's speed), and a sideways swipe under way. */
    private long mPressAt;
    private boolean mSwiping;
    private float mSwipeDownX;
    private float mSwipeX;
    private float mSwipeSpan;

    public DockThings(@NonNull Hosts hosts, @NonNull EditMode editMode) {
        mHosts = hosts;
        mEditMode = editMode;
    }

    // ------------------------------------------------------------------------------ ids

    /** The id of the item at {@code spot}. */
    @NonNull
    public static String itemId(@NonNull DockEdit.Spot spot) {
        String id = ThingIds.DOCK_ITEM_PREFIX + spot.row + "." + spot.page + "." + spot.first;
        // An item below a band's first line carries its line; ids of one-line rows stay as they were.
        return spot.line == 0 ? id : id + "." + spot.line;
    }

    /** The id of row {@code row}. */
    @NonNull
    public static String rowId(int row) {
        return ROW_PREFIX + row;
    }

    /** The spot an item id names, or null for any other id. */
    @Nullable
    public static DockEdit.Spot spotOf(@Nullable String id) {
        if (id == null || !id.startsWith(ThingIds.DOCK_ITEM_PREFIX) || id.startsWith(ROW_PREFIX)
            || id.startsWith(GROUP_PREFIX)) {
            return null;
        }
        return parse(id.substring(ThingIds.DOCK_ITEM_PREFIX.length()));
    }

    /** The id of the group whose first cell is {@code first}. */
    @NonNull
    public static String groupId(@NonNull DockEdit.Spot first) {
        return GROUP_PREFIX + first.row + "." + first.page + "." + first.first + "." + first.line;
    }

    /** The first cell of the group a group id names, or null for any other id. */
    @Nullable
    public static DockEdit.Spot groupOf(@Nullable String id) {
        return id == null || !id.startsWith(GROUP_PREFIX) ? null : parse(id.substring(GROUP_PREFIX.length()));
    }

    @Nullable
    private static DockEdit.Spot parse(@NonNull String numbers) {
        String[] parts = numbers.split("\\.");
        if (parts.length != 3 && parts.length != 4) return null;
        try {
            return DockEdit.Spot.of(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2]),
                parts.length == 4 ? Integer.parseInt(parts[3]) : 0);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** The row a row id names, or -1. */
    public static int rowOf(@Nullable String id) {
        if (id == null || !id.startsWith(ROW_PREFIX)) return -1;
        try {
            return Integer.parseInt(id.substring(ROW_PREFIX.length()));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** The ids of the model's {@code selection}, in its order. */
    @NonNull
    static List<String> idsOf(@NonNull Selection selection) {
        if (selection.row >= 0) return Collections.singletonList(rowId(selection.row));
        if (selection.group != null) return Collections.singletonList(groupId(selection.group));
        List<String> ids = new ArrayList<>(selection.items.size());
        for (DockEdit.Spot spot : selection.items) ids.add(itemId(spot));
        return ids;
    }

    /** The model's selection for the Dock's things in edit mode's {@code selection}: one row, or items. */
    @NonNull
    static Selection selectionOf(@NonNull com.termux.app.things.Selection selection) {
        List<DockEdit.Spot> items = new ArrayList<>();
        for (String id : selection.ids()) {
            int row = rowOf(id);
            if (row >= 0) return Selection.row(row);
            DockEdit.Spot group = groupOf(id);
            if (group != null) return Selection.group(group);
            DockEdit.Spot spot = spotOf(id);
            if (spot != null) items.add(spot);
        }
        return Selection.items(items);
    }

    // ------------------------------------------------------------------------------ the visit

    @Override
    public void attach(@Nullable EditJournal journal) {
        if (journal == null) {
            close();
            return;
        }
        // A visit carried over a rebuild of the window continues here (the first attach after the
        // park takes it, whoever parked it).
        DockEditSession.Parked parked = sParked;
        sParked = null;
        boolean opening = mController == null || !mController.isOpen();
        if (opening) open();
        DockEditorController controller = mController;
        if (controller == null || controller.session() == null) return;
        if (opening && parked != null && journal.awaits(EditJournal.DOMAIN_DOCK)) controller.takeBack(parked);
        controller.session().attachJournal(journal);
    }

    /** The visit parked over a rebuild of the window, for the rebuilt window's Dock ({@link #park}). */
    @Nullable private static DockEditSession.Parked sParked;

    /**
     * Edit mode is carried over a rebuild of the window: the Dock's steps and the visit's start stay
     * for the rebuilt window's session, so Undo and Revert still reach the Dock as it was before.
     */
    @Override
    public void park() {
        DockEditorController controller = mController;
        DockEditSession session = controller == null ? null : controller.session();
        sParked = session == null ? null : session.park();
    }

    private void open() {
        LauncherDockEditorHost host = mHosts.make();
        if (host == null) return;
        mHost = host;
        host.setScreens(controller -> {
            makeViews(host, controller);
            return this;
        });
        DockEditorController controller = new DockEditorController(host);
        mController = controller;
        mPushed = Collections.emptyList();
        mSelectionWaitsOn = null;
        // In the miniature the Dock shows the rows in use; every row and the page line are the board's.
        host.stage().setBoard(mArranging);
        controller.open();
        host.stage().setFrontListener(mFrontChanged);
        mFollowedLinked = controller.linked();
        mChosen = null;
        followFront();
    }

    private void close() {
        DockEditorController controller = mController;
        mController = null;
        if (controller == null) return;
        if (mHost != null) mHost.stage().setFrontListener(null);
        if (controller.session() != null) controller.session().attachJournal(null);
        controller.close();
        mHost = null;
        // The form's holder reaches the detached overlay's view tree: it goes with the visit.
        mFormHolder = null;
        mPushed = Collections.emptyList();
        mSelectionWaitsOn = null;
    }

    /** The editor's view for the visit: the overlay under edit mode's own. */
    private void makeViews(@NonNull LauncherDockEditorHost host, @NonNull DockEditorController controller) {
        Context context = host.activity();
        float density = context.getResources().getDisplayMetrics().density;
        mGestures = DockEditorOverlay.gesturesFor(context);
        DockEditorOverlay overlay = new DockEditorOverlay(context, controller, host.dockInk());
        overlay.setTouchOwnedElsewhere(true);
        // Edit mode shows the desktop as a miniature (a canvas transform of the shell): this overlay
        // lives in the editor layer at full size, so drawn it would stand its dashed rows, cells and
        // ring at the Dock's unscaled place over the keyboard. The Dock's rows and items are reached
        // through the list and, later, the Arrange board; until then nothing of it is drawn here
        // (alpha 0 skips the drawing and leaves the view's behaviour as it was).
        overlay.setAlpha(mArranging ? 1f : 0f);
        overlay.setBoard(mArranging);
        if (mArranging) overlay.setCarryHost(mCarryHost);
        overlay.setRowSwipe(new DockEditorOverlay.RowSwipe() {
            @Override public boolean begin(int row, float downX, float downY, float x, float y, long downTime) {
                if (Math.abs(x - downX) <= Math.abs(y - downY) || !beginRowSwipe(row, downX, x)) return false;
                mPressAt = downTime;
                return true;
            }

            @Override public void move(float x, float y) {
                swipe(x, y);
            }

            @Override public void end(boolean canceled) {
                endSwipe(canceled);
            }
        });
        mOverlay = overlay;
        // Under edit mode's own views: its touch owner answers first, its cards and bar stay on top.
        // Only in the editor layer itself: with no editor host the Dock's overlay is not shown at all.
        ViewGroup layer = editorLayer(host.activity());
        if (layer != null) layer.addView(overlay, 0, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    /** The EDITOR layer's own host, or null: never the window root or the content frame. */
    @Nullable
    static ViewGroup editorLayer(@NonNull android.app.Activity activity) {
        return com.termux.app.window.WindowLayers.ownHost(activity, WindowLayer.EDITOR);
    }

    /**
     * The layout in front changed (a page swiped), or the link did, or the head chose a Workspace
     * layout: the Dock of the page in front is the one edited now, in a Workspace the one the head
     * chose (Linux apps while linked is Terminal's). A drag or an act being picked for the layout
     * left behind ends first, so nothing lands in the new one. True when it chose.
     */
    private boolean followFront() {
        DockEditorController controller = mController;
        LauncherDockEditorHost host = mHost;
        if (controller == null || host == null || !controller.isOpen()) return false;
        mFollowedLinked = controller.linked();
        DockLayoutKind front = host.frontKind();
        if (front != DockLayoutKind.HOME && mChosen != null) front = mChosen;
        if (front == DockLayoutKind.LINUX_APPS && mFollowedLinked) front = DockLayoutKind.TERMINAL;
        if (front == controller.kind()) return false;
        if (mOverlay != null) mOverlay.endDriven(true);
        mSwiping = false;
        controller.chooseKind(front);
        return true;
    }

    /** The system keyboard's reach up from the window's bottom, px; 0 while it is down. */

    /** The system keyboard moved. Nothing of the Dock's stands over it now; kept for the activity's one inset dispatch. */
    public void onImeMoved(int imeBottomPx) {
    }

    private int mNotices;

    /** How many notices the editor said, for a test (a refusal a tap meets is a notice, not a change). */
    @VisibleForTesting
    int noticesSaid() {
        return mNotices;
    }

    /** Whether Back is the Dock's now: its picking sheet, or a form or question on its card, is up. */
    public boolean holdsBack() {
        DockEditorController controller = mController;
        if (controller == null || !controller.isOpen()) return false;
        Card card = controller.card();
        return controller.sheetOpen() || sub() != null
            || (card != null && card != Card.BUTTON && card != Card.ROW) || itemFormOpen();
    }

    /** Whether the card of what is picked stands alone in the sheet: always, while anything is. */
    @Override
    public boolean itemFormOpen() {
        DockEditorController controller = mController;
        // An item, group or row picked opens as its card, until Close, Back or a second tap lets it go.
        if (!mArranging || controller == null || !controller.isOpen()) return false;
        return !controller.selection().isEmpty();
    }

    /** What the card up was opened from (an item, for its row; a group, for one of its items), and what it shows. */
    @Nullable private Selection mBehind;
    @Nullable private Selection mInFront;

    /** Close on the card: what is picked is let go and the table stands again. */
    private void closeItem() {
        show(Selection.NONE);
    }

    /** Back on the card: the one it was opened from, else the table. */
    private void stepBack() {
        DockEditorController controller = mController;
        if (controller == null) return;
        show(mBehind != null && controller.selection().equals(mInFront) ? mBehind : Selection.NONE);
    }

    /** A row of the card opens another card (its row, one item of the group): Back comes back to this one. */
    private void openFromCard(@NonNull Selection next) {
        DockEditorController controller = mController;
        if (controller == null) return;
        Selection from = controller.selection();
        show(next);
        mBehind = from;
        mInFront = controller.selection();
    }

    private void show(@NonNull Selection next) {
        DockEditorController controller = mController;
        if (controller == null) return;
        mBehind = null;
        mHolderShows = null;
        controller.select(next);
        if (mFormChanged != null) mFormChanged.run();
    }

    /** Back: the picking sheet goes, else the form or question; false when Back is not the Dock's. */
    public boolean onBack() {
        if (!holdsBack()) return false;
        DockEditorController controller = mController;
        if (controller == null) return false;
        Card card = controller.card();
        boolean question = card != null && card != Card.BUTTON && card != Card.ROW;
        // A form a sub-page opened (App, Macro) goes first, then the sub-page, then the item's form.
        if (question) controller.closeCard();
        else if (sub() != null) closeSubPage();
        else if (controller.sheetOpen()) controller.closeSheet();
        else if (itemFormOpen()) stepBack();
        return true;
    }

    /** Puts the sheet and any form away at once (the activity stopping); edit mode ends the visit. */
    public void putAway() {
        // Each Back takes one away: the sheet first, then the form.
        for (int i = 0; i < 3 && onBack(); i++) {
            continue;
        }
    }

    /** Whether a visit is under way. */
    public boolean isOpen() {
        return mController != null && mController.isOpen();
    }

    // ------------------------------------------------------------------------------ things

    @NonNull
    private Geometry geometry() {
        DockEditorController controller = mController;
        return controller == null || controller.railed() ? Geometry.EMPTY : controller.geometry();
    }

    /** Where the overlay's coordinates start on screen. */
    private void origin() {
        DockEditorOverlay overlay = mOverlay;
        if (overlay == null) {
            mAt[0] = 0;
            mAt[1] = 0;
            return;
        }
        overlay.getLocationOnScreen(mAt);
    }

    @Nullable
    @Override
    public Thing hitTest(float x, float y) {
        DockEditorController controller = mController;
        DockEditorGestures gestures = mGestures;
        if (controller == null || gestures == null || !controller.isOpen()) return null;
        mPressAt = android.os.SystemClock.uptimeMillis();
        origin();
        DockEditorOverlay overlay = mOverlay;
        if (mArranging && overlay != null) {
            // The board has no row grips: a row is reached through a tap on one of its free cells.
            gestures = gestures.withoutRowGrips();
        }
        Target target = gestures.hit(geometry(), Selection.NONE, x - mAt[0], y - mAt[1]);
        if (target.kind == Kind.ROW_HANDLE) return rowThing(target.row);
        if (target.kind == Kind.EMPTY_CELL && mArranging) {
            // A free cell of a group is its plate: a tap selects the group, a hold carries it.
            DockEdit.Spot first = groupFirst(controller, target.row, target.line, target.cell);
            return first == null ? null : groupThing(first);
        }
        if (target.kind != Kind.ITEM || target.item == null) return null;
        if (mArranging && !controller.answersAlone(target.item.spot)) {
            // A grouped item is its group's until the group's Edit opens it: a tap selects the group, a hold carries it.
            DockEdit.Spot first = groupFirst(controller, target.item.spot.row, target.item.spot.line, target.item.spot.first);
            if (first != null) return groupThing(first);
        }
        return itemThing(target.item.spot);
    }

    @Nullable
    @Override
    public Thing itemAt(float x, float y) {
        DockEditorController controller = mController;
        DockEditorGestures gestures = mGestures;
        if (controller == null || gestures == null || !controller.isOpen()) return null;
        origin();
        Target target = gestures.withoutRowGrips().hit(geometry(), Selection.NONE, x - mAt[0], y - mAt[1]);
        return target.kind == Kind.ITEM && target.item != null ? itemThing(target.item.spot) : null;
    }

    @Nullable
    @Override
    public Handle handleAt(float x, float y, @NonNull com.termux.app.things.Selection selection) {
        DockEditorController controller = mController;
        DockEditorGestures gestures = mGestures;
        if (controller == null || gestures == null || !controller.isOpen()) return null;
        DockEdit.Spot single = controller.selection().single();
        if (single == null || !selection.contains(itemId(single))) return null;
        origin();
        // Edit Dock resizes by the bars on the picked item's edges, tested where they are drawn.
        if (mArranging) {
            DockEditorOverlay overlay = mOverlay;
            com.termux.app.launcher.widget.WidgetEditPolicy.Handle edge = overlay == null ? null
                : overlay.edgeAt(x - mAt[0], y - mAt[1]);
            return edge == null ? null : new Handle(itemId(single), edge.name().toLowerCase(java.util.Locale.ROOT));
        }
        Target target = gestures.hit(geometry(), controller.selection(), x - mAt[0], y - mAt[1]);
        if (target.kind == Kind.HANDLE_LEFT) return new Handle(itemId(single), "left");
        if (target.kind == Kind.HANDLE_RIGHT) return new Handle(itemId(single), "right");
        if (target.kind == Kind.HANDLE_CORNER) return new Handle(itemId(single), HANDLE_CORNER);
        return null;
    }

    /** The Dock's things are carried only after a hold: a swipe or a slip over a key moves nothing. */
    @Override
    public boolean carriesOnHold(@NonNull Thing thing) {
        return !mArranging && (spotOf(thing.id) != null || groupOf(thing.id) != null);
    }

    /** On Edit Dock everything the Dock holds goes with the finger at once; its pages turn by a free cell or a dot. */
    @Override
    public boolean carriesOnTravel(@NonNull Thing thing) {
        return mArranging && (spotOf(thing.id) != null || groupOf(thing.id) != null);
    }

    /** The hold fired on a key: a tick, so the finger knows it is picked up. */
    @Override
    public void held(@NonNull Thing thing) {
        // Read before the carry selects what it lifts.
        DockEdit.Spot selected = mController == null ? null : mController.selection().group;
        mHeldGroupSelected = selected != null && groupId(selected).equals(thing.id);
        if (mOverlay != null && (spotOf(thing.id) != null || groupOf(thing.id) != null)) mOverlay.tick();
    }

    @Override
    public void things(@NonNull List<Thing> out) {
        DockEditorController controller = mController;
        if (controller == null || !controller.isOpen()) return;
        Geometry geometry = geometry();
        for (DockEditorStage.Row row : geometry.rows) {
            out.add(rowThing(row.index));
            for (Item item : row.items) {
                out.add(itemThing(item.spot));
            }
            if (!mArranging || row.index >= controller.layout().rows().size()) continue;
            for (com.termux.app.controlbar.dock.DockGroup group
                : controller.layout().rows().get(row.index).trim(row.page).groups()) {
                out.add(groupThing(DockEdit.Spot.of(row.index, row.page, group.first(), group.line())));
            }
        }
    }

    /** The first cell of the group covering {@code cell} on {@code line} of row {@code row}'s page in front, or null. */
    @Nullable
    private DockEdit.Spot groupFirst(@NonNull DockEditorController controller, int row, int line, int cell) {
        DockEditorStage.Row shown = geometry().row(row);
        if (shown == null) return null;
        com.termux.app.controlbar.dock.DockGroup group = controller.groupAt(DockEdit.Spot.of(row, shown.page, cell, line));
        return group == null ? null : DockEdit.Spot.of(row, shown.page, group.first(), group.line());
    }

    @NonNull
    private Thing groupThing(@NonNull DockEdit.Spot first) {
        Context context = context();
        String label = context == null ? "Group" : context.getString(R.string.dock_editor_group);
        return new Thing(groupId(first), KIND_GROUP, ThingIds.DOCK, label, () -> {
            DockEditorController controller = mController;
            com.termux.app.controlbar.dock.DockGroup group = controller == null ? null : controller.groupAt(first);
            DockEditorStage.Box box = group == null ? null : DockEditorGestures.cellsBox(geometry(), first.row,
                group.line(), group.first(), group.lines(), group.width());
            return box == null ? null : box(box);
        });
    }

    @NonNull
    private Thing rowThing(int row) {
        Context context = context();
        String label = context == null ? "Row " + (row + 1) : context.getString(R.string.dock_things_row, row + 1);
        return new Thing(rowId(row), KIND_ROW, ThingIds.DOCK, label, () -> {
            DockEditorStage.Row shown = geometry().row(row);
            return shown == null ? null : box(shown.bounds);
        });
    }

    @NonNull
    private Thing itemThing(@NonNull DockEdit.Spot spot) {
        return new Thing(itemId(spot), KIND_ITEM, ThingIds.DOCK, labelOf(spot), () -> {
            Item item = geometry().item(spot);
            return item == null ? null : box(item.bounds);
        });
    }

    @NonNull
    private Thing.Box box(@NonNull DockEditorStage.Box box) {
        origin();
        return new Thing.Box(box.left + mAt[0], box.top + mAt[1], box.right + mAt[0], box.bottom + mAt[1]);
    }

    @NonNull
    private String labelOf(@NonNull DockEdit.Spot spot) {
        Context context = context();
        DockItem item = mController == null ? null : mController.itemAt(spot);
        if (context == null || item == null) return "";
        return nameOf(context, item);
    }

    @Nullable
    private Context context() {
        return mHost == null ? null : mHost.activity();
    }

    @Override
    public void selectionChanged(@NonNull com.termux.app.things.Selection selection) {
        DockEditorController controller = mController;
        if (controller == null || !controller.isOpen()) return;
        Selection mine = selectionOf(selection);
        mPushed = idsOf(mine);
        if (!mine.equals(controller.selection())) controller.select(mine);
        render();
    }

    @Override
    public void listen(@Nullable Runnable changed) {
        mChanged = changed;
    }

    // ------------------------------------------------------------------------------ gestures

    @Override
    public boolean beginMove(@NonNull Thing thing, float x, float y) {
        DockEditorOverlay overlay = mOverlay;
        if (overlay == null || mController == null) return false;
        origin();
        float lx = x - mAt[0];
        float ly = y - mAt[1];
        DockEdit.Spot group = groupOf(thing.id);
        if (mArranging) {
            DockEdit.Spot picked = mController.selection().group;
            mHeldGroupSelected = picked != null && groupId(picked).equals(thing.id);
            if (rowOf(thing.id) < 0) overlay.tick();
        }
        // A drag on a grouped button lifts that button; the group itself moves once a tap selected it.
        DockEdit.Spot held = group == null || mHeldGroupSelected ? null : itemUnder(lx, ly);
        if (group != null && held == null) return beginGroupCarry(group, lx, ly);
        int row = rowOf(thing.id);
        if (row >= 0) {
            return overlay.beginDriven(new Target(Kind.ROW_HANDLE, row, -1, null), Drag.MOVE_ROW, lx, ly);
        }
        DockEdit.Spot spot = held != null ? held : spotOf(thing.id);
        Item item = spot == null ? null : geometry().item(spot);
        if (item == null) return false;
        DockEditorStage.Row shown = geometry().row(spot.row);
        int cell = shown == null ? spot.first : DockEditorGestures.cellAt(shown, lx);
        if (cell < item.spot.first || cell >= item.spot.first + item.width) cell = item.spot.first;
        return overlay.beginDriven(new Target(Kind.ITEM, spot.row, cell, item), Drag.MOVE, lx, ly);
    }

    @Override
    public void move(float x, float y) {
        if (mOverlay == null) return;
        origin();
        if (mGroupCarried != null) {
            carryGroup(x - mAt[0], y - mAt[1]);
            return;
        }
        mOverlay.dragDriven(x - mAt[0], y - mAt[1]);
    }

    /** The hold in flight began on a group that a tap had already selected. */
    private boolean mHeldGroupSelected;

    /** The item under ({@code lx}, {@code ly}) of the overlay, or null on free room. */
    @Nullable
    private DockEdit.Spot itemUnder(float lx, float ly) {
        DockEditorGestures gestures = mGestures;
        if (gestures == null) return null;
        Target target = gestures.withoutRowGrips().hit(geometry(), Selection.NONE, lx, ly);
        return target.kind == Kind.ITEM && target.item != null ? target.item.spot : null;
    }

    // A group carried by its plate: where it was taken, and where it would land now.
    @Nullable private DockEdit.Spot mGroupCarried;
    private int mGroupGrabLines;
    private int mGroupGrabCells;
    private int mGroupToRow = -1;
    private int mGroupToLine;
    private int mGroupToFirst;
    private boolean mGroupFits;
    private final int[] mGroupLine = new int[1];

    private boolean beginGroupCarry(@NonNull DockEdit.Spot first, float lx, float ly) {
        DockEditorController controller = mController;
        DockEditorOverlay overlay = mOverlay;
        if (controller == null || overlay == null || controller.groupAt(first) == null) return false;
        Geometry geometry = geometry();
        // The provider's point is the Dock's own already, as for one item: no board transform.
        Target under = DockEditorGestures.nearestCell(geometry, lx, ly);
        int origin = DockEditorGestures.lineIndex(geometry, first.row, first.line);
        if (origin < 0) return false;
        mGroupCarried = first;
        mGroupGrabLines = under == null ? 0 : DockEditorGestures.lineIndex(geometry, under.row, under.line) - origin;
        mGroupGrabCells = under == null ? 0 : under.cell - first.first;
        mGroupToRow = -1;
        mGroupFits = false;
        com.termux.app.controlbar.dock.DockGroup group = controller.groupAt(first);
        DockEditorStage.Box plate = DockEditorGestures.cellsBox(geometry, first.row, group.line(), group.first(),
            group.lines(), group.width());
        if (plate != null) overlay.beginGroupGhost(first, plate, group.width(), group.lines(), lx, ly);
        carryGroup(lx, ly);
        return true;
    }

    private void carryGroup(float lx, float ly) {
        DockEditorController controller = mController;
        DockEditorOverlay overlay = mOverlay;
        DockEdit.Spot first = mGroupCarried;
        com.termux.app.controlbar.dock.DockGroup group = controller == null || first == null ? null : controller.groupAt(first);
        if (overlay == null || group == null) return;
        Geometry geometry = geometry();
        if (overlay.hoverBin(lx, ly)) {
            mGroupToRow = -1;
            mGroupFits = false;
            overlay.setGroupAim(null, false);
            overlay.aimNewRow(null, false);
            controller.previewCarry(first, null, true);
            overlay.moveGroupGhost(lx, ly, false);
            return;
        }
        DockEditorGestures.Drop own = overlay.newRowDrop(first.page, group.width(), mGroupGrabCells, lx, ly);
        if (own != null) {
            if (mGroupToRow != own.row || mGroupToLine != own.line || mGroupToFirst != own.first) {
                mGroupToRow = own.row;
                mGroupToLine = own.line;
                mGroupToFirst = own.first;
                mGroupFits = controller.trialMoveGroup(first, own.row, own.line, own.first).isOk();
                overlay.setGroupAim(null, false);
                overlay.aimNewRow(own, mGroupFits);
                controller.previewCarry(first, null, true);
            }
            overlay.moveGroupGhost(lx, ly, !mGroupFits);
            return;
        }
        overlay.aimNewRow(null, false);
        // The provider's point is the Dock's own already, as for one item: no board transform.
        Target under = DockEditorGestures.nearestCell(geometry, lx, ly);
        DockEditorStage.Row row = under == null ? null : DockEditorGestures.rowOfLine(geometry,
            DockEditorGestures.lineIndex(geometry, under.row, under.line) - mGroupGrabLines, mGroupLine);
        if (row == null) {
            mGroupToRow = -1;
            mGroupFits = false;
            overlay.setGroupAim(null, false);
            controller.previewCarry(first, null, true);
            overlay.moveGroupGhost(lx, ly, true);
            return;
        }
        int toFirst = Math.max(0, Math.min(under.cell - mGroupGrabCells, com.termux.app.controlbar.dock.DockLayout.UNITS - group.width()));
        if (row.index == mGroupToRow && mGroupLine[0] == mGroupToLine && toFirst == mGroupToFirst) {
            overlay.moveGroupGhost(lx, ly, !mGroupFits);
            return;
        }
        mGroupToRow = row.index;
        mGroupToLine = mGroupLine[0];
        mGroupToFirst = toFirst;
        DockEdit.Result trial = controller.trialMoveGroup(first, mGroupToRow, mGroupToLine, mGroupToFirst);
        mGroupFits = trial.isOk();
        int lands = trial.isOk() && trial.spot() != null ? trial.spot().first : mGroupToFirst;
        overlay.setGroupAim(DockEditorGestures.cellsBox(geometry, mGroupToRow, mGroupToLine, lands,
            group.lines(), group.width()), mGroupFits);
        controller.previewCarry(first, trial, true);
        overlay.moveGroupGhost(lx, ly, !mGroupFits);
    }

    /** Lets the carried group go: it lands where it fits, and stays where it was when it does not. */
    private void endGroupCarry(boolean canceled) {
        DockEdit.Spot first = mGroupCarried;
        mGroupCarried = null;
        boolean binned = mOverlay != null && mOverlay.overBin();
        float[] by = mOverlay == null ? null : mOverlay.endGroupGhost();
        if (mOverlay != null) {
            mOverlay.setGroupAim(null, false);
            mOverlay.aimNewRow(null, false);
        }
        DockEditorController controller = mController;
        if (first == null || controller == null) return;
        if (binned) {
            if (!canceled) controller.removeGroup(first);
            controller.endPreview();
            return;
        }
        com.termux.app.controlbar.dock.DockGroup group = controller.groupAt(first);
        DockEditorStage.Row stood = geometry().row(first.row);
        List<Runnable> slides = new ArrayList<>();
        if (by != null && group != null && stood != null) {
            for (Item item : stood.items) {
                DockItem on = controller.itemAt(item.spot);
                if (on == null || !group.holds(on)) continue;
                slides.add(() -> controller.landFrom(on, item.bounds.left + by[0], item.bounds.top + by[1],
                    item.bounds.right + by[0], item.bounds.bottom + by[1]));
            }
        }
        // A refusal is said in the Dock's own words by the step itself.
        if (!canceled && mGroupToRow != -1) controller.moveGroup(first, mGroupToRow, mGroupToLine, mGroupToFirst);
        // After the step, which lays the rows out again and would drop a slide set before it.
        for (Runnable slide : slides) slide.run();
        controller.endPreview();
    }

    @Override
    public void releasedAt(float x, float y) {
        move(x, y);
    }

    @Override
    public void endMove(boolean canceled) {
        if (mGroupCarried != null) {
            endGroupCarry(canceled);
            return;
        }
        endDrag(canceled);
    }

    /**
     * A quick sideways travel on a key of a row that turns: the Dock's pages turn, as they do
     * outside edit mode. Up or down, a held key, or a selected one moves instead.
     */
    @Override
    public boolean beginSwipe(@NonNull Thing thing, float downX, float downY, float x, float y) {
        DockEditorController controller = mController;
        if (controller == null || !controller.isOpen() || controller.pageCount() < 2) return false;
        if (Math.abs(x - downX) <= Math.abs(y - downY)) return false;
        DockEdit.Spot spot = spotOf(thing.id);
        return spot != null && beginRowSwipe(spot.row, downX, x);
    }

    /** Begins turning the pages by a swipe on row {@code rowIndex} (a key's, or an empty cell's); false when it does not turn. */
    private boolean beginRowSwipe(int rowIndex, float downX, float x) {
        DockEditorController controller = mController;
        if (controller == null || !controller.isOpen() || controller.pageCount() < 2) return false;
        DockEditorStage.Row row = geometry().row(rowIndex);
        // Every turning row turns with the others, a shorter one too (empty on the pages it lacks).
        if (row == null || !turns(controller, rowIndex)) return false;
        mSwiping = true;
        mSwipeDownX = downX;
        mSwipeX = x;
        mSwipeSpan = row.bounds.width();
        return true;
    }

    @Override
    public void swipe(float x, float y) {
        if (mSwiping) mSwipeX = x;
    }

    /** Whether row {@code row} of the layout edited turns with the Dock's pages (not on every page). */
    private static boolean turns(@NonNull DockEditorController controller, int row) {
        List<com.termux.app.controlbar.dock.DockRow> rows = controller.layouts().of(controller.kind()).rows();
        return row >= 0 && row < rows.size() && com.termux.app.controlbar.DockPages.turns(rows.get(row));
    }

    /** The swipe let go: the page it settles on, by the app deck's thresholds as the Dock's own swipe. */
    @Override
    public void endSwipe(boolean canceled) {
        DockEditorController controller = mController;
        LauncherDockEditorHost host = mHost;
        boolean swiping = mSwiping;
        mSwiping = false;
        if (!swiping || canceled || controller == null || host == null || !controller.isOpen()) return;
        float slop = android.view.ViewConfiguration.get(host.activity()).getScaledTouchSlop();
        int page = com.termux.app.controlbar.AppDeckLayout.settlePage(controller.page(), mSwipeX - mSwipeDownX,
            mSwipeSpan, android.os.SystemClock.uptimeMillis() - mPressAt, slop, controller.pageCount());
        controller.turnTo(page);
    }

    @Override
    public boolean beginSize(@NonNull Handle handle, float x, float y) {
        DockEditorOverlay overlay = mOverlay;
        DockEdit.Spot spot = spotOf(handle.thingId);
        Item item = spot == null ? null : geometry().item(spot);
        if (overlay == null || item == null || mController == null) return false;
        origin();
        mSizeDownX = x;
        mSizeDownY = y;
        // The top edge's touch box reaches over the place for a new row above it.
        mSizeOnNewRow = overlay.newRowAt(x - mAt[0], y - mAt[1]);
        if (HANDLE_CORNER.equals(handle.handle)) {
            return overlay.beginDriven(new Target(Kind.HANDLE_CORNER, spot.row, spot.first, item),
                Drag.RESIZE_CORNER, x - mAt[0], y - mAt[1]);
        }
        if (HANDLE_TOP.equals(handle.handle)) {
            return overlay.beginDriven(new Target(Kind.HANDLE_CORNER, spot.row, spot.first, item),
                Drag.RESIZE_TOP, x - mAt[0], y - mAt[1]);
        }
        boolean left = "left".equals(handle.handle);
        return overlay.beginDriven(new Target(left ? Kind.HANDLE_LEFT : Kind.HANDLE_RIGHT, spot.row, spot.first, item),
            left ? Drag.RESIZE_LEFT : Drag.RESIZE_RIGHT, x - mAt[0], y - mAt[1]);
    }

    @Override
    public void size(float x, float y) {
        if (mSizeOnNewRow != null) {
            float slop = android.view.ViewConfiguration.get(mOverlay.getContext()).getScaledTouchSlop();
            if (Math.hypot(x - mSizeDownX, y - mSizeDownY) < slop) return;
            mSizeOnNewRow = null;
        }
        move(x, y);
    }

    @Override
    public void endSize(boolean canceled) {
        DockEditorStage.NewRow tapped = mSizeOnNewRow;
        mSizeOnNewRow = null;
        endDrag(canceled || tapped != null);
        if (tapped != null && !canceled && mController != null) mController.tapNewRow(tapped.before);
    }

    /** Where a pull on an edge went down, and the place for a new row there: with no travel it is a tap on that. */
    private float mSizeDownX;
    private float mSizeDownY;
    @Nullable private DockEditorStage.NewRow mSizeOnNewRow;

    private void endDrag(boolean canceled) {
        if (mOverlay == null) return;
        mDropping = true;
        try {
            mOverlay.endDriven(canceled);
        } finally {
            mDropping = false;
        }
    }

    // ------------------------------------------------------------------------------ the screen

    @Override
    public void refresh() {
        DockEditorController controller = mController;
        if (controller == null) return;
        // Linking or unlinking with Linux apps in front changes which layout is edited.
        if (controller.isOpen() && controller.linked() != mFollowedLinked && followFront()) return;
        if (mOverlay != null) mOverlay.update();
        if (flashPlaced(controller)) {
            render();
            if (mChanged != null) mChanged.run();
            return;
        }
        // The model moved its selection (a step selected what it made or moved): edit mode follows,
        // once the Dock has laid out the place it names (the step's geometry is posted after it).
        List<String> ids = idsOf(controller.selection());
        if (!ids.equals(mPushed)) {
            Geometry now = geometry();
            boolean landed = landed(ids, now);
            if (!landed && mSelectionWaitsOn == null) mSelectionWaitsOn = now;
            // A geometry that came and still lacks the place does not hold the selection any longer.
            if (landed || now != mSelectionWaitsOn) {
                mSelectionWaitsOn = null;
                mPushed = ids;
                mEditMode.selectThings(ids);
            }
        } else {
            mSelectionWaitsOn = null;
        }
        render();
        if (mChanged != null) mChanged.run();
    }

    /** Whether every id in {@code ids} stands where {@code geometry} draws it. */
    static boolean landed(@NonNull List<String> ids, @NonNull Geometry geometry) {
        for (String id : ids) {
            int row = rowOf(id);
            if (row >= 0) {
                if (geometry.row(row) == null) return false;
                continue;
            }
            DockEdit.Spot spot = spotOf(id);
            Item item = spot == null ? null : geometry.item(spot);
            if (item == null || !item.spot.equals(spot)) return false;
        }
        return true;
    }

    @Override
    public void refusal(@NonNull com.termux.app.controlbar.dock.edit.DockEdit.Result refused) {
        Context context = context();
        if (context == null) return;
        notice(DockRefusals.say(context, refused));
    }

    @Override
    public void notice(@NonNull String message) {
        Context context = context();
        if (context == null) return;
        String words = message;
        mNotices++;
        if (mDropping && mOverlay != null) mOverlay.sayAtDrop(words);
        else com.termux.app.notice.AppNotice.show(context, words);
    }

    /** Items were removed: the notice names them and its tap puts them back (the step is taken back through Undo). */
    @Override
    public void removed(@NonNull List<DockItem> items, @NonNull Runnable undo) {
        Context context = context();
        if (context == null) return;
        String words = items.isEmpty() ? context.getString(R.string.dock_editor_removed_row)
            : items.size() == 1
            ? context.getString(R.string.dock_editor_removed, nameOf(context, items.get(0)))
            : context.getString(R.string.dock_editor_removed_many, items.size());
        com.termux.app.notice.AppNotice.undoable(context, words, context.getString(R.string.home_item_removed_undo_hint),
            undo, com.termux.app.launcher.widget.HomeItemUndo.HOLD_MS, R.drawable.ic_rl_delete);
        mLastUndo = undo;
    }

    @Override
    public void wasReset(@NonNull Runnable undo) {
        Context context = context();
        if (context == null) return;
        com.termux.app.notice.AppNotice.undoable(context, context.getString(R.string.dock_editor_was_reset),
            context.getString(R.string.home_item_removed_undo_hint), undo,
            com.termux.app.launcher.widget.HomeItemUndo.HOLD_MS, R.drawable.ic_edit_bar_revert);
        mLastUndo = undo;
    }

    @NonNull
    static String nameOf(@NonNull Context context, @NonNull DockItem item) {
        return item.isBlock() ? DockEditorCards.blockName(context, item.block())
            : DockEditorCards.buttonName(context, item.button());
    }

    @Override
    public void say(@NonNull DockEditorController.Say what) {
        Context context = context();
        if (context == null) return;
        int words;
        switch (what) {
            case NO_EMPTY_ROW: words = R.string.dock_editor_no_empty_row; break;
            case BUTTON_GONE: words = R.string.dock_editor_button_gone; break;
            case NOT_ALLOWED: words = R.string.dock_editor_not_allowed; break;
            case PICK_FIRST: words = R.string.dock_editor_pick_first; break;
            case NO_ROW_SHOWS: words = R.string.dock_editor_no_row_shows; break;
            case NO_ROW_FOR_PAGE:
            default: words = R.string.dock_editor_no_turning_row; break;
        }
        notice(context.getString(words));
    }

    @Override
    public void showCard(@NonNull Card card) {
        // Arrange's sheet shows the form in place of its shelf.
        if (mArranging) {
            mHolderShows = null;
            if (mFormChanged != null) mFormChanged.run();
            render();
            return;
        }
        // A form or a question with nothing of the Dock's up shows on the Dock's own card.
        if (mHolder == null) mEditMode.selectThings(Collections.singletonList(ThingIds.DOCK));
        mHolderShows = null;
        render();
    }

    @Override
    public void closeCard() {
        mHolderShows = null;
        if (mArranging && mFormChanged != null) mFormChanged.run();
        render();
    }

    /** The holder Arrange's form is drawn in, or null; for a test. */
    @VisibleForTesting @Nullable FrameLayout formHolder() {
        return mFormHolder;
    }

    @Override
    public boolean dockBack() {
        return onBack();
    }

    @Override
    public boolean formOpen() {
        DockEditorController controller = mController;
        Card card = controller == null || !controller.isOpen() ? null : controller.card();
        return card != null && card != Card.BUTTON && card != Card.ROW;
    }

    @Nullable @Override
    public com.termux.app.things.ThingCard formCard() {
        return new HolderCard() {
            @NonNull @Override public View build(@NonNull Context context, @NonNull Thing thing) {
                FrameLayout holder = (FrameLayout) super.build(context, thing);
                mFormHolder = holder;
                return holder;
            }

            @Override public void released() {
                if (mFormHolder != null && mFormHolder == mView) mFormHolder = null;
                super.released();
            }
        };
    }

    @Override
    public void setFormListener(@Nullable Runnable changed) {
        mFormChanged = changed;
    }

    @Nullable private Runnable mFormChanged;
    /** The holder Arrange's sheet shows a form in: left blank (not the selection's card) when no form is up. */
    @Nullable private FrameLayout mFormHolder;

    /** Tap and Swipe up pick in a sub-page of the sheet: the table under a back arrow. */
    @Override
    public void showSheet() {
        DockEditorController controller = mController;
        DockEdit.Spot spot = controller == null ? null : controller.selection().single();
        if (controller == null || controller.picking() == null || spot == null) return;
        openSub(controller.picking() == DockEditorController.Slot.TAP ? Sub.TAP : Sub.UP, spot);
    }

    @Override
    public void closeSheet() {
        if (mSub != Sub.TAP && mSub != Sub.UP) return;
        mSub = null;
        mSubSpot = null;
        if (mFormChanged != null) mFormChanged.run();
    }

    @Override
    public void dispose() {
        DockEditorOverlay overlay = mOverlay;
        mOverlay = null;
        mSub = null;
        mSubSpot = null;
        mHolder = null;
        mHolderShows = null;
        if (overlay != null && overlay.getParent() instanceof ViewGroup) {
            ((ViewGroup) overlay.getParent()).removeView(overlay);
        }
    }

    // ------------------------------------------------------------------------------ Arrange's board

    /** Whether edit mode stands the Dock as Arrange's board: the overlay draws it then, and only then. */
    private boolean mArranging;
    /** The keyboard state asked for before Arrange: leaving puts it back (the head's previews go with Arrange). */
    private boolean mTypingBeforeArrange;
    @Nullable private DockEditorOverlay.CarryHost mCarryHost;

    @Override
    public boolean dockRect(@NonNull int[] out) {
        Geometry geometry = geometry();
        if (geometry.isEmpty() || mOverlay == null) return false;
        origin();
        out[0] = geometry.card.left + mAt[0];
        out[1] = geometry.card.top + mAt[1];
        out[2] = geometry.card.right + mAt[0];
        out[3] = geometry.card.bottom + mAt[1];
        return out[2] > out[0] && out[3] > out[1];
    }

    @Override
    public void arrange(boolean on, @Nullable com.termux.app.editmode.DockBoard.Bin bin) {
        boolean wasArranging = mArranging;
        if (on && !wasArranging && mController != null) {
            mTypingBeforeArrange = mController.typingWanted();
            // Both states' rows stand together here: a new row shows whether you type or not.
            mController.setTyping(false);
        }
        mArranging = on;
        // The head's Terminal or Display is the board's: off the board the Dock is the page in front's again.
        if (!on && mChosen != null) {
            mChosen = null;
            followFront();
        }
        if (mController != null) mController.setBoard(on);
        if (mHost != null) mHost.stage().setBoard(on);
        mCarryHost = !on || bin == null ? null : new DockEditorOverlay.CarryHost() {
            @Override public void onCarry(boolean carrying) {
                bin.onCarry(carrying);
            }

            @Nullable @Override public android.graphics.RectF binRect() {
                android.graphics.RectF rect = bin.binRect();
                if (rect == null) return null;
                // The bin comes in the desktop's screen px; the overlay hit-tests in its own.
                origin();
                rect.offset(-mAt[0], -mAt[1]);
                return rect;
            }

            @Override public void onBinHover(boolean over) {
                bin.onBinHover(over);
            }

            @Override public void onGhost(@Nullable android.graphics.RectF rect, @NonNull String label, boolean refused) {
                if (rect != null) {
                    // The overlay's px to the desktop's screen px, as the bin's rectangle goes the other way.
                    origin();
                    rect.offset(mAt[0], mAt[1]);
                }
                bin.onGhost(rect, label, refused);
            }

            @Override public void onWords(@Nullable String words) {
                bin.onWords(words);
            }

            /** The carried item's picture: drawn once from the Dock at pick-up, recycled when let go. */
            @Nullable private android.graphics.Bitmap mPicture;

            @Override public void onCarried(@Nullable DockEditorStage.Item item) {
                android.graphics.Bitmap was = mPicture;
                mPicture = null;
                if (was != null) {
                    bin.onGhostPicture(null);
                    was.recycle();
                }
                LauncherDockEditorHost host = mHost;
                if (item == null || host == null) return;
                int w = item.drawn.width();
                int h = item.drawn.height();
                if (w <= 0 || h <= 0) return;
                android.graphics.Bitmap picture = android.graphics.Bitmap.createBitmap(w, h,
                    android.graphics.Bitmap.Config.ARGB_8888);
                boolean drawn;
                try {
                    drawn = host.stage().drawPart(item.drawn, new android.graphics.Canvas(picture));
                } catch (RuntimeException e) {
                    // A software canvas refuses a hardware bitmap (an app's icon): the item's own face stands in.
                    drawn = false;
                }
                if (!drawn) {
                    picture.recycle();
                    // The Dock cannot draw it: the item's own glyph in the ink, nothing behind it.
                    picture = glyphPicture(host.activity(), item);
                    if (picture == null) return;
                }
                mPicture = picture;
                bin.onGhostPicture(picture);
            }
        };
        DockEditorOverlay overlay = mOverlay;
        if (overlay != null) {
            overlay.setAlpha(on ? 1f : 0f);
            overlay.setBoard(on);
            overlay.setCarryHost(mCarryHost);
            if (!on) overlay.setBoardTransform(1f, 0f, 0f, 0f, 0f);
        }
        // The typing rows the preview brought go with Arrange, and so does the cell the board aimed at.
        if (!on && wasArranging && mController != null) mController.setTyping(mTypingBeforeArrange);
    }

    /**
     * The carried item's own face in the surface's ink, centred in a picture the size of its drawn
     * shape and on nothing: a block's glyph, an app's icon, a tool action's glyph, else its legend
     * (a key's name, a label). Null only for an item with no size.
     */
    @Nullable
    private android.graphics.Bitmap glyphPicture(@NonNull Context context, @NonNull DockEditorStage.Item item) {
        DockEditorController controller = mController;
        DockItem held = controller == null ? null : controller.itemAt(item.spot);
        int w = item.drawn.width();
        int h = item.drawn.height();
        if (held == null || w <= 0 || h <= 0) return null;
        android.graphics.Bitmap picture = android.graphics.Bitmap.createBitmap(w, h,
            android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas = new android.graphics.Canvas(picture);
        int side = Math.min(Math.min(w, h), DockEditorLook.dp(context, GLYPH_PICTURE_DP));
        int ink = DockEditorLook.ink(context);
        android.graphics.drawable.Drawable face = faceOf(context, held);
        if (face != null) {
            face.setBounds((w - side) / 2, (h - side) / 2, (w + side) / 2, (h + side) / 2);
            try {
                face.draw(canvas);
                return picture;
            } catch (RuntimeException e) {
                // A hardware bitmap a software canvas refuses: the legend stands in.
                picture.eraseColor(android.graphics.Color.TRANSPARENT);
            }
        }
        android.text.TextPaint paint = new android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        paint.setColor(ink);
        paint.setTextAlign(android.graphics.Paint.Align.CENTER);
        paint.setTextSize(DockEditorLook.dp(context, GLYPH_PICTURE_DP) / 1.5f);
        String legend = nameOf(context, held);
        // The legend shrinks to the picture's width, to a floor, then is cut by the picture's edge.
        float room = w - 2f * DockEditorLook.dp(context, 4);
        float wide = paint.measureText(legend);
        if (wide > room && wide > 0f) paint.setTextSize(Math.max(paint.getTextSize() * room / wide,
            DockEditorLook.dp(context, 10)));
        canvas.drawText(legend, w / 2f, h / 2f - (paint.descent() + paint.ascent()) / 2f, paint);
        return picture;
    }

    /** The drawable that is {@code item}'s face (tinted in the ink, or an app's own icon), null where it has only a legend. */
    @Nullable
    private android.graphics.drawable.Drawable faceOf(@NonNull Context context, @NonNull DockItem item) {
        int ink = DockEditorLook.ink(context);
        android.graphics.drawable.Drawable glyph = null;
        if (item.isBlock()) {
            glyph = androidx.core.content.ContextCompat.getDrawable(context, item.block().glyphRes());
        } else if (item.button().label() != null && !item.button().label().isEmpty()) {
            return null;
        } else if (item.button().tap().kind() == com.termux.app.controlbar.dock.DockAct.Kind.APP) {
            return appIcon(context, item.button().tap());
        } else {
            glyph = com.termux.app.controlbar.ControlBar.toolGlyph(context, item.button().tap());
        }
        if (glyph == null) return null;
        glyph = glyph.mutate();
        glyph.setTint(ink);
        return glyph;
    }

    /** The icon the launcher's store holds now for an App button's app (its own copy to size), or null. */
    @Nullable
    private static android.graphics.drawable.Drawable appIcon(@NonNull Context context,
                                                              @NonNull com.termux.app.controlbar.dock.DockAct act) {
        com.termux.app.launcher.data.LauncherAppDataProvider provider =
            com.termux.app.launcher.data.LauncherAppDataProvider.getInstance(context);
        String activity = act.activity();
        com.termux.app.launcher.model.LauncherAppEntry entry = activity == null ? null
            : provider.findByRef(new com.termux.app.launcher.model.AppRef(act.packageName(), activity));
        if (entry == null) entry = provider.findDefaultByPackage(act.packageName());
        android.graphics.drawable.Drawable icon = entry == null ? null : provider.icons().peek(entry);
        android.graphics.drawable.Drawable.ConstantState state = icon == null ? null : icon.getConstantState();
        return state == null ? null : state.newDrawable().mutate();
    }

    /** The glyph the carry falls back to, dp. */
    private static final int GLYPH_PICTURE_DP = 24;

    @Override
    public void drawBoard(float scale, float pivotX, float pivotY, float translationX, float translationY) {
        DockEditorOverlay overlay = mOverlay;
        if (overlay == null) return;
        origin();
        // Overlay px -> desktop screen px (+ origin) -> the shell's transform -> overlay px (- origin).
        overlay.setBoardTransform(scale, pivotX - mAt[0], pivotY - mAt[1], translationX, translationY);
    }

    @Override
    public boolean typingShown() {
        DockEditorController controller = mController;
        return controller != null && controller.isOpen() && controller.typing();
    }

    public void showTyping(boolean typing) {
        DockEditorController controller = mController;
        if (controller == null || !controller.isOpen()) return;
        controller.setTyping(typing);
    }

    @Nullable
    @Override
    public String pinnedApps() {
        DockEditorController controller = mController;
        if (controller == null || !controller.isOpen()) return null;
        for (DockEditorStage.Row row : geometry().rows) {
            for (Item item : row.items) {
                DockItem held = controller.itemAt(item.spot);
                if (held != null && held.block() == com.termux.app.controlbar.dock.DockBlock.PINNED_APPS) {
                    return itemId(item.spot);
                }
            }
        }
        return null;
    }

    @Override
    public int totalRoom() {
        DockEditorController controller = mController;
        if (controller == null || !controller.isOpen()) return 0;
        return DockBoardMeter.totalRoom(controller.layout(), controller.typing());
    }

    @Override
    public boolean railed() {
        DockEditorController controller = mController;
        return controller != null && controller.railed();
    }

    @Override
    public int linkState() {
        DockEditorController controller = mController;
        if (controller == null || !controller.isOpen() || controller.kind() == DockLayoutKind.HOME) return LINK_NONE;
        if (workspaceLayout() != LAYOUT_DISPLAY) return LINK_NONE;
        return controller.linked() ? LINK_ON : LINK_OFF;
    }

    @Override
    public int workspaceLayout() {
        LauncherDockEditorHost host = mHost;
        DockLayoutKind shown = mChosen != null ? mChosen : host == null ? null : host.frontKind();
        return shown == DockLayoutKind.LINUX_APPS ? LAYOUT_DISPLAY : LAYOUT_TERMINAL;
    }

    @Override
    public void chooseWorkspaceLayout(int layout) {
        DockEditorController controller = mController;
        if (controller == null || !controller.isOpen()) return;
        mChosen = layout == LAYOUT_DISPLAY ? DockLayoutKind.LINUX_APPS : DockLayoutKind.TERMINAL;
        followFront();
    }

    @Override
    public void tapLink() {
        DockEditorController controller = mController;
        if (controller != null && controller.isOpen()) controller.tapLink();
    }

    @Override
    public void layoutFooter(@NonNull ViewGroup holder) {
        DockEditorController controller = mController;
        if (controller == null || !controller.isOpen()) return;
        DockThingCards.layoutFooter(holder, controller);
    }

    @Override
    public int freeRoom() {
        DockEditorController controller = mController;
        if (controller == null || !controller.isOpen()) return 0;
        return DockBoardMeter.freeRoom(controller.layout(), controller.typing(), controller.page());
    }

    /** The last removal notice's action, for a test. */
    @Nullable private Runnable mLastUndo;

    @VisibleForTesting
    @Nullable
    Runnable lastUndoForTest() {
        return mLastUndo;
    }

    /** Close on the picked item's card, for a test. */
    @VisibleForTesting
    public void closeItemForTest() {
        closeItem();
    }

    // ------------------------------------------------------------------------------ cards

    /** An item's card: Tap, Swipe up, Label for a button, Width for a block; several: Group in pill. */
    @NonNull
    public ThingCard itemCard() {
        return new HolderCard();
    }

    /** A row's card: Shows, On every page; bin. */
    @NonNull
    public ThingCard rowCard() {
        return new HolderCard();
    }

    /** A selected group's card: its line with Ungroup. */
    @NonNull
    public ThingCard groupCard() {
        return new HolderCard();
    }

    /** The Dock card's grid section: layout, link and keyboard glyphs, cells, rows, row height, copy. */
    @NonNull
    public ThingCard dockSection() {
        return new HolderCard() {
            @NonNull @Override public View build(@NonNull Context context, @NonNull Thing thing) {
                FrameLayout holder = (FrameLayout) super.build(context, thing);
                mDockHolder = holder;
                return holder;
            }
        };
    }

    /** One card's content holder; what fills it follows the model's selection and open card. */
    private class HolderCard implements ThingCard {
        @Nullable FrameLayout mView;

        @NonNull @Override public View build(@NonNull Context context, @NonNull Thing thing) {
            FrameLayout holder = new FrameLayout(context);
            mView = holder;
            return holder;
        }

        @Override public void shown(@NonNull Thing thing) {
            if (mHolder != mView) mHolderShows = null;
            mHolder = mView;
            render();
        }

        @Override public void refresh() {
            // The clock's Face and the navigation button's Look are edit mode's, not the model's: a
            // pick or its Undo comes this way. Built again only when what it shows changed.
            if (mView != null && mHolder == mView) render();
        }

        @Override public void hidden() {
            if (mHolder == mView) {
                mHolder = null;
                mHolderShows = null;
            }
        }

        @Override public void released() {
            if (mDockHolder == mView) mDockHolder = null;
            mView = null;
        }
    }

    /** Fills the holder up now from the model; built again only when what it shows changed. */
    private void render() {
        FrameLayout holder = mHolder;
        DockEditorController controller = mController;
        LauncherDockEditorHost host = mHost;
        if (holder == null || controller == null || host == null || !controller.isOpen()) return;
        Card card = controller.card();
        if (holder == mFormHolder && !formOpen()) return;
        boolean dock = holder == mDockHolder;
        Object shows;
        if (card != null && card != Card.BUTTON && card != Card.ROW) {
            shows = DockEditorCards.shows(card, controller);
        } else if (dock) {
            shows = Arrays.asList("dock", controller.cardLayouts(), controller.kind(), controller.typing(),
                controller.extraKeysCardShown());
        } else {
            shows = Arrays.asList("selection", controller.cardLayouts(), controller.kind(), controller.selection(),
                controller.typing(), mArranging, mEditMode.clockFace(), mEditMode.navigationLook());
        }
        if (Objects.equals(shows, mHolderShows)) return;
        mHolderShows = shows;
        holder.removeAllViews();
        if (card != null && card != Card.BUTTON && card != Card.ROW) {
            DockEditorCards.build(card, holder, controller, host);
        } else if (dock) {
            DockThingCards.dock(holder, controller, mEditMode);
        } else {
            DockThingCards.selection(holder, controller, host, mEditMode, this::closeItem, this::openFromCard);
        }
    }

    // ------------------------------------------------------------------------------ sub-pages

    /** The sheet's sub-pages: the table under a back arrow, its tiles filling the selected item's slot. */
    private enum Sub { TAP, UP }

    @Nullable private Sub mSub;
    /** The item the sub-page was opened for: it closes when anything else is selected. */
    @Nullable private DockEdit.Spot mSubSpot;

    private void openSub(@NonNull Sub sub, @NonNull DockEdit.Spot spot) {
        mSub = sub;
        mSubSpot = spot;
        if (mFormChanged != null) mFormChanged.run();
    }

    /** The sub-page open now, or null: none, or its item is no longer the one selected. */
    @Nullable
    private Sub sub() {
        DockEditorController controller = mController;
        if (mSub == null || controller == null || !controller.isOpen()) return null;
        if (mSubSpot == null || !mSubSpot.equals(controller.selection().single())) {
            // Another selection let go of it for good: coming back to the item does not reopen it.
            mSub = null;
            mSubSpot = null;
            return null;
        }
        return mSub;
    }

    @Nullable
    @Override
    public String subPage() {
        Sub sub = sub();
        LauncherDockEditorHost host = mHost;
        if (sub == null || host == null) return null;
        return host.activity().getString(sub == Sub.TAP ? R.string.dock_editor_tap : R.string.dock_editor_swipe_up);
    }

    @Override
    public void closeSubPage() {
        DockEditorController controller = mController;
        Sub sub = mSub;
        if (sub == null) return;
        mSub = null;
        mSubSpot = null;
        // Tap and Swipe up are the controller's pick: letting go of it is its to do.
        if (controller != null && controller.sheetOpen()) controller.closeSheet();
        if (mFormChanged != null) mFormChanged.run();
    }

    @Override
    public boolean tablePicks() {
        return sub() != null;
    }

    /** Tap and Swipe up offer every button, no block. */
    @Override
    public boolean tableOffers(@NonNull AddItem item) {
        Sub sub = sub();
        DockEdit.Spot spot = mSubSpot;
        if (sub == null || spot == null) return false;
        return blockOf(item) == null && entryOf(item) != null;
    }

    @Override
    public void tablePick(@NonNull AddItem item) {
        DockEditorController controller = mController;
        Sub sub = sub();
        DockEdit.Spot spot = mSubSpot;
        if (controller == null || sub == null || spot == null) return;
        // The controller is picking (pickFor): a button fills the slot and ends the pick, an
        // entry with a form (App, Macro) opens it and the form's answer fills the slot.
        DockButton button = buttonOf(item);
        DockPickerCatalogue.Entry entry = entryOf(item);
        if (button != null) controller.placeButton(button);
        else if (entry != null) controller.picked(entry);
    }

    // ------------------------------------------------------------------------------ Add

    /** The Add sheet's entry being carried over the Dock now, or null. */
    @Nullable private AddItem mCarried;

    /**
     * A Dock entry held in the Add sheet is over ({@code rawX}, {@code rawY}): the overlay shows the
     * cells it would take there (plainly outlined where the Dock refuses it). A button or a block
     * only; an entry that opens a form is placed by a tap.
     */
    @Override
    public boolean carryOver(@NonNull AddItem item, float rawX, float rawY) {
        DockEditorController controller = mController;
        DockEditorOverlay overlay = mOverlay;
        if (controller == null || overlay == null || !controller.isOpen() || controller.railed()) return false;
        if (mCarried != item && !hold(controller, item)) return false;
        origin();
        float x = rawX - mAt[0];
        float y = rawY - mAt[1];
        DockEditorController.Placement place = controller.holdAt(x, y);
        if (place == null) {
            overlay.clearHold();
            return false;
        }
        overlay.setHold(place);
        return true;
    }

    /** Let go over the Dock: added where the overlay showed, as one step; placed as a tap places it. */
    @Nullable
    @Override
    public String dropAt(@NonNull AddItem item, float rawX, float rawY) {
        DockEditorController controller = mController;
        if (controller == null || mCarried != item || !controller.holding()) {
            letGo();
            return null;
        }
        origin();
        boolean placed;
        mDropping = true;
        try {
            placed = controller.holdRelease(rawX - mAt[0], rawY - mAt[1]);
        } finally {
            mDropping = false;
        }
        mCarried = null;
        if (mOverlay != null) mOverlay.clearHold();
        DockEdit.Spot spot = placed ? controller.selection().single() : null;
        // Dropped, a tile is placed as a tapped one is: a button that goes somewhere chosen opens
        // its card; anything else flashes and is let go, so the table stays for the next one.
        if (spot != null && !openFormIfAsked(spot)) {
            mFlashSpot = spot;
            mFlashWaitsOn = null;
            flashPlaced(controller);
        }
        return spot == null ? null : itemId(spot);
    }

    /** What the Dock placed from a drop it shows itself (a flash, or the card that asks a value): not picked. */
    @Override
    public boolean picksDropped() {
        return false;
    }

    /**
     * Selects the button at {@code spot} with its form open when its card picks where it goes
     * ({@link #asksValue}); false, changing nothing, for any other item.
     */
    private boolean openFormIfAsked(@Nullable DockEdit.Spot spot) {
        DockEditorController controller = mController;
        if (spot == null || controller == null || !asksValue(controller.itemAt(spot))) return false;
        if (!spot.equals(controller.selection().single())) {
            controller.select(com.termux.app.controlbar.dock.editor.DockEditorGestures.Selection.item(spot));
        }
        return itemFormOpen();
    }

    /** A second tap on what is picked: it is let go. */
    @Override
    public void unpick() {
        closeItem();
    }

    @Override
    public void carryLeft(@NonNull AddItem item) {
        DockEditorController controller = mController;
        // Off the Dock it is still held: the Dock goes on showing where it can go.
        if (mCarried == null) return;
        if (controller != null) controller.holdAway();
        if (mOverlay != null) mOverlay.clearHold();
    }

    @Override
    public void carryBegan(@NonNull AddItem item) {
        DockEditorController controller = mController;
        if (controller == null || !controller.isOpen() || controller.railed()) return;
        if (hold(controller, item) && mOverlay != null) mOverlay.invalidate();
    }

    @Override
    public void carryEnded(@NonNull AddItem item) {
        letGo();
    }

    private boolean hold(@NonNull DockEditorController controller, @NonNull AddItem item) {
        letGo();
        DockButton button = buttonOf(item);
        if (!controller.beginCarry(button, button == null ? blockOf(item) : null)) return false;
        mCarried = item;
        return true;
    }

    /** What is held is put down, and the Dock shows no more places. */
    private void letGo() {
        if (mCarried == null) return;
        mCarried = null;
        if (mController != null) mController.holdCancel();
        if (mOverlay == null) return;
        mOverlay.clearHold();
        mOverlay.invalidate();
    }

    /** The Layout tab's table: every block, placed ones too, then the catalogue's buttons for the layout edited. */
    @Nullable
    @Override
    public List<AddItem> shelfItems(@NonNull Context context) {
        DockEditorController controller = mController;
        LauncherDockEditorHost host = mHost;
        if (controller == null || host == null || !controller.isOpen()) return null;
        return DockAddEntries.shelf(context, controller.layout(), controller.kind());
    }

    /** A widget as the Dock itself draws it; a button and a key have their tile. */
    @Nullable
    @Override
    public android.graphics.Picture picture(@NonNull AddItem item, int widthPx) {
        LauncherDockEditorHost host = mHost;
        DockBlock block = blockOf(item);
        if (host == null || block == null || !mArranging) return null;
        return widthPx > 0 ? host.stage().pictureWide(block, widthPx) : host.stage().picture(block, block.addWidth());
    }

    @Nullable
    @Override
    public android.graphics.drawable.Drawable pictureGround(float radiusPx,
                                                            @NonNull java.util.function.IntSupplier leftPx) {
        LauncherDockEditorHost host = mHost;
        return host == null ? null : host.dockGlass(radiusPx, leftPx);
    }

    @Override
    public int pictureInk() {
        LauncherDockEditorHost host = mHost;
        return host == null ? 0xFFFFFFFF : host.dockInk();
    }

    @NonNull
    @Override
    public List<String> suggested() {
        DockEditorController controller = mController;
        return controller == null || !controller.isOpen() ? Collections.emptyList()
            : suggestedFor(controller);
    }

    /** What is suggested stays as it was when its Dock came up: nothing moves in the list as you add from it. */
    @NonNull private List<String> mSuggested = Collections.emptyList();
    @Nullable private DockEditorController mSuggestedBy;
    @Nullable private DockLayoutKind mSuggestedFor;

    @NonNull
    private List<String> suggestedFor(@NonNull DockEditorController controller) {
        if (mSuggestedBy != controller || mSuggestedFor != controller.kind()) {
            mSuggestedBy = controller;
            mSuggestedFor = controller.kind();
            mSuggested = DockPickerCatalogue.suggested(controller.layout(), controller.kind());
        }
        return mSuggested;
    }

    /** How often the widgets' pictures changed: edit mode draws them again when it moved. */
    private int mPictures;

    @Override
    public int picturesKey() {
        return mPictures;
    }

    @Override
    public void picturesChanged() {
        mPictures++;
        if (mArranging && mChanged != null) mChanged.run();
    }

    @Nullable
    @Override
    public String unavailable(@NonNull Context context, @NonNull AddItem item) {
        LauncherDockEditorHost host = mHost;
        if (host == null || blockOf(item) != DockBlock.GPU || !host.gpuNeedsBackend()) return null;
        return context.getString(R.string.dock_item_gpu_needs_backend);
    }

    /** The item the table placed with a tap, until the Dock has laid out its place and it has flashed. */
    @Nullable private DockEdit.Spot mFlashSpot;
    /** The geometry the flash first waited on: a later one that still lacks the place ends the wait. */
    @Nullable private Geometry mFlashWaitsOn;

    @Override
    public void tablePlaced(@NonNull String thingId) {
        DockEditorController controller = mController;
        if (controller == null || !controller.isOpen()) return;
        DockEdit.Spot spot = spotOf(thingId);
        // A button that goes somewhere chosen (which pane, which layout) stays selected with its
        // form open: the choice is the next thing to make.
        if (openFormIfAsked(spot)) return;
        // The model selected what it placed; the Dock lays its place out in a pass after this
        // one. Until then edit mode is not told of the selection: the item flashes, never a ring.
        mFlashSpot = spot;
        mFlashWaitsOn = null;
        flashPlaced(controller);
    }

    /** Whether {@code item} is a button whose card picks where it goes: a number, a keyboard layout or type. */
    static boolean asksValue(@Nullable com.termux.app.controlbar.dock.DockItem item) {
        if (item == null || item.isBlock()) return false;
        com.termux.app.controlbar.dock.DockAct tap = item.button().tap();
        if (tap.kind() != com.termux.app.controlbar.dock.DockAct.Kind.ACTION) return false;
        com.termux.app.controlbar.dock.DockCatalogue.Button listed =
            com.termux.app.controlbar.dock.DockCatalogue.ofAction(tap.value());
        return listed != null && (listed.value == com.termux.app.controlbar.dock.DockCatalogue.Value.NUMBER
            || listed.argument() != null);
    }

    /**
     * The placed item's flash, once its place is laid out: it flashes there and the selection the
     * step made is let go. True while the selection is the placed item's and so not edit mode's.
     */
    private boolean flashPlaced(@NonNull DockEditorController controller) {
        DockEdit.Spot spot = mFlashSpot;
        if (spot == null) return false;
        if (!spot.equals(controller.selection().single())) {
            mFlashSpot = null;
            return false;
        }
        Geometry now = geometry();
        boolean landed = landed(Collections.singletonList(itemId(spot)), now);
        if (!landed && mFlashWaitsOn == null) mFlashWaitsOn = now;
        if (!landed && now == mFlashWaitsOn) return true;
        mFlashSpot = null;
        mFlashWaitsOn = null;
        if (landed && mOverlay != null) {
            mOverlay.update();
            mOverlay.flashSelected();
        }
        // This refreshes again, with nothing selected.
        controller.select(Selection.NONE);
        return true;
    }

    @Override
    public int standingKey() {
        DockEditorController controller = mController;
        if (controller == null || !controller.isOpen()) return 0;
        int key = 0;
        for (DockBlock block : DockBlock.values()) {
            if (!DockPlaces.open(controller.layouts(), controller.kind(), block)) key |= 1 << block.ordinal();
        }
        for (DockButton button : DockPlaces.buttonsOnTop(controller.layout())) key = 31 * key + button.hashCode();
        return key;
    }

    @Override
    public boolean stands(@NonNull AddItem item) {
        DockEditorController controller = mController;
        if (controller == null || !controller.isOpen()) return false;
        DockButton button = buttonOf(item);
        if (button != null) return !DockPlaces.open(controller.layouts(), controller.kind(), button);
        DockBlock block = blockOf(item);
        return block != null && !DockPlaces.open(controller.layouts(), controller.kind(), block);
    }

    /** The one on the Dock flashes, as one just placed does. */
    @Override
    public void showStanding(@NonNull AddItem item) {
        DockEditorController controller = mController;
        DockEditorOverlay overlay = mOverlay;
        if (controller == null || overlay == null) return;
        DockButton given = buttonOf(item);
        DockButton button = given == null ? null : DockPlaces.asPlaced(controller.layouts(), given);
        DockBlock block = given == null ? blockOf(item) : null;
        if (button == null && block == null) return;
        for (DockEditorStage.Row row : geometry().rows) {
            for (Item each : row.items) {
                DockItem held = controller.itemAt(each.spot);
                if (held != null && (button == null ? held.block() == block : button.equals(held.button()))) {
                    overlay.flash(each);
                    return;
                }
            }
        }
    }

    @Override
    public boolean canPlace(@NonNull AddItem item, @Nullable String replacing) {
        DockEditorController controller = mController;
        if (controller == null || !controller.isOpen() || controller.railed()) return false;
        if (!AddItem.KIND_DOCK.equals(item.kind) && !AddItem.KIND_APP.equals(item.kind)) return false;
        DockButton button = buttonOf(item);
        DockBlock block = blockOf(item);
        if (replacing == null) return button != null || block != null || entryOf(item) != null;
        DockEdit.Spot spot = spotOf(replacing);
        DockItem old = controller.itemAt(spot);
        if (old == null) return false;
        if (button != null) return true;
        return block != null && spot.page == 0 && old.width() >= block.leastWidth();
    }

    @Override
    public boolean handedOn() {
        DockEditorController controller = mController;
        return controller != null && controller.addInForm();
    }

    /**
     * The Dock's entries for the one Add sheet: the catalogue of the layout this visit is editing
     * (never the page in front, which a visit need not follow), with the status row where it stands;
     * null with no visit under way.
     */
    @Nullable
    public List<AddItem> addItems(@NonNull Context context) {
        DockEditorController controller = mController;
        LauncherDockEditorHost host = mHost;
        if (controller == null || host == null || !controller.isOpen()) return null;
        return DockAddEntries.shelf(context, controller.layout(), controller.kind());
    }

    @Nullable
    @Override
    public String place(@NonNull AddItem item, @Nullable String replacing) {
        DockEditorController controller = mController;
        if (controller == null || !controller.isOpen()) return null;
        DockButton button = buttonOf(item);
        DockBlock block = blockOf(item);
        if (replacing != null) {
            DockEdit.Spot spot = spotOf(replacing);
            if (spot == null || !controller.replace(spot, button, block)) return null;
        } else if (button != null) {
            if (!controller.placeButton(button)) return null;
        } else if (block != null || entryOf(item) != null) {
            DockPickerCatalogue.Entry entry = entryOf(item);
            if (entry != null) controller.picked(entry);
            else if (!controller.placeBlock(block)) return null;
            // A form (text, combination, app) opens on the Dock's card; nothing is placed yet.
            if (entry != null && entry.opensForm()) return null;
        } else {
            return null;
        }
        DockEdit.Spot placed = controller.selection().single();
        return placed == null ? null : itemId(placed);
    }

    @Nullable
    private static DockPickerCatalogue.Entry entryOf(@NonNull AddItem item) {
        return item.payload instanceof DockPickerCatalogue.Entry ? (DockPickerCatalogue.Entry) item.payload : null;
    }

    @Nullable
    private static DockButton buttonOf(@NonNull AddItem item) {
        if (item.payload instanceof DockButton) return (DockButton) item.payload;
        DockPickerCatalogue.Entry entry = entryOf(item);
        return entry == null ? null : entry.button;
    }

    @Nullable
    private static DockBlock blockOf(@NonNull AddItem item) {
        if (item.payload instanceof DockBlock) return (DockBlock) item.payload;
        DockPickerCatalogue.Entry entry = entryOf(item);
        return entry == null ? null : entry.block;
    }

    /** The model, for a test. */
    @VisibleForTesting
    @Nullable
    DockEditorController controller() {
        return mController;
    }

    /** The overlay, for a test. */
    @VisibleForTesting
    @Nullable
    DockEditorOverlay overlay() {
        return mOverlay;
    }

    /** Words of the layout edited now ("Terminal layout"), for the Dock card's head. */
    @NonNull
    static String layoutWords(@NonNull Context context, @NonNull DockLayoutKind kind) {
        int name = kind == DockLayoutKind.HOME ? R.string.dock_editor_home
            : kind == DockLayoutKind.TERMINAL ? R.string.dock_editor_terminal : R.string.dock_editor_linux_apps;
        return context.getString(R.string.dock_things_layout, context.getString(name));
    }
}
