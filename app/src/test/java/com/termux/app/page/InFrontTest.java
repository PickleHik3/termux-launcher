package com.termux.app.page;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Random;

/** What is in front, from the wall's page and the Workspace over it. */
public class InFrontTest {

    private PageKind mWall = PageKind.HOME;
    private boolean mWorkspace;
    private final InFront mFront = new InFront(() -> mWall, () -> mWorkspace);

    /**
     * Any walk between the pages and the Workspaces: what is in front follows the last step alone, never the way
     * there, and exactly one thing is in front. Once at rest a Workspace has Home behind it, also when it was opened
     * from the Assistant.
     */
    @Test public void whatIsInFrontNeverDependsOnTheWayThere() {
        Random random = new Random(564);
        PageKind page = mWall;
        for (int step = 0; step < 5000; step++) {
            boolean toWorkspace = random.nextBoolean();
            if (!toWorkspace) page = random.nextBoolean() ? PageKind.HOME : PageKind.ASSISTANT;
            mWall = page;
            mWorkspace = toWorkspace;

            assertEquals(toWorkspace, mFront.workspace());
            assertEquals(!toWorkspace && page == PageKind.HOME, mFront.homePage());
            assertEquals(!toWorkspace && page == PageKind.ASSISTANT, mFront.assistant());
            assertEquals(page, mFront.behind());
            assertEquals(toWorkspace && page == PageKind.ASSISTANT, mFront.homeIsToWait());
            if (mFront.homeIsToWait()) mWall = page = PageKind.HOME;
            assertEquals(false, mFront.homeIsToWait());
            assertEquals(1, (mFront.workspace() ? 1 : 0) + (mFront.homePage() ? 1 : 0) + (mFront.assistant() ? 1 : 0));
        }
    }

    /** Terminal only: the wall's page is the terminal, so neither Home nor the Assistant is in front. */
    @Test public void theTerminalAloneIsNoPageOfHomesRow() {
        mWall = PageKind.TERMINAL;
        assertEquals(false, mFront.homePage());
        assertEquals(false, mFront.assistant());
        mWorkspace = true;
        assertEquals(false, mFront.homeIsToWait());
    }
}
