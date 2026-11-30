package com.termux.terminal;

import static org.junit.Assert.assertEquals;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.Test;

/**
 * {@link UrlDetector.Cache}: the underlines are asked for every frame, and while a command streams
 * output every frame's text differs. The cache keeps each group of joined lines' answer and only
 * matches the groups whose text changed — and the answer must be exactly the uncached one.
 */
public class UrlDetectorCacheTest {

    private static final int COLUMNS = 40;
    private static final int ROWS = 10;

    private final TerminalEmulator mTerminal = new TerminalEmulator(new TerminalTestCase.MockTerminalOutput(),
        false, COLUMNS, ROWS, TerminalTestCase.INITIAL_CELL_WIDTH_PIXELS,
        TerminalTestCase.INITIAL_CELL_HEIGHT_PIXELS, 200, null);

    private final UrlDetector.Cache mCache = new UrlDetector.Cache();

    private void enter(String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        mTerminal.append(bytes, bytes.length);
    }

    /** The visible screen through the cache, checked against a pass with no cache at all. */
    private List<UrlDetector.UrlSpan> visible() {
        TerminalBuffer screen = mTerminal.getScreen();
        List<UrlDetector.UrlSpan> cached = UrlDetector.find(screen, 0, ROWS - 1, mCache);
        List<UrlDetector.UrlSpan> fresh = UrlDetector.find(screen, 0, ROWS - 1);
        assertEquals(fresh.toString(), cached.toString());
        return cached;
    }

    private void streamLines(int from, int count) {
        for (int i = from; i < from + count; i++) enter("log " + i + " https://example.com/" + i + "\r\n");
    }

    @Test
    public void streamingANewLineAtTheBottomRescansOnlyThatLine() {
        streamLines(0, 20);
        visible();

        streamLines(20, 1);
        List<UrlDetector.UrlSpan> spans = visible();

        assertEquals(1, mCache.mScannedGroups);
        assertEquals(1, mCache.mScannedLines);
        assertEquals("https://example.com/20", spans.get(spans.size() - 1).url);
    }

    @Test
    public void anUnchangedScreenRescansNothing() {
        streamLines(0, 20);
        visible();
        visible();
        assertEquals(0, mCache.mScannedGroups);
        assertEquals(0, mCache.mScannedLines);
    }

    @Test
    public void aRowJoinedToTheOneAboveRescansItsWholeGroup() {
        streamLines(0, 20);
        // A program wrapping by hand: the first row runs to the edge, the second carries on.
        String url = "https://example.com/aaaaaaaaaaaaaaa/bbbbbbbbbbbbbbbbbbbbbbbb/end";
        enter(url.substring(0, COLUMNS) + "\r\n" + url.substring(COLUMNS) + "\r\n");
        visible();

        // Change only the continuation row: both rows are matched again, as one group.
        enter("\033[2A\033[2K" + url.substring(0, COLUMNS) + "\r\n\033[2K" + url.substring(COLUMNS, url.length() - 3) + "xyz\r\n");
        List<UrlDetector.UrlSpan> spans = visible();

        assertEquals(1, mCache.mScannedGroups);
        assertEquals(2, mCache.mScannedLines);
        assertEquals(url.substring(0, url.length() - 3) + "xyz", spans.get(spans.size() - 1).url);
    }

    @Test
    public void aHandWrappedPairIsOneGroupKeptOnScrollAndRescannedWhenItsTailChanges() {
        for (int i = 0; i < 20; i++) enter("log " + i + "\r\n");
        // A box with an inner margin: the address stops short of the edge and carries on beneath.
        String head = "https://example.com/aaaa/bbbb/cccc";
        enter("  " + head + "\r\n  dddd/end\r\n");
        List<UrlDetector.UrlSpan> spans = visible();
        assertEquals(head + "dddd/end", spans.get(spans.size() - 1).url);

        // Scroll by one row: every group, the joined pair included, keeps its answer.
        enter("\r\n");
        spans = visible();
        assertEquals(0, mCache.mScannedGroups);
        UrlDetector.UrlSpan span = spans.get(spans.size() - 1);
        assertEquals(head + "dddd/end", span.url);
        assertEquals(2, span.segmentCount());
        assertEquals(ROWS - 4, span.segmentRow(0));
        assertEquals(ROWS - 3, span.segmentRow(1));

        // Change only the tail row: both rows are matched again, as one group.
        enter("\033[2A\033[2K  dddd/xyz\r\n\r\n");
        spans = visible();
        assertEquals(1, mCache.mScannedGroups);
        assertEquals(2, mCache.mScannedLines);
        assertEquals(head + "dddd/xyz", spans.get(spans.size() - 1).url);
    }

    @Test
    public void emulatorWrappedPanesAndSidebarsMatchTheUncachedAnswerAsTheyScroll() {
        String wrapped = "see https://github.com/microsoft/terminal/blob/main/src/cascadia/TerminalApp/Tab.xaml now";
        for (int i = 0; i < 30; i++) {
            if (i % 7 == 0) enter(wrapped + "\r\n");
            else if (i % 3 == 0) enter(pad("https://a.example/" + i, 14) + "│" + "https://b.example/" + i + "\r\n");
            else enter(pad("", 14) + "│" + "plain text " + i + "\r\n");
            visible();
        }
    }

    private static String pad(String text, int width) {
        StringBuilder sb = new StringBuilder(text.length() > width ? text.substring(0, width) : text);
        while (sb.length() < width) sb.append(' ');
        return sb.toString();
    }

    // The rows the detector reads from the screen: a changed frame reads the rows that changed.

    @Test
    public void aWholeScreenScrollByOneReadsTheRowsThatChangedAndMatchesTheFullAnswer() {
        streamLines(0, 20);
        visible();

        streamLines(20, 1);
        List<UrlDetector.UrlSpan> spans = visible();

        // The line just written, and the blank row the cursor moved to.
        assertEquals(2, mCache.rowsRead());
        assertEquals(1, mCache.mScannedLines);
        assertEquals("https://example.com/20", spans.get(spans.size() - 1).url);
    }

    @Test
    public void aRegionScrollWithAFixedBottomRowReadsOnlyTheRowsItRewrote() {
        streamLines(0, 20);
        enter("\033[10;1Hfooter https://example.com/footer\033[1;8r\033[8;1H");
        visible();

        enter("\r\nregion https://example.com/r1");
        List<UrlDetector.UrlSpan> spans = visible();

        assertEquals(1, mCache.mScannedLines);
        assertEquals(true, mCache.rowsRead() <= 2);
        assertEquals("https://example.com/footer", spans.get(spans.size() - 1).url);
    }

    @Test
    public void aWrappedAddressScrollingUpByOneIsNotReadAgain() {
        streamLines(0, 12);
        enter("see https://example.com/aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa/end\r\n");
        List<UrlDetector.UrlSpan> before = visible();
        assertEquals(2, before.get(before.size() - 1).segmentCount());

        streamLines(12, 1);
        List<UrlDetector.UrlSpan> spans = visible();

        assertEquals(1, mCache.mScannedGroups);
        assertEquals(2, mCache.rowsRead());
        UrlDetector.UrlSpan wrapped = spans.get(spans.size() - 2);
        assertEquals("https://example.com/aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa/end", wrapped.url);
        assertEquals(2, wrapped.segmentCount());
    }

    @Test
    public void anAddressCompletedByTheIncomingRowIsFoundWhole() {
        streamLines(0, 12);
        String url = "https://example.com/bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb/tail";
        enter(url.substring(0, COLUMNS));
        List<UrlDetector.UrlSpan> before = visible();
        assertEquals(url.substring(0, COLUMNS), before.get(before.size() - 1).url);

        enter(url.substring(COLUMNS));
        List<UrlDetector.UrlSpan> spans = visible();

        assertEquals(url, spans.get(spans.size() - 1).url);
        assertEquals(1, mCache.mScannedGroups);
        // The row that now wraps, and the row it wraps into.
        assertEquals(2, mCache.rowsRead());
    }

    @Test
    public void anAddressScrollingOutOfTheTopLeavesTheAnswer() {
        enter("top https://example.com/gone\r\n");
        streamLines(0, 7);
        List<UrlDetector.UrlSpan> spans = visible();
        assertEquals("https://example.com/gone", spans.get(0).url);

        streamLines(7, 1);
        spans = visible();
        assertEquals(true, mCache.rowsRead() <= 2);
        assertEquals("https://example.com/gone", spans.get(0).url);
        streamLines(8, 1);
        spans = visible();

        assertEquals("https://example.com/0", spans.get(0).url);
        assertEquals(true, mCache.rowsRead() <= 2);
        assertEquals(1, mCache.mScannedLines);
    }

    @Test
    public void aScreenOfHandWrittenRowsMatchesTheFullAnswerAcrossManyScrolls() {
        java.util.Random random = new java.util.Random(7);
        String[] pieces = {"https://example.com/", "http://a.b/c", "word ", "| ", "\u2502", "x", "https://", "/path/to/file.txt ", "(", ")."};
        for (int step = 0; step < 300; step++) {
            StringBuilder sb = new StringBuilder();
            int n = 1 + random.nextInt(6);
            for (int k = 0; k < n; k++) sb.append(pieces[random.nextInt(pieces.length)]);
            enter(sb + (random.nextInt(4) == 0 ? "" : "\r\n"));
            visible();
        }
    }

    @Test
    public void rowsWithoutASchemeSeparatorNeverRunTheRegex() {
        for (int i = 0; i < 8; i++) enter(" " + i + "  plain text with www.example.com and http: only\r\n");
        List<UrlDetector.UrlSpan> spans = visible();

        assertEquals(0, spans.size());
        assertEquals(0, mCache.mRegexLines);
    }

    @Test
    public void aSeparatorWithoutAKnownSchemeYieldsNothing() {
        enter("see foo://example.com and ://x\r\n");
        assertEquals(0, visible().size());
        assertEquals(1, mCache.mRegexLines);
    }

    @Test
    public void aWrappedAddressStillJoins() {
        enter("go https://example.com/a/very/long/path/that/wraps/over\r\n");
        enter("nothing here\r\n");
        List<UrlDetector.UrlSpan> spans = visible();

        assertEquals(1, spans.size());
        assertEquals("https://example.com/a/very/long/path/that/wraps/over", spans.get(0).url);
        assertEquals(1, mCache.mRegexLines);
    }

    @Test
    public void aMixedScreenMatchesTheUncachedAnswerAcrossFrames() {
        enter("one https://a.example/x\r\ntwo no link\r\nthree ftp://b.example, and git://c.example/r.git\r\n");
        enter("four ://nope\r\nfive http://d.example/" + "p".repeat(50) + "\r\n");
        assertEquals(4, visible().size());
        enter("six\r\nseven file:///tmp/x\r\n");
        assertEquals(5, visible().size());
    }
}
