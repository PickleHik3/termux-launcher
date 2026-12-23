package com.termux.app.overview;

import android.app.Activity;
import android.view.Menu;
import android.view.View;
import android.view.ViewGroup;
import android.widget.PopupMenu;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.journal.EditJournal;
import com.termux.app.surfaces.EditSurfaceLook;
import com.termux.app.things.AddItem;
import com.termux.app.things.AddTarget;
import com.termux.app.things.Thing;
import com.termux.app.things.ThingIds;
import com.termux.app.things.ThingProvider;
import com.termux.app.tiling.Place;
import com.termux.app.tiling.StackAxis;
import com.termux.app.tiling.TilingStack;
import com.termux.app.tiling.TilingWorkspace;
import com.termux.app.wall.PageCardMenuPolicy;
import com.termux.app.wall.PageOverviewPolicy;

import java.util.List;

/**
 * The pinch pages view's owner (spec one-edit-mode, "Pinch in: pages"): opens {@link PagesView}
 * over edit mode, reads the stack through its {@link Host} each time something moved, and carries
 * out a tap, a drop, a + and a hold's menu. Every move, add and Home page removal that can come
 * back is a step in the edit journal's pages domain ({@link PagesJournal}), which joins edit mode's
 * history as edit mode opens ({@link #provider()}), not when the view does. A removal of a page that
 * holds something asks first, naming the page by identity, so the answer never reaches another.
 */
public final class PagesSheet {

    /** Where the view stands: a layer of edit mode's overlay. */
    public interface Layer {
        /** Puts {@code view} in the layer; false when edit mode has none. */
        boolean add(@NonNull View view);
        void remove(@NonNull View view);
    }

    /** The launcher's side: the stack, the pages and what changes them. */
    public interface Host extends PagesJournal.Ops {
        @NonNull TilingStack stack();
        /** Home page {@code page}'s own name; null for none. */
        @Nullable String pageName(int page);
        /** Whether Home's layout lock refuses page edits now (saying so on screen). */
        boolean refusesHomePageEdit();
        /** Whether the wall shows Home pages (else no + for them). */
        boolean homePagesShown();
        @NonNull StackAxis axis();
        boolean goTo(@NonNull Place place);
        /** Whether {@code place}'s card offers "Set as home": a Home page or Workspace 1 that is not home now. */
        boolean offersHome(@NonNull Place place);
        /** Makes {@code place} home: a Home page (set as home) or Workspace 1. */
        void setHome(@NonNull Place place);
        void renameHomePage(int page, @NonNull Runnable done);
        /** Renames the Workspace {@code uid} names (its {@code TilingWorkspace#uid}); nothing when it is gone. */
        void renameWorkspace(long uid, @NonNull Runnable done);
        /** How many items and floats Home page {@code page} holds. */
        int homePageContents(int page);
        /** Removes Home page {@code page} whatever it holds; false when it stayed. */
        boolean removeHomePage(int page);
        /** Closes every pane of Workspace {@code number}. */
        void closeWorkspace(int number);
        /** Adds a Workspace as the + made one; its number, or 0 when none was added. */
        int addWorkspace();
        @NonNull EditSurfaceLook.Dresser dresser();
    }

    @NonNull private final Activity mActivity;
    @NonNull private final Host mHost;
    @NonNull private final Layer mLayer;
    @NonNull private final PagesJournal mJournal;
    @Nullable private PagesView mView;
    /** Adds and takes away the Display place; null offers no Display on the +. */
    @Nullable private com.termux.app.tiling.DisplayPlaceEdit mDisplay;
    @NonNull private final ThingProvider mProvider = new ThingProvider() {
        @Nullable @Override public Thing hitTest(float x, float y) {
            return null;
        }

        @Override public void things(@NonNull List<Thing> out) {
        }

        @Override public void attach(@Nullable EditJournal journal) {
            mJournal.attach(journal);
        }

        @Override public void park() {
            mJournal.park();
        }
    };

    public PagesSheet(@NonNull Activity activity, @NonNull Host host, @NonNull Layer layer) {
        mActivity = activity;
        mHost = host;
        mLayer = layer;
        mJournal = new PagesJournal(host);
    }

    /** Who adds and takes away the Display place (the tiling desktop); null offers none. */
    public void setDisplayPlaceEdit(@Nullable com.termux.app.tiling.DisplayPlaceEdit display) {
        mDisplay = display;
        mJournal.setDisplayPlaceEdit(display);
    }

    /**
     * Edit mode's side of the pages: it has no things, but joins the pages' steps to edit mode's
     * history as edit mode opens and parks them over a rebuild. Registered once with edit mode.
     */
    @NonNull
    public ThingProvider provider() {
        return mProvider;
    }

    /** What the visit did to the pages, for whoever puts things back on them. */
    @NonNull
    public PagesJournal journal() {
        return mJournal;
    }

    public boolean isOpen() {
        return mView != null;
    }

    /** Shows the pages; nothing when they are up already or edit mode has no layer. */
    public void open() {
        if (mView != null) return;
        PagesView view = new PagesView(mActivity, mHost.dresser(), mListener);
        if (!mLayer.add(view)) {
            view.release();
            return;
        }
        mView = view;
        rebuild();
    }

    /** Takes the view away; the history stays with edit mode's. */
    public void close() {
        PagesView view = mView;
        if (view == null) return;
        mView = null;
        view.release();
        mLayer.remove(view);
    }

    /** Back closes the pages before edit mode itself; true when it did. */
    public boolean back() {
        if (mView == null) return false;
        close();
        return true;
    }

    /** Edit mode's Undo or Revert moved the pages: the cards are read again. */
    public void refresh() {
        rebuild();
    }

    private void rebuild() {
        mJournal.learn();
        PagesView view = mView;
        if (view == null) return;
        StackOverviewModel stack = StackOverviewModel.of(mHost.stack(), StackOverviewModel.NO_TITLES,
            mHost::pageName);
        view.apply(PagesModel.of(stack), mHost.homePagesShown(), mHost.axis());
    }

    @NonNull final PagesView.Listener mListener = new PagesView.Listener() {
        @Override public void onGo(@NonNull PagesModel.Item item) {
            close();
            mHost.goTo(item.place());
        }

        @Override public void onHold(@NonNull PagesModel.Item item, @NonNull View card) {
            showMenu(item, card);
        }

        @Override public void onMove(@NonNull PagesModel.Item item, int to) {
            if (item.home && mHost.refusesHomePageEdit()) {
                rebuild();
                return;
            }
            boolean moved = item.home ? mHost.moveHomePage(item.index, to)
                : mHost.moveWorkspace(item.index, to);
            if (moved) {
                if (item.home) mJournal.movedHomePage(item.index, to);
                else mJournal.movedWorkspace(item.index, to);
            }
            rebuild();
        }

        @Override public void onAdd(boolean home, @NonNull View plus) {
            if (home || mDisplay == null || mHost.stack().displayPlaceNumber() != 0) {
                addPage(home);
                return;
            }
            showAddMenu(plus);
        }

        @Override public void onDismiss() {
            close();
        }
    };

    /** Adds a Home page or a Workspace as one step of the pages' history; false when none was added. */
    private boolean addPage(boolean home) {
        boolean added;
        if (home) {
            int at = mHost.addHomePage(mHost.stack().homePageCount());
            added = at >= 0;
            if (added) mJournal.addedHomePage(at);
        } else {
            long mark = mJournal.paneMark();
            int number = mHost.addWorkspace();
            added = number > 0;
            if (added) mJournal.addedWorkspace(number, mark);
        }
        rebuild();
        return added;
    }

    /** The Workspaces' + while there is no Display place: a Workspace, or the Display where the + stood. */
    private void showAddMenu(@NonNull View plus) {
        PopupMenu popup = new PopupMenu(mActivity, plus);
        popup.getMenu().add(Menu.NONE, 0, 0, R.string.pages_view_kind_workspace);
        popup.getMenu().add(Menu.NONE, 1, 1, R.string.display_place_name);
        popup.setOnMenuItemClickListener(clicked -> {
            if (clicked.getItemId() == 0) addPage(false);
            else addDisplayPlace();
            return true;
        });
        popup.show();
    }

    /** Adds the Display place after the last Workspace, as one step of the pages' history. */
    private void addDisplayPlace() {
        com.termux.app.tiling.DisplayPlaceEdit display = mDisplay;
        if (display == null) return;
        int number = display.addDisplayPlace(mHost.stack().workspaceCount());
        if (number > 0) mJournal.addedDisplayPlace(number);
        rebuild();
    }

    /**
     * The Add sheet's pages: a Home page or a Workspace through the same path and journal step as the
     * view's +, whether or not the view is up. Registered with the sheet once.
     */
    @NonNull
    public AddTarget addTarget() {
        return mAddTarget;
    }

    @NonNull private final AddTarget mAddTarget = new AddTarget() {
        @Override public boolean canPlace(@NonNull AddItem item, @Nullable String replacing) {
            if (replacing != null || !AddItem.KIND_PAGE.equals(item.kind)) return false;
            if (ThingIds.HOME.equals(item.key)) return mHost.homePagesShown();
            return ThingIds.WORKSPACE.equals(item.key);
        }

        @Nullable @Override public String place(@NonNull AddItem item, @Nullable String replacing) {
            if (!canPlace(item, replacing)) return null;
            boolean home = ThingIds.HOME.equals(item.key);
            return addPage(home) ? (home ? ThingIds.HOME : ThingIds.WORKSPACE) : null;
        }
    };

    /** A held card's menu: its kind and name on top, then what it can do. */
    private void showMenu(@NonNull PagesModel.Item item, @NonNull View card) {
        if (item.display) {
            showDisplayMenu(card);
            return;
        }
        PopupMenu popup = new PopupMenu(mActivity, card);
        Menu menu = popup.getMenu();
        String label = item.home ? PagesView.homeLabel(mActivity, item) : PagesView.workspaceLabel(mActivity, item);
        menu.add(Menu.NONE, -1, 0, mActivity.getString(item.home ? R.string.pages_view_kind_home_page
            : R.string.pages_view_kind_workspace) + " · " + label).setEnabled(false);
        Place place = item.home ? Place.home(item.index) : Place.workspace(item.index);
        List<PageCardMenuPolicy.Action> actions;
        if (item.home) {
            actions = PageCardMenuPolicy.actions(PageOverviewPolicy.Kind.HOME_PAGE, !mHost.offersHome(place),
                mHost.stack().homePageCount(), false);
        } else {
            // Workspace 1 can be home too.
            actions = new java.util.ArrayList<>(3);
            if (mHost.offersHome(place)) actions.add(PageCardMenuPolicy.Action.SET_HOME);
            actions.add(PageCardMenuPolicy.Action.RENAME);
            actions.add(PageCardMenuPolicy.Action.REMOVE);
        }
        for (int i = 0; i < actions.size(); i++) {
            menu.add(Menu.NONE, i, i + 1, StackOverviewView.pageActionLabel(actions.get(i)));
        }
        // The menu names the page as it is now; what it chooses reaches that page wherever it stands then.
        Named named = named(item, label);
        popup.setOnMenuItemClickListener(clicked -> {
            int id = clicked.getItemId();
            if (id < 0 || id >= actions.size()) return false;
            carryOut(named, actions.get(id));
            return true;
        });
        popup.show();
    }

    /**
     * The Display place's menu: its name, then Remove. Nothing closes as it goes, so nothing is
     * asked; whatever stands there then is the one Display place.
     */
    private void showDisplayMenu(@NonNull View card) {
        PopupMenu popup = new PopupMenu(mActivity, card);
        Menu menu = popup.getMenu();
        menu.add(Menu.NONE, -1, 0, R.string.display_place_name).setEnabled(false);
        menu.add(Menu.NONE, 0, 1, StackOverviewView.pageActionLabel(PageCardMenuPolicy.Action.REMOVE));
        popup.setOnMenuItemClickListener(clicked -> {
            if (clicked.getItemId() != 0) return false;
            com.termux.app.tiling.DisplayPlaceEdit display = mDisplay;
            if (display != null) display.removeDisplayPlace();
            rebuild();
            return true;
        });
        popup.show();
    }

    /** A page's identity as a menu named it: its wall id or Workspace uid, never its position. */
    final class Named {
        final boolean home;
        final int homeId;
        /** A Workspace's uid; 0 for a Home page. */
        final long uid;
        /** A Workspace's removal key ({@code Host#workspaceKey}); 0 for a Home page or an empty one. */
        final long key;
        @NonNull final String label;

        Named(boolean home, int homeId, long uid, long key, @NonNull String label) {
            this.home = home;
            this.homeId = homeId;
            this.uid = uid;
            this.key = key;
            this.label = label;
        }
    }

    @NonNull
    Named named(@NonNull PagesModel.Item item, @NonNull String label) {
        if (item.home) return new Named(true, mHost.homePageId(item.index), 0, 0, label);
        TilingWorkspace workspace = mHost.stack().workspace(item.index);
        return new Named(false, -1, workspace == null ? 0 : workspace.uid(), mHost.workspaceKey(item.index), label);
    }

    void carryOut(@NonNull Named page, @NonNull PageCardMenuPolicy.Action action) {
        switch (action) {
            case SET_HOME: {
                Place place = homeChoiceOf(page);
                if (place == null) break;
                mHost.setHome(place);
                rebuild();
                break;
            }
            case RENAME: {
                if (page.home) {
                    int index = mHost.homePageIndex(page.homeId);
                    if (index >= 0) mHost.renameHomePage(index, this::rebuild);
                } else if (page.uid != 0) {
                    mHost.renameWorkspace(page.uid, this::rebuild);
                }
                break;
            }
            case REMOVE:
                remove(page);
                break;
            default:
                break;
        }
    }

    /**
     * Where "Set as home" chosen on {@code page}'s menu lands now: that Home page wherever it
     * stands, or Workspace 1 when the Workspace the menu named is still number 1; null when gone.
     */
    @Nullable
    private Place homeChoiceOf(@NonNull Named page) {
        if (page.home) {
            int index = mHost.homePageIndex(page.homeId);
            return index < 0 ? null : Place.home(index);
        }
        int number = mHost.stack().workspaceOneNumber();
        TilingWorkspace one = mHost.stack().workspace(number);
        return one != null && page.uid != 0 && one.uid() == page.uid ? Place.workspace(number) : null;
    }

    /**
     * An empty Home page goes at once, as a step; anything that holds something asks first. The
     * question says whether Undo can bring it back: a Home page without an app's widget can, a
     * Workspace (its shells end) and a page with a widget (its id goes back to Android) cannot.
     */
    private void remove(@NonNull Named page) {
        Removal removal = removalOf(page);
        if (removal == null) return;
        int index = page.home ? mHost.homePageIndex(page.homeId) : -1;
        if (page.home && index >= 0 && mHost.homePageContents(index) <= 0) {
            removal.confirm();
            return;
        }
        ask(removal);
    }

    /** Asks whether {@code removal} may go on; the answer reaches the page the question named. */
    private void ask(@NonNull Removal removal) {
        if (mActivity.isFinishing()) return;
        int message = !removal.home() ? R.string.pages_view_close_workspace_message
            : removal.kept != null ? R.string.pages_view_remove_page_undoable
            : R.string.pages_view_remove_page_final;
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(mActivity)
            .setTitle(mActivity.getString(removal.home() ? R.string.overview_stack_remove_page
                : R.string.pages_view_close_workspace, removal.label))
            .setMessage(message)
            .setPositiveButton(R.string.page_overview_menu_remove, (d, which) -> {
                if (mView == null) return;
                // What it holds changed while the question stood: it is asked again with the new answer.
                if (!removal.confirm()) ask(removal.asNow());
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    /** The removal of {@code item}'s page, its identity taken now; null when the page is gone. */
    @Nullable
    Removal removalOf(@NonNull PagesModel.Item item) {
        return removalOf(item, "");
    }

    @Nullable
    private Removal removalOf(@NonNull PagesModel.Item item, @NonNull String label) {
        return removalOf(named(item, label));
    }

    /** The removal of the page {@code page} named, wherever it stands now; null when it is gone. */
    @Nullable
    Removal removalOf(@NonNull Named page) {
        if (page.home) {
            int index = mHost.homePageIndex(page.homeId);
            return page.homeId < 0 || index < 0 ? null
                : new Removal(page.homeId, 0, mHost.keepHomePage(index), page.label);
        }
        return page.key == 0 || mHost.workspaceNumber(page.key) == 0 ? null
            : new Removal(-1, page.key, null, page.label);
    }

    /**
     * One page's removal, confirmed later: it acts on the page it named wherever that stands now,
     * and on nothing when that page has gone meanwhile. A Home page's removal that was asked as one
     * Undo can bring back does not go on once it no longer is (a widget arrived meanwhile).
     */
    final class Removal {
        private final int mId;
        private final long mKey;
        @Nullable final Object kept;
        @NonNull final String label;

        Removal(int id, long key, @Nullable Object kept, @NonNull String label) {
            mId = id;
            mKey = key;
            this.kept = kept;
            this.label = label;
        }

        boolean home() {
            return mKey == 0;
        }

        /** The same page's removal with what it holds now, to be asked again. */
        @NonNull
        Removal asNow() {
            int index = mHost.homePageIndex(mId);
            return new Removal(mId, mKey, index < 0 ? null : mHost.keepHomePage(index), label);
        }

        /** Removes the page; false, with nothing removed, when the question must be asked again. */
        boolean confirm() {
            if (mKey != 0) {
                int number = mHost.workspaceNumber(mKey);
                if (number > 0) mHost.closeWorkspace(number);
            } else {
                int index = mHost.homePageIndex(mId);
                if (index < 0) return true;
                // What it holds now, kept as the confirm comes (the question may have stood a while).
                Object keptNow = mHost.keepHomePage(index);
                if (kept != null && keptNow == null) return false;
                boolean empty = mHost.homePageContents(index) <= 0;
                boolean removed = empty ? mHost.removeEmptyHomePage(index) : mHost.removeHomePage(index);
                if (removed) mJournal.removedHomePage(mId, index, keptNow);
            }
            rebuild();
            return true;
        }
    }
}
