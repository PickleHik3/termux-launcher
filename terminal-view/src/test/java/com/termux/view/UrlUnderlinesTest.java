package com.termux.view;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalOutput;

import org.junit.Test;

import java.nio.charset.StandardCharsets;

/** {@link UrlUnderlines}: a scrolled frame reads the rows that changed, and an unchanged one runs no detection. */
public class UrlUnderlinesTest {

    private static final int COLUMNS = 40;
    private static final int ROWS = 10;

    private final TerminalEmulator mEmulator = new TerminalEmulator(new TerminalOutput() {
        @Override public void write(byte[] data, int offset, int count) { }
        @Override public void titleChanged(String oldTitle, String newTitle) { }
        @Override public void onCopyTextToClipboard(String text) { }
        @Override public void onPasteTextFromClipboard() { }
        @Override public void onBell() { }
        @Override public void onColorsChanged() { }
    }, false, COLUMNS, ROWS, 10, 20, 200, null);

    private final UrlUnderlines mUnderlines = new UrlUnderlines();

    private void enter(String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        mEmulator.append(bytes, bytes.length);
    }

    private void prepare() {
        mUnderlines.prepare(mEmulator.getScreen(), 0, ROWS, COLUMNS, ROWS, true);
    }

    @Test
    public void aScrolledFrameReadsOnlyTheChangedRowsAndAnUnchangedOneRunsNoDetection() {
        for (int i = 0; i < 20; i++) enter("log " + i + " https://example.com/" + i + "\r\n");
        prepare();
        assertArrayEquals(new int[] {7, 7 + "https://example.com/19".length()}, mUnderlines.segmentsFor(8));

        enter("log 20 https://example.com/20\r\n");
        prepare();
        assertEquals(true, mUnderlines.detectorRowsRead() <= 2);
        assertArrayEquals(new int[] {7, 7 + "https://example.com/20".length()}, mUnderlines.segmentsFor(8));
        assertNull(mUnderlines.segmentsFor(9));

        final int runs = mUnderlines.detections();
        prepare();
        assertEquals(runs, mUnderlines.detections());
    }
}
