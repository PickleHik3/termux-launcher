package com.termux.app.overview;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.journal.EditJournal;
import com.termux.app.things.AddItem;
import com.termux.app.things.ThingIds;

import org.junit.Test;

import java.util.Arrays;

/** The Add sheet's Pages: each one added is a step edit mode's Undo takes back. */
public class PageAddsTest {

    /** The pages of {@link PagesJournalTest} behind the adder's host. */
    private static final class Host extends PagesJournalTest.Pages implements PageAdds.Host {
        boolean homePagesShown = true;

        @Override public boolean homePagesShown() { return homePagesShown; }
    }

    private static final AddItem HOME = new AddItem(AddItem.KIND_PAGE, ThingIds.HOME, "Home page", null);
    private static final AddItem WORKSPACE = new AddItem(AddItem.KIND_PAGE, ThingIds.WORKSPACE, "Workspace", null);

    private final Host mHost = new Host();
    private final EditJournal mJournal = new EditJournal();
    private final PageAdds mPages = new PageAdds(mHost);

    @Test public void aPagePickedFromAddIsOneUndoStep() {
        mPages.provider().attach(mJournal);

        assertEquals(ThingIds.HOME, mPages.addTarget().place(HOME, null));
        assertEquals(ThingIds.WORKSPACE, mPages.addTarget().place(WORKSPACE, null));
        assertEquals(4, mHost.home.size());
        assertEquals(3, mHost.workspaces.size());
        assertEquals(2, mJournal.size());

        assertTrue(mJournal.undo());
        assertEquals(Arrays.asList("x", "y"), mHost.workspaces);
        assertTrue(mJournal.undo());
        assertEquals(Arrays.asList("a", "b", "c"), mHost.home);
    }

    @Test public void noHomePageIsOfferedWhereNoneShow() {
        mHost.homePagesShown = false;
        assertFalse(mPages.addTarget().canPlace(HOME, null));
        assertNull(mPages.addTarget().place(HOME, null));
        assertNotNull(mPages.addTarget().place(WORKSPACE, null));
    }
}
