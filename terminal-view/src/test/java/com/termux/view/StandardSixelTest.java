package com.termux.view;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Typeface;

import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalOutput;
import com.termux.terminal.TextStyle;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.nio.charset.StandardCharsets;

/**
 * Sixel pictures on the Standard engine, to the pixels of the bitmap a pane draws. The Fast engine
 * has {@code GhosttySixelTest}. A cell is 12 x 12 here, the emulator's size before a view sets one.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class StandardSixelTest {

    /** Red, then blue printed over the same band, a gap, and a second band three pixels high. */
    private static final String BODY =
        "\"1;1;9;9#1;2;100;0;0#2;2;0;0;100#1!4~$#2!4?~~?A-#1!3F?#2!5F";

    private static final String[] PICTURE = {
        "rrrrbb......",
        "rrrrbb.b....",
        "rrrrbb......",
        "rrrrbb......",
        "rrrrbb......",
        "rrrrbb......",
        "rrr.bbbbb...",
        "rrr.bbbbb...",
        "rrr.bbbbb...",
        "............",
        "............",
        "............",
    };

    private final TerminalEmulator mTerminal =
        new TerminalEmulator(new Ignored(), false, 10, 8, 12, 12, 100, null);

    private void send(String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        mTerminal.append(bytes, bytes.length);
    }

    private static String drawing(Bitmap bitmap) {
        assertNotNull("no picture", bitmap);
        StringBuilder out = new StringBuilder();
        for (int y = 0; y < bitmap.getHeight(); y++) {
            for (int x = 0; x < bitmap.getWidth(); x++) {
                int color = bitmap.getPixel(x, y);
                out.append(color == 0xFFFF0000 ? 'r' : color == 0xFF0000FF ? 'b' : color == 0 ? '.' : '?');
            }
            out.append('\n');
        }
        return out.toString();
    }

    private Bitmap picture(int number) {
        return mTerminal.getScreen().getSixelBitmap('+', TextStyle.encodeBitmap(number, 0, 0));
    }

    @Test
    public void aPictureIsTheSamePixelsHoweverItsBytesArrive() {
        String sixel = "\033P0;1;0q" + BODY + "\033\\";
        String wanted = String.join("\n", PICTURE) + "\n";
        for (int cut = 1; cut < sixel.length(); cut++) {
            send("\033[2J\033[H\033[3J");
            send(sixel.substring(0, cut));
            send(sixel.substring(cut));
            assertEquals("cut at " + cut, wanted, drawing(picture(0)));
            assertEquals("the cursor goes to the row below it", 1, mTerminal.getCursorRow());
        }
    }

    @Test
    public void aLineBreakInsideThePictureIsNoNewLine() {
        send("ab\033Pq\"1;1;9;9\r\n" + BODY.substring(BODY.indexOf('#')) + "\033\\");
        assertEquals(String.join("\n", PICTURE) + "\n", drawing(picture(0)));
        assertEquals("the row below the picture, which stands beside the text", 1, mTerminal.getCursorRow());
        assertEquals("the column the picture starts in", 2, mTerminal.getCursorCol());
    }

    @Test
    public void aPictureOfWholeCellsTakesThoseCellsAndNoMore() {
        // 24 x 12 pixels: two cells of one row, with text on both sides and below.
        send("0123456789\r\nabcdefghij\033[1;3H\033Pq#1!24~-!24~\033\\");
        assertEquals("01++456789\nabcdefghij", mTerminal.getScreen().getTranscriptText().trim());
        assertEquals(1, mTerminal.getCursorRow());
    }

    /** 4000 x 3000 pixels, a photo printed as it is: its left side shows, and only that is kept. */
    @Test
    public void aPictureFarWiderThanTheScreenIsCutThere() {
        StringBuilder photo = new StringBuilder("\033Pq\"1;1;4000;3000#1;2;100;0;0");
        for (int band = 0; band < 500; band++) photo.append("#1!4000~-");
        send(photo + "\033\\");
        Bitmap bitmap = picture(0);
        assertNotNull("no picture", bitmap);
        assertEquals(10 * 12, bitmap.getWidth());
        assertEquals(3000, bitmap.getHeight());
        assertEquals(0xFFFF0000, bitmap.getPixel(119, 2999));
    }

    @Test
    public void aPictureAtTheEdgeGivesThePanesFrameNoColour() {
        send("\033Pq#1!120~\033\\");
        assertEquals(0, TerminalView.edgeBackColor(mTerminal.getContent(), 0, 0,
            mTerminal.mColors.mCurrentColors, false, false, 0xFFFFFFFF));
    }

    /** The 301st picture held: its number is past the last palette colour. */
    @Test
    public void aSecondCursorDrawsOverAPicture() {
        mTerminal.getScreen().setChar(0, 0, '+', TextStyle.encodeBitmap(300, 0, 0));
        send("\033[?25l\033[>29;2:1:1 q");
        TerminalRenderer renderer = new TerminalRenderer(20, Typeface.MONOSPACE, null);
        Bitmap screen = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888);
        renderer.render(mTerminal, new Canvas(screen), 0, -1, -1, -1, -1, false, 0, 0f);
        assertEquals(mTerminal.mColors.mCurrentColors[TextStyle.COLOR_INDEX_CURSOR],
            screen.getPixel((int) (renderer.mFontWidth / 2), renderer.mFontLineSpacing / 2 + renderer.mFontLineSpacingAndAscent));
    }

    @Test
    public void aCancelledPictureDrawsNothingAndTextResumes() {
        send("\033Pq" + BODY + "\030text\r\n\033Pq" + BODY + "\033\\");
        assertEquals("text", mTerminal.getScreen().getSelectedText(0, 0, 9, 0));
        assertEquals("the only picture is the second", String.join("\n", PICTURE) + "\n", drawing(picture(0)));
        assertEquals(1, mTerminal.getScreen().bitmaps.size());
    }

    private static final class Ignored extends TerminalOutput {
        @Override public void write(byte[] data, int offset, int count) {}
        @Override public void titleChanged(String oldTitle, String newTitle) {}
        @Override public void onCopyTextToClipboard(String text) {}
        @Override public void onPasteTextFromClipboard() {}
        @Override public String onReadTextFromClipboard() { return null; }
        @Override public void onBell() {}
        @Override public void onColorsChanged() {}
    }
}
