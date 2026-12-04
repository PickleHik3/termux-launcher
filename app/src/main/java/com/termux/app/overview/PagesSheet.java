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
import com.termux.app.tiling.Place;
import com.termux.app.tiling.StackAxis;
import com.termux.app.tiling.TilingStack;
import com.termux.app.wall.PageCardMenuPolicy;
import com.termux.app.wall.PageOverviewPolicy;

import java.util.List;

/**
 * The pinch pages view's owner (spec one-edit-mode, "Pinch in: pages"): opens {@link PagesView}
 * over edit mode, reads the stack through its {@link Host} each time something moved, and carries
 * out a tap, a drop, a + and a hold's menu. Every move, add and removal of an empty page is a step
 * in the edit journal's pages domain ({@link PagesJournal}); a removal that loses something asks
 * first and is not a step.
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
        /** Whether the wall shows Home pages (else no + for them). */
        boolean homePagesShown();
        @NonNull StackAxis axis();
        boolean goTo(@NonNull Place place);
        boolean isHomePage(int page);
        void setHomePage(int page);
        void renameHomePage(int page, @NonNull Runnable done);
        void renameWorkspace(int number, @NonNull Runnable done);
        /** How many items and floats Home page {@code page} holds. */
        int homePageContents(int page);
        /** Removes Home page {@code page} whatever it holds; false when it stayed. */
        boolean removeHomePage(int page);
        /** Closes every window of Workspace {@code number}. */
        void closeWorkspace(int number);
        /** Adds a Workspace as the + made one; its number, or 0 when none was added. */
        int addWorkspace();
        /** The edit visit's one history; null when edit mode is not open. */
        @Nullable EditJournal journal();
        @NonNull EditSurfaceLook.Dresser dresser();
    }

    @NonNull private final Activity mActivity;
    @NonNull private final Host mHost;
    @NonNull private final Layer mLayer;
    @NonNull private final PagesJournal mJournal;
    @Nullable private PagesView mView;

    public PagesSheet(@NonNull Activity activity, @NonNull Host host, @NonNull Layer layer) {
        mActivity = activity;
        mHost = host;
        mLayer = layer;
        mJournal = new PagesJournal(host);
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
        mJournal.attach(mHost.journal());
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
        PagesView view = mView;
        if (view == null) return;
        StackOverviewModel stack = StackOverviewModel.of(mHost.stack(), StackOverviewModel.NO_TITLES,
            mHost::pageName);
        view.apply(PagesModel.of(stack), mHost.homePagesShown(), mHost.axis());
    }

    @NonNull private final PagesView.Listener mListener = new PagesView.Listener() {
        @Override public void onGo(@NonNull PagesModel.Item item) {
            close();
            mHost.goTo(item.place());
        }

        @Override public void onHold(@NonNull PagesModel.Item item, @NonNull View card) {
            showMenu(item, card);
        }

        @Override public void onMove(@NonNull PagesModel.Item item, int to) {
            boolean moved = item.home ? mHost.moveHomePage(item.index, to)
                : mHost.moveWorkspace(item.index, to);
            if (moved) {
                if (item.home) mJournal.movedHomePage(item.index, to);
                else mJournal.movedWorkspace(item.index, to);
            }
            rebuild();
        }

        @Override public void onAdd(boolean home) {
            if (home) {
                int at = mHost.addHomePage(mHost.stack().homePageCount());
                if (at >= 0) mJournal.addedHomePage(at);
            } else {
                int number = mHost.addWorkspace();
                if (number > 0) mJournal.addedWorkspace(number);
            }
            rebuild();
        }

        @Override public void onDismiss() {
            close();
        }
    };

    /** A held card's menu: its kind and name on top, then what it can do. */
    private void showMenu(@NonNull PagesModel.Item item, @NonNull View card) {
        PopupMenu popup = new PopupMenu(mActivity, card);
        Menu menu = popup.getMenu();
        String label = item.home ? PagesView.homeLabel(mActivity, item) : PagesView.workspaceLabel(mActivity, item);
        menu.add(Menu.NONE, -1, 0, mActivity.getString(item.home ? R.string.pages_view_kind_home_page
            : R.string.pages_view_kind_workspace) + " · " + label).setEnabled(false);
        List<PageCardMenuPolicy.Action> actions = item.home
            ? PageCardMenuPolicy.actions(PageOverviewPolicy.Kind.HOME_PAGE, mHost.isHomePage(item.index),
                mHost.stack().homePageCount(), false)
            : java.util.Arrays.asList(PageCardMenuPolicy.Action.RENAME, PageCardMenuPolicy.Action.REMOVE);
        for (int i = 0; i < actions.size(); i++) {
            menu.add(Menu.NONE, i, i + 1, StackOverviewView.pageActionLabel(actions.get(i)));
        }
        popup.setOnMenuItemClickListener(clicked -> {
            int id = clicked.getItemId();
            if (id < 0 || id >= actions.size()) return false;
            carryOut(item, actions.get(id), label);
            return true;
        });
        popup.show();
    }

    private void carryOut(@NonNull PagesModel.Item item, @NonNull PageCardMenuPolicy.Action action,
                          @NonNull String label) {
        switch (action) {
            case SET_HOME:
                mHost.setHomePage(item.index);
                rebuild();
                break;
            case RENAME:
                if (item.home) mHost.renameHomePage(item.index, this::rebuild);
                else mHost.renameWorkspace(item.index, this::rebuild);
                break;
            case REMOVE:
                remove(item, label);
                break;
            default:
                break;
        }
    }

    /** An empty Home page goes at once, as a step; anything that holds something asks first. */
    private void remove(@NonNull PagesModel.Item item, @NonNull String label) {
        if (item.home && mHost.homePageContents(item.index) <= 0) {
            if (mHost.removeEmptyHomePage(item.index)) mJournal.removedEmptyHomePage(item.index);
            rebuild();
            return;
        }
        if (mActivity.isFinishing()) return;
        int count = item.home ? mHost.stack().homePageCount() : mHost.stack().workspaceCount();
        String name = item.home ? mHost.pageName(item.index) : null;
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(mActivity)
            .setTitle(mActivity.getString(item.home ? R.string.overview_stack_remove_page
                : R.string.pages_view_close_workspace, label))
            .setMessage(item.home ? R.string.overview_stack_remove_page_message
                : R.string.pages_view_close_workspace_message)
            .setPositiveButton(R.string.page_overview_menu_remove, (d, which) -> {
                // The confirm acts only on the page it named: the same count and name still stand.
                if (mView == null) return;
                if (item.home) {
                    if (count != mHost.stack().homePageCount()
                        || !java.util.Objects.equals(name, mHost.pageName(item.index))) return;
                    mHost.removeHomePage(item.index);
                } else {
                    if (count != mHost.stack().workspaceCount()) return;
                    mHost.closeWorkspace(item.index);
                }
                rebuild();
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }
}
