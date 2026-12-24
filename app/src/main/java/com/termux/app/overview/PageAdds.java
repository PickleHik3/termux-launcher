package com.termux.app.overview;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.journal.EditJournal;
import com.termux.app.things.AddItem;
import com.termux.app.things.AddTarget;
import com.termux.app.things.Thing;
import com.termux.app.things.ThingIds;
import com.termux.app.things.ThingProvider;

import java.util.List;

/**
 * The Home pages and Workspaces added in edit mode: the Add sheet's Pages put one after the others
 * ({@link #addTarget}), and each is a step in the edit journal's pages domain ({@link PagesJournal}),
 * which joins edit mode's history as edit mode opens ({@link #provider}).
 */
public final class PageAdds {

    /** The launcher's side: the pages and what changes them. */
    public interface Host extends PagesJournal.Ops {
        /** Whether the wall shows Home pages (else none can be added). */
        boolean homePagesShown();
    }

    @NonNull private final Host mHost;
    @NonNull private final PagesJournal mJournal;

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

    @NonNull private final AddTarget mAddTarget = new AddTarget() {
        @Override public boolean canPlace(@NonNull AddItem item, @Nullable String replacing) {
            if (replacing != null || !AddItem.KIND_PAGE.equals(item.kind)) return false;
            if (ThingIds.HOME.equals(item.key)) return mHost.homePagesShown();
            return ThingIds.WORKSPACE.equals(item.key);
        }

        @Nullable @Override public String place(@NonNull AddItem item, @Nullable String replacing) {
            if (!canPlace(item, replacing)) return null;
            if (ThingIds.HOME.equals(item.key)) return addHomePage() ? ThingIds.HOME : null;
            return addWorkspace() ? ThingIds.WORKSPACE : null;
        }
    };

    public PageAdds(@NonNull Host host) {
        mHost = host;
        mJournal = new PagesJournal(host);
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

    /** The Add sheet's Pages. Registered with the sheet once. */
    @NonNull
    public AddTarget addTarget() {
        return mAddTarget;
    }

    private boolean addHomePage() {
        int at = mHost.addHomePage(mHost.homePageCount());
        if (at >= 0) mJournal.addedHomePage(at);
        return at >= 0;
    }

    private boolean addWorkspace() {
        long mark = mJournal.paneMark();
        int number = mHost.addWorkspace();
        if (number > 0) mJournal.addedWorkspace(number, mark);
        return number > 0;
    }
}
