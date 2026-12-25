package com.termux.view;

import static org.junit.Assert.assertArrayEquals;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * A top or bottom edge row runs on into the padding only when every cell in it has a background
 * of its own; a row of pills on the default background leaves the padding plain.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class EdgeFillWholeRowTest {

    private static final int PILL = 0xff5f5fff;
    private static final int BAR = 0xff303030;

    @Test
    public void aRowAllInColourKeepsItsColours() {
        int[] colors = {BAR, BAR, PILL, BAR};
        TerminalView.keepOnlyWholeRow(colors, 4);
        assertArrayEquals(new int[] {BAR, BAR, PILL, BAR}, colors);
    }

    @Test
    public void pillsOnTheDefaultBackgroundLeaveTheRowPlain() {
        // A cap on the default background, the pill's cells, the other cap, then empty cells.
        int[] colors = {0, PILL, PILL, PILL, 0, 0};
        TerminalView.keepOnlyWholeRow(colors, 6);
        assertArrayEquals(new int[] {0, 0, 0, 0, 0, 0}, colors);
    }

    @Test
    public void onlyTheRowsOwnColumnsAreRead() {
        // The array is grown to the widest screen seen; cells past count belong to no row.
        int[] colors = {BAR, BAR, BAR, 0};
        TerminalView.keepOnlyWholeRow(colors, 3);
        assertArrayEquals(new int[] {BAR, BAR, BAR, 0}, colors);
    }

    @Test
    public void aRowOfOneColourIsSolid() {
        org.junit.Assert.assertEquals(BAR, TerminalView.solidColour(new int[] {BAR, BAR, BAR, 0}, 3));
    }

    @Test
    public void aRowOfTwoColoursOrAGapIsNotSolid() {
        org.junit.Assert.assertEquals(0, TerminalView.solidColour(new int[] {BAR, PILL, BAR}, 3));
        org.junit.Assert.assertEquals(0, TerminalView.solidColour(new int[] {0, 0, 0}, 3));
        org.junit.Assert.assertEquals(0, TerminalView.solidColour(new int[] {BAR}, 0));
        org.junit.Assert.assertEquals(0, TerminalView.solidColour(new int[] {BAR}, 2));
    }

    @Test
    public void aListenerThatLostTheSlotCannotRemoveTheOneThatTookIt() {
        TerminalView view = new TerminalView(RuntimeEnvironment.getApplication(), null);
        TerminalView.EdgeRowListener first = () -> { };
        TerminalView.EdgeRowListener second = () -> { };
        view.setEdgeRowListener(first);
        view.setEdgeRowListener(second);
        view.removeEdgeRowListener(first);
        org.junit.Assert.assertTrue("the newer reader keeps the slot", view.hasEdgeRowListener());
        view.setEdgeRowListener(first);
        view.removeEdgeRowListener(first);
        org.junit.Assert.assertFalse("the last reader going stops the sampling", view.hasEdgeRowListener());
        view.removeEdgeRowListener(second);
        org.junit.Assert.assertFalse(view.hasEdgeRowListener());
    }

    /** nano's shortcut row is coloured at its left end only: its colour stood under the row as a tab. */
    @Test
    public void theCornerIsFilledOnlyUnderARowThatIsColouredRightAcross() {
        org.junit.Assert.assertFalse(cornerFilled("\u001b[44m^X\u001b[0m Exit"));
        org.junit.Assert.assertTrue(cornerFilled("\u001b[44m^X Exit\u001b[K"));
    }

    /** Whether {@code lastRow}'s colour at the left runs down to the view's bottom edge. */
    private static boolean cornerFilled(String lastRow) {
        TerminalView view = new TerminalView(RuntimeEnvironment.getApplication(), null);
        view.setTextSize(24);
        view.setPaddingFillEnabled(true);
        view.setTerminalSizeUpdatesPaused(true);
        int width = Math.round(10 * view.mRenderer.getFontWidth()) + 20;
        int height = Math.round(view.mRenderer.getFontLineSpacingAndAscent()) + 4 * view.mRenderer.getFontLineSpacing() + 15;
        view.layout(0, 0, width, height);
        com.termux.terminal.TerminalEmulator emulator = new com.termux.terminal.TerminalEmulator(
            new com.termux.terminal.TerminalOutput() {
                @Override public void write(byte[] data, int offset, int count) { }
                @Override public void titleChanged(String oldTitle, String newTitle) { }
                @Override public void onCopyTextToClipboard(String text) { }
                @Override public void onPasteTextFromClipboard() { }
                @Override public void onBell() { }
                @Override public void onColorsChanged() { }
            }, false, 10, 4, 10, 20, 100, null);
        view.setEmulatorForTest(emulator);
        byte[] bytes = ("\r\n\r\n\r\n" + lastRow).getBytes(java.nio.charset.StandardCharsets.UTF_8);
        emulator.append(bytes, bytes.length);
        boolean[] filled = new boolean[2];
        view.onDraw(new android.graphics.Canvas(android.graphics.Bitmap.createBitmap(width, height,
            android.graphics.Bitmap.Config.ARGB_8888)) {
            @Override public void drawRect(float left, float top, float right, float bottom, android.graphics.Paint paint) {
                if (left != 0f || right <= 0f || right >= width) return;
                filled[0] = true;
                filled[1] |= bottom >= height;
            }
        });
        org.junit.Assert.assertTrue("the row's colour runs out to the side", filled[0]);
        return filled[1];
    }
}
