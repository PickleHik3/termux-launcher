package com.termux.view;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.termux.terminal.KittyUnicodePlaceholder;
import com.termux.terminal.StyleFixtures;
import com.termux.terminal.TerminalRow;
import com.termux.terminal.TextSizeFixtures;
import com.termux.terminal.TextStyle;

import org.junit.Before;
import org.junit.Test;

import java.util.Random;

/**
 * Text that scrolls inside the screen while the top row holds still — {@code cat} pushing lines
 * up, nvim scrolling the region above its status line — keeps the recordings of the rows that only
 * moved: a row takes the recording slot of the row its content came from, and only rows whose
 * content is really new are recorded.
 *
 * <p>Both engines are covered. The Java core moves row objects on a scroll, so a row arrives with
 * its own object and stamp; the Ghostty core copies rows into the same objects, so a row arrives as
 * new values in an object that held something else.
 */
public class RowRenderCacheContentScrollTest {

    private static final int COLUMNS = 10;
    private static final int ROWS = 6;
    private static final int CURSOR_COLOR = 0xFF00FF00;
    private static final long BOLD = StyleFixtures.style(3, 4, TextStyle.CHARACTER_ATTRIBUTE_BOLD);

    private final Object mEmulator = new Object();
    private RowRenderCache mCache;
    private int[] mPalette;
    private int mCursorRow = -1;
    private int mCursorColumn = -1;
    /** The slots of the last frame, by visible index. */
    private int[] mSlots = new int[ROWS];

    @Before
    public void setUp() {
        mCache = new RowRenderCache();
        mPalette = new int[260];
    }

    private static TerminalRow line(String text) {
        return line(text, 0L);
    }

    private static TerminalRow line(String text, long style) {
        TerminalRow row = new TerminalRow(COLUMNS, 0L);
        write(row, text, style);
        return row;
    }

    /** Rewrite a row in place, as the Ghostty core copies a row into its Java object. */
    private static void write(TerminalRow row, String text, long style) {
        row.clear(0L);
        for (int i = 0; i < text.length(); i++) row.setChar(i, text.charAt(i), style);
    }

    private static TerminalRow[] lines(int first, int count) {
        TerminalRow[] rows = new TerminalRow[count];
        for (int i = 0; i < count; i++) rows[i] = line("line " + (first + i));
        return rows;
    }

    private boolean[] frame(TerminalRow[] screen) {
        return frame(screen, 0);
    }

    /** One frame, exactly as the render loop runs it; returns which rows are recorded. */
    private boolean[] frame(TerminalRow[] screen, int topRow) {
        for (int i = 0; i < ROWS; i++) mSlots[i] = mCache.visibleRows() == ROWS ? mCache.nodeOf(i) : i;
        mCache.beginFrame(mEmulator, ROWS, COLUMNS, topRow, 0, 0f, false, 0, false, false,
            mPalette, 1080, 600, ROWS);
        boolean[] recorded = new boolean[ROWS];
        for (int i = 0; i < ROWS; i++) {
            final int cursor = i == mCursorRow ? mCursorColumn : -1;
            recorded[i] = mCache.rowChanged(i, screen[i], COLUMNS, cursor, 1, true, 0,
                CURSOR_COLOR, -1, -1, 0);
        }
        mCache.settleRows(recorded);
        mCache.spreadTextBlockGroups(recorded);
        assertSlotsArePermutation();
        return recorded;
    }

    private void assertSlotsArePermutation() {
        boolean[] seen = new boolean[ROWS];
        for (int i = 0; i < ROWS; i++) {
            final int slot = mCache.nodeOf(i);
            assertTrue("slot " + slot + " in range", slot >= 0 && slot < ROWS);
            assertFalse("slot " + slot + " drawn for two rows", seen[slot]);
            seen[slot] = true;
        }
    }

    private static void assertRecorded(boolean[] recorded, int... expected) {
        boolean[] want = new boolean[recorded.length];
        for (int row : expected) want[row] = true;
        for (int i = 0; i < recorded.length; i++)
            assertEquals("row " + i + " recorded", want[i], recorded[i]);
    }

    /** Row {@code to} now replays the recording row {@code from} was drawn with last frame. */
    private void assertMoved(int from, int to) {
        assertEquals("row " + to + " replays the recording of row " + from, mSlots[from],
            mCache.nodeOf(to));
    }

    /** The Java core: rows move by reference, and the row leaving the top is reused at the bottom. */
    private static void scrollObjects(TerminalRow[] screen, int top, int bottom, int by, int next) {
        for (int n = 0; n < by; n++) {
            TerminalRow leaving = screen[top];
            System.arraycopy(screen, top + 1, screen, top, bottom - top - 1);
            write(leaving, "line " + (next + n), 0L);
            screen[bottom - 1] = leaving;
        }
    }

    /** The Ghostty core: the same objects, each rewritten with what the row below it held. */
    private static void scrollValues(TerminalRow[] screen, int top, int bottom, int by, int next,
                                     String[] model) {
        for (int n = 0; n < by; n++) {
            System.arraycopy(model, top + 1, model, top, bottom - top - 1);
            model[bottom - 1] = "line " + (next + n);
        }
        for (int i = 0; i < screen.length; i++) write(screen[i], model[i], 0L);
    }

    @Test
    public void aFrameWhereEveryRowChangedStopsSearchingAtTheLimit() {
        TerminalRow[] screen = lines(0, ROWS);
        frame(screen);
        frame(screen);
        final int before = mCache.mFullSearchCount;
        // Relative line numbers: every row's text is new, nothing matches any old state.
        for (int i = 0; i < ROWS; i++) write(screen[i], "rel " + (100 + i), 0L);
        assertRecorded(frame(screen), 0, 1, 2, 3, 4, 5);
        assertEquals(RowRenderCache.FULL_SEARCH_MISS_LIMIT, mCache.mFullSearchCount - before);
    }

    @Test
    public void aScrollWhoseTopRowsChangedInPlaceStillMovesTheRowsBelow() {
        TerminalRow[] screen = lines(0, ROWS);
        frame(screen);
        frame(screen);

        // Top 3 rows rewritten (a tabline), the rest moved up by one.
        TerminalRow[] next = new TerminalRow[ROWS];
        for (int i = 0; i < 3; i++) next[i] = line("bar " + i);
        next[3] = screen[4];
        next[4] = screen[5];
        next[5] = line("line " + ROWS);
        assertRecorded(frame(next), 0, 1, 2, 5);
        assertMoved(4, 3);
        assertMoved(5, 4);
    }

    private static String[] model(int first, int count) {
        String[] model = new String[count];
        for (int i = 0; i < count; i++) model[i] = "line " + (first + i);
        return model;
    }

    // ------------------------------------------------------------------ whole screen

    @Test
    public void aWholeScreenScrollByOneRecordsOnlyTheNewLineOnTheJavaCore() {
        TerminalRow[] screen = lines(0, ROWS);
        frame(screen);
        assertRecorded(frame(screen));

        scrollObjects(screen, 0, ROWS, 1, ROWS);
        assertRecorded(frame(screen), ROWS - 1);
        for (int i = 0; i < ROWS - 1; i++) assertMoved(i + 1, i);
        assertMoved(0, ROWS - 1);
        assertEquals(ROWS - 1, mCache.movedRows());
    }

    @Test
    public void aWholeScreenScrollByOneRecordsOnlyTheNewLineOnTheGhosttyCore() {
        String[] model = model(0, ROWS);
        TerminalRow[] screen = lines(0, ROWS);
        frame(screen);

        scrollValues(screen, 0, ROWS, 1, ROWS, model);
        assertRecorded(frame(screen), ROWS - 1);
        for (int i = 0; i < ROWS - 1; i++) assertMoved(i + 1, i);
        assertRecorded(frame(screen));
    }

    @Test
    public void aWholeScreenScrollByThreeRecordsOnlyTheThreeNewLines() {
        TerminalRow[] standard = lines(0, ROWS);
        frame(standard);
        scrollObjects(standard, 0, ROWS, 3, ROWS);
        assertRecorded(frame(standard), 3, 4, 5);
        for (int i = 0; i < 3; i++) assertMoved(i + 3, i);

        mCache = new RowRenderCache();
        String[] model = model(0, ROWS);
        TerminalRow[] ghostty = lines(0, ROWS);
        frame(ghostty);
        scrollValues(ghostty, 0, ROWS, 3, ROWS, model);
        assertRecorded(frame(ghostty), 3, 4, 5);
        for (int i = 0; i < 3; i++) assertMoved(i + 3, i);
    }

    @Test
    public void scrollingBackDownRecordsOnlyTheLineThatCameInAtTheTop() {
        // Content moving down (nvim's Ctrl-Y): row i + 1 now holds what row i held.
        String[] model = model(10, ROWS);
        TerminalRow[] screen = lines(10, ROWS);
        frame(screen);
        System.arraycopy(model, 0, model, 1, ROWS - 1);
        model[0] = "line 9";
        for (int i = 0; i < ROWS; i++) write(screen[i], model[i], 0L);
        assertRecorded(frame(screen), 0);
        for (int i = 1; i < ROWS; i++) assertMoved(i - 1, i);
    }

    // ------------------------------------------------------------------ scroll region

    @Test
    public void aRegionScrollAboveAFixedStatusRowRecordsOnlyTheNewLine() {
        String[] model = model(0, ROWS);
        model[ROWS - 1] = "-- status";
        TerminalRow[] screen = new TerminalRow[ROWS];
        for (int i = 0; i < ROWS; i++) screen[i] = line(model[i]);
        frame(screen);

        // The Ghostty core rewrites the status row too: it is in the dirty set of the frame.
        scrollValues(screen, 0, ROWS - 1, 1, ROWS - 1, model);
        assertRecorded(frame(screen), ROWS - 2);
        for (int i = 0; i < ROWS - 2; i++) assertMoved(i + 1, i);
        assertMoved(ROWS - 1, ROWS - 1);
    }

    @Test
    public void aRegionScrollOnTheJavaCoreKeepsTheStatusRowsOwnRecording() {
        TerminalRow[] screen = lines(0, ROWS);
        write(screen[ROWS - 1], "-- status", 0L);
        frame(screen);
        scrollObjects(screen, 0, ROWS - 1, 1, ROWS - 1);
        assertRecorded(frame(screen), ROWS - 2);
        assertMoved(ROWS - 1, ROWS - 1);
        assertMoved(0, ROWS - 2);
    }

    // ------------------------------------------------------------------ what still records

    @Test
    public void theCursorRowAndTheRowItLeftAreRecordedDuringAScroll() {
        mCursorRow = 2;
        mCursorColumn = 0;
        TerminalRow[] screen = lines(0, ROWS);
        frame(screen);
        scrollObjects(screen, 0, ROWS, 1, ROWS);
        // Row 1 now holds the line the cursor was drawn on; row 2 a line it was not drawn on.
        assertRecorded(frame(screen), 1, 2, ROWS - 1);
        assertMoved(1, 0);
        assertMoved(4, 3);
    }

    @Test
    public void aMovedLineWhoseStyleChangedIsRecorded() {
        // nvim's cursorline: the highlighted row stays at index 2 while the text under it scrolls.
        String[] model = model(0, ROWS);
        TerminalRow[] screen = new TerminalRow[ROWS];
        for (int i = 0; i < ROWS; i++) screen[i] = line(model[i], i == 2 ? BOLD : 0L);
        frame(screen);

        System.arraycopy(model, 1, model, 0, ROWS - 1);
        model[ROWS - 1] = "line " + ROWS;
        for (int i = 0; i < ROWS; i++) write(screen[i], model[i], i == 2 ? BOLD : 0L);
        // Row 1 holds row 2's text without the highlight, row 2 row 3's text with it.
        assertRecorded(frame(screen), 1, 2, ROWS - 1);
        assertMoved(1, 0);
        assertMoved(4, 3);
        assertMoved(5, 4);
    }

    @Test
    public void rowsCarryingATextSizingRecordAreRecordedAgainWhenTheyMove() {
        TerminalRow[] screen = lines(0, ROWS);
        TextSizeFixtures.markBlock(screen, 3, 0, TextSizeFixtures.record(2, 1));
        frame(screen);
        assertRecorded(frame(screen));

        scrollObjects(screen, 0, ROWS, 1, ROWS);
        // The block's two rows are now at 2 and 3: recorded, as after a shift of the top row.
        assertRecorded(frame(screen), 2, 3, ROWS - 1);
        assertMoved(2, 1);
        assertMoved(5, 4);
    }

    @Test
    public void rowsCarryingAnImageAreRecordedAgainWhenTheyMove() {
        TerminalRow[] screen = lines(0, ROWS);
        screen[3].setChar(0, 'a', TextStyle.encodeBitmap(1, 0, 0));
        screen[4].setChar(0, KittyUnicodePlaceholder.CODE_POINT, 0L);
        frame(screen);
        assertRecorded(frame(screen));

        scrollObjects(screen, 0, ROWS, 1, ROWS);
        assertRecorded(frame(screen), 2, 3, ROWS - 1);
        assertTrue(mCache.rowCarriesAnImage(2));
        assertTrue(mCache.rowCarriesAnImage(3));
        assertMoved(2, 1);
    }

    // ------------------------------------------------------------------ with a top row shift

    @Test
    public void aContentScrollInTheSameFrameAsATopRowShiftRecordsOnlyTheNewLines() {
        // Scrolled back while output arrives: the top row moves by one and the text by one more.
        TerminalRow[] transcript = lines(0, 20);
        TerminalRow[] screen = new TerminalRow[ROWS];
        System.arraycopy(transcript, 4, screen, 0, ROWS);
        frame(screen, 4);

        System.arraycopy(transcript, 6, screen, 0, ROWS);
        assertRecorded(frame(screen, 5), ROWS - 2, ROWS - 1);
        for (int i = 0; i < ROWS - 2; i++) assertMoved(i + 2, i);
    }

    @Test
    public void aContentScrollWithATopRowShiftOnTheGhosttyCore() {
        String[] model = model(4, ROWS);
        TerminalRow[] screen = new TerminalRow[ROWS];
        for (int i = 0; i < ROWS; i++) screen[i] = line(model[i]);
        frame(screen, 4);

        for (int i = 0; i < ROWS; i++) write(screen[i], "line " + (6 + i), 0L);
        assertRecorded(frame(screen, 5), ROWS - 2, ROWS - 1);
        for (int i = 0; i < ROWS - 2; i++) assertMoved(i + 2, i);
    }

    // ------------------------------------------------------------------ never a stale row

    /**
     * Random scrolls, edits, style and cursor moves on both engines. Every row that is not recorded
     * must land on a slot last recorded from exactly what the row shows now, and no slot is ever
     * drawn for two rows.
     */
    @Test
    public void aRowThatIsNotRecordedAlwaysReplaysItsOwnContent() {
        for (int seed = 0; seed < 40; seed++) {
            for (boolean objectsMove : new boolean[] {true, false}) {
                mCache = new RowRenderCache();
                mCursorRow = -1;
                runRandomFrames(new Random(seed), objectsMove);
            }
        }
    }

    private void runRandomFrames(Random random, boolean objectsMove) {
        String[] text = new String[ROWS];
        long[] style = new long[ROWS];
        TerminalRow[] screen = new TerminalRow[ROWS];
        for (int i = 0; i < ROWS; i++) {
            text[i] = "l" + random.nextInt(4);
            screen[i] = line(text[i]);
        }
        String[] slotContent = new String[ROWS];
        int next = 0;
        for (int f = 0; f < 60; f++) {
            switch (random.nextInt(5)) {
                case 0: { // a region scroll up or down by 1..3
                    int top = random.nextInt(ROWS - 1);
                    int bottom = top + 2 + random.nextInt(ROWS - top - 1);
                    int by = 1 + random.nextInt(Math.min(3, bottom - top));
                    boolean up = random.nextBoolean();
                    for (int n = 0; n < by; n++) {
                        String incoming = "n" + (next++ % 5);
                        if (up) {
                            TerminalRow leaving = screen[top];
                            System.arraycopy(text, top + 1, text, top, bottom - top - 1);
                            System.arraycopy(style, top + 1, style, top, bottom - top - 1);
                            System.arraycopy(screen, top + 1, screen, top, bottom - top - 1);
                            screen[bottom - 1] = leaving;
                            text[bottom - 1] = incoming;
                            style[bottom - 1] = 0L;
                            write(leaving, incoming, 0L);
                        } else {
                            TerminalRow leaving = screen[bottom - 1];
                            System.arraycopy(text, top, text, top + 1, bottom - top - 1);
                            System.arraycopy(style, top, style, top + 1, bottom - top - 1);
                            System.arraycopy(screen, top, screen, top + 1, bottom - top - 1);
                            screen[top] = leaving;
                            text[top] = incoming;
                            style[top] = 0L;
                            write(leaving, incoming, 0L);
                        }
                    }
                    break;
                }
                case 1: { // one row rewritten
                    int row = random.nextInt(ROWS);
                    text[row] = "e" + random.nextInt(3);
                    write(screen[row], text[row], style[row]);
                    break;
                }
                case 2: { // a highlight moves
                    int row = random.nextInt(ROWS);
                    style[row] = style[row] == 0L ? BOLD : 0L;
                    write(screen[row], text[row], style[row]);
                    break;
                }
                case 3: // the cursor moves
                    mCursorRow = random.nextInt(ROWS + 1) - 1;
                    mCursorColumn = random.nextInt(3);
                    break;
                default: // nothing
                    break;
            }
            if (!objectsMove) {
                // The Ghostty core: fixed objects, every row copied in again.
                TerminalRow[] fixed = screen.clone();
                java.util.Arrays.sort(fixed, (a, b) -> Integer.compare(
                    System.identityHashCode(a), System.identityHashCode(b)));
                for (int i = 0; i < ROWS; i++) {
                    screen[i] = fixed[i];
                    write(screen[i], text[i], style[i]);
                }
            }
            boolean[] recorded = frame(screen);
            for (int i = 0; i < ROWS; i++) {
                final String shows = text[i] + "|" + style[i] + "|"
                    + (i == mCursorRow ? mCursorColumn : -1);
                final int slot = mCache.nodeOf(i);
                if (recorded[i]) {
                    slotContent[slot] = shows;
                } else {
                    assertNotNull("frame " + f + " row " + i + " replays a slot never recorded",
                        slotContent[slot]);
                    assertEquals("frame " + f + " row " + i, slotContent[slot], shows);
                }
            }
        }
    }
}
