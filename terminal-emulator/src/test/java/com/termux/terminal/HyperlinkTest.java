package com.termux.terminal;

/**
 * OSC 8 semantic hyperlinks.
 *
 * @see <a href="https://gist.github.com/egmontkob/eb114294efbcd5adb1944c9f3cb5feda">the specification</a>
 */
public class HyperlinkTest extends TerminalTestCase {

    private static final String URI = "https://example.com/a";

    private String open(String params, String uri) {
        return "\033]8;" + params + ";" + uri + "\033\\";
    }

    private String close() {
        return open("", "");
    }

    public void testLinkedCellsCarryTheUri() {
        withTerminalSized(6, 2).enterString(open("", URI) + "AB" + close() + "C");
        assertEquals(URI, mTerminal.getHyperlinkUriAt(0, 0));
        assertEquals(URI, mTerminal.getHyperlinkUriAt(0, 1));
        assertNull(mTerminal.getHyperlinkUriAt(0, 2));
        assertEquals("AB", mTerminal.getScreen().getSelectedText(0, 0, 1, 0));
    }

    public void testBellTerminatorIsAccepted() {
        withTerminalSized(4, 2).enterString("\033]8;;" + URI + "\007A");
        assertEquals(URI, mTerminal.getHyperlinkUriAt(0, 0));
    }

    public void testTheLinkStaysOpenUntilClosed() {
        withTerminalSized(4, 3).enterString(open("", URI) + "A\r\nB");
        assertEquals(URI, mTerminal.getHyperlinkUriAt(0, 0));
        assertEquals(URI, mTerminal.getHyperlinkUriAt(1, 0));
    }

    /** Two runs sharing an id are one pool entry, which is what makes long links cheap. */
    public void testSameIdAndUriIsInternedOnce() {
        withTerminalSized(6, 2).enterString(open("id=x", URI) + "A" + close() + "B" + open("id=x", URI) + "C");
        assertEquals(1, mTerminal.getHyperlinks().size());
        assertEquals(mTerminal.getScreen().getHyperlinkIdAt(0, 0), mTerminal.getScreen().getHyperlinkIdAt(0, 2));
    }

    public void testDifferentUrisAreDistinctLinks() {
        withTerminalSized(6, 2).enterString(open("", URI) + "A" + open("", "https://example.com/b") + "B");
        assertEquals(2, mTerminal.getHyperlinks().size());
        assertEquals(URI, mTerminal.getHyperlinkUriAt(0, 0));
        assertEquals("https://example.com/b", mTerminal.getHyperlinkUriAt(0, 1));
    }

    public void testUnknownParametersAreIgnored() {
        withTerminalSized(4, 2).enterString(open("id=x:bogus=1", URI) + "A");
        assertEquals(URI, mTerminal.getHyperlinkUriAt(0, 0));
    }

    /** A URI is required to be percent encoded, so a control character in one means it is not one. */
    public void testControlCharacterInUriIsRejected() {
        withTerminalSized(4, 2).enterString("\033]8;;https://example.com/\001x\033\\A");
        assertNull(mTerminal.getHyperlinkUriAt(0, 0));
        assertEquals(0, mTerminal.getHyperlinks().size());
    }

    public void testMalformedPayloadWithoutSeparatorClosesTheLink() {
        withTerminalSized(4, 2).enterString(open("", URI) + "A\033]8;nonsense\033\\B");
        assertEquals(URI, mTerminal.getHyperlinkUriAt(0, 0));
        assertNull(mTerminal.getHyperlinkUriAt(0, 1));
    }

    public void testOverlongUriIsRejected() {
        StringBuilder longUri = new StringBuilder("https://example.com/");
        while (longUri.length() <= TerminalHyperlinks.MAX_URI_LENGTH) longUri.append('a');
        withTerminalSized(4, 2).enterString(open("", longUri.toString()) + "A");
        assertNull(mTerminal.getHyperlinkUriAt(0, 0));
    }

    public void testLinkSurvivesReflow() {
        withTerminalSized(4, 4).enterString(open("", URI) + "ABCDEF" + close());
        resize(3, 4);
        assertEquals(URI, mTerminal.getHyperlinkUriAt(0, 0));
        assertEquals(URI, mTerminal.getHyperlinkUriAt(1, 0));
    }

    public void testLinkSurvivesScrollIntoHistory() {
        withTerminalSized(3, 2).enterString(open("", URI) + "A" + close() + "\r\nB\r\nC");
        assertEquals(URI, mTerminal.getHyperlinkUriAt(-1, 0));
    }

    public void testEraseDropsTheLink() {
        withTerminalSized(4, 2).enterString(open("", URI) + "AB" + close() + "\033[H\033[2J");
        assertNull(mTerminal.getHyperlinkUriAt(0, 0));
    }

    public void testOverwritingALinkedCellDropsItsLink() {
        withTerminalSized(4, 2).enterString(open("", URI) + "AB" + close() + "\033[HX");
        assertNull(mTerminal.getHyperlinkUriAt(0, 0));
        assertEquals(URI, mTerminal.getHyperlinkUriAt(0, 1));
    }

    public void testResetClearsThePool() {
        withTerminalSized(4, 2).enterString(open("", URI) + "A");
        assertEquals(1, mTerminal.getHyperlinks().size());
        mTerminal.reset();
        assertEquals(0, mTerminal.getHyperlinks().size());
    }

    public void testOutOfRangeQueriesReturnNull() {
        withTerminalSized(4, 2).enterString(open("", URI) + "A");
        assertNull(mTerminal.getHyperlinkUriAt(0, -1));
        assertNull(mTerminal.getHyperlinkUriAt(0, 4));
        assertNull(mTerminal.getHyperlinkUriAt(2, 0));
        assertNull(mTerminal.getHyperlinkUriAt(-5, 0));
    }

    /** A full pool degrades to plain text rather than growing without bound. */
    public void testPoolIsBounded() {
        TerminalHyperlinks pool = new TerminalHyperlinks();
        for (int i = 0; i < TerminalHyperlinks.MAX_LINKS; i++) {
            assertTrue("link " + i, pool.intern("", "https://example.com/" + i) != TerminalHyperlinks.NO_LINK);
        }
        assertEquals(TerminalHyperlinks.NO_LINK, pool.intern("", "https://example.com/overflow"));
        // An already interned link still resolves after the pool is full.
        assertEquals("https://example.com/0", pool.getUri(pool.intern("", "https://example.com/0")));
    }

    public void testEmptyUriIsNotInterned() {
        TerminalHyperlinks pool = new TerminalHyperlinks();
        assertEquals(TerminalHyperlinks.NO_LINK, pool.intern("", ""));
        assertEquals(TerminalHyperlinks.NO_LINK, pool.intern("id=x", null));
        assertNull(pool.getUri(TerminalHyperlinks.NO_LINK));
        assertNull(pool.getUri(7));
    }

    public void testSaturationSweepReusesOnlyUnreferencedIds() {
        TerminalHyperlinks pool = new TerminalHyperlinks();
        int kept = pool.intern("id=kept", URI);
        int released = pool.intern("id=dead", "https://example.com/dead");
        boolean[] used = new boolean[TerminalHyperlinks.MAX_LINKS + 1];
        used[kept] = true;

        assertEquals(1, pool.reclaimUnused(used));
        assertEquals(URI, pool.getUri(kept));
        assertNull(pool.getUri(released));
        assertEquals(released, pool.intern("id=reused", "https://example.com/reused"));
    }

    public void testFullPoolSweepsBothLiveScreenBuffersBeforeReusingIds() {
        withTerminalSized(4, 2).enterString(open("id=main", URI) + "A" + close());
        int mainLinkId = mTerminal.getScreen().getHyperlinkIdAt(0, 0);
        // Preserve a main-screen reference while the alternate screen is active.
        enterString("\033[?1049h");
        TerminalHyperlinks pool = mTerminal.getHyperlinks();
        for (int i = pool.size(); i < TerminalHyperlinks.MAX_LINKS; i++)
            assertTrue(pool.intern("", "https://example.com/fill/" + i) != TerminalHyperlinks.NO_LINK);

        enterString(open("id=alternate", "https://example.com/alternate") + "B" + close());
        int alternateColumn = mTerminal.getCursorCol() - 1;
        assertEquals("https://example.com/alternate",
            mTerminal.getHyperlinkUriAt(mTerminal.getCursorRow(), alternateColumn));
        assertEquals(2, pool.size());
        enterString("\033[?1049l");
        assertEquals(mainLinkId, mTerminal.getScreen().getHyperlinkIdAt(0, 0));
        assertEquals(URI, mTerminal.getHyperlinkUriAt(0, 0));
    }

    /**
     * With more links in the history than the pool holds, the newest rows' links work and the
     * oldest give way. A cell never resolves to another row's target.
     */
    public void testNewLinksWorkWhenTheHistoryAloneFillsThePool() {
        withTerminalSized(12, 4);
        int links = 0;
        for (int row = 0; row < 1900; row++) {
            for (int i = 0; i < 3; i++, links++)
                enterString(open("", "https://example.com/" + links) + "L" + close());
            assertEquals("row " + row, "https://example.com/" + (links - 1),
                mTerminal.getHyperlinkUriAt(mTerminal.getCursorRow(), 2));
            enterString("\r\n");
        }
        TerminalBuffer screen = mTerminal.getScreen();
        assertNull(mTerminal.getHyperlinkUriAt(-screen.getActiveTranscriptRows(), 0));
        // The cursor is on the empty row below the last links.
        for (int row = mTerminal.getCursorRow() - 1, last = links - 1; row >= -screen.getActiveTranscriptRows(); row--, last -= 3) {
            String uri = mTerminal.getHyperlinkUriAt(row, 2);
            if (uri != null) assertEquals("https://example.com/" + last, uri);
        }
    }

    /** Both cells of a wide character open its link. */
    public void testTheSecondCellOfAWideCharacterIsPartOfItsLink() {
        withTerminalSized(8, 2).enterString(open("", URI) + "\u65e5" + close());
        assertEquals(URI, mTerminal.getHyperlinkUriAt(0, 0));
        assertEquals(URI, mTerminal.getHyperlinkUriAt(0, 1));
    }
}
