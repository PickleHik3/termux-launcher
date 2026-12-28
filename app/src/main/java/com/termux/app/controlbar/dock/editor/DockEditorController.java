package com.termux.app.controlbar.dock.editor;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.DockAct;
import com.termux.shared.termux.tools.ToolAliases;
import com.termux.app.controlbar.dock.DockCatalogue;
import com.termux.app.controlbar.dock.DockBlock;
import com.termux.app.controlbar.dock.DockButton;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockLayoutKind;
import com.termux.app.controlbar.dock.DockExtraKeysImport;
import com.termux.app.controlbar.dock.DockExtraKeysSource;
import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.controlbar.dock.DockRefusal;
import com.termux.app.controlbar.dock.DockRow;
import com.termux.app.controlbar.dock.edit.DockEdit;
import com.termux.app.controlbar.dock.edit.DockEditSession;
import com.termux.app.controlbar.dock.edit.DockFollow;
import com.termux.app.controlbar.dock.edit.DockPickerCatalogue;
import com.termux.app.controlbar.dock.edit.DockPlaces;
import com.termux.app.controlbar.dock.editor.DockEditorGestures.Selection;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntUnaryOperator;

/**
 * The Dock editor's owner (ADR 0051): one session of arranging the Dock in its real place. It
 * holds the editing session, the layout and keyboard state being arranged, the page in front and
 * the selection; every step goes through {@link DockEditSession#apply} (which saves through the
 * store at once) and any refusal is shown in the model's own words. Views are the {@link Screen}'s;
 * this class has no Android in it, so its decisions are tested with a fake host and stage.
 */
public final class DockEditorController {

    /** What the editor needs from the launcher: one implementation at the activity's control-bar seam. */
    public interface Host {
        /** The live Dock. */
        @NonNull DockEditorStage stage();
        /** The Dock layouts as stored now. */
        @NonNull DockLayouts layouts();
        /** The shipped layouts, which Reset goes back to. */
        @NonNull DockLayouts shipped();
        /** Where each step is saved. */
        @NonNull DockEditSession.Sink sink();
        /** The layout of the pane in front when the editor opens. */
        @NonNull DockLayoutKind frontKind();
        /** Whether the keyboard is up when the editor opens. */
        boolean typing();
        /**
         * Reads the extra keys the user wrote in {@code termux.properties} away from the main thread
         * and hands them to {@code answer} on the main thread, once (null when there are none).
         */
        void readExtraKeys(@NonNull java.util.function.Consumer<DockExtraKeysSource.Pages> answer);
        /** Whether the old extra-keys strip's switch is on (it is no longer shown; its keys are not yet in the Dock). */
        boolean oldStripShown();
        /** Whether the Dock is a rail now (a phone turned sideways): there is nothing to arrange on it. */
        boolean dockIsRail();
        /** The fingerprint of the extra keys the card was last answered for (added or closed), or null. */
        @Nullable String extraKeysAnswered();
        /** Remembers {@code fingerprint} as answered (null forgets it); stored without waiting. */
        void rememberExtraKeys(@Nullable String fingerprint);
        /** The sentences of the notice after the keys were added. */
        @NonNull DockEditorImportNotice.Phrases importPhrases();
        /** Builds the editor's views; called once per opening. */
        @NonNull Screen createScreen(@NonNull DockEditorController controller);
    }

    /** The editor's views: the strip, the context row, the overlay, the cards and the sheet. */
    public interface Screen {
        /** Read everything again from the controller and redraw; sets only what changed. */
        void refresh();
        /** Shows {@code message} as the editor's notice. */
        void notice(@NonNull String message);
        /** Shows why the Dock model refused a change, in the user's language. */
        default void refusal(@NonNull DockEdit.Result refused) {
            notice(String.valueOf(refused.message()));
        }
        /** Shows one of the editor's own sentences. */
        void say(@NonNull Say what);
        /**
         * Items were removed (one step): shows that they were, offering {@code undo}, which takes
         * that step back and does nothing once another step has followed it.
         */
        default void removed(@NonNull List<DockItem> items, @NonNull Runnable undo) { }
        /** The Dock went back to how it came: says so, offering {@code undo} as {@link #removed} does. */
        default void wasReset(@NonNull Runnable undo) { }
        /** Opens {@code card} over the strip, replacing any card open. */
        void showCard(@NonNull Card card);
        void closeCard();
        /** Opens the "Add button" sheet; {@link #picking()} says whether it picks for a card. */
        void showSheet();
        void closeSheet();
        /** The Dock would draw its items' pictures differently now ({@link DockEditorStage#picture}). */
        default void picturesChanged() { }
        /** Takes the views away. */
        void dispose();
    }

    /** The cards. */
    public enum Card { BUTTON, ROW, TEXT, COMBINATION, APP }

    /** The editor's own sentences (the model's are passed as they are). */
    public enum Say { NO_EMPTY_ROW, NO_ROW_FOR_PAGE, NO_ROW_SHOWS, BUTTON_GONE, NOT_ALLOWED, PICK_FIRST }

    /** Which of a button's acts the sheet picks for. */
    public enum Slot { TAP, UP }

    @NonNull private final Host mHost;
    @NonNull private final DockEditorStage mStage;
    @Nullable private DockEditSession mSession;
    @Nullable private Screen mScreen;
    @NonNull private DockLayoutKind mKind = DockLayoutKind.HOME;
    /** The keyboard state the board shows: the one asked for, except keyboard-down on a steady layout. */
    private boolean mTyping;
    /** The keyboard state asked for: the host's when the editor opens. */
    private boolean mTypingWanted;
    private int mPage;
    @NonNull private Selection mSelection = Selection.NONE;
    /** The label session being typed ({@link #setLabel(DockEdit.Spot, String, Object)}), what the layouts were before it, and after its last step. */
    @Nullable private Object mLabelSession;
    @Nullable private DockLayouts mLabelBase;
    @Nullable private DockLayouts mLabelResult;
    /** Set while one step is applied: it joins the editing session of this key for Undo. */
    @Nullable private Object mJoinKey;
    /** A label session another step has ended: its field's late commit (on losing focus) is dropped. */
    @Nullable private Object mEndedLabelSession;
    @Nullable private Card mCard;
    private boolean mSheet;
    @Nullable private Slot mPick;
    /** The button a pick under way changes: remembered when the pick opens, so a form cannot retarget. */
    @Nullable private DockEdit.Spot mPickSpot;
    /** True while a replacement is being written: its own step must not cancel the pick. */
    private boolean mReplacing;
    /** The user's extra keys read when the editor opened, their fingerprint, and whether the card is answered. */
    @Nullable private DockExtraKeysSource.Pages mExtraKeys;
    @Nullable private String mExtraFingerprint;
    private boolean mExtraAnswered = true;
    /** Counts openings: an answer for an earlier opening is dropped. */
    private int mOpenings;
    /** What the Dock held before the keys were added and where the session stood after (its position, which survives the history's bound): Undo past it brings the card back. */
    @Nullable private DockLayouts mBeforeImport;
    private int mImportStep = -1;
    /** The button or block held over the Dock from the sheet, and the last place worked out for it. */
    @Nullable private DockButton mHeldButton;
    @Nullable private DockBlock mHeldBlock;
    @Nullable private Placement mHeldPlace;
    @Nullable private DockLayouts mHeldPlaceFor;
    private final DockEditorStage.Listener mGeometryListener = new DockEditorStage.Listener() {
        @Override public void onGeometryChanged() {
            DockEditorController.this.onGeometryChanged();
        }

        @Override public void onPicturesChanged() {
            if (mScreen != null) mScreen.picturesChanged();
        }
    };

    public DockEditorController(@NonNull Host host) {
        mHost = host;
        mStage = host.stage();
    }

    // ------------------------------------------------------------------------------ open, close

    public boolean isOpen() {
        return mSession != null;
    }

    /** Opens on the layout of the pane in front, in its keyboard state, page 1. */
    public void open() {
        if (isOpen()) return;
        mSession = new DockEditSession(mHost.layouts(), mHost.shipped(), mHost.sink());
        mSession.setJournalSteps(mJournalSteps);
        mKind = mHost.frontKind();
        mTypingWanted = mHost.typing();
        mTyping = shownTyping();
        mPage = 0;
        mSelection = Selection.NONE;
        mOpenGroup = null;
        mCard = null;
        mSheet = false;
        mPick = null;
        mHeldButton = null;
        mHeldBlock = null;
        mHeldPlace = null;
        mBeforeImport = null;
        mImportStep = -1;
        mExtraKeys = null;
        mExtraFingerprint = null;
        mExtraAnswered = true;
        mStage.setListener(mGeometryListener);
        mStage.show(mKind, mTyping, mPage);
        mScreen = mHost.createScreen(this);
        mScreen.refresh();
        // The properties file is read off the main thread: the card appears when the answer arrives.
        final int opening = ++mOpenings;
        mHost.readExtraKeys(written -> onExtraKeysRead(opening, written));
    }

    /** The keys read for opening {@code opening}; dropped when the editor closed or opened again since. */
    private void onExtraKeysRead(int opening, @Nullable DockExtraKeysSource.Pages written) {
        if (!isOpen() || opening != mOpenings) return;
        // Nothing written: someone who had the old strip on saw the shipped keys, and is offered those.
        DockExtraKeysSource.Pages pages = written;
        if (pages == null && mHost.oldStripShown()) pages = DockExtraKeysSource.shipped();
        mExtraKeys = pages;
        mExtraFingerprint = DockExtraKeysFingerprint.of(pages);
        mExtraAnswered = mExtraFingerprint == null || mExtraFingerprint.equals(mHost.extraKeysAnswered());
        refresh();
    }

    /** Done, Back past everything, or the activity stopping: the Dock gets its own layout back. */
    public void close() {
        mStage.setListener(null);
        closeEditor();
    }

    /** A row made on top that nothing was put in goes on the way out, in each layout. */
    private void dropWaitingTopLines() {
        DockLayouts layouts = layouts();
        for (DockLayoutKind kind : DockLayoutKind.values()) {
            if (kind == DockLayoutKind.LINUX_APPS && layouts.isLinked()) continue;
            DockLayout less = DockEdit.withoutWaitingTopLines(layouts.of(kind));
            if (less != layouts.of(kind)) layouts = layouts.with(kind, less);
        }
        if (layouts != layouts()) mSession.apply(DockEdit.whole(layouts));
    }

    private void closeEditor() {
        if (!isOpen()) {
            mStage.clear();
            return;
        }
        // A label still being typed is committed on the way out, while the session can take it; that may
        // reload the store and stage a page, so the stage is cleared after it and nothing stages again.
        closeCardQuietly();
        dropWaitingTopLines();
        mAddInForm = false;
        mStage.clear();
        mSession = null;
        Screen screen = mScreen;
        mScreen = null;
        mCard = null;
        mSheet = false;
        mPick = null;
        mHeldButton = null;
        mHeldBlock = null;
        mHeldPlace = null;
        mSelection = Selection.NONE;
        if (screen != null) screen.dispose();
    }

    /** Back: the sheet or a card first (the sheet is on top), then the selection, then the editor. False when closed. */
    public boolean onBack() {
        if (!isOpen()) return false;
        if (mSheet) {
            closeSheet();
        } else if (mCard != null) {
            closeCard();
        } else if (!mSelection.isEmpty()) {
            select(Selection.NONE);
        } else {
            close();
        }
        return true;
    }

    // ------------------------------------------------------------------------------ reading

    @NonNull public DockLayoutKind kind() { return mKind; }
    public boolean typing() { return mTyping; }
    public int page() { return mPage; }

    /** The pages the page controls count: the bar's own policy (turning rows showing in this keyboard state). */
    public int pageCount() {
        return mBoard ? com.termux.app.controlbar.DockPages.boardPageCount(layout())
            : com.termux.app.controlbar.DockPages.pageCount(layout(), mTyping);
    }
    @NonNull public Selection selection() { return mSelection; }
    @Nullable public Card card() { return mCard; }
    public boolean sheetOpen() { return mSheet; }
    /** The act the sheet picks for, or null when it adds. */
    @Nullable public Slot picking() { return mPick; }

    @NonNull
    public DockLayouts layouts() {
        return mSession != null ? mSession.current() : mHost.layouts();
    }

    /** The layout being arranged (Terminal's while Linux apps follows it). */
    @NonNull
    public DockLayout layout() {
        return layouts().of(mKind);
    }

    public boolean linked() {
        return layouts().isLinked();
    }

    public int changes() {
        return mSession == null ? 0 : mSession.changes();
    }

    /** What Done would keep: the steps held, or 0 while the layouts equal the opening ones. */
    public int badge() {
        return mSession != null && mSession.dirty() ? mSession.changes() : 0;
    }

    /** Whether Revert has anything to put back. */
    public boolean canRevert() {
        return mSession != null && mSession.dirty();
    }

    public boolean canUndo() {
        return mSession != null && mSession.canUndo();
    }

    @NonNull
    public DockEditorStage.Geometry geometry() {
        return mStage.geometry();
    }

    /** Whether an Add went on from the sheet to one of the Dock's forms: it ends when that form is put away. */
    private boolean mAddInForm;

    /** Edit Dock stands: its list adds at the first free place, not in the selection's row. */
    private boolean mBoard;

    /** Edit Dock opens or closes. */
    public void setBoard(boolean board) {
        mBoard = board;
    }

    /** Whether the Add under way went on from the sheet to one of the Dock's forms, which places it. */
    public boolean addInForm() {
        return mAddInForm;
    }

    /** The item at {@code spot} in the layout being arranged, or null. */
    @Nullable
    public DockItem itemAt(@Nullable DockEdit.Spot spot) {
        if (spot == null) return null;
        for (DockItem item : layout().itemsOf(spot.row, spot.page)) {
            if (item.covers(spot.line, spot.first)) return item;
        }
        return null;
    }

    /** The one selected item's button, or null for a block or anything else. */
    @Nullable
    public DockButton selectedButton() {
        DockItem item = itemAt(mSelection.single());
        return item == null || item.isBlock() ? null : item.button();
    }

    /** The selected row, or null. */
    @Nullable
    public DockRow selectedRow() {
        int index = mSelection.row;
        List<DockRow> rows = layout().rows();
        return index >= 0 && index < rows.size() ? rows.get(index) : null;
    }

    /** The group covering {@code spot}'s cell in the layout edited, or null. */
    @Nullable
    public com.termux.app.controlbar.dock.DockGroup groupAt(@Nullable DockEdit.Spot spot) {
        return DockEdit.groupAt(layout(), spot);
    }

    /** An empty {@code row} one line shorter, without the groups and dividers that stood on the line that goes. */
    @NonNull
    private DockRow shorter(@NonNull DockRow row) {
        DockRow next = row;
        for (int page = 0; page < row.pages().size(); page++) {
            next = next.withTrim(page, row.trim(page).fitting(row.lines() - 1, DockLayout.UNITS));
        }
        return next.withLines(row.lines() - 1);
    }

    /** The first cell of the group selected, or of the one the single selected item stands in; null for none. */
    @Nullable
    public DockEdit.Spot groupSpot() {
        DockEdit.Spot at = mSelection.group != null ? mSelection.group : mSelection.single();
        com.termux.app.controlbar.dock.DockGroup group = groupAt(at);
        return group == null ? null : DockEdit.Spot.of(at.row, at.page, group.first(), group.line());
    }

    /** Takes apart the group selected, or the one the single selected item stands in: its plate goes, its items stay. */
    public void ungroup() {
        DockEdit.Spot spot = groupSpot();
        if (spot == null) return;
        if (sameGroup(mOpenGroup, spot)) mOpenGroup = null;
        step(DockEdit.ungroup(layouts(), mKind, spot), null);
    }

    /**
     * The group whose items answer taps and holds one by one (its card's Edit), as the first cell
     * of its plate; null for none. Otherwise a tap on a grouped item takes the group, and a hold
     * carries its plate (the developer, 2026-12-12).
     */
    @Nullable private DockEdit.Spot mOpenGroup;
    /** The layout {@link #mOpenGroup} was read from: an undo, a revert or a switch of layout closes the group. */
    @Nullable private DockLayout mOpenIn;

    private void openGroupOf(@Nullable DockEdit.Spot spot) {
        com.termux.app.controlbar.dock.DockGroup group = groupAt(spot);
        if (group == null) return;
        mOpenGroup = DockEdit.Spot.of(spot.row, spot.page, group.first(), group.line());
        mOpenIn = layout();
    }

    /** The items on the group at {@code spot}, in reading order. */
    @NonNull
    public List<DockEdit.Spot> members(@Nullable DockEdit.Spot spot) {
        com.termux.app.controlbar.dock.DockGroup group = groupAt(spot);
        List<DockEdit.Spot> members = new ArrayList<>();
        if (group == null) return members;
        for (DockItem item : layout().rows().get(spot.row).pages().get(spot.page)) {
            if (group.holds(item)) members.add(DockEdit.Spot.at(spot.row, spot.page, item));
        }
        members.sort((a, b) -> a.line != b.line ? Integer.compare(a.line, b.line) : Integer.compare(a.first, b.first));
        return members;
    }

    /** The item against the one at {@code spot}, to its left or right; null with free room there. */
    @Nullable
    public DockEdit.Spot beside(@NonNull DockEdit.Spot spot, boolean left) {
        return DockEdit.beside(layout(), spot, left);
    }

    /** Whether the item at {@code spot} shares a group with the one beside it. */
    public boolean groupedWithBeside(@NonNull DockEdit.Spot spot, boolean left) {
        DockEdit.Spot beside = beside(spot, left);
        return beside != null && sameGroup(spot, beside);
    }

    /** Groups the item at {@code spot} with the one beside it, or parts them; it stays picked. */
    public void groupWithBeside(@NonNull DockEdit.Spot spot, boolean left, boolean together) {
        if (!step(DockEdit.groupWithBeside(layouts(), mKind, spot, left, together), spot)) return;
        openGroupOf(mSelection.single());
        refresh();
    }

    /** The place of the divider at the item's left or right edge. */
    @NonNull
    private DockEdit.Spot dividerSpot(@NonNull DockEdit.Spot spot, boolean left) {
        DockItem item = itemAt(spot);
        return left || item == null ? spot : DockEdit.Spot.of(spot.row, spot.page, item.end(), spot.line);
    }

    /** Whether a divider stands between the item at {@code spot} and the one beside it. */
    public boolean dividedFromBeside(@NonNull DockEdit.Spot spot, boolean left) {
        DockEdit.Spot at = dividerSpot(spot, left);
        return layout().rows().get(at.row).trim(at.page).dividers()
            .contains(new com.termux.app.controlbar.dock.DockDivider(at.line, at.first));
    }

    /** Puts a divider between the item at {@code spot} and the one beside it, or takes it away. */
    public void toggleDividerBeside(@NonNull DockEdit.Spot spot, boolean left) {
        toggleDivider(dividerSpot(spot, left));
    }

    /** Whether a tap or hold on the item at {@code spot} is the item's own: it stands in no group, or in the one being edited. */
    public boolean answersAlone(@NonNull DockEdit.Spot spot) {
        return groupAt(spot) == null || (mOpenIn == layout() && sameGroup(mOpenGroup, spot));
    }

    /** Whether the cells at {@code a} and {@code b} lie on one plate. */
    private boolean sameGroup(@Nullable DockEdit.Spot a, @Nullable DockEdit.Spot b) {
        if (a == null || b == null || a.row != b.row || a.page != b.page) return false;
        com.termux.app.controlbar.dock.DockGroup group = groupAt(a);
        return group != null && group.equals(groupAt(b));
    }

    /**
     * Whether the group at {@code spot} may land with its first cell at {@code toFirst} on line {@code toLine}
     * of row {@code toRow}; for {@link DockEditorGestures.Drop#NEW_ROW}, in a row of its own before row {@code toLine}.
     */
    @NonNull
    public DockEdit.Result trialMoveGroup(@NonNull DockEdit.Spot spot, int toRow, int toLine, int toFirst) {
        if (railed()) return DockEdit.Result.refused(DockRefusal.NO_ROOM_THERE);
        if (toRow == DockEditorGestures.Drop.NEW_ROW) {
            return DockEdit.moveToNewRow(layouts(), mKind, spot, true, toLine, toFirst);
        }
        return DockEdit.moveGroup(layouts(), mKind, spot, toRow, toLine, toFirst);
    }

    /** Moves the group at {@code spot} with all that stands on it, and keeps it selected. */
    public void moveGroup(@NonNull DockEdit.Spot spot, int toRow, int toLine, int toFirst) {
        DockEdit.Result result = trialMoveGroup(spot, toRow, toLine, toFirst);
        if (mBoard) {
            // A move into a new row has taken the emptied one away itself.
            if (toRow != DockEditorGestures.Drop.NEW_ROW) result = DockEdit.withoutEmptied(result, layouts(), mKind);
            mSelection = Selection.NONE;
        }
        if (!step(result, null)) return;
        if (result.spot() != null && groupAt(result.spot()) != null) {
            mSelection = Selection.group(result.spot());
            refresh();
        }
    }

    /** The Divider tool's tap on the line before {@code spot}'s cell. */
    public void toggleDivider(@NonNull DockEdit.Spot spot) {
        step(DockEdit.toggleDivider(layouts(), mKind, spot), null);
    }

    // ------------------------------------------------------------------------------ state in front

    /** Shows {@code kind}'s layout; the selection goes, and an act being picked for it is let go. */
    public void chooseKind(@NonNull DockLayoutKind kind) {
        if (!isOpen() || kind == mKind) return;
        cancelPick();
        closeCardQuietly();
        mAddInForm = false;
        mKind = kind;
        mPage = 0;
        mSelection = Selection.NONE;
        // A group opened for its items closes with its layout, even when this one comes back unchanged.
        mOpenGroup = null;
        mOpenIn = null;
        mTyping = shownTyping();
        mStage.show(mKind, mTyping, mPage);
        refresh();
    }

    /** A steady layout is arranged keyboard-down, the only rows its Dock ever shows; else as asked. */
    private boolean shownTyping() {
        return mTypingWanted && !steady();
    }

    /** What the board is asked to show, whatever the layout in front shows. */
    public boolean typingWanted() {
        return mTypingWanted;
    }

    /** Asks for the keyboard state {@code typing}; a steady layout still shows its keyboard-down rows. */
    public void setTyping(boolean typing) {
        if (!isOpen()) return;
        mTypingWanted = typing;
        if (shownTyping() != mTyping) toggleShown();
    }

    /**
     * Asks for the keyboard state other than the one shown ({@link #setTyping}): a steady layout
     * keeps showing its keyboard-down rows, so a second toggle asks for keyboard-down again.
     */
    public void toggleTyping() {
        setTyping(!mTyping);
    }

    private void toggleShown() {
        closeCardQuietly();
        mTyping = !mTyping;
        mSelection = Selection.NONE;
        // The page in front is resolved against the new state before it is staged or added to.
        mPage = com.termux.app.controlbar.DockPages.pageOf(mPage, pageCount());
        mStage.show(mKind, mTyping, mPage);
        refresh();
    }

    /** Display shares Terminal's layout, or has its own again; Undo brings back what it had. */
    public void tapLink() {
        if (!isOpen()) return;
        closeCardQuietly();
        if (linked()) step(DockEdit.unlink(layouts()), null);
        else step(DockEdit.link(layouts()), null, row -> -1);
    }

    /** Turns to page {@code page} (0-based) of the rows that turn. */
    public void turnTo(int page) {
        if (!isOpen()) return;
        int clamped = Math.max(0, Math.min(pageCount() - 1, page));
        if (clamped == mPage) return;
        closeSelectionCard();
        cancelPick();
        mPage = clamped;
        mSelection = Selection.NONE;
        mStage.show(mKind, mTyping, mPage);
        refresh();
    }

    /**
     * Adds a row below the selected row, else below the last row showing, as one step, and selects
     * it. The Dock's row limits refuse it in the model's words, as every step does.
     */
    public void addRow() {
        if (!isOpen() || railed()) return;
        List<DockRow> rows = layout().rows();
        int after = mSelection.row >= 0 && mSelection.row < rows.size() ? mSelection.row : lastShowingRow();
        DockRow.Show show = mTyping ? DockRow.Show.TYPING : DockRow.Show.KEYBOARD_DOWN;
        if (step(DockEdit.addRow(layouts(), mKind, after, show), null, row -> row > after ? row + 1 : row)) {
            select(Selection.row(after + 1));
        }
    }

    /** The last row that shows in front now, or the grid's bottom row when none does (-1 with no rows). */
    private int lastShowingRow() {
        List<DockRow> rows = layout().rows();
        for (int i = rows.size() - 1; i >= 0; i--) if (stands(rows.get(i))) return i;
        return gridBottom();
    }

    /** The Row card's Add page: a page for the selected row, turned to; a row that stays on every page has none. */
    public void addPageToRow() {
        DockRow selected = selectedRow();
        if (selected == null || !com.termux.app.controlbar.DockPages.turns(selected)) {
            say(Say.NO_ROW_FOR_PAGE);
            return;
        }
        int pages = selected.pageCount();
        if (step(DockEdit.addPage(layouts(), mKind, mSelection.row), null)) {
            turnTo(pages);
        }
    }

    /** The row a new page goes to, or -1 when every row in front stays on every page. */
    public int turningRow() {
        DockRow selected = selectedRow();
        if (selected != null && stands(selected) && com.termux.app.controlbar.DockPages.turns(selected)) {
            return mSelection.row;
        }
        List<DockRow> rows = layout().rows();
        for (int i = 0; i < rows.size(); i++) {
            DockRow row = rows.get(i);
            if (stands(row) && com.termux.app.controlbar.DockPages.turns(row)) return i;
        }
        return -1;
    }

    // ------------------------------------------------------------------------------ selection

    /** Sets the selection (from a tap on the Dock); a card for the old one closes. */
    public void select(@NonNull Selection selection) {
        if (!isOpen() || railed() || selection.equals(mSelection)) return;
        // The card closes first: a label typed for the old selection is committed on the way out.
        closeSelectionCard();
        cancelPick();
        mSelection = selection;
        // On Edit Dock an item picked by itself out of a group opens that group: its items answer alone.
        if (mBoard) openGroupOf(selection.single());
        // Selecting anything outside the group being edited closes it.
        if (mOpenGroup != null && !sameGroup(mOpenGroup, selection.single())) mOpenGroup = null;
        refresh();
    }

    /**
     * A tap on the Dock at {@code target}.
     */
    public void tap(@NonNull DockEditorGestures.Target target) {
        // Free room in a row picks the row, or lets go of what is picked.
        if (mBoard && target.kind == DockEditorGestures.Kind.EMPTY_CELL) {
            select(mSelection.isEmpty() && target.row >= 0 ? Selection.row(target.row) : Selection.NONE);
            return;
        }
        // Tap once picks, tap again lets go.
        if (mBoard && target.kind == DockEditorGestures.Kind.ITEM && target.item != null
            && target.item.spot.equals(mSelection.single())) {
            select(Selection.NONE);
            return;
        }
        select(DockEditorGestures.tap(mSelection, target));
    }

    /** Makes the item at {@code spot} {@code height} rows tall: reaching down joins the row under it. */
    public boolean setHeight(@NonNull DockEdit.Spot spot, int height) {
        DockItem item = itemAt(spot);
        if (item != null && item.height() == height) return true;
        if (item == null) return step(DockEdit.Result.refused(DockRefusal.NO_ITEM), null);
        DockEdit.Result result = tall(layouts(), spot, height);
        return step(result, result.spot());
    }

    /** A long press on the Dock at {@code target}: with items selected, that item joins them. */
    public void longPress(@NonNull DockEditorGestures.Target target) {
        select(DockEditorGestures.addTo(mSelection, target));
    }

    // ------------------------------------------------------------------------------ steps

    /** Moves the item at {@code spot} to {@code drop}; a refusal springs back with the model's words. */
    public boolean move(@NonNull DockEdit.Spot spot, @NonNull DockEditorGestures.Drop drop) {
        if (spot.row == drop.row && spot.page == drop.page && spot.first == drop.first
            && (drop.line == DockEdit.KEEP_LINE || itemAt(spot) == null || drop.line == itemAt(spot).line())) {
            return true;
        }
        DockEdit.Result result = trialMove(spot, drop);
        if (!mBoard) return step(result, result.spot());
        // Edit Dock: what was picked stays picked and nothing else is, and a row left empty goes.
        boolean picked = mSelection.contains(spot);
        if (!picked) mSelection = Selection.NONE;
        return drop.row == DockEditorGestures.Drop.NEW_ROW ? step(result, picked ? result.spot() : null)
            : stepOut(result, picked);
    }

    /**
     * A tap on the place for a new row before row {@code before}: the picked item, group or row goes there,
     * and stays picked. With nothing picked it says what the place is for.
     */
    public void tapNewRow(int before) {
        DockEdit.Spot single = mSelection.single();
        DockItem item = itemAt(single);
        com.termux.app.controlbar.dock.DockGroup group = groupAt(mSelection.group);
        if (item != null) {
            move(single, new DockEditorGestures.Drop(DockEditorGestures.Drop.NEW_ROW, single.page, item.first(), before));
        } else if (group != null) {
            moveGroup(mSelection.group, DockEditorGestures.Drop.NEW_ROW, before, group.first());
        } else if (mSelection.row >= 0) {
            moveRow(mSelection.row, before == DockEdit.UNDER_TOP
                ? com.termux.app.controlbar.dock.StatusItems.topIndex(layout()) : before > mSelection.row ? before - 1 : before);
        } else if (before == DockEdit.UNDER_TOP) {
            // On top the row is made and waits for the next thing tapped in the sheet.
            step(DockEdit.addRowBefore(layouts(), mKind, before, DockRow.Show.TOP, 1, 0), null);
        } else {
            say(Say.PICK_FIRST);
        }
    }

    /**
     * The index of a row made over ({@code above}) or under the row what is picked stands in, or -1 with no
     * item or group picked, or no such place: a screen reader's way to the places between the rows.
     */
    public int newRowBeside(boolean above) {
        DockEdit.Spot single = mSelection.single();
        DockEdit.Spot at = single != null ? single : mSelection.group;
        if (at == null || !offersNewRow()) return -1;
        boolean top = layout().rows().get(at.row).isTop();
        if (top && above) return -1;
        int before = top ? DockEdit.UNDER_TOP : above ? at.row : at.row + 1;
        for (DockEditorStage.NewRow place : geometry().newRows) if (place.before == before) return before;
        return -1;
    }

    /** Applies a step that took something out of its row: on Edit Dock a row it left empty goes too. */
    private boolean stepOut(@NonNull DockEdit.Result result, boolean picks) {
        DockEdit.Result tidy = mBoard ? DockEdit.withoutEmptied(result, layouts(), mKind) : result;
        return step(tidy, picks ? tidy.spot() : null);
    }

    /** Whether {@code row} stands on the Dock being edited: on Edit Dock the rows of both keyboard states do. */
    private boolean stands(@NonNull DockRow row) {
        return mBoard ? layout().standsOnBoard(row) : row.shows(mTyping);
    }

    /** Whether the Dock has room for a row more: the places between its rows then take what is let go or tapped there. */
    public boolean offersNewRow() {
        return mBoard && isOpen() && !railed()
            && (DockEdit.takesRow(layouts(), mKind) || DockEdit.takesTopLine(layouts(), mKind));
    }

    /**
     * A row of its own before row {@code before} with {@code button} or {@code block} at {@code first} in it: in
     * view always where that fits, else in one keyboard state ({@link DockPlaces#rowShows}).
     */
    @NonNull
    private DockEdit.Result newRowFor(@Nullable DockButton button, @Nullable DockBlock block, int page, int first,
                                     int before) {
        // A widget's row stands on every page, so it holds it on its first.
        int on = block != null ? 0 : page;
        DockEdit.Result last = null;
        for (DockRow.Show show : DockPlaces.rowShows(layout(), block, mTyping)) {
            DockEdit.Result made = DockEdit.addRowBefore(layouts(), mKind, before, show, 1, on);
            if (made.isOk()) {
                DockEdit.Spot at = made.spot();
                made = DockEdit.addOnto(made.layouts(), mKind, DockEdit.Spot.of(at.row, at.page, first, at.line), button, block);
            }
            if (made.isOk()) return made;
            last = made;
        }
        return last != null ? last : DockEdit.Result.refused(DockRefusal.BLOCK_TWICE_HERE);
    }

    /**
     * What moving the item at {@code spot} to {@code drop} would give: the model's answer, except
     * that the status bar's reserved cells take nothing and are never moved (a swap included).
     */
    @NonNull
    public DockEdit.Result trialMove(@NonNull DockEdit.Spot spot, @NonNull DockEditorGestures.Drop drop) {
        DockItem item = itemAt(spot);
        if (item == null) return DockEdit.Result.refused(DockRefusal.NO_ITEM);
        if (drop.into) return DockEdit.frequentInto(layouts(), mKind, spot, drop.spot());
        if (drop.row == DockEditorGestures.Drop.NEW_ROW) {
            return DockEdit.moveToNewRow(layouts(), mKind, spot, false, drop.line, drop.first);
        }
        return DockEdit.move(layouts(), mKind, spot, drop.row, drop.page, drop.first, drop.line);
    }

    /**
     * Shows the Dock as a carry would leave it, without what is carried: the rest parted for it where
     * {@code trial} would take it, else as they stand. {@code from} is where it was lifted from (null
     * for a new one from the table); {@code group} for a whole group.
     */
    public void previewCarry(@Nullable DockEdit.Spot from, @Nullable DockEdit.Result trial, boolean group) {
        previewCarry(from, trial, group, false);
    }

    /** As above; {@code into} for a drop into an item ({@link DockEditorGestures.Drop#into}). */
    void previewCarry(@Nullable DockEdit.Spot from, @Nullable DockEdit.Result trial, boolean group, boolean into) {
        if (!isOpen()) return;
        DockLayout stored = layout();
        DockLayout shown = null;
        if (into) {
            // Let go into an item, it leaves no place to hold open: the Dock shows what it would be.
            shown = trial != null && trial.isOk() ? trial.layouts().of(mKind) : null;
        } else if (trial != null && trial.isOk() && trial.spot() != null) {
            DockLayout tried = trial.layouts().of(mKind);
            if (sameRows(stored, tried)) shown = DockEdit.lifted(tried, trial.spot(), group);
        }
        mPreviewing = true;
        mPreviewed = shown != null ? shown : from == null ? stored : DockEdit.lifted(stored, from, group);
        mStage.preview(mPreviewed);
    }

    /**
     * The drop that puts the carried {@code block} into the item under ({@code x}, {@code y}): the Frequent
     * apps over the middle of an Apps item become its last page. Null for anything else, and anywhere else.
     */
    @Nullable
    DockEditorGestures.Drop dropInto(@Nullable DockBlock block, float x, float y) {
        if (block != DockBlock.FREQUENT_APPS || !isOpen()) return null;
        for (DockEditorStage.Row row : geometry().rows) {
            if (row.index < 0 || row.index >= layout().rows().size() || layout().rows().get(row.index).isTop()) continue;
            for (DockEditorStage.Item item : row.items) {
                DockItem on = itemAt(item.spot);
                if (on == null || on.block() != DockBlock.PINNED_APPS || on.frequentPage()) continue;
                if (DockEditorGestures.overMiddle(item, x, y)) return DockEditorGestures.Drop.into(item.spot);
            }
        }
        return null;
    }

    /** What {@link #previewCarry} shows now: the Dock less what is carried; null with no carry. */
    @Nullable private DockLayout mPreviewed;

    /** Whether cell {@code cell} of {@code line} in the row at {@code row} holds nothing while a carry shows. */
    public boolean cellFree(int row, int line, int cell) {
        DockLayout shown = mPreviewed != null ? mPreviewed : layout();
        if (row < 0 || row >= shown.rows().size()) return false;
        int from = cell * DockEditorGestures.CELL_UNITS;
        int page = Math.min(mPage, shown.rows().get(row).pageCount() - 1);
        for (DockItem item : shown.itemsOf(row, page)) {
            if (line >= item.line() && line < item.line() + item.height() && item.first() < from + DockEditorGestures.CELL_UNITS
                && item.first() + item.width() > from) return false;
        }
        return true;
    }

    /**
     * Whether the row at {@code row} takes what is held from the list, or the item at {@code carried},
     * anywhere on it: a full row, or one its kind never stands in, takes it nowhere.
     */
    public boolean rowTakes(@NonNull DockEditorStage.Row row, @Nullable DockEdit.Spot carried) {
        if (carried == null && !holding()) return false;
        if (carried != null && carried.row == row.index) return true;
        for (int line = 0; line < row.lines; line++) {
            for (int cell = 0; cell < DockEditorGestures.CELLS; cell++) {
                DockEditorGestures.Drop drop =
                    new DockEditorGestures.Drop(row.index, row.page, cell * DockEditorGestures.CELL_UNITS, line);
                if ((carried == null ? tryPlace(drop) : trialMove(carried, drop)).isOk()) return true;
            }
        }
        return false;
    }

    private boolean mPreviewing;

    /** Whether the Dock shows a carry's outcome, its items away from the places {@link #geometry} gives. */
    public boolean previewing() {
        return mPreviewing;
    }

    /** {@code item} was let go where it is drawn: it slides from there to its place as the preview ends. */
    public void landFrom(@NonNull DockItem item, float left, float top, float right, float bottom) {
        mStage.landFrom(item, left, top, right, bottom);
    }

    /** The carry is over: the Dock stands as it is stored. */
    public void endPreview() {
        mPreviewing = false;
        mPreviewed = null;
        mStage.preview(null);
    }

    /** Whether the two stand on the same rows: a tall item leaving or arriving changes them, which is not shown early. */
    private static boolean sameRows(@NonNull DockLayout a, @NonNull DockLayout b) {
        if (a.rows().size() != b.rows().size()) return false;
        for (int i = 0; i < a.rows().size(); i++) {
            if (a.rows().get(i).lines() != b.rows().get(i).lines()
                || a.rows().get(i).pageCount() != b.rows().get(i).pageCount()) return false;
        }
        return true;
    }

    /** Whether the kind of the item at {@code spot} may be more than one line tall: the corner handle then sets height too. */
    public boolean canBeTall(@NonNull DockEdit.Spot spot) {
        DockItem item = itemAt(spot);
        return item != null && !layout().rows().get(spot.row).isTop()
            && (!item.isBlock() || com.termux.app.controlbar.dock.DockLimits.mayBeTall(item.block()));
    }

    /**
     * What the corner handle's {@code size} would give the item at {@code spot}: the width, then the
     * height, from one answer (the model's words when either is refused).
     */
    @NonNull
    public DockEdit.Result trialSize(@NonNull DockEdit.Spot spot, @NonNull DockEditorGestures.Size size) {
        DockItem item = itemAt(spot);
        if (item == null) return DockEdit.Result.refused(DockRefusal.NO_ITEM);
        boolean cells = item.first() != size.first || item.width() != size.width;
        boolean lines = item.height() != size.height;
        DockLayouts base = layouts();
        DockEdit.Spot at = spot;
        // The side that shrinks goes first, so the step in between is inside both the old footprint
        // and the new one: the answer is about the final footprint, not a width on the old height.
        boolean linesFirst = lines && size.height < item.height();
        if (linesFirst) {
            DockEdit.Result result = tall(base, at, size.height);
            if (!result.isOk() || !cells) return result;
            base = result.layouts();
            at = result.spot() != null ? result.spot() : spot;
            return DockEdit.resize(base, mKind, at, size.first, size.width);
        }
        if (cells || !lines) {
            DockEdit.Result result = DockEdit.resize(base, mKind, spot, size.first, size.width);
            if (!result.isOk() || !lines) return result;
            base = result.layouts();
            at = result.spot() != null ? result.spot() : spot;
        }
        return tall(base, at, size.height);
    }

    /** On Edit Dock the Dock makes the room a taller item needs, and takes back what a shorter one leaves empty. */
    @NonNull
    private DockEdit.Result tall(@NonNull DockLayouts base, @NonNull DockEdit.Spot at, int height) {
        return mBoard ? DockEdit.pullHeight(base, mKind, at, height) : DockEdit.setHeight(base, mKind, at, height);
    }

    /** Gives the item at {@code spot} the cells and lines of {@code size}: width and height as one Undo step. */
    public boolean resize(@NonNull DockEdit.Spot spot, @NonNull DockEditorGestures.Size size) {
        DockItem item = itemAt(spot);
        if (item != null && item.first() == size.first && item.width() == size.width
            && item.height() == size.height) {
            return true;
        }
        DockEdit.Result result = trialSize(spot, size);
        return step(result, result.spot());
    }

    /** Gives the item at {@code spot} the cells of {@code span}. */
    public boolean resize(@NonNull DockEdit.Spot spot, @NonNull DockEditorGestures.Span span) {
        DockItem item = itemAt(spot);
        if (item != null && item.first() == span.first && item.width() == span.width) return true;
        if (item == null) return step(DockEdit.Result.refused(DockRefusal.NO_ITEM), null);
        DockEdit.Result result = DockEdit.resize(layouts(), mKind, spot, span.first, span.width);
        return step(result, result.spot());
    }

    /** The editing session (its Undo history joins edit mode's one journal), or null while closed. */
    @Nullable
    public DockEditSession session() {
        return mSession;
    }

    /** Continues a visit parked over a rebuild of the window ({@link DockEditSession#takeBack}). */
    public void takeBack(@NonNull DockEditSession.Parked parked) {
        if (mSession == null) return;
        mSession.takeBack(parked);
        clampPage();
        refresh();
    }

    /** Moves row {@code from} to {@code to}; the row stays selected. */
    public boolean moveRow(int from, int to) {
        if (from == to) return true;
        boolean itemsSelected = !mSelection.items.isEmpty();
        IntUnaryOperator rows = DockEdit.rowsAfterMove(layout(), from, to);
        boolean done = step(DockEdit.moveRow(layouts(), mKind, from, to), null, rows);
        if (done && !itemsSelected) {
            // Moving a row by its handle leaves that row selected, wherever it went.
            mSelection = Selection.row(rows.applyAsInt(from));
            refresh();
        }
        return done;
    }

    /** Removes what is selected: the items (as one step), or the row. */
    public void removeSelected() {
        if (mSelection.row >= 0) {
            int row = mSelection.row;
            // The row's items are read before it goes: the notice names them and Undo puts them back.
            List<DockItem> gone = new ArrayList<>();
            DockLayouts before = layouts();
            for (int page = 0; page < Math.max(1, layout().pageCount()); page++) {
                gone.addAll(layout().itemsOf(row, page));
            }
            closeCardQuietly();
            if (step(DockEdit.removeRow(before, mKind, row), null, removedRow(row))) offerUndo(gone, before, true);
            return;
        }
        if (mSelection.items.isEmpty()) return;
        // One change: every item is found before any goes, so a band that splits moves none still to come.
        List<DockItem> gone = new ArrayList<>();
        for (DockEdit.Spot spot : mSelection.items) {
            DockItem item = itemAt(spot);
            if (item != null) gone.add(item);
        }
        DockLayouts before = layouts();
        DockEdit.Result result = DockEdit.removeAll(before, mKind, mSelection.items);
        closeCardQuietly();
        if (stepOut(result, false)) {
            select(Selection.NONE);
            offerUndo(gone, before);
        }
    }

    /**
     * What a carried item dropped on the bin removes: the selection when the item is in it, else the
     * item alone. One step, whichever.
     */
    public void removeCarried(@NonNull DockEdit.Spot spot) {
        if (!mSelection.contains(spot)) {
            select(Selection.item(spot));
            if (!mSelection.contains(spot)) return;
        }
        removeSelected();
    }

    /** Removes the group at {@code spot} with all that stands on it, as one step (a group let go on the bin). */
    public void removeGroup(@NonNull DockEdit.Spot spot) {
        com.termux.app.controlbar.dock.DockGroup group = groupAt(spot);
        if (group == null) return;
        List<DockEdit.Spot> on = new ArrayList<>();
        for (DockItem item : layout().itemsOf(spot.row, spot.page)) {
            if (group.holds(item)) on.add(DockEdit.Spot.at(spot.row, spot.page, item));
        }
        mSelection = Selection.items(on);
        removeSelected();
    }

    /** Says what was removed and offers to take that step back while it is still the last one. */
    private void offerUndo(@NonNull List<DockItem> gone, @NonNull DockLayouts before) {
        offerUndo(gone, before, false);
    }

    /** The step just made, offered back through {@code offer} while it is still the last one. */
    private void offerStepBack(@NonNull DockLayouts before, @NonNull java.util.function.Consumer<Runnable> offer) {
        if (mScreen == null || mSession == null) return;
        // Bound to the step itself: after an Undo and another edit the depth repeats, the token does not.
        DockEditSession session = mSession;
        long step = session.lastStepToken();
        DockLayouts after = layouts();
        DockEditSession.Sink sink = mHost.sink();
        offer.accept(() -> {
            if (mSession == session) {
                if (session.isNewestStep(step)) undo();
                return;
            }
            // Edit mode closed while the notice stood: the action still takes the step back, as long
            // as nothing has changed the Dock since.
            if (mSession == null && after.equals(sink.live())) sink.save(before);
        });
    }

    /** {@code even}: offered with nothing in it too (a removed empty row is a change as well). */
    private void offerUndo(@NonNull List<DockItem> gone, @NonNull DockLayouts before, boolean even) {
        if (gone.isEmpty() && !even) return;
        offerStepBack(before, undo -> mScreen.removed(gone, undo));
    }

    public void undo() {
        if (mSession == null || railed()) return;
        endLabelSession();
        afterSessionStep(mSession.undo(), null);
    }

    public void revert() {
        if (mSession == null || railed()) return;
        endLabelSession();
        afterSessionStep(mSession.revert(), null);
    }

    /**
     * Edit mode's Undo and Revert reach the session through here: a label being typed ends (its
     * field's late commit is dropped), and the cards are built again from what the step restored.
     * What was selected stays selected where the step left it.
     */
    private final DockEditSession.JournalSteps mJournalSteps = new DockEditSession.JournalSteps() {
        @Nullable @Override public DockEdit.Result undo() {
            return journalStep(false);
        }

        @Nullable @Override public DockEdit.Result revert() {
            return journalStep(true);
        }
    };

    @Nullable
    private DockEdit.Result journalStep(boolean revert) {
        DockEditSession session = mSession;
        if (session == null) return null;
        endLabelSession();
        DockLayout before = layout();
        DockEdit.Result refusal = revert ? session.revert() : session.undo();
        afterSessionStep(refusal, before);
        return refusal;
    }

    /** {@code before}: the layout what is selected was picked in, to find it in the one now; null lets it go. */
    private void afterSessionStep(@Nullable DockEdit.Result refusal, @Nullable DockLayout before) {
        // The layout a replacement was taken from is gone or rolled back.
        cancelPick();
        if (refusal != null) notice(refusal);
        if (mImportStep >= 0 && mSession != null
            && (mSession.position() < mImportStep || mSession.current().equals(mBeforeImport)
                || mSession.current().equals(mSession.start()))) {
            // The keys are off the Dock again: the card offers them again.
            mImportStep = -1;
            mBeforeImport = null;
            mExtraAnswered = false;
            mHost.rememberExtraKeys(null);
        }
        closeCardQuietly();
        mSelection = before == null ? Selection.NONE : followed(mSelection, before);
        clampPage();
        refresh();
    }

    // ------------------------------------------------------------------------------ extra keys

    /** Whether the "Your extra keys" card shows: keys were written, not answered, and nothing else is open. */
    public boolean extraKeysCardShown() {
        return isOpen() && !mExtraAnswered && mExtraKeys != null && !mSheet && mCard == null && !railed();
    }

    /** The card's close glyph: hidden until the lines change. */
    public void dismissExtraKeys() {
        if (!isOpen() || mExtraAnswered) return;
        answerExtraKeys();
        refresh();
    }

    /**
     * "Add them to the Dock": the keys become button rows of the Terminal layout as one step, the
     * editor turns to Terminal with the keyboard down, and the notice says what came over. A
     * refusal (no room) changes nothing, says why and keeps the card.
     */
    public void addExtraKeys() {
        DockExtraKeysSource.Pages pages = mExtraKeys;
        if (!isOpen() || mSession == null || mExtraAnswered || pages == null) return;
        DockExtraKeysImport.Result result = DockExtraKeysImport.apply(layouts(), pages.page1, pages.page2);
        String words = DockEditorImportNotice.of(mHost.importPhrases(), result.added(), result.leftOut(), result.noRoom());
        if (result.noRoom()) {
            notice(words);
            return;
        }
        if (!result.changed()) {
            // Nothing could come over: say why once and stop offering the same lines.
            answerExtraKeys();
            notice(words);
            refresh();
            return;
        }
        DockLayouts before = mSession.current();
        DockEdit.Result refusal = mSession.apply(DockEdit.whole(result.layouts()));
        if (refusal != null) {
            notice(refusal);
            refresh();
            return;
        }
        mBeforeImport = before;
        mImportStep = mSession.position();
        answerExtraKeys();
        closeCardQuietly();
        mKind = DockLayoutKind.TERMINAL;
        mTypingWanted = false;
        mTyping = false;
        mPage = 0;
        mSelection = Selection.NONE;
        mStage.show(mKind, mTyping, mPage);
        notice(words);
        refresh();
    }

    private void answerExtraKeys() {
        mExtraAnswered = true;
        mHost.rememberExtraKeys(mExtraFingerprint);
    }

    // ------------------------------------------------------------------------------ hold to place

    /** Where a held button or block would land, and whether the model takes it. */
    public static final class Placement {
        @NonNull public final DockEditorGestures.Drop drop;
        /** The first unit it lands on: beside {@code drop}'s when its neighbours hold it there. */
        public final int first;
        /** The cells the held thing covers. */
        public final int width;
        /** The lines it covers: more than one only for a thing let go into a tall item. */
        public final int height;
        public final boolean valid;
        /** The model's refusal when not {@link #valid}. */
        @Nullable public final DockEdit.Result why;

        Placement(@NonNull DockEditorGestures.Drop drop, int first, int width, int height, boolean valid,
                  @Nullable DockEdit.Result why) {
            this.drop = drop;
            this.first = first;
            this.width = width;
            this.height = height;
            this.valid = valid;
            this.why = why;
        }
    }

    /**
     * A long press on a sheet chip picks the button or block up to place it on the Dock; true when
     * it was picked up (not while the sheet picks a tap or swipe-up act). The sheet gets out of the
     * way and follows the finger through {@link #holdAt}, then {@link #holdRelease} or {@link #holdCancel}.
     */
    public boolean beginHold(@Nullable DockButton button, @Nullable DockBlock block) {
        if (!isOpen() || !mSheet || mPick != null || (button == null) == (block == null)) return false;
        mHeldButton = button;
        mHeldBlock = block;
        mHeldPlace = null;
        return true;
    }

    /**
     * The one Add sheet's hold: a Dock entry carried out of it over the Dock, followed through
     * {@link #holdAt} as a chip of the Dock's own sheet is (that sheet is not up for it).
     */
    public boolean beginCarry(@Nullable DockButton button, @Nullable DockBlock block) {
        if (!isOpen() || mPick != null || (button == null) == (block == null)) return false;
        mHeldButton = button;
        mHeldBlock = block;
        mHeldPlace = null;
        return true;
    }

    public boolean holding() {
        return mHeldButton != null || mHeldBlock != null;
    }

    /** The place under ({@code x}, {@code y}), or null outside the Dock. */
    @Nullable
    public Placement holdAt(float x, float y) {
        if (!holding()) return null;
        int width = mHeldBlock != null ? mHeldBlock.addWidth() : DockEdit.DEFAULT_BUTTON_WIDTH;
        DockEditorGestures.Drop drop = dropInto(mHeldBlock, x, y);
        if (drop == null && offersNewRow()) drop = DockEditorGestures.newRowDrop(geometry(), mPage, width, width / 2, x, y);
        if (drop == null) drop = DockEditorGestures.place(geometry(), width, x, y);
        if (drop == null) {
            holdAway();
            return null;
        }
        Placement last = mHeldPlace;
        if (last != null && last.drop.equals(drop) && mHeldPlaceFor == layouts()) return last;
        DockEdit.Result result = tryPlace(drop);
        DockItem landed = !result.isOk() || result.spot() == null ? null
            : DockEdit.itemAt(result.layouts().of(mKind), result.spot());
        mHeldPlace = new Placement(drop, landed == null ? drop.first : landed.first(),
            landed == null ? width : landed.width(), landed == null ? 1 : landed.height(), result.isOk(),
            result.isOk() ? null : result);
        previewCarry(null, result, false, drop.into);
        mHeldPlaceFor = layouts();
        return mHeldPlace;
    }

    /**
     * The finger lifted at ({@code x}, {@code y}): the thing is added there as one step and the
     * sheet closes (true). Outside the Dock it is cancelled, and a refused place says why; the
     * sheet reopens either way (false).
     */
    public boolean holdRelease(float x, float y) {
        Placement place = holdAt(x, y);
        if (place == null) {
            holdCancel();
            return false;
        }
        DockEdit.Result result = tryPlace(place.drop);
        if (!result.isOk()) {
            holdCancel();
            if (result.reason() == null) say(Say.NOT_ALLOWED); else notice(result);
            return false;
        }
        mHeldButton = null;
        mHeldBlock = null;
        mHeldPlace = null;
        // The step first (it lays the rows out again, which drops a slide set before it), then where it slides
        // from, then the preview's end: the Dock goes from what it showed straight to what it holds.
        boolean placed = step(result, result.spot());
        if (placed && !place.drop.into) slideIn(result, x, y);
        endPreview();
        if (placed) closeSheet();
        return placed;
    }

    /** What {@code result} adds slides to its place from under the finger at ({@code x}, {@code y}). */
    private void slideIn(@NonNull DockEdit.Result result, float x, float y) {
        DockItem item = result.spot() == null ? null : DockEdit.itemAt(result.layouts().of(mKind), result.spot());
        List<DockEditorStage.Row> rows = geometry().rows;
        if (item == null || rows.isEmpty()) return;
        DockEditorStage.Row row = rows.get(rows.size() - 1);
        float across = item.width() * row.unitPx() / 2f;
        float down = (row.bounds.bottom - row.bounds.top) / (float) row.lines / 2f;
        landFrom(item, x - across, y - down, x + across, y + down);
    }

    /** What is held is off the Dock: the Dock stands as it is stored, and the thing stays held. */
    public void holdAway() {
        mHeldPlace = null;
        if (holding()) previewCarry(null, null, false);
    }

    /** Puts the held thing down without adding it. */
    public void holdCancel() {
        mHeldButton = null;
        mHeldBlock = null;
        mHeldPlace = null;
        endPreview();
    }

    /** Adds the held thing where {@code drop} has it, the others there parting for it. */
    @NonNull
    private DockEdit.Result tryPlace(@NonNull DockEditorGestures.Drop drop) {
        // The same path as tapping an entry: a shorter turning row gets the page in front made as part of the
        // same step, and the model refuses what it cannot show.
        if (drop.into) return DockEdit.frequentInto(layouts(), mKind, null, drop.spot());
        if (drop.row == DockEditorGestures.Drop.NEW_ROW) {
            return newRowFor(mHeldButton, mHeldBlock, drop.page, drop.first, drop.line);
        }
        Grown grown = grow(layouts(), drop.row, drop.page);
        if (grown.failed != null) return grown.failed;
        DockEdit.Spot at = DockEdit.Spot.of(drop.row, drop.page, drop.first, Math.max(0, drop.line));
        return DockEdit.addOnto(grown.base, mKind, at, mHeldButton, mHeldBlock);
    }

    /** What {@link #grow} made: the layouts with the page there, or the refusal that stopped it. */
    private static final class Grown {
        @NonNull final DockLayouts base;
        @Nullable final DockEdit.Result failed;
        Grown(@NonNull DockLayouts base, @Nullable DockEdit.Result failed) {
            this.base = base;
            this.failed = failed;
        }
    }

    /** {@code base} with row {@code row} given pages up to {@code page}, as part of the step that adds there. */
    @NonNull
    private Grown grow(@NonNull DockLayouts base, int row, int page) {
        List<DockRow> rows = base.of(mKind).rows();
        if (row < 0 || row >= rows.size()) return new Grown(base, null);
        while (base.of(mKind).rows().get(row).pageCount() <= page) {
            DockEdit.Result grown = DockEdit.addPage(base, mKind, row);
            if (!grown.isOk()) return new Grown(base, grown);
            base = grown.layouts();
        }
        return new Grown(base, null);
    }

    // ------------------------------------------------------------------------------ the sheet

    /** "+ Button": the sheet, adding. */
    public void openSheet() {
        if (!isOpen() || railed()) return;
        mPick = null;
        closeCardQuietly();
        mSheet = true;
        if (mScreen != null) mScreen.showSheet();
        refresh();
    }

    /** From the Button card: the sheet picks the button's tap or swipe-up act. */
    public void pickFor(@NonNull Slot slot) {
        if (!isOpen() || selectedButton() == null) return;
        mPick = slot;
        mPickSpot = mSelection.single();
        mSheet = true;
        if (mScreen != null) mScreen.showSheet();
        refresh();
    }

    public void closeSheet() {
        if (!mSheet) return;
        mSheet = false;
        holdCancel();
        boolean picking = mPick != null;
        mPick = null;
        if (mScreen != null) mScreen.closeSheet();
        if (picking && mCard == null && selectedButton() != null) openCard(Card.BUTTON);
        refresh();
    }

    /** An entry of the sheet was tapped. */
    public void picked(@NonNull DockPickerCatalogue.Entry entry) {
        if (entry.opensForm()) {
            if (DockPickerCatalogue.FORM_MACRO.equals(entry.id)) openCard(Card.COMBINATION);
            else if (DockPickerCatalogue.FORM_TEXT.equals(entry.id)) openCard(Card.TEXT);
            else openCard(Card.APP);
            // The Add goes on in the form: the sheet closing no longer ends it, the form's own end does.
            if (mPick == null && isForm(mCard)) mAddInForm = true;
            return;
        }
        if (entry.block != null) {
            if (mPick != null) return;
            DockBlock block = entry.block;
            placeBlock(block);
            return;
        }
        if (entry.button != null) placeButton(entry.button);
    }

    /** The "Combination…" form opens from the sheet's Text group. */
    public void openCombination() {
        openCard(Card.COMBINATION);
    }

    /** A form or the sheet made {@code button}: it is added, or it fills the slot being picked. */
    public boolean placeButton(@NonNull DockButton button) {
        if (!isOpen()) return false;
        Slot pick = mPick;
        if (pick != null) {
            DockEdit.Spot spot = mPickSpot;
            DockItem at = itemAt(spot);
            DockButton current = at == null || at.isBlock() ? null : at.button();
            if (current == null || spot == null) {
                say(Say.BUTTON_GONE);
                return false;
            }
            DockButton next = pick == Slot.TAP
                ? new DockButton(button.tap(), current.up(), current.label(), null)
                : current.withUp(button.tap());
            mReplacing = true;
            boolean done;
            try {
                done = step(DockEdit.setButton(layouts(), mKind, spot, next), spot);
            } finally {
                mReplacing = false;
            }
            if (done) {
                // Back on the Button card, showing what was picked.
                mPick = null;
                closeCardQuietly();
                if (mSheet) {
                    mSheet = false;
                    if (mScreen != null) mScreen.closeSheet();
                }
                openCard(Card.BUTTON);
            }
            return done;
        }
        boolean done = placeFirst((base, row, page) -> DockEdit.add(base, mKind, row, page, button),
            (base, row, page) -> DockEdit.addBesideApps(base, mKind, row, page, button, null),
            at -> DockEdit.addOnto(layouts(), mKind, at, button, null), () -> newRowFor(button, null, mPage, 0, 0));
        if (done) closeCardQuietly();
        return done;
    }

    /** Adds {@code block} as the sheet's tap does: the selected row or the first row with room, the page in front. */
    public boolean placeBlock(@NonNull DockBlock block) {
        if (!isOpen()) return false;
        return placeFirst((base, row, page) -> DockEdit.add(base, mKind, row, page, block),
            (base, row, page) -> DockEdit.addBesideApps(base, mKind, row, page, null, block),
            at -> DockEdit.addOnto(layouts(), mKind, at, null, block), () -> newRowFor(null, block, 0, 0, 0));
    }

    /**
     * Puts {@code button} or {@code block} in the place of the item at {@code spot}, keeping its cells
     * and row (the Add sheet's replace mode): a button over a button is one change of what it does;
     * anything else goes out and the new one comes in at its first cell, as wide as the old one (a
     * block at least its least width), as one step. The new item is selected.
     */
    public boolean replace(@NonNull DockEdit.Spot spot, @Nullable DockButton button, @Nullable DockBlock block) {
        if (!isOpen() || (button == null) == (block == null)) return false;
        DockItem old = itemAt(spot);
        if (old == null) {
            say(Say.BUTTON_GONE);
            return false;
        }
        // One change in the model: the band settles after, so the new item keeps the old one's cell.
        DockEdit.Result result = DockEdit.replace(layouts(), mKind, spot, button, block);
        return step(result, result.isOk() ? result.spot() : null);
    }

    /** One try at adding into a row and page of {@code base}. */
    private interface Adding {
        @NonNull DockEdit.Result into(@NonNull DockLayouts base, int row, int page);
    }

    /** {@link #place}, ending the Add a form took on once it places something. */
    private boolean placeFirst(@NonNull Adding adding, @NonNull Adding beside,
                               @NonNull java.util.function.Function<DockEdit.Spot, DockEdit.Result> at,
                               @NonNull java.util.function.Supplier<DockEdit.Result> newRow) {
        // A row just made on top waits for its first item: the next thing added is that.
        DockEdit.Spot waiting = mBoard ? DockEdit.waitingTopLine(layout()) : null;
        DockEdit.Result filled = waiting == null ? null : at.apply(waiting);
        boolean done = filled != null && filled.isOk() ? step(filled, filled.spot()) : place(adding, beside, newRow);
        if (done) mAddInForm = false;
        return done;
    }

    private static boolean isForm(@Nullable Card card) {
        return card == Card.TEXT || card == Card.COMBINATION || card == Card.APP;
    }

    /**
     * Adds into the selected row (or the row of the selected item), else into the first row showing
     * here with room; always on the page in front (a shorter turning row gets that page made, as part
     * of the same step), never on another page. On Edit Dock a full Dock gets a row for it while there may
     * be one more. When no row shows here, or none has room, it is said.
     * The new item is selected.
     */
    private boolean place(@NonNull Adding adding, @NonNull Adding beside,
                          @NonNull java.util.function.Supplier<DockEdit.Result> newRow) {
        List<DockRow> all = layout().rows();
        int preferred = mBoard ? -1 : mSelection.row >= 0 ? mSelection.row
            : mSelection.items.isEmpty() ? -1 : mSelection.items.get(0).row;
        List<Integer> rows = new ArrayList<>();
        if (preferred >= 0 && preferred < all.size()
            && (stands(all.get(preferred)) || all.get(preferred).isTop())) rows.add(preferred);
        for (int i = 0; i < all.size(); i++) if (stands(all.get(i)) && i != preferred) rows.add(i);
        // The top row takes what the Dock's rows have no room for, as any row of one line.
        for (int i = 0; i < all.size(); i++) if (mBoard && all.get(i).isTop() && i != preferred) rows.add(i);
        if (rows.isEmpty()) {
            say(Say.NO_ROW_SHOWS);
            return false;
        }
        // What is said is a Dock row's refusal where one was tried: the top row is only the last
        // resort, and its own refusal (the A-Z never stands on top) is not why the item found no room.
        DockEdit.Result last = null;
        for (int row : rows) {
            int page = pageOf(row);
            Grown grown = grow(layouts(), row, page);
            DockEdit.Result result = grown.failed != null ? grown.failed : adding.into(grown.base, row, page);
            if (result.isOk()) return step(result, result.spot());
            if (last == null || !all.get(row).isTop()) last = result;
        }
        // Every row is full: the Apps item gives up the width, in the first row that has one with some to give.
        for (int row : rows) {
            Grown grown = grow(layouts(), row, pageOf(row));
            if (grown.failed != null) continue;
            DockEdit.Result result = beside.into(grown.base, row, pageOf(row));
            if (result.isOk()) return step(result, result.spot());
        }
        if (mBoard) {
            DockEdit.Result made = newRow.get();
            if (made.isOk()) return step(made, made.spot(), row -> row + 1);
        }
        return step(last, null);
    }

    /** Whether the Apps row at {@code row} has the A-Z strip right under it (its card's A–Z option). */
    public boolean hasAzStrip(int row) {
        return DockEdit.hasAzStrip(layout(), row);
    }

    /** Turns the Apps row's A–Z option at {@code row} on or off, as one step; the Apps row stays selected. */
    public boolean setAzStrip(int row, boolean on) {
        if (hasAzStrip(row) == on) return false;
        return step(DockEdit.setAzStrip(layouts(), mKind, row, on), mSelection.single());
    }

    /** The page {@code row} shows while the page in front is shown: the bar's policy (a row that stays shows its first). */
    int pageOf(int row) {
        List<DockRow> rows = layout().rows();
        if (row < 0 || row >= rows.size()) return 0;
        return com.termux.app.controlbar.DockPages.rowPage(rows.get(row), mPage);
    }

    // ------------------------------------------------------------------------------ the cards

    public void openCard(@NonNull Card card) {
        if (!isOpen() || railed()) return;
        if (card == Card.BUTTON && selectedButton() == null) return;
        if (card == Card.ROW && selectedRow() == null) return;
        // A form opened from the sheet takes the sheet's place (the sheet would cover it); a pick
        // under way stays, so the form's button fills the slot.
        if ((card == Card.TEXT || card == Card.COMBINATION || card == Card.APP) && mSheet) {
            mSheet = false;
            if (mScreen != null) mScreen.closeSheet();
        }
        mCard = card;
        if (mScreen != null) mScreen.showCard(card);
    }

    public void closeCard() {
        endLabelSession();
        if (mCard == null) return;
        Card was = mCard;
        mCard = null;
        endAddOfForm(was);
        if (mScreen != null) mScreen.closeCard();
        // A form opened from a picking sheet goes back to the sheet's card when the sheet is gone.
        if ((was == Card.TEXT || was == Card.COMBINATION || was == Card.APP) && mPick != null && !mSheet) {
            mPick = null;
            if (selectedButton() != null) openCard(Card.BUTTON);
        }
        refresh();
    }

    /** Closes the Button or Row card, which belong to the selection about to change. */
    private void closeSelectionCard() {
        if (mCard == Card.BUTTON || mCard == Card.ROW) closeCardQuietly();
    }

    /** A pick under way (a sheet or a form filling a button's act) ends when the selection moves off its button. */
    private void cancelPick() {
        if (mPick == null) return;
        mPick = null;
        mPickSpot = null;
        if (mCard == Card.TEXT || mCard == Card.COMBINATION || mCard == Card.APP) closeCardQuietly();
        if (mSheet) {
            mSheet = false;
            holdCancel();
            if (mScreen != null) mScreen.closeSheet();
        }
    }

    /**
     * The label being typed is done: later commits of it are dropped, and a card opened next is
     * built from the layouts as they are (the base kept for the typing card is no longer its own).
     */
    private void endLabelSession() {
        mEndedLabelSession = mLabelSession;
        mLabelBase = null;
        mLabelResult = null;
    }

    /** A form put away, whichever way, without placing ends the Add it carried. */
    private void endAddOfForm(@Nullable Card was) {
        if (isForm(was)) mAddInForm = false;
    }

    private void closeCardQuietly() {
        endLabelSession();
        if (mCard == null) return;
        Card was = mCard;
        mCard = null;
        endAddOfForm(was);
        if (mScreen != null) mScreen.closeCard();
    }

    /**
     * The Button card's label field, committed for the button at {@code spot} it was built for;
     * nothing happens when that is no longer the one thing selected.
     */
    public void setLabel(@NonNull DockEdit.Spot spot, @Nullable String label) {
        setLabel(spot, label, null);
    }

    /**
     * A label committed as it is typed: every call with the same {@code session} is one step for
     * Undo, and the open Button card is not built again for them (it holds the field being typed in).
     */
    public void setLabel(@NonNull DockEdit.Spot spot, @Nullable String label, @Nullable Object session) {
        if (!isOpen() || !spot.equals(mSelection.single())) return;
        if (session != null && session == mEndedLabelSession) return;
        DockButton current = selectedButton();
        if (current == null) return;
        String trimmed = label == null ? "" : label.trim();
        String next = trimmed.isEmpty() ? null : trimmed;
        if (next == null ? current.label() == null : next.equals(current.label())) return;
        DockLayouts now = layouts();
        boolean continuing = session != null && session == mLabelSession && mLabelBase != null
            && now.equals(mLabelResult);
        if (session != null && !continuing) {
            mLabelSession = session;
            mLabelBase = now;
        }
        // Each letter is applied to the layouts from before the typing, so the name an earlier
        // prefix took ("j", "ju") is not left behind as a spare definition.
        DockLayouts from = continuing ? mLabelBase : now;
        DockEdit.Result result = DockEdit.setButton(from, mKind, spot, current.withLabel(next));
        // Known before the step refreshes the screen, so the card under the field is not built again.
        mLabelResult = session != null ? result.layouts() : null;
        mJoinKey = session;
        boolean saved = step(result, spot);
        mJoinKey = null;
        if (!saved) mLabelResult = null;
    }

    /**
     * What the open card was built from: the layouts, except that a label being typed does not
     * count as a change of them.
     */
    @NonNull
    DockLayouts cardLayouts() {
        DockLayouts now = layouts();
        return mLabelResult != null && now.equals(mLabelResult) && mLabelBase != null ? mLabelBase : now;
    }

    /** The Button card's swipe-up "clear". */
    public void clearUp() {
        DockButton current = selectedButton();
        DockEdit.Spot spot = mSelection.single();
        if (current == null || spot == null || current.up() == null) return;
        step(DockEdit.setButton(layouts(), mKind, spot, current.withUp(null)), spot);
    }

    /** The number the selected button's tap carries (3 for Go to pane 3), or -1 when it is no number button. */
    public int selectedNumber() {
        DockButton current = selectedButton();
        if (current == null || current.tap().kind() != DockAct.Kind.ACTION) return -1;
        return DockCatalogue.numberOf(ToolAliases.canonical(current.tap().value()));
    }

    /** The item form's number row: the selected number button goes to {@code number} instead, 1 to {@link DockCatalogue#MAX_NUMBER}. */
    public void setNumber(int number) {
        DockButton current = selectedButton();
        DockEdit.Spot spot = mSelection.single();
        int now = selectedNumber();
        if (current == null || spot == null || now < 0 || number == now) return;
        if (number < 1 || number > DockCatalogue.MAX_NUMBER) return;
        String action = ToolAliases.canonical(current.tap().value());
        String prefix = action.substring(0, action.length() - String.valueOf(now).length());
        step(DockEdit.setButton(layouts(), mKind, spot, current.withTap(DockAct.action(prefix + number))), spot);
    }

    /**
     * The catalogue's entry for the selected button when its action carries a value its card picks
     * (a keyboard layout, a keyboard type), else null.
     */
    @Nullable
    public DockCatalogue.Button selectedValued() {
        DockButton current = selectedButton();
        if (current == null || current.tap().kind() != DockAct.Kind.ACTION) return null;
        DockCatalogue.Button listed = DockCatalogue.ofAction(current.tap().value());
        return listed != null && listed.argument() != null ? listed : null;
    }

    /** The value the selected button carries now ({@code floating} for Keyboard type · floating), or null for none. */
    @Nullable
    public String selectedArgument() {
        DockButton current = selectedButton();
        DockCatalogue.Button listed = selectedValued();
        return current == null || listed == null ? null : listed.valueIn(current.tap().value());
    }

    /** The selected valued button carries {@code value} instead: its action becomes {@code tool:arg=value}. */
    public void setArgument(@NonNull String value) {
        DockButton current = selectedButton();
        DockEdit.Spot spot = mSelection.single();
        DockCatalogue.Button listed = selectedValued();
        if (current == null || spot == null || listed == null || !DockAct.isWord(value)) return;
        if (value.equals(selectedArgument())) return;
        step(DockEdit.setButton(layouts(), mKind, spot, current.withTap(DockAct.action(listed.carrying(value)))), spot);
    }

    /** The Row card's "Shows". */
    public void setShow(@NonNull DockRow.Show show) {
        if (mSelection.row < 0) return;
        // Going on top or coming down moves the row: the selection follows it.
        step(DockEdit.setShow(layouts(), mKind, mSelection.row, show), null,
            DockEdit.rowsAfterShow(layout(), mSelection.row, show));
    }

    /** The Row card's "On every page". */
    public void setEveryPage(boolean everyPage) {
        if (mSelection.row < 0) return;
        step(DockEdit.setEveryPage(layouts(), mKind, mSelection.row, everyPage), null);
    }

    /** The Pinned apps item's Reflection and Background switches in the layout edited. */
    @NonNull
    public com.termux.app.controlbar.dock.PinnedLook pinnedLook() {
        return isOpen() ? layout().look() : com.termux.app.controlbar.dock.PinnedLook.DEFAULT;
    }

    /** A switch turned: one step of the visit. */
    public void setPinnedLook(@NonNull com.termux.app.controlbar.dock.PinnedLook look) {
        if (!isOpen() || layout().look().equals(look)) return;
        step(DockEdit.setPinnedLook(layouts(), mKind, look), null);
    }

    /** How the Now playing item at {@code spot} looks; as an item with nothing chosen where there is none. */
    @NonNull
    public com.termux.app.controlbar.dock.MediaLook mediaLook(@NonNull DockEdit.Spot spot) {
        com.termux.app.controlbar.dock.DockItem item = isOpen() ? DockEdit.itemAt(layout(), spot) : null;
        return item == null ? com.termux.app.controlbar.dock.MediaLook.BUTTONS : item.media();
    }

    /** Gives the Now playing item at {@code spot} the look {@code look}, as one step of the visit. */
    public void setMediaLook(@NonNull DockEdit.Spot spot, @NonNull com.termux.app.controlbar.dock.MediaLook look) {
        com.termux.app.controlbar.dock.DockItem item = isOpen() ? DockEdit.itemAt(layout(), spot) : null;
        if (item == null || item.media().equals(look)) return;
        step(DockEdit.setMediaLook(layouts(), mKind, spot, look), spot);
    }

    /** Gives the Apps item at {@code spot} its page of the frequent apps, or takes it away: one step of the visit. */
    public void setFrequentPage(@NonNull DockEdit.Spot spot, boolean on) {
        DockItem item = itemAt(spot);
        if (item == null || item.frequentPage() == on) return;
        DockEdit.Result result = DockEdit.setFrequentPage(layouts(), mKind, spot, on);
        if (mBoard) result = DockEdit.withoutEmptied(result, layouts(), mKind);
        step(result, result.spot());
    }

    /** Which apps the Frequent apps item of the layout edited shows. */
    @NonNull
    public com.termux.app.controlbar.dock.FrequentShow frequentShow() {
        return com.termux.app.controlbar.dock.FrequentShow.of(isOpen() ? layout().frequent() : null, mKind);
    }

    /** A choice made: one step of the visit. */
    public void setFrequentShow(@NonNull com.termux.app.controlbar.dock.FrequentShow show) {
        if (!isOpen() || frequentShow() == show) return;
        step(DockEdit.setFrequentShow(layouts(), mKind, show), null);
    }

    /** Whether the layout edited keeps its keyboard-down rows while a keyboard is up. */
    public boolean steady() {
        return isOpen() && layout().steady();
    }

    /** The keyboard glyph held: the layout stops (or starts again) changing as a keyboard comes up. */
    public void setSteady(boolean steady) {
        if (!isOpen() || layout().steady() == steady) return;
        step(DockEdit.setSteady(layouts(), mKind, steady), null);
    }

    /** Whether the "Rows" stepper can step by {@code delta}: a row fits at the bottom, or the bottom row is empty. */
    public boolean canStepRows(int delta) {
        if (!isOpen()) return false;
        List<DockRow> rows = layout().rows();
        if (delta > 0) return DockEdit.addRow(layouts(), mKind, gridBottom(), newRowShow()).isOk();
        for (int i = rows.size() - 1; i >= 0; i--) {
            DockRow row = rows.get(i);
            if (!stands(row) || row.holdsOnlyAz()) continue;
            return empty(row);
        }
        return false;
    }

    /**
     * When the Rows stepper's new bottom row shows (spec "Rows × columns and tall items"): always
     * when both keyboard states have room for it, else in the keyboard state in front.
     */
    @NonNull
    private DockRow.Show newRowShow() {
        if (DockEdit.addRow(layouts(), mKind, gridBottom(), DockRow.Show.ALWAYS).isOk()) return DockRow.Show.ALWAYS;
        return mTyping ? DockRow.Show.TYPING : DockRow.Show.KEYBOARD_DOWN;
    }

    /**
     * The row the Rows stepper's new row goes under: the grid's bottom row, above an A-Z strip
     * carried at the bottom (the strip is not a row of the grid), so the Pinned apps above can
     * reach into the new row; -1 puts it at the top.
     */
    private int gridBottom() {
        List<DockRow> rows = layout().rows();
        int last = rows.size() - 1;
        // Home's top row is held last and is no row of the grid either.
        while (last >= 0 && (rows.get(last).holdsOnlyAz() || rows.get(last).isTop())) last--;
        return last;
    }

    /** The "Rows" stepper: an empty row at the bottom, or the empty bottom row goes (a filled one is refused). */
    public void stepRows(int delta) {
        List<DockRow> rows = layout().rows();
        if (delta > 0) {
            step(DockEdit.addRow(layouts(), mKind, gridBottom(), newRowShow()), null);
            return;
        }
        // Only the bottom row goes, and only when it is empty (the A-Z strip is not a row of the grid).
        for (int i = rows.size() - 1; i >= 0; i--) {
            DockRow row = rows.get(i);
            if (!stands(row) || row.holdsOnlyAz()) continue;
            if (!empty(row)) break;
            if (row.lines() > 1) {
                step(DockEdit.whole(layouts().with(mKind, layout().withRows(withRow(rows, i, shorter(row))))), null);
            } else {
                step(DockEdit.removeRow(layouts(), mKind, i), null, removedRow(i));
            }
            return;
        }
        say(Say.NO_EMPTY_ROW);
    }

    @NonNull
    private static List<DockRow> withRow(@NonNull List<DockRow> rows, int index, @NonNull DockRow row) {
        List<DockRow> next = new ArrayList<>(rows);
        next.set(index, row);
        return next;
    }

    private static boolean empty(@NonNull DockRow row) {
        for (List<DockItem> page : row.pages()) if (!page.isEmpty()) return false;
        return true;
    }

    /** "Reset this Dock": done at once, with an Undo on the notice that says so. */
    public void resetNow() {
        if (!isOpen()) return;
        DockLayouts before = layouts();
        confirmReset();
        if (!before.equals(layouts())) offerStepBack(before, undo -> mScreen.wasReset(undo));
    }

    public void confirmReset() {
        closeCardQuietly();
        boolean saved = mSession != null
            && step(DockEdit.reset(layouts(), mKind, mSession.shipped()), null, row -> -1);
        // The keys come over into the Terminal layout: when that one went back to the shipped
        // layout they are off the Dock again, so the card offers them again. A reset of another
        // layout leaves them where they are.
        if (saved && mKind == DockLayoutKind.TERMINAL) {
            mImportStep = -1;
            mBeforeImport = null;
            mExtraAnswered = mExtraKeys == null;
            mHost.rememberExtraKeys(null);
            refresh();
        }
    }

    // ------------------------------------------------------------------------------ plumbing

    /**
     * Applies one step: true when it was saved. A refusal is said in the model's words and leaves
     * the store alone. {@code select} is selected after a saved step (null keeps what still stands).
     */
    private boolean step(@Nullable DockEdit.Result result, @Nullable DockEdit.Spot select) {
        return step(result, select, row -> row);
    }

    /**
     * {@code rowMap} says where each row index went when the step moved or removed rows (-1: gone),
     * so the selection follows its rows.
     */
    private boolean step(@Nullable DockEdit.Result result, @Nullable DockEdit.Spot select,
                         @NonNull IntUnaryOperator rowMap) {
        // Nothing is arranged on a rail, whichever gesture asked.
        if (mSession == null || railed()) return false;
        if (mJoinKey == null) endLabelSession();
        DockLayouts before = mSession.current();
        DockEdit.Result refusal = mJoinKey != null ? mSession.applyJoining(result, mJoinKey) : mSession.apply(result);
        // The pick outlives no change of the layouts but its own write, and not a refused one either.
        if (!(mReplacing && refusal == null) && (refusal != null || mSession.current() != before)) cancelPick();
        if (refusal != null) {
            // The session found the Dock changed elsewhere: what was selected may not exist now.
            if (mSession.current() != before) {
                closeCardQuietly();
                mSelection = Selection.NONE;
                clampPage();
            }
            notice(refusal);
            refresh();
            return false;
        }
        if (select != null) mSelection = Selection.item(select);
        else mSelection = stillStanding(followRows(mSelection, rowMap));
        followOpenGroup();
        clampPage();
        refresh();
        return true;
    }

    /**
     * The group being edited after a step: the plate its selected item stands on (it may have moved
     * with the item), else none once the item left it.
     */
    private void followOpenGroup() {
        if (mOpenGroup == null) return;
        DockEdit.Spot single = mSelection.single();
        com.termux.app.controlbar.dock.DockGroup group = groupAt(single);
        mOpenGroup = group == null ? null : DockEdit.Spot.of(single.row, single.page, group.first(), group.line());
        mOpenIn = layout();
    }

    /** Row {@code removed} went: later rows moved up one. */
    private static IntUnaryOperator removedRow(int removed) {
        return row -> row == removed ? -1 : row > removed ? row - 1 : row;
    }

    /** The selection with its row indexes mapped; gone when a row it names is. */
    @NonNull
    private static Selection followRows(@NonNull Selection selection, @NonNull IntUnaryOperator rowMap) {
        if (selection.row >= 0) return Selection.row(rowMap.applyAsInt(selection.row));
        if (selection.group != null) {
            int row = rowMap.applyAsInt(selection.group.row);
            return row < 0 ? Selection.NONE : Selection.group(selection.group.withRow(row));
        }
        List<DockEdit.Spot> moved = new ArrayList<>();
        for (DockEdit.Spot spot : selection.items) {
            int row = rowMap.applyAsInt(spot.row);
            if (row < 0) return Selection.NONE;
            moved.add(spot.withRow(row));
        }
        return Selection.items(moved);
    }

    /** What was {@code selection} in {@code before}, where it stands now; NONE once any of it is gone. */
    @NonNull
    private Selection followed(@NonNull Selection selection, @NonNull DockLayout before) {
        if (selection.row >= 0) {
            int row = DockFollow.row(before, layout(), selection.row);
            return row < 0 ? Selection.NONE : Selection.row(row);
        }
        if (selection.group != null) {
            // By the first item on the plate.
            com.termux.app.controlbar.dock.DockGroup plate = DockEdit.groupAt(before, selection.group);
            if (plate == null) return Selection.NONE;
            for (DockItem item : before.itemsOf(selection.group.row, selection.group.page)) {
                if (!plate.holds(item)) continue;
                DockEdit.Spot now = DockFollow.item(before, layout(),
                    DockEdit.Spot.at(selection.group.row, selection.group.page, item));
                com.termux.app.controlbar.dock.DockGroup group = now == null ? null : groupAt(now);
                return group == null ? Selection.NONE
                    : Selection.group(DockEdit.Spot.of(now.row, now.page, group.first(), group.line()));
            }
            return Selection.NONE;
        }
        List<DockEdit.Spot> moved = new ArrayList<>();
        for (DockEdit.Spot spot : selection.items) {
            DockEdit.Spot now = DockFollow.item(before, layout(), spot);
            if (now == null) return Selection.NONE;
            moved.add(now);
        }
        return Selection.items(moved);
    }

    /** The selection less what no longer stands in the layout. */
    @NonNull
    private Selection stillStanding(@NonNull Selection selection) {
        if (selection.row >= 0) return selection.row < layout().rows().size() ? selection : Selection.NONE;
        if (selection.group != null) {
            com.termux.app.controlbar.dock.DockGroup group = groupAt(selection.group);
            return group != null && group.first() == selection.group.first && group.line() == selection.group.line
                ? selection : Selection.NONE;
        }
        List<DockEdit.Spot> kept = new ArrayList<>();
        for (DockEdit.Spot spot : selection.items) {
            DockItem item = itemAt(spot);
            if (item != null) kept.add(DockEdit.Spot.at(spot.row, spot.page, item));
        }
        return Selection.items(kept);
    }

    private void clampPage() {
        // A step (Undo, Revert, a paste) made the layout steady or not: the board shows what that allows.
        if (mTyping != shownTyping()) {
            mTyping = shownTyping();
            mSelection = Selection.NONE;
            mStage.show(mKind, mTyping, mPage);
        }
        int last = pageCount() - 1;
        if (mPage > last) {
            mPage = Math.max(0, last);
            mStage.show(mKind, mTyping, mPage);
        }
    }

    /**
     * Whether the Dock is a rail (a phone turned sideways): the editor then shows one line and Done
     * and arranges nothing; turning back finds the editor as it was, with nothing selected.
     */
    public boolean railed() {
        return isOpen() && mHost.dockIsRail();
    }

    private void onGeometryChanged() {
        if (railed()) {
            closeCardQuietly();
            if (mSheet) closeSheet();
            mSelection = Selection.NONE;
        }
        refresh();
    }

    private void refresh() {
        if (mScreen != null) mScreen.refresh();
    }

    private void notice(@NonNull String message) {
        if (mScreen != null) mScreen.notice(message);
    }

    private void notice(@NonNull DockEdit.Result refusal) {
        if (mScreen != null) mScreen.refusal(refusal);
    }

    private void say(@NonNull Say what) {
        if (mScreen != null) mScreen.say(what);
    }

}
