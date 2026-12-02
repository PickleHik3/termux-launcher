package com.termux.app.controlbar;

import android.content.Context;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.launcher.data.LauncherAppDataProvider;
import com.termux.app.launcher.data.LauncherConfigRepository;
import com.termux.app.launcher.data.LauncherFolderMutator;
import com.termux.app.launcher.folder.DockFolderDeck;
import com.termux.app.launcher.items.FolderTransfer;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.launcher.model.PinnedAppItem;
import com.termux.app.launcher.model.PinnedFolderItem;
import com.termux.app.launcher.model.PinnedItem;
import com.termux.app.launcher.widget.HomeAppDrop;
import com.termux.app.launcher.widget.HomeDropTargets;
import com.termux.app.launcher.widget.HomeItemUndo;
import com.termux.app.launcher.widget.IconCarry;
import com.termux.app.launcher.widget.LauncherWidgetRecord;
import com.termux.app.launcher.widget.LiftDropPolicy;
import com.termux.app.launcher.widget.LiftOverlay;
import com.termux.app.notice.AppNotice;
import com.termux.app.notice.TerminalDress;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Terl's App deck as the dock: an app carried onto it from Home or the drawer is pinned where it
 * was let go, and a pinned app held and moved is lifted off it ({@link IconCarry}, as v1's dock row
 * lifts one). Back onto the deck it moves along the pins; onto Home it moves there and leaves the
 * deck; onto Remove, or let go where nothing takes it, it leaves the deck with an Undo; onto
 * Uninstall the system asks. A dock folder's tile lifts and moves the same way (onto Home it becomes
 * a Home folder), and an app rested on a pin and let go there goes into it as a folder
 * ({@link DeckPins#merge}). An app dragged out of a dock folder's popup carries on here the same
 * way ({@link DockFolderDeck}): onto the deck or a pin it leaves the folder, onto Home it moves there,
 * onto Remove it leaves with an Undo, and let go where nothing takes it, it stays in the folder.
 * Every change is written into the dock's one pin store
 * ({@link LauncherConfigRepository}) through {@link DeckPins}, and the bar reads it back at once.
 */
final class DeckCarry implements DockFolderDeck {

    @NonNull private final ControlBarView mView;
    @NonNull private DeckHost mHost = DeckHost.NONE;
    @NonNull private final Runnable mRefresh;
    @Nullable private IconCarry mCarry;
    @Nullable private HomeAppDrop mDrop;
    /** The lifted pin's key ({@link DeckPins#key}), as the deck showed it when it was lifted. */
    @Nullable private String mLifted;
    /** The lifted pin's app, or null for a folder. */
    @Nullable private AppRef mLiftedApp;
    private int mSource = -1;
    /** The carry ended by a cancel, not a release. */
    private boolean mCanceled;
    /** The release went back onto the deck, which kept the icon where it was. */
    private boolean mBackOnDeck;
    /** Home was following the icon when it was let go: a refusal there is Home's to explain. */
    private boolean mHomeHad;
    /** The dock folder the carried app was dragged out of, or null for a pin lifted off the deck. */
    @Nullable private String mMemberFolder;

    DeckCarry(@NonNull ControlBarView view, @NonNull Runnable refresh) {
        mView = view;
        mRefresh = refresh;
    }

    void setHost(@NonNull DeckHost host) {
        mHost = host;
    }

    boolean carrying() {
        return mCarry != null;
    }

    /**
     * Lifts pinned app {@code index}: {@code picture}, {@code sizePx} square, its corner at
     * ({@code dx}, {@code dy}) from the finger at ({@code rawX}, {@code rawY}). The app's menu goes.
     * False when it cannot be lifted, and the held icon stays as it was.
     */
    boolean lift(int index, @NonNull Drawable picture, int sizePx, float dx, float dy, float rawX,
                 float rawY) {
        if (mCarry != null) end(rawX, rawY, true);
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
        mSource = index;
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

    /** The lifting finger let go at ({@code rawX}, {@code rawY}), or its stream was cancelled. */
    void end(float rawX, float rawY, boolean canceled) {
        IconCarry carry = mCarry;
        if (carry == null) return;
        mCanceled = canceled;
        carry.end(rawX, rawY, canceled);
    }

    /**
     * The drop a lifted folder makes on Home: Home puts down the same folder
     * ({@link FolderTransfer#toHome}), and an Undo of that move puts the pin back where it stood.
     * Null when the store no longer holds it.
     */
    @Nullable
    private HomeAppDrop folderDrop(@NonNull String folderId, @NonNull Drawable picture, int sizePx) {
        List<PinnedItem> stored = store().loadPinnedItems();
        PinnedFolderItem folder = DeckPins.folder(stored, folderId);
        if (folder == null || folder.apps.isEmpty()) return null;
        FolderTransfer.HomeFolder home = homeFolder(folder);
        Runnable undone = pinBack(folder, DeckPins.indexOf(stored, DeckPins.folderKey(folderId)));
        return new HomeAppDrop(folder.apps.get(0).appRef, home.name, picture, sizePx)
            .asFolder(home.apps, home.options, undone);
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

    /** Puts {@code pin} back at store index {@code index} (the Undo of a move off the deck). */
    @NonNull
    private Runnable pinBack(@NonNull PinnedItem pin, int index) {
        return () -> {
            LauncherConfigRepository again = store();
            List<PinnedItem> now = again.loadPinnedItems();
            if (!DeckPins.restore(now, pin, index)) return;
            again.savePinnedItems(now);
            mRefresh.run();
        };
    }

    private void clear() {
        mMemberFolder = null;
        mCarry = null;
        mDrop = null;
        mLifted = null;
        mLiftedApp = null;
        mSource = -1;
    }

    private final IconCarry.Host mCarryHost = new IconCarry.Host() {
        @Nullable @Override public HomeAppDrop.Target home() {
            return mHost.homeAppDropTarget();
        }

        @Override public boolean hoverDock(float rawX, float rawY) {
            return mView.dockDrop().hoverApp(rawX, rawY);
        }

        @Override public void leaveDock() {
            mView.dockDrop().leave();
        }

        @Override public boolean handsOverToHome(float rawX, float rawY) {
            return mView.handsOverToHome(rawX, rawY);
        }

        @Override public boolean dropOnDock(float rawX, float rawY) {
            if (mMemberFolder != null) {
                // Out of a folder: the deck takes it as an app carried in (insert, merge), which
                // takes it out of the folder there.
                AppRef member = mLiftedApp;
                return member != null && mView.dockDrop().dropApp(member, rawX, rawY);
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
            int from = mSource;
            boolean moved = to >= 0 && from >= 0 && move(from, to);
            mBackOnDeck = !moved;
            return moved;
        }

        @Override public boolean targetBand(@NonNull Rect outOnScreen) {
            return mHost.dropTargetBand(outOnScreen);
        }

        @Nullable @Override public TerminalDress.Source targetDress() {
            return mHost.dropTargetDress();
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
            // Moved, not copied: it leaves the deck, and a move takes no Undo.
            String folder = mMemberFolder;
            AppRef member = mLiftedApp;
            if (folder != null && member != null) {
                takeOut(folder, member, false);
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

        @Override public void onEnded() {
            clear();
            mView.endDeckCarry();
        }

        @Override public boolean reducedMotion() {
            return mHost.liftReducedMotion();
        }
    };

    /**
     * A screen reader's action on pin {@code index} ({@link ControlBarView.Listener#onPinAction}),
     * through the same writes a drag makes: a step left or right along the pins, onto Home (an app;
     * a move, no Undo), or off the deck with an Undo. True when it was done.
     */
    boolean pinAction(int index, int action) {
        String key = mView.pinnedKey(index);
        if (key == null) return false;
        switch (action) {
            case ControlBarView.Listener.PIN_MOVE_LEFT:
                return move(index, index - 1);
            case ControlBarView.Listener.PIN_MOVE_RIGHT:
                return move(index, index + 1);
            case ControlBarView.Listener.PIN_MOVE_HOME: {
                String folderId = mView.pinnedFolderId(index);
                if (folderId != null) return folderToHome(folderId);
                LauncherAppEntry entry = mView.pinnedEntry(index);
                if (entry == null) return false;
                if (!mHost.placeOnHome(entry)) return false;
                unpin(key, false);
                return true;
            }
            case ControlBarView.Listener.PIN_REMOVE:
                unpin(key, true);
                return true;
            default:
                return false;
        }
    }

    /**
     * A screen reader's Move to Home on folder {@code folderId}: the same folder goes on Home
     * ({@link FolderTransfer#toHome}) and leaves the deck, with an Undo that puts it back.
     */
    private boolean folderToHome(@NonNull String folderId) {
        List<PinnedItem> stored = store().loadPinnedItems();
        PinnedFolderItem folder = DeckPins.folder(stored, folderId);
        if (folder == null || folder.apps.isEmpty()) return false;
        String key = DeckPins.folderKey(folderId);
        Runnable undone = pinBack(folder, DeckPins.indexOf(stored, key));
        if (!mHost.placeFolderOnHome(homeFolder(folder), undone)) return false;
        unpin(key, false);
        return true;
    }

    // ---- an app in a dock folder's popup -----------------------------------------------------------

    @Override
    public void reorder(@NonNull String folderId, @NonNull AppRef app, int to) {
        LauncherConfigRepository store = store();
        List<PinnedItem> stored = store.loadPinnedItems();
        if (!DeckPins.moveInFolder(stored, folderId, app.stableId(), to)) return;
        store.savePinnedItems(stored);
        mRefresh.run();
    }

    @Override
    public void delete(@NonNull String folderId) {
        unpin(DeckPins.folderKey(folderId), true);
    }

    @Override
    public boolean liftOut(@NonNull String folderId, @NonNull AppRef app, @NonNull String label,
                           @NonNull Drawable picture, int sizePx, float dx, float dy, float rawX,
                           float rawY) {
        if (mCarry != null) end(rawX, rawY, true);
        Context context = mView.getContext();
        HomeAppDrop drop = new HomeAppDrop(app, label, picture, sizePx);
        mHost.dismissAppMenu();
        List<HomeDropTargets.Target> targets = LiftDropPolicy.targetsFor(LiftDropPolicy.Item.DOCK_APP,
            LiftOverlay.canUninstall(context, app));
        IconCarry carry = new IconCarry(mView, LiftDropPolicy.Item.DOCK_APP, drop, targets, mCarryHost);
        mCarry = carry;
        mDrop = drop;
        mLifted = null;
        mLiftedApp = app;
        mMemberFolder = folderId;
        mSource = -1;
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
     * leaves the folder for that place (a folder left with one app dissolves into it, in place).
     */
    private boolean outOfFolder(@NonNull String folderId, @NonNull AppRef app,
                                @NonNull List<String> shown, int at) {
        LauncherConfigRepository store = store();
        List<PinnedItem> stored = store.loadPinnedItems();
        PinnedFolderItem folder = DeckPins.folder(stored, folderId);
        if (folder == null) return false;
        int index = DeckPins.storeIndex(stored, shown, at);
        if (LauncherFolderMutator.moveFolderAppToTopLevel(stored, folder, app.stableId(), index)
                != LauncherFolderMutator.AppendResult.APPLIED) return false;
        store.savePinnedItems(stored);
        mRefresh.run();
        return true;
    }

    /**
     * Takes {@code app} out of dock folder {@code folderId} (put on Home, or onto Remove), offering
     * it back into the folder at its slot when {@code undo}.
     */
    private void takeOut(@NonNull String folderId, @NonNull AppRef app, boolean undo) {
        LauncherConfigRepository store = store();
        List<PinnedItem> stored = store.loadPinnedItems();
        PinnedFolderItem folder = DeckPins.folder(stored, folderId);
        if (folder == null) return;
        PinnedFolderItem before = DeckPins.snapshot(folder);
        int folderIndex = DeckPins.indexOf(stored, DeckPins.folderKey(folderId));
        int memberIndex = DeckPins.memberIndex(folder, app.stableId());
        PinnedAppItem member = DeckPins.takeFromFolder(stored, folderId, app.stableId());
        if (member == null) return;
        store.savePinnedItems(stored);
        mRefresh.run();
        if (!undo) return;
        Context context = mView.getContext();
        AppNotice.undoable(context, context.getString(R.string.dock_item_removed),
            context.getString(R.string.home_item_removed_undo_hint), () -> {
                LauncherConfigRepository again = store();
                List<PinnedItem> now = again.loadPinnedItems();
                if (!DeckPins.putBack(now, before, folderIndex, member, memberIndex)) return;
                again.savePinnedItems(now);
                mRefresh.run();
            }, HomeItemUndo.HOLD_MS, R.drawable.ic_rl_delete);
    }


    // ---- the pin store ---------------------------------------------------------------------------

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

    @NonNull
    private LauncherConfigRepository store() {
        return LauncherConfigRepository.getInstance(mView.getContext());
    }

    /**
     * Pins {@code app}, carried in from Home or the drawer, at deck index {@code at}. False when it
     * is pinned already (and says so) or the deck cannot tell where that is.
     */
    boolean insert(@NonNull AppRef app, int at) {
        List<String> shown = shownIds();
        if (shown == null) return false;
        String folder = mMemberFolder;
        if (folder != null) return outOfFolder(folder, app, shown, at);
        AppRef ref = app;
        if (ref.activityName == null || ref.activityName.isEmpty()) {
            LauncherAppEntry entry = LauncherAppDataProvider.getInstance(mView.getContext()).findByRef(app);
            if (entry != null) ref = entry.appRef;
        }
        LauncherConfigRepository store = store();
        List<PinnedItem> stored = store.loadPinnedItems();
        if (!DeckPins.insert(stored, shown, at, new PinnedAppItem(ref))) {
            AppNotice.show(mView.getContext(), R.string.dock_already_has_app, false);
            return false;
        }
        store.savePinnedItems(stored);
        mRefresh.run();
        return true;
    }

    /**
     * Pins {@code folder}, carried in from Home, at deck index {@code at} as it is
     * ({@link FolderTransfer#toDock}): under its own id unless the deck already has a pin of that
     * id, when it takes a new one. False when the deck cannot tell where that is.
     */
    boolean insertFolder(@NonNull PinnedFolderItem folder, int at) {
        List<String> shown = shownIds();
        if (shown == null || folder.apps.isEmpty()) return false;
        LauncherConfigRepository store = store();
        boolean known = store.loadSnapshot().folders.containsKey(folder.id);
        List<PinnedItem> stored = store.loadPinnedItems();
        PinnedFolderItem pin = folder;
        if (DeckPins.indexOf(stored, DeckPins.folderKey(pin.id)) >= 0) {
            pin = FolderTransfer.withId(folder, UUID.randomUUID().toString());
            known = false;
        }
        if (!DeckPins.insert(stored, shown, at, pin)) return false;
        store.savePinnedItems(stored);
        if (!known) mMovedIn.add(pin.id);
        if (!pin.id.equals(folder.id)) mPinnedAs.put(folder.id, pin.id);
        mRefresh.run();
        return true;
    }

    /**
     * The Undo of {@link #insertFolder}: the folder that came in as {@code movedId} leaves the deck again, and a
     * folder the store did not hold before the move leaves the store with it. False when it is
     * not on the deck.
     */
    boolean unpinMovedFolder(@NonNull String movedId) {
        String pinnedAs = mPinnedAs.remove(movedId);
        String folderId = pinnedAs != null ? pinnedAs : movedId;
        LauncherConfigRepository store = store();
        List<PinnedItem> stored = store.loadPinnedItems();
        if (DeckPins.remove(stored, DeckPins.folderKey(folderId)) < 0) return false;
        if (mMovedIn.remove(folderId)) {
            store.dissolveFolder(store.loadSnapshot().revision, folderId);
        } else {
            store.savePinnedItems(stored);
        }
        mRefresh.run();
        return true;
    }

    /** Folders a move from Home brought into the pin store, until their Undo is used. */
    @NonNull private final java.util.Set<String> mMovedIn = new java.util.HashSet<>();
    /** A folder moved in under another id than it came with (its own was taken): came with, pinned as. */
    @NonNull private final java.util.Map<String, String> mPinnedAs = new java.util.HashMap<>();

    /**
     * Puts {@code app} (carried in, or lifted off the deck) into the pin at deck index
     * {@code into}: a new folder with an app pin, or the end of a folder. False, with a notice
     * for a full folder or one that holds it already, when it did not.
     */
    boolean merge(@NonNull AppRef app, int into) {
        String target = mView.pinnedKey(into);
        if (target == null) return false;
        Context context = mView.getContext();
        String folder = mMemberFolder;
        // Rested on its own folder: it stays where it was.
        if (folder != null && target.equals(DeckPins.folderKey(folder))) return false;
        AppRef ref = app;
        if (ref.activityName == null || ref.activityName.isEmpty()) {
            LauncherAppEntry entry = LauncherAppDataProvider.getInstance(context).findByRef(app);
            if (entry != null) ref = entry.appRef;
        }
        LauncherConfigRepository store = store();
        List<PinnedItem> stored = store.loadPinnedItems();
        PinnedAppItem pin = new PinnedAppItem(ref);
        if (folder != null) {
            pin = DeckPins.takeFromFolder(stored, folder, app.stableId());
            if (pin == null) return false;
        }
        LauncherFolderMutator.AppendResult result = DeckPins.merge(stored, target,
            pin, UUID.randomUUID().toString(),
            context.getString(R.string.home_folder_default_name));
        if (result == LauncherFolderMutator.AppendResult.CAPACITY) {
            AppNotice.show(context, R.string.folder_capacity_reached, false);
        } else if (result == LauncherFolderMutator.AppendResult.DUPLICATE) {
            AppNotice.show(context, R.string.folder_already_contains_app, false);
        }
        if (result != LauncherFolderMutator.AppendResult.APPLIED) return false;
        store.savePinnedItems(stored);
        mRefresh.run();
        return true;
    }

    /** Moves the pin at deck index {@code from} to {@code to}. */
    private boolean move(int from, int to) {
        List<String> shown = shownIds();
        if (shown == null) return false;
        LauncherConfigRepository store = store();
        List<PinnedItem> stored = store.loadPinnedItems();
        if (!DeckPins.move(stored, shown, from, to)) return false;
        store.savePinnedItems(stored);
        mRefresh.run();
        return true;
    }

    /**
     * Takes the pin keyed {@code key} (an app or a folder) off the deck, offering it back for
     * Home's Undo hold when {@code undo}.
     */
    private void unpin(@NonNull String key, boolean undo) {
        LauncherConfigRepository store = store();
        List<PinnedItem> stored = store.loadPinnedItems();
        int at = DeckPins.indexOf(stored, key);
        if (at < 0) return;
        PinnedItem pin = stored.remove(at);
        store.savePinnedItems(stored);
        mRefresh.run();
        if (!undo) return;
        Context context = mView.getContext();
        PinnedItem item = pin;
        AppNotice.undoable(context, context.getString(R.string.dock_item_removed),
            context.getString(R.string.home_item_removed_undo_hint), () -> {
                LauncherConfigRepository again = store();
                List<PinnedItem> now = again.loadPinnedItems();
                if (!DeckPins.restore(now, item, at)) return;
                again.savePinnedItems(now);
                mRefresh.run();
            }, HomeItemUndo.HOLD_MS, R.drawable.ic_rl_delete);
    }
}
