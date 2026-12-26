package com.termux.app.controlbar;

import android.content.Context;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.launcher.data.LauncherAppDataProvider;
import com.termux.app.launcher.folder.DockFolderDeck;
import com.termux.app.launcher.items.FolderTransfer;
import com.termux.app.launcher.items.ItemCommand;
import com.termux.app.launcher.items.ItemKind;
import com.termux.app.launcher.items.ItemRules;
import com.termux.app.launcher.items.ItemSnapshot;
import com.termux.app.launcher.items.ItemTarget;
import com.termux.app.launcher.items.ItemTargets;
import com.termux.app.launcher.items.ItemUndo;
import com.termux.app.launcher.items.Payload;
import com.termux.app.launcher.items.ItemUndoNotices;
import com.termux.app.launcher.items.ItemWriter;
import com.termux.app.launcher.items.LauncherItem;
import com.termux.app.launcher.items.LegacyItemBackend;
import com.termux.app.launcher.items.Container;
import com.termux.app.launcher.items.Place;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.launcher.model.PinnedAppItem;
import com.termux.app.launcher.model.PinnedFolderItem;
import com.termux.app.launcher.widget.HomeAppDrop;
import com.termux.app.launcher.widget.HomeDropTargets;
import com.termux.app.launcher.widget.IconCarry;
import com.termux.app.launcher.widget.LiftDropPolicy;
import com.termux.app.launcher.widget.LiftOverlay;
import com.termux.app.notice.AppNotice;
import com.termux.app.notice.TerminalDress;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Trmx's App deck as the dock: an app carried onto it from Home or the drawer is pinned where it
 * was let go, and a pinned app held and moved is lifted off it ({@link IconCarry}, as v1's dock row
 * lifts one). Back onto the deck it moves along the pins; onto Home it moves there and leaves the
 * deck; onto Remove, or let go where nothing takes it, it leaves the deck with an Undo; onto
 * Uninstall the system asks. A dock folder's tile lifts and moves the same way (onto Home it becomes
 * a Home folder), and an app rested on a pin and let go there goes into it as a folder. An app
 * dragged out of a dock folder's popup carries on here the same way ({@link DockFolderDeck}): onto
 * the deck or a pin it leaves the folder, onto Home it moves there, onto Remove it leaves with an
 * Undo, and let go where nothing takes it, it stays in the folder. A Frequent app is carried as a
 * copy: the deck or a pin takes it as a new pin, Home as an icon, and anywhere else nothing changes.
 *
 * <p>Every change is a command to the one {@link ItemWriter} (over the dock's pin store, through
 * {@link LegacyItemBackend}), named by item id, and the bar reads the store back at once. A change
 * the user made on the deck offers the writer's Undo; one that only finishes a move another
 * surface made (an app carried in from Home, a pin that went to Home) is written quietly, as that
 * surface owns the move's Undo.
 */
final class DeckCarry implements DockFolderDeck {

    @NonNull private final ControlBarView mView;
    @NonNull private DeckHost mHost = DeckHost.NONE;
    @NonNull private final Runnable mRefresh;
    /** What a lifted app's Remove and Uninstall stand above; null for the window's foot. */
    @Nullable private final LiftOverlay.Place mPlace;
    @Nullable private IconCarry mCarry;
    @Nullable private HomeAppDrop mDrop;
    /** The lifted pin's key ({@link DeckPins#key}), as the deck showed it when it was lifted. */
    @Nullable private String mLifted;
    /** The lifted pin's app, or null for a folder. */
    @Nullable private AppRef mLiftedApp;
    /** The carry ended by a cancel, not a release. */
    private boolean mCanceled;
    /** The release went back onto the deck, which kept the icon where it was. */
    private boolean mBackOnDeck;
    /** Home was following the icon when it was let go: a refusal there is Home's to explain. */
    private boolean mHomeHad;
    /** The carried app is a copy of one of the Frequent apps: it has no pin or folder to leave. */
    private boolean mCopied;
    /** The dock folder the carried app was dragged out of, or null for a pin lifted off the deck. */
    @Nullable private String mMemberFolder;
    /** Filled when that app goes to Home: what puts it back in its folder, for the move's Undo there. */
    @Nullable private ItemCommand.Restore[] mMemberWayBack;
    @Nullable private ItemWriter mWriter;

    DeckCarry(@NonNull ControlBarView view, @NonNull Runnable refresh,
              @Nullable LiftOverlay.Place place) {
        mView = view;
        mRefresh = refresh;
        mPlace = place;
    }

    void setHost(@NonNull DeckHost host) {
        mHost = host;
    }

    /**
     * Lifts pinned app {@code index}: {@code picture}, {@code sizePx} square, its corner at
     * ({@code dx}, {@code dy}) from the finger at ({@code rawX}, {@code rawY}). The app's menu goes.
     * False when it cannot be lifted, and the held icon stays as it was.
     */
    boolean lift(int index, @NonNull Drawable picture, int sizePx, float dx, float dy, float rawX,
                 float rawY) {
        endPrevious(rawX, rawY);
        String key = mView.pinnedKey(index);
        if (key == null) return false;
        Context context = mView.getContext();
        String folderId = mView.pinnedFolderId(index);
        HomeAppDrop drop;
        boolean uninstallable;
        AppRef app;
        LiftDropPolicy.Item item = folderId != null ? LiftDropPolicy.Item.DOCK_FOLDER
            : LiftDropPolicy.Item.DOCK_APP;
        if (folderId != null) {
            drop = folderDrop(folderId, picture, sizePx);
            if (drop == null) return false;
            uninstallable = false;
            app = null;
        } else {
            LauncherAppEntry entry = mView.pinnedEntry(index);
            if (entry == null) return false;
            drop = new HomeAppDrop(entry.appRef, entry.label == null ? "" : entry.label,
                picture, sizePx);
            ItemUndo.PutBack putBack = appPutBack(key);
            if (putBack != null) drop.fromDock(putBack);
            uninstallable = LiftOverlay.canUninstall(context, entry.appRef);
            app = entry.appRef;
        }
        mHost.dismissAppMenu();
        // A folder has no Uninstall: Remove takes it off the deck.
        List<HomeDropTargets.Target> targets = LiftDropPolicy.targetsFor(item, uninstallable);
        IconCarry carry = new IconCarry(mView, item, drop, targets, mCarryHost);
        mCarry = carry;
        mDrop = drop;
        mLifted = key;
        mLiftedApp = app;
        mCanceled = false;
        mBackOnDeck = false;
        mHomeHad = false;
        mView.beginLift(index);
        if (!carry.begin(picture, sizePx, dx, dy, rawX, rawY)) {
            clear();
            mView.endDeckCarry();
            return false;
        }
        return true;
    }

    /** The lifting finger moved to ({@code rawX}, {@code rawY}). */
    void move(float rawX, float rawY) {
        IconCarry carry = mCarry;
        if (carry == null) return;
        carry.move(rawX, rawY);
        HomeAppDrop drop = mDrop;
        mHomeHad = drop != null && drop.follower() != null;
    }

    /**
     * One carry at a time: one still held goes back, and its picture lands now. Landing later, it
     * would clear the carry that has begun since, which nothing could then move or end.
     */
    private void endPrevious(float rawX, float rawY) {
        IconCarry previous = mCarry;
        if (previous == null) return;
        if (!previous.isEnded()) end(rawX, rawY, true);
        previous.land();
    }

    /** The lifting finger let go at ({@code rawX}, {@code rawY}), or its stream was cancelled. */
    void end(float rawX, float rawY, boolean canceled) {
        IconCarry carry = mCarry;
        if (carry == null) return;
        mCanceled = canceled;
        carry.end(rawX, rawY, canceled);
    }

    /**
     * The drop a lifted folder makes on Home: Home puts down the same folder
     * ({@link FolderTransfer#toHome}), and an Undo of that move pins it back where it stood, as
     * Home holds it then. Null when the store no longer holds it.
     */
    @Nullable
    private HomeAppDrop folderDrop(@NonNull String folderId, @NonNull Drawable picture, int sizePx) {
        ItemSnapshot snapshot = writer().snapshot();
        PinnedFolderItem folder = dockFolder(snapshot, folderId);
        if (folder == null || folder.apps.isEmpty()) return null;
        FolderTransfer.HomeFolder home = homeFolder(folder);
        FolderTransfer.PutBack putBack = putBack(rankOf(snapshot, DeckPins.folderKey(folderId)));
        return new HomeAppDrop(folder.apps.get(0).appRef, home.name, picture, sizePx)
            .asFolder(home.apps, home.options, putBack);
    }

    /** {@code folder} as Home holds it, its apps under the labels the catalogue gives them now. */
    @NonNull
    private FolderTransfer.HomeFolder homeFolder(@NonNull PinnedFolderItem folder) {
        Context context = mView.getContext();
        LauncherAppDataProvider provider = LauncherAppDataProvider.getInstance(context);
        return FolderTransfer.toHome(folder, ref -> {
            LauncherAppEntry entry = provider.findByRef(ref);
            return entry != null ? entry.label : null;
        }, context.getString(R.string.home_folder_default_name));
    }

    /**
     * The dock's side of undoing a folder's move to Home: the folder as Home holds it then goes
     * back at dock rank {@code rank}, and what Home is given back takes it off again.
     */
    @NonNull
    private FolderTransfer.PutBack putBack(int rank) {
        return now -> {
            ItemWriter writer = writer();
            if (dockFolder(writer.snapshot(), now.id) != null) return null;
            ItemWriter.Result result = writer.commitQuiet(LegacyItemBackend.addFolder(now, rank));
            ItemCommand.Restore inverse = result.inverse;
            if (!result.done() || inverse == null) return null;
            mRefresh.run();
            return () -> {
                writer.commitQuiet(inverse);
                mRefresh.run();
            };
        };
    }

    /**
     * The dock's side of undoing an app pin's move to Home: the pin keyed {@code key}, as it is
     * now (its icon override with it), goes back where it stands now, and what Home is given back
     * takes it off again. Null when the dock holds no such app pin.
     */
    @Nullable
    private ItemUndo.PutBack appPutBack(@NonNull String key) {
        ItemSnapshot snapshot = writer().snapshot();
        PinnedAppItem pin = null;
        for (LauncherItem item : snapshot.children(Container.DOCK)) {
            if (item.kind == ItemKind.APP && key.equals(LegacyItemBackend.keyOf(item))) {
                pin = LegacyItemBackend.pinOf(item);
                break;
            }
        }
        if (pin == null) return null;
        PinnedAppItem app = pin;
        int rank = rankOf(snapshot, key);
        return () -> {
            ItemWriter writer = writer();
            ItemWriter.Result result = writer.commitQuiet(new ItemCommand.Add(
                LegacyItemBackend.appItem(0, app, new Place.Dock(rank))));
            ItemCommand.Restore inverse = result.inverse;
            // Refused when the dock has the app again (pinned since): nothing to put back.
            if (!result.done() || inverse == null) return null;
            mRefresh.run();
            return () -> {
                writer.commitQuiet(inverse);
                mRefresh.run();
            };
        };
    }

    /**
     * Carries a copy of frequent app {@code index}, held and moved, on {@link #lift}'s terms. It has
     * no targets of its own: its menu hides it, or uninstalls it.
     */
    boolean liftFrequent(int index, @NonNull Drawable picture, int sizePx, float dx, float dy,
                         float rawX, float rawY) {
        endPrevious(rawX, rawY);
        LauncherAppEntry entry = mView.frequentEntry(index);
        if (entry == null) return false;
        HomeAppDrop drop = new HomeAppDrop(entry.appRef, entry.label == null ? "" : entry.label, picture, sizePx);
        mHost.dismissAppMenu();
        IconCarry carry = new IconCarry(mView, LiftDropPolicy.Item.FREQUENT_APP, drop,
            LiftDropPolicy.targetsFor(LiftDropPolicy.Item.FREQUENT_APP, false), mCarryHost);
        mCarry = carry;
        mDrop = drop;
        mLifted = null;
        mLiftedApp = entry.appRef;
        mCopied = true;
        mCanceled = false;
        mBackOnDeck = false;
        mHomeHad = false;
        mView.beginFrequentLift(index);
        if (!carry.begin(picture, sizePx, dx, dy, rawX, rawY)) {
            clear();
            mView.endDeckCarry();
            return false;
        }
        return true;
    }

    private void clear() {
        mMemberFolder = null;
        mMemberWayBack = null;
        mCopied = false;
        mCarry = null;
        mDrop = null;
        mLifted = null;
        mLiftedApp = null;
    }

    private final IconCarry.Host mCarryHost = new IconCarry.Host() {
        @Nullable @Override public HomeAppDrop.Target home() {
            return mHost.homeAppDropTarget();
        }

        @Override public boolean hoverDock(float rawX, float rawY) {
            return mView.hoverLiftedApp(rawX, rawY);
        }

        @Override public void leaveDock() {
            mView.deckTarget().leave();
        }

        @Override public boolean handsOverToHome(float rawX, float rawY) {
            return mView.handsOverToHome(rawX, rawY);
        }

        @Override public boolean dropOnDock(float rawX, float rawY) {
            if (mMemberFolder != null || mCopied) {
                // Out of a folder: the deck takes it as an app carried in (insert, merge), which
                // takes it out of the folder there. A frequent app is one more pin.
                AppRef member = mLiftedApp;
                if (member == null) return false;
                Payload app = new Payload.App(member);
                ItemTarget target = mView.deckTarget();
                ItemTarget.Landing landing = target.landing(app, rawX, rawY);
                return landing != null && target.drop(app, landing).taken;
            }
            int to = mView.releaseLifted(rawX, rawY);
            int into = mView.liftedMergeTarget();
            AppRef app = mLiftedApp;
            if (into >= 0 && app != null) {
                // Rested on a pin: the lifted app goes into it as a folder.
                boolean merged = merge(app, into);
                mBackOnDeck = !merged;
                return merged;
            }
            // By the lifted pin's key, not the index it was lifted from: the pins may have
            // changed under the lift.
            String lifted = mLifted;
            boolean moved = to >= 0 && lifted != null && moveTo(lifted, to);
            mBackOnDeck = !moved;
            return moved;
        }

        @Nullable @Override public TerminalDress.Source targetDress() {
            return mHost.dropTargetDress();
        }

        @Nullable @Override public LiftOverlay.Place targetPlace() {
            return mPlace;
        }

        @Override public void onTarget(@NonNull HomeDropTargets.Target target) {
            String folder = mMemberFolder;
            AppRef member = mLiftedApp;
            if (folder != null && member != null) {
                if (target == HomeDropTargets.Target.UNINSTALL) mHost.requestUninstall(member);
                else takeOut(folder, member, true);
                return;
            }
            String lifted = mLifted;
            if (lifted == null) return;
            AppRef app = mLiftedApp;
            if (target == HomeDropTargets.Target.UNINSTALL) {
                if (app != null) mHost.requestUninstall(app);
            } else {
                unpin(lifted, true);
            }
        }

        @Override public void onPlacedOnHome() {
            // Moved, not copied: it leaves the deck; Home owns the move's Undo.
            String folder = mMemberFolder;
            AppRef member = mLiftedApp;
            if (folder != null && member != null) {
                ItemCommand.Restore back = takeOut(folder, member, false);
                if (mMemberWayBack != null) mMemberWayBack[0] = back;
                return;
            }
            String lifted = mLifted;
            if (lifted != null) unpin(lifted, false);
        }

        @Override public void onReturned() {
            // Let go where nothing took it: off the deck, with an Undo. A cancel, a release back
            // on the deck and a page of Home with no room (Home says so) keep the pin. An app out
            // of a folder was never taken out of it: it is back in its slot.
            if (mMemberFolder != null) return;
            String lifted = mLifted;
            if (lifted != null && !mCanceled && !mBackOnDeck && !mHomeHad) unpin(lifted, true);
        }

        @Override public boolean returnPlace(@NonNull Rect outOnScreen) {
            // Out of a folder it goes back into the popup, which shows it again in place.
            if (mMemberFolder != null) return false;
            if (mCopied) return mView.frequentPlaceOnScreen(outOnScreen);
            String lifted = mLifted;
            return lifted != null && mView.pinPlaceOnScreen(lifted, outOnScreen);
        }

        @Override public void onCancelRequested() {
            mCanceled = true;
        }

        @Override public void onEnded() {
            clear();
            mView.endDeckCarry();
        }

        @Override public boolean reducedMotion() {
            return mHost.liftReducedMotion();
        }
    };

    /** Home's carry a pin can join, or null. */
    @Nullable
    private com.termux.app.launcher.widget.WidgetPaneController.DockPicks picks() {
        return mHost.homeDockPicks();
    }

    /**
     * Whether pin {@code index} can join the carry held on Home now (a second finger's tap, or
     * "Add to moving items"): an app pin, while a lifted icon is carried there.
     */
    boolean canPickIntoHome(int index) {
        String key = mView.pinnedKey(index);
        return key != null && mView.pinnedFolderId(index) == null
            && mView.pinnedEntry(index) != null && picks() != null && picks().canPickFromDock()
            && !picks().pickedFromDock(key);
    }

    /**
     * Pin {@code index} joins the carry held on Home, its place on the deck shown empty; picked
     * already, it leaves it and shows again. Nothing is written until the stack lands: on a Home
     * page the pin comes off the dock in the same move (one Undo puts it back); anywhere else it
     * shows again where it stood. False when no carry takes it (the tap is the pin's own).
     */
    boolean pickIntoHome(int index) {
        String key = mView.pinnedKey(index);
        LauncherAppEntry entry = mView.pinnedEntry(index);
        if (key == null || entry == null || mView.pinnedFolderId(index) != null) return false;
        com.termux.app.launcher.widget.WidgetPaneController.DockPicks picks = picks();
        if (picks == null) return false;
        if (picks.pickedFromDock(key)) return picks.toggleDockPick(key, entry.appRef, null);
        if (!picks.canPickFromDock()) return false;
        ItemUndo.PutBack back = appPutBack(key);
        if (back == null) return false;
        String label = entry.label == null ? "" : entry.label;
        com.termux.app.launcher.widget.WidgetPaneController.DockPick pick =
            new com.termux.app.launcher.widget.WidgetPaneController.DockPick() {
                @NonNull @Override public String label() { return label; }

                @Override public void show() { mView.setPinPicked(key, false); }

                @Override public boolean unpin() {
                    mView.setPinPicked(key, false);
                    return DeckCarry.this.unpin(key, false);
                }

                @Override public void putBack() { back.putBack(); }
            };
        mView.setPinPicked(key, true);
        if (picks.toggleDockPick(key, entry.appRef, pick)) return true;
        mView.setPinPicked(key, false);
        return false;
    }

    /**
     * A screen reader's action on pin {@code index} ({@link ControlBarView.Listener#onPinAction}),
     * through the same writes a drag makes: a step left or right along the pins, onto Home (a
     * move; Home offers a folder's Undo), or off the deck with an Undo. True when it was done.
     */
    boolean pinAction(int index, int action) {
        String key = mView.pinnedKey(index);
        if (key == null) return false;
        switch (action) {
            case ControlBarView.Listener.PIN_MOVE_LEFT:
                return moveTo(key, index - 1);
            case ControlBarView.Listener.PIN_MOVE_RIGHT:
                return moveTo(key, index + 1);
            case ControlBarView.Listener.PIN_MOVE_HOME: {
                String folderId = mView.pinnedFolderId(index);
                if (folderId != null) return folderToHome(folderId);
                LauncherAppEntry entry = mView.pinnedEntry(index);
                ItemUndo.PutBack putBack = appPutBack(key);
                if (entry == null || putBack == null) return false;
                if (!mHost.placeOnHome(entry, putBack)) return false;
                unpin(key, false);
                return true;
            }
            case ControlBarView.Listener.PIN_REMOVE:
                return unpin(key, true);
            case ControlBarView.Listener.PIN_ADD_TO_MOVING:
                return pickIntoHome(index);
            default:
                return false;
        }
    }

    /**
     * A screen reader's Move to Home on folder {@code folderId}: the same folder goes on Home
     * ({@link FolderTransfer#toHome}) and leaves the deck, with an Undo that puts it back.
     */
    private boolean folderToHome(@NonNull String folderId) {
        ItemSnapshot snapshot = writer().snapshot();
        PinnedFolderItem folder = dockFolder(snapshot, folderId);
        if (folder == null || folder.apps.isEmpty()) return false;
        String key = DeckPins.folderKey(folderId);
        FolderTransfer.PutBack putBack = putBack(rankOf(snapshot, key));
        if (!mHost.placeFolderOnHome(homeFolder(folder), putBack)) return false;
        unpin(key, false);
        return true;
    }

    // ---- an app in a dock folder's popup -----------------------------------------------------------

    @Override
    public void reorder(@NonNull String folderId, @NonNull AppRef app, @NonNull List<AppRef> shown) {
        List<String> keys = new ArrayList<>(shown.size());
        for (AppRef ref : shown) keys.add(ref.stableId());
        int to = keys.indexOf(app.stableId());
        if (to < 0) return;
        ItemWriter writer = writer();
        ItemSnapshot snapshot = writer.snapshot();
        int folder = backend().idOf(DeckPins.folderKey(folderId));
        int member = backend().idOf(memberKey(folderId, app));
        if (folder == 0 || member == 0) return;
        // The rank is among every other member, those the popup leaves out too.
        keys.remove(to);
        List<String> others = new ArrayList<>();
        for (LauncherItem other : snapshot.members(folder)) {
            if (other.id != member) others.add(other.appKey());
        }
        int rank = DeckPins.rankOf(others, keys, to);
        done(writer.commit(new ItemCommand.Move(member, new Place.Folder(folder, rank)),
            string(R.string.dock_item_moved)));
    }

    @Override
    public void delete(@NonNull String folderId) {
        unpin(DeckPins.folderKey(folderId), true);
    }

    @Override
    public boolean liftOut(@NonNull String folderId, @NonNull AppRef app, @NonNull String label,
                           @NonNull Drawable picture, int sizePx, float dx, float dy, float rawX,
                           float rawY) {
        endPrevious(rawX, rawY);
        Context context = mView.getContext();
        ItemCommand.Restore[] way = new ItemCommand.Restore[1];
        HomeAppDrop drop = new HomeAppDrop(app, label, picture, sizePx).fromDock(() -> backInFolder(way[0]));
        // The app's menu went as the popup lifted it. dismissAppMenu would close the folder popup
        // too, and the finger that carries the app is in that popup's window.
        List<HomeDropTargets.Target> targets = LiftDropPolicy.targetsFor(LiftDropPolicy.Item.DOCK_APP,
            LiftOverlay.canUninstall(context, app));
        IconCarry carry = new IconCarry(mView, LiftDropPolicy.Item.DOCK_APP, drop, targets, mCarryHost);
        mCarry = carry;
        mDrop = drop;
        mLifted = null;
        mLiftedApp = app;
        mMemberFolder = folderId;
        mMemberWayBack = way;
        mView.carryOutOf(folderId);
        mCanceled = false;
        mBackOnDeck = false;
        mHomeHad = false;
        if (!carry.begin(picture, sizePx, dx, dy, rawX, rawY)) {
            clear();
            mView.endDeckCarry();
            return false;
        }
        return true;
    }

    @Override
    public void carry(float rawX, float rawY) {
        move(rawX, rawY);
    }

    @Override
    public void drop(float rawX, float rawY, boolean canceled) {
        end(rawX, rawY, canceled);
    }

    /**
     * App {@code app}, carried out of folder {@code folderId}, let go on the deck at {@code at}: it
     * leaves the folder for that place (a folder left with one app dissolves into it, in place),
     * with an Undo that puts it back in the folder, the folder made again if it dissolved.
     */
    private boolean outOfFolder(@NonNull String folderId, @NonNull AppRef app,
                                @NonNull List<String> shown, int at) {
        ItemWriter writer = writer();
        ItemSnapshot snapshot = writer.snapshot();
        int member = backend().idOf(memberKey(folderId, app));
        if (member == 0) return false;
        int rank = DeckPins.rankOf(dockKeys(snapshot, null), shown, at);
        ItemWriter.Result result = writer.commit(new ItemCommand.Move(member, new Place.Dock(rank)),
            string(R.string.dock_item_moved));
        if (result.status == ItemWriter.Status.NOT_ALLOWED) {
            AppNotice.show(mView.getContext(), R.string.dock_already_has_app, false);
        }
        return done(result);
    }

    /**
     * Takes {@code app} out of dock folder {@code folderId} (put on Home, or onto Remove), offering
     * it back into the folder at its slot when {@code undo}. What puts it back, or null when it was
     * not taken out.
     */
    @Nullable
    private ItemCommand.Restore takeOut(@NonNull String folderId, @NonNull AppRef app, boolean undo) {
        ItemWriter writer = writer();
        writer.snapshot();
        int member = backend().idOf(memberKey(folderId, app));
        if (member == 0) return null;
        ItemCommand command = new ItemCommand.Remove(member);
        ItemWriter.Result result = undo ? writer.commit(command, string(R.string.dock_item_removed))
            : writer.commitQuiet(command);
        return done(result) ? result.inverse : null;
    }

    /**
     * The dock's side of undoing an app's move from a folder to Home: {@code wayBack} ({@link #takeOut})
     * puts it back in its slot, the folder made again if it dissolved, and what Home is given back
     * takes it out again. Null when the dock has changed there since.
     */
    @Nullable
    private Runnable backInFolder(@Nullable ItemCommand.Restore wayBack) {
        if (wayBack == null) return null;
        ItemWriter writer = writer();
        ItemWriter.Result result = writer.commitQuiet(wayBack);
        ItemCommand.Restore inverse = result.inverse;
        if (!done(result) || inverse == null) return null;
        return () -> done(writer.commitQuiet(inverse));
    }

    // ---- the writer ----------------------------------------------------------------------------------

    @NonNull
    private ItemWriter writer() {
        ItemWriter writer = mWriter;
        if (writer == null) {
            Context context = mView.getContext();
            writer = new ItemWriter(backend(), ItemRules.Capacities.DEFAULT, ItemUndo.shared(),
                new ItemUndoNotices(context.getApplicationContext()));
            mWriter = writer;
        }
        return writer;
    }

    @NonNull
    private LegacyItemBackend backend() {
        return LegacyItemBackend.dock(mView.getContext());
    }

    /** Refreshes the bar after a write that was done; whether it was. */
    private boolean done(@NonNull ItemWriter.Result result) {
        if (!result.done()) return false;
        mRefresh.run();
        return true;
    }

    @NonNull
    private String string(int id) {
        return mView.getContext().getString(id);
    }

    @NonNull
    private static String memberKey(@NonNull String folderId, @NonNull AppRef app) {
        return DeckPins.folderKey(folderId) + "/" + app.stableId();
    }

    /** The keys of the dock's top-level pins in order, leaving out {@code without}. */
    @NonNull
    static List<String> dockKeys(@NonNull ItemSnapshot snapshot, @Nullable String without) {
        List<LauncherItem> pins = snapshot.children(Container.DOCK);
        List<String> keys = new ArrayList<>(pins.size());
        for (LauncherItem pin : pins) {
            String key = LegacyItemBackend.keyOf(pin);
            if (key != null && !key.equals(without)) keys.add(key);
        }
        return keys;
    }

    /** The dock rank of the pin keyed {@code key}, or the end when it is not there. */
    private static int rankOf(@NonNull ItemSnapshot snapshot, @NonNull String key) {
        List<String> keys = dockKeys(snapshot, null);
        int at = keys.indexOf(key);
        return at >= 0 ? at : keys.size();
    }

    /** Dock folder {@code folderId} as a pin-store folder, or null when the dock has none. */
    @Nullable
    private static PinnedFolderItem dockFolder(@NonNull ItemSnapshot snapshot,
                                               @NonNull String folderId) {
        for (LauncherItem pin : snapshot.children(Container.DOCK)) {
            if (pin.kind == ItemKind.FOLDER
                    && folderId.equals(pin.extras.get(LegacyItemBackend.FOLDER_ID))) {
                return LegacyItemBackend.folderOf(pin, snapshot.members(pin.id));
            }
        }
        return null;
    }

    /** The keys of the pins the deck shows, in order; null when one is not known. */
    @Nullable
    private List<String> shownIds() {
        int count = mView.pinnedAppCount();
        List<String> ids = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            String key = mView.pinnedKey(i);
            if (key == null) return null;
            ids.add(key);
        }
        return ids;
    }

    /** {@code app} with its activity filled in from the catalogue when it came without one. */
    @NonNull
    private AppRef resolved(@NonNull AppRef app) {
        if (app.activityName != null && !app.activityName.isEmpty()) return app;
        LauncherAppEntry entry = LauncherAppDataProvider.getInstance(mView.getContext()).findByRef(app);
        return entry != null ? entry.appRef : app;
    }

    /**
     * Pins {@code app}, carried in from Home or the drawer, at deck index {@code at}. False when it
     * is pinned already (and says so) or the deck cannot tell where that is. Written quietly: the
     * surface it came from owns the move.
     */
    boolean insert(@NonNull AppRef app, int at) {
        List<String> shown = shownIds();
        if (shown == null) return false;
        String folder = mMemberFolder;
        if (folder != null) return outOfFolder(folder, app, shown, at);
        ItemWriter writer = writer();
        int rank = DeckPins.rankOf(dockKeys(writer.snapshot(), null), shown, at);
        LauncherItem pin = LegacyItemBackend.appItem(0, new PinnedAppItem(resolved(app)),
            new Place.Dock(rank));
        ItemWriter.Result result = writer.commitQuiet(new ItemCommand.Add(pin));
        if (result.status == ItemWriter.Status.NOT_ALLOWED) {
            AppNotice.show(mView.getContext(), R.string.dock_already_has_app, false);
        }
        return done(result);
    }

    /**
     * Pins {@code folder}, carried in from Home, at deck index {@code at} as it is
     * ({@link FolderTransfer#toDock}): under its own id unless the deck already has a pin of that
     * id, when it takes a new one. False when the deck cannot tell where that is. Home owns the
     * move's Undo ({@link #unpinMovedFolder}).
     */
    boolean insertFolder(@NonNull PinnedFolderItem folder, int at) {
        List<String> shown = shownIds();
        if (shown == null || folder.apps.isEmpty()) return false;
        ItemWriter writer = writer();
        ItemSnapshot snapshot = writer.snapshot();
        PinnedFolderItem pin = folder;
        if (dockFolder(snapshot, pin.id) != null) {
            pin = FolderTransfer.withId(folder, UUID.randomUUID().toString());
        }
        int rank = DeckPins.rankOf(dockKeys(snapshot, null), shown, at);
        if (!done(writer.commitQuiet(LegacyItemBackend.addFolder(pin, rank)))) return false;
        if (!pin.id.equals(folder.id)) mPinnedAs.put(folder.id, pin.id);
        return true;
    }

    /**
     * The dock's side of undoing {@link #insertFolder}: the folder that came in as
     * {@code movedId} leaves the deck again, and a folder the store did not hold before the move
     * leaves the store with it ({@link LegacyItemBackend}). False when it is not on the deck.
     */
    boolean unpinMovedFolder(@NonNull String movedId) {
        String pinnedAs = mPinnedAs.get(movedId);
        String folderId = pinnedAs != null ? pinnedAs : movedId;
        ItemWriter writer = writer();
        writer.snapshot();
        int id = backend().idOf(DeckPins.folderKey(folderId));
        if (id == 0 || !done(writer.commitQuiet(new ItemCommand.Remove(id)))) return false;
        mPinnedAs.remove(movedId);
        return true;
    }

    /** A folder moved in under another id than it came with (its own was taken): came with, pinned as. */
    @NonNull private final Map<String, String> mPinnedAs = new HashMap<>();

    /**
     * {@code p}, carried in from Home or the drawer (or out of a dock folder), let go over the
     * deck at {@code landing} ({@link ItemTarget#drop}): an app is pinned there or goes into the
     * pin there, its Undo the deck as it was; a folder is pinned there as it is, its Undo the deck's {@link #unpinMovedFolder};
     * a stack's apps and folders are pinned there in pick order as one write, whose Undo gives
     * every one of them back. Written quietly: the surface it came from owns the move's notice.
     */
    @NonNull
    ItemTarget.Dropped drop(@NonNull Payload p, @NonNull ItemTarget.Landing landing) {
        int at;
        switch (landing.kind) {
            case APPEND: at = Integer.MAX_VALUE; break;
            case INSERT:
            case MERGE: at = landing.index; break;
            default: return ItemTarget.Dropped.REFUSED;
        }
        if (at < 0) return ItemTarget.Dropped.REFUSED;
        boolean onPin = landing.kind == ItemTarget.Landing.Kind.MERGE;
        if (p instanceof Payload.App) {
            AppRef app = ((Payload.App) p).app;
            ItemSnapshot before = writer().snapshot();
            if (!(onPin ? merge(app, at) : insert(app, at))) return ItemTarget.Dropped.REFUSED;
            // The dock's side of the drop's Undo, for a source that offers one (an app carried
            // out of a Home folder): the deck as it was, while nothing changed since.
            ItemCommand.Restore back = ItemWriter.inverseBetween(before, writer().snapshot());
            return ItemTarget.Dropped.taken(back == null ? null
                : () -> done(writer().commitQuiet(back)));
        }
        // A folder never goes into a folder, and a stack only parts the row.
        if (onPin) return ItemTarget.Dropped.REFUSED;
        if (p instanceof Payload.Folder) {
            PinnedFolderItem folder = ((Payload.Folder) p).folder;
            if (!insertFolder(folder, at)) return ItemTarget.Dropped.REFUSED;
            return ItemTarget.Dropped.taken(() -> unpinMovedFolder(folder.id));
        }
        if (p instanceof Payload.Stack) {
            return insertStack(ItemTargets.takenOf(ItemTargets.Kind.DOCK, (Payload.Stack) p), at);
        }
        return ItemTarget.Dropped.REFUSED;
    }

    /**
     * Pins {@code items} (apps and folders, in pick order) from deck index {@code at} on, as one
     * write. An app the deck has already stays where it came from; a folder whose id the deck has
     * takes a new one. What the deck took, with the Undo that takes all of it off again.
     */
    @NonNull
    private ItemTarget.Dropped insertStack(@NonNull List<Payload> items, int at) {
        List<String> shown = shownIds();
        if (shown == null || items.isEmpty()) return ItemTarget.Dropped.REFUSED;
        ItemWriter writer = writer();
        ItemSnapshot snapshot = writer.snapshot();
        int rank = DeckPins.rankOf(dockKeys(snapshot, null), shown, at);
        Set<String> pinned = new HashSet<>();
        for (LauncherItem pin : snapshot.children(Container.DOCK)) {
            if (pin.kind == ItemKind.APP && pin.appKey() != null) pinned.add(pin.appKey());
        }
        List<ItemCommand> adds = new ArrayList<>(items.size());
        List<Payload> took = new ArrayList<>(items.size());
        for (Payload item : items) {
            if (item instanceof Payload.App) {
                LauncherItem pin = LegacyItemBackend.appItem(0,
                    new PinnedAppItem(resolved(((Payload.App) item).app)), new Place.Dock(rank));
                if (pin.appKey() == null || !pinned.add(pin.appKey())) continue;
                adds.add(new ItemCommand.Add(pin));
            } else if (item instanceof Payload.Folder) {
                PinnedFolderItem folder = ((Payload.Folder) item).folder;
                if (folder.apps.isEmpty()) continue;
                if (dockFolder(snapshot, folder.id) != null) {
                    folder = FolderTransfer.withId(folder, UUID.randomUUID().toString());
                }
                adds.add(LegacyItemBackend.addFolder(folder, rank));
            } else {
                continue;
            }
            took.add(item);
            rank++;
        }
        if (adds.isEmpty()) {
            AppNotice.show(mView.getContext(), R.string.dock_already_has_app, false);
            return ItemTarget.Dropped.REFUSED;
        }
        ItemWriter.Result result = writer.commitQuiet(new ItemCommand.Batch(adds));
        ItemCommand.Restore inverse = result.inverse;
        if (!done(result) || inverse == null) return ItemTarget.Dropped.REFUSED;
        return ItemTarget.Dropped.took(took, () -> done(writer().commitQuiet(inverse)));
    }

    /**
     * Puts {@code app} (carried in, lifted off the deck, or out of a dock folder) into the pin at
     * deck index {@code into}: a new folder with an app pin, or the end of a folder. False, with a
     * notice for a full folder or one that holds it already, when it did not.
     */
    boolean merge(@NonNull AppRef app, int into) {
        String target = mView.pinnedKey(into);
        if (target == null) return false;
        Context context = mView.getContext();
        String folder = mMemberFolder;
        // Rested on its own folder: it stays where it was.
        if (folder != null && target.equals(DeckPins.folderKey(folder))) return false;
        ItemWriter writer = writer();
        writer.snapshot();
        int targetId = backend().idOf(target);
        if (targetId == 0) return false;
        // Named as Home names one: after its first app, the pin dropped onto.
        String title = context.getString(R.string.home_folder_default_name);
        LauncherItem onto = writer.snapshot().get(targetId);
        if (onto != null && onto.kind == ItemKind.APP && onto.app() != null) {
            LauncherAppEntry entry = LauncherAppDataProvider.getInstance(context).findByRef(onto.app());
            title = com.termux.app.launcher.widget.HomeFolderPolicy.newFolderName(entry == null
                ? null : new com.termux.app.launcher.widget.LauncherWidgetRecord.FolderApp(
                    onto.app(), entry.label), title);
        }
        ItemCommand command;
        boolean ours = true;
        if (folder != null) {
            int member = backend().idOf(memberKey(folder, app));
            if (member == 0) return false;
            command = new ItemCommand.Merge(member, targetId, title);
        } else if (mLifted != null && mLifted.equals(app.stableId())) {
            command = new ItemCommand.Merge(backend().idOf(mLifted), targetId, title);
        } else {
            // Carried in from Home or the drawer: that surface owns the move.
            ours = false;
            command = ItemCommand.Merge.incoming(LegacyItemBackend.appItem(0,
                new PinnedAppItem(resolved(app)), new Place.Dock(0)), targetId, title);
        }
        ItemWriter.Result result = ours
            ? writer.commit(command, context.getString(R.string.dock_item_into_folder))
            : writer.commitQuiet(command);
        if (result.status == ItemWriter.Status.FOLDER_FULL) {
            AppNotice.show(context, R.string.folder_capacity_reached, false);
        } else if (result.status == ItemWriter.Status.NOT_ALLOWED) {
            AppNotice.show(context, R.string.folder_already_contains_app, false);
        }
        return done(result);
    }

    /**
     * Moves the pin keyed {@code key} so the deck shows it at {@code to}, counted in the deck once
     * it has left its place, with an Undo. Found by key at the time of the move, so a pin inserted
     * or taken away while it was lifted does not move another one.
     */
    private boolean moveTo(@NonNull String key, int to) {
        List<String> shown = shownIds();
        if (shown == null) return false;
        int from = shown.indexOf(key);
        if (from < 0 || to < 0 || to >= shown.size() || from == to) return false;
        List<String> rest = new ArrayList<>(shown);
        rest.remove(from);
        ItemWriter writer = writer();
        ItemSnapshot snapshot = writer.snapshot();
        int id = backend().idOf(key);
        if (id == 0) return false;
        int rank = DeckPins.rankOf(dockKeys(snapshot, key), rest, to);
        return done(writer.commit(new ItemCommand.Move(id, new Place.Dock(rank)),
            string(R.string.dock_item_moved)));
    }

    /**
     * Takes the pin keyed {@code key} (an app or a folder) off the deck, offering it back with the
     * writer's Undo when {@code undo}. Whether it was taken off.
     */
    private boolean unpin(@NonNull String key, boolean undo) {
        ItemWriter writer = writer();
        writer.snapshot();
        int id = backend().idOf(key);
        if (id == 0) return false;
        ItemCommand command = new ItemCommand.Remove(id);
        return done(undo ? writer.commit(command, string(R.string.dock_item_removed))
            : writer.commitQuiet(command));
    }
}
