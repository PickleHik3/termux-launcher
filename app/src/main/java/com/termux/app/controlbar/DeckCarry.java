package com.termux.app.controlbar;

import android.content.Context;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.launcher.data.LauncherAppDataProvider;
import com.termux.app.launcher.data.LauncherConfigRepository;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.launcher.model.PinnedAppItem;
import com.termux.app.launcher.model.PinnedItem;
import com.termux.app.launcher.widget.HomeAppDrop;
import com.termux.app.launcher.widget.HomeDropTargets;
import com.termux.app.launcher.widget.HomeItemUndo;
import com.termux.app.launcher.widget.IconCarry;
import com.termux.app.launcher.widget.LiftDropPolicy;
import com.termux.app.launcher.widget.LiftOverlay;
import com.termux.app.notice.AppNotice;
import com.termux.app.notice.TerminalDress;

import java.util.ArrayList;
import java.util.List;

/**
 * Terl's App deck as the dock: an app carried onto it from Home or the drawer is pinned where it
 * was let go, and a pinned app held and moved is lifted off it ({@link IconCarry}, as v1's dock row
 * lifts one). Back onto the deck it moves along the pins; onto Home it moves there and leaves the
 * deck; onto Remove, or let go where nothing takes it, it leaves the deck with an Undo; onto
 * Uninstall the system asks. Every change is written into the dock's one pin store
 * ({@link LauncherConfigRepository}) through {@link DeckPins}, and the bar reads it back at once.
 */
final class DeckCarry {

    @NonNull private final ControlBarView mView;
    @NonNull private DeckHost mHost = DeckHost.NONE;
    @NonNull private final Runnable mRefresh;
    @Nullable private IconCarry mCarry;
    @Nullable private HomeAppDrop mDrop;
    /** The lifted pin, as the deck showed it when it was lifted. */
    @Nullable private AppRef mLifted;
    private int mSource = -1;
    /** The carry ended by a cancel, not a release. */
    private boolean mCanceled;
    /** The release went back onto the deck, which kept the icon where it was. */
    private boolean mBackOnDeck;
    /** Home was following the icon when it was let go: a refusal there is Home's to explain. */
    private boolean mHomeHad;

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
        LauncherAppEntry entry = mView.pinnedEntry(index);
        if (entry == null) return false;
        mHost.dismissAppMenu();
        Context context = mView.getContext();
        HomeAppDrop drop = new HomeAppDrop(entry.appRef, entry.label == null ? "" : entry.label,
            picture, sizePx);
        List<HomeDropTargets.Target> targets = LiftDropPolicy.targetsFor(LiftDropPolicy.Item.DOCK_APP,
            LiftOverlay.canUninstall(context, entry.appRef));
        IconCarry carry = new IconCarry(mView, LiftDropPolicy.Item.DOCK_APP, drop, targets, mCarryHost);
        mCarry = carry;
        mDrop = drop;
        mLifted = entry.appRef;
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

    private void clear() {
        mCarry = null;
        mDrop = null;
        mLifted = null;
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
            int to = mView.releaseLifted(rawX, rawY);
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
            AppRef lifted = mLifted;
            if (lifted == null) return;
            if (target == HomeDropTargets.Target.UNINSTALL) mHost.requestUninstall(lifted);
            else unpin(lifted, true);
        }

        @Override public void onPlacedOnHome() {
            // Moved, not copied: it leaves the deck, and a move takes no Undo.
            AppRef lifted = mLifted;
            if (lifted != null) unpin(lifted, false);
        }

        @Override public void onReturned() {
            // Let go where nothing took it: off the deck, with an Undo. A cancel, a release back
            // on the deck and a page of Home with no room (Home says so) keep the pin.
            AppRef lifted = mLifted;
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

    // ---- the pin store ---------------------------------------------------------------------------

    /** The stable ids of the pins the deck shows, in order; null when one has no catalogue entry. */
    @Nullable
    private List<String> shownIds() {
        int count = mView.pinnedAppCount();
        List<String> ids = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            LauncherAppEntry entry = mView.pinnedEntry(i);
            if (entry == null) return null;
            ids.add(entry.appRef.stableId());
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

    /** Takes {@code app} off the deck, offering it back for Home's Undo hold when {@code undo}. */
    private void unpin(@NonNull AppRef app, boolean undo) {
        LauncherConfigRepository store = store();
        List<PinnedItem> stored = store.loadPinnedItems();
        String id = app.stableId();
        int at = DeckPins.indexOf(stored, id);
        if (at < 0) return;
        PinnedItem pin = stored.remove(at);
        store.savePinnedItems(stored);
        mRefresh.run();
        if (!undo || !(pin instanceof PinnedAppItem)) return;
        Context context = mView.getContext();
        PinnedAppItem item = (PinnedAppItem) pin;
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
