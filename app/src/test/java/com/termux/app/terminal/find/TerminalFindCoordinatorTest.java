package com.termux.app.terminal.find;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.KeyEvent;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.terminal.TerminalModeHintCard;
import com.termux.app.terminal.inappkeyboard.TerminalKeyEventHandler;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalOutput;
import com.termux.view.TerminalFindOverlay;
import com.termux.view.TerminalView;
import com.termux.view.TerminalViewClient;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.TreeSet;

/** What a search lights in a pane whose command is still printing. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
public class TerminalFindCoordinatorTest {

    private static final int ROWS = 10;

    private final Host mHost = new Host();
    private final TerminalFindCoordinator mFind = new TerminalFindCoordinator(mHost, () -> null);
    private TerminalView mView;
    private TerminalEmulator mEmulator;

    @Before
    public void setUp() {
        mView = new TerminalView(RuntimeEnvironment.getApplication(), null);
        mView.setTerminalViewClient((TerminalViewClient) Proxy.newProxyInstance(
            TerminalViewClient.class.getClassLoader(), new Class<?>[] { TerminalViewClient.class },
            (proxy, method, args) -> defaultFor(method.getReturnType())));
        mView.setTextSize(24);
        mView.layout(0, 0, 1080, 1600);
        mEmulator = new TerminalEmulator(new TerminalOutput() {
            @Override public void write(byte[] data, int offset, int count) { }
            @Override public void titleChanged(String oldTitle, String newTitle) { }
            @Override public void onCopyTextToClipboard(String text) { }
            @Override public void onPasteTextFromClipboard() { }
            @Override public void onBell() { }
            @Override public void onColorsChanged() { }
        }, false, 40, ROWS, 10, 20, 100, null);
        mView.mEmulator = mEmulator;
    }

    @Test
    public void theLitMatchStaysOnItsTextAndInViewWhileOutputScrolls() {
        ticks(1, 40);
        search("tick");
        mFind.handleKeyDown(KeyEvent.KEYCODE_DPAD_UP, down(KeyEvent.KEYCODE_DPAD_UP));
        mFind.handleKeyDown(KeyEvent.KEYCODE_DPAD_UP, down(KeyEvent.KEYCODE_DPAD_UP));
        assertEquals("tick 38", litText());

        ticks(41, 70);
        assertEquals("tick 38", litText());

        // Walking on goes from the match that is lit, and the view follows it.
        mFind.handleKeyDown(KeyEvent.KEYCODE_DPAD_UP, down(KeyEvent.KEYCODE_DPAD_UP));
        assertEquals("tick 37", litText());
    }

    @Test
    public void aChangedSearchFindsWhatWasPrintedSinceAndNotBefore() {
        ticks(1, 40);
        search("tick");
        String before = counter();
        ticks(41, 160);
        assertEquals("printing alone changes nothing", before, counter());

        mFind.handleCodePoint(' ', false);
        assertEquals("tick 160", litText());
        // The history holds 90 rows above the 10 on screen; the rows that fell off it are gone.
        assertEquals("100/100", counter());
        mFind.handleKeyDown(KeyEvent.KEYCODE_DPAD_DOWN, down(KeyEvent.KEYCODE_DPAD_DOWN));
        assertEquals("tick 61", litText());
    }

    @Test
    public void aResizeKeepsTheMatchOnItsTextAndLeavesOutWhatWasPrintedSince() {
        ticks(1, 300);
        search("tick");
        for (int i = 0; i < 5; i++)
            mFind.handleKeyDown(KeyEvent.KEYCODE_DPAD_UP, down(KeyEvent.KEYCODE_DPAD_UP));
        // Far enough that its text lies nowhere near where it was, counted from either end.
        ticks(301, 380);
        assertEquals("tick 295", litText());

        mEmulator.resize(34, ROWS + 4, 10, 20);
        mFind.onPaneResized();
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertEquals("tick 295", litText());
        for (int i = 0; i < 5; i++)
            mFind.handleKeyDown(KeyEvent.KEYCODE_DPAD_DOWN, down(KeyEvent.KEYCODE_DPAD_DOWN));
        assertEquals("tick 300", litText());
        String[] counter = counter().split("/");
        assertEquals("the newest that was there is the last", counter[1], counter[0]);

        mFind.handleCodePoint(' ', false);
        assertEquals("tick 380", litText());
    }

    @Test
    public void aResizeAfterTheFirstReadRowsHaveGoneKeepsTheMatch() {
        ticks(1, 40);
        search("tick");
        ticks(41, 300);
        mFind.handleCodePoint(' ', false);
        assertEquals("tick 300", litText());
        mEmulator.resize(34, ROWS + 4, 10, 20);
        mFind.onPaneResized();
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertEquals("tick 300", litText());
    }

    @Test
    public void aLongerQueryFindsWhatWasPrintedBeforeEnterWithNothingFound() {
        ticks(1, 40);
        search("error");
        enter("\r\nerror: disk full");
        ticks(41, 60);
        mFind.handleCodePoint('\n', false);
        mFind.handleCodePoint('/', false);
        mFind.handleCodePoint(':', false);
        assertEquals("error: disk full", litText());
    }

    @Test
    public void steppingPassesOverWhatHasLeftTheHistory() {
        ticks(1, 40);
        search("tick");
        ticks(41, 120);
        // 100 rows are kept: 21 is the oldest there is, 40 the newest found.
        assertEquals("tick 40", litText());
        for (int i = 0; i < 20; i++)
            mFind.handleKeyDown(KeyEvent.KEYCODE_DPAD_UP, down(KeyEvent.KEYCODE_DPAD_UP));
        assertEquals("tick 40", litText());
    }

    @Test
    public void aSearchOpenedOverAProgramSearchesTheShellOnceItHasEnded() {
        ticks(1, 40);
        enter("\u001b[?1049h\u001b[Hneedle one");
        search("needle");
        assertEquals("needle one", litText());
        enter("\u001b[?1049l\r\nneedle two");
        mFind.handleCodePoint(' ', false);
        assertEquals("needle two", litText());
    }

    @Test
    public void enterWithNothingFoundStaysOnTheNewestRows() {
        ticks(1, 40);
        search("now");
        ticks(41, 60);
        mFind.handleCodePoint('h', false);
        ticks(61, 90);
        mFind.handleCodePoint('\n', false);
        assertEquals(0, mView.getTopRow());
    }

    @Test
    public void aCopyTakesTheTextThatIsLit() {
        ticks(1, 40);
        search("tick 35");
        mFind.handleCodePoint('\n', false);
        ticks(41, 60);
        assertEquals("tick 35", litText());
        mFind.handleCodePoint('y', false);
        assertEquals("tick 35", mHost.copied);
    }

    @Test
    public void aFullScreenProgramIsNotLitAndLeavesTheMatchOnItsText() {
        ticks(1, 40);
        search("tick 35");
        enter("\u001b[?1049h");
        ticks(500, 540);
        assertTrue("nothing lit over the program", litRows().isEmpty());
        enter("\u001b[?1049l");
        assertEquals("tick 35", litText());
    }

    /** A session has four rows at least, however few of them the pane has room for. */
    @Test
    public void inAVeryShortPaneTheMatchIsOnTheRowThatShows() {
        ticks(1, 40);
        int spacing = mView.mRenderer.getFontLineSpacing();
        shorten(1);
        search("tick 12");
        assertEquals("tick 12", litText());
        assertEquals((int) litRows().first(), mView.getTopRow());
    }

    /** The session has four rows at least: the view showed the first two, and the prompt was typed at blind. */
    @Test
    public void aVeryShortPaneShowsTheRowTypedAt() {
        ticks(1, 40);
        int spacing = mView.mRenderer.getFontLineSpacing();
        int height = shorten(2);
        float prompt = mView.getRowTopPixels(mView.mEmulator.getCursorRow());
        assertTrue("in sight, at " + prompt, prompt >= 0 && prompt + spacing <= height);
        enter("\u001b[H");
        assertTrue("a program that goes to its top row is followed there", mView.getRowTopPixels(0) >= 0);
    }

    @Test
    public void inAVeryShortPaneAMatchAmongTheNewestLinesShows() {
        ticks(1, 40);
        int spacing = mView.mRenderer.getFontLineSpacing();
        int height = shorten(1);
        float atRest = mView.getRowTopPixels(0);
        search("tick 40");
        float top = mView.getRowTopPixels(litRows().first() - mView.getTopRow());
        assertTrue("whole row in sight, at " + top, top >= 0 && top + spacing <= height);
        assertEquals("a touch lands on it", (int) litRows().first(), mView.getCursorY(top + spacing / 2f));
        mView.setTopRow(-mView.mEmulator.getContent().historyRows());
        assertTrue("the oldest line is in reach", mView.getRowTopPixels(0) >= 0f);
        mView.setTopRow(0);
        mFind.cancel();
        assertEquals(atRest, mView.getRowTopPixels(0), 0f);
    }

    @Test
    public void aPaneWithoutHeightForAMomentKeepsTheKeys() {
        android.app.Activity activity =
            org.robolectric.Robolectric.buildActivity(android.app.Activity.class).setup().get();
        FrameLayout room = new FrameLayout(activity);
        activity.setContentView(room);
        android.view.View other = new android.view.View(activity);
        other.setFocusableInTouchMode(true);
        room.addView(other);
        mView.setFocusableInTouchMode(true);
        room.addView(mView);
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        mView.requestFocus();
        search("tick");
        mView.layout(0, 0, 1080, 0);
        other.requestFocus();
        mView.layout(0, 0, 1080, 82);
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertTrue(mView.isFocused());
    }

    @Test
    public void withNothingFoundTheViewFollowsTheOutput() {
        ticks(1, 40);
        search("nowhere");
        ticks(41, 60);
        assertEquals(0, mView.getTopRow());
    }

    /** Room for {@code rows} lines, and the four rows a session has at least; answers the height. */
    private int shorten(int rows) {
        TerminalEmulator emulator = mView.mEmulator;
        int spacing = mView.mRenderer.getFontLineSpacing();
        int height = mView.mRenderer.getFontLineSpacingAndAscent() + rows * spacing + 1;
        emulator.resize(emulator.mColumns, 4, (int) mView.mRenderer.getFontWidth(), spacing);
        mView.layout(0, 0, 1080, height);
        return height;
    }

    private void search(String query) {
        assertTrue(mFind.begin(mView));
        for (int i = 0; i < query.length(); i++) mFind.handleCodePoint(query.charAt(i), false);
    }

    private void ticks(int from, int to) {
        for (int i = from; i <= to; i++) enter("\r\ntick " + i);
    }

    private void enter(String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        mEmulator.append(bytes, bytes.length);
        mView.onScreenUpdated();
    }

    /** The text of the one row the current match is painted over. */
    private String litText() {
        TreeSet<Integer> rows = litRows();
        assertEquals("rows lit as the current match: " + rows, 1, rows.size());
        int row = rows.first();
        return mEmulator.getContent().text(0, row, 39, row).trim();
    }

    /** Draws the view, and reads off which rows the current match's colour fell on. */
    private TreeSet<Integer> litRows() {
        int color = new TerminalFindOverlay().currentMatchColor;
        TreeSet<Integer> rows = new TreeSet<>();
        int spacing = mView.mRenderer.getFontLineSpacing();
        int first = mView.mRenderer.getFontLineSpacingAndAscent();
        mView.draw(new Canvas(Bitmap.createBitmap(1080, 1600, Bitmap.Config.ARGB_8888)) {
            @Override public void drawRect(float l, float t, float r, float b, @NonNull Paint paint) {
                if (paint.getColor() == color)
                    rows.add(mView.getTopRow() + Math.round((t - first) / spacing));
            }
        });
        return rows;
    }

    private String counter() {
        String[] shown = mHost.mBar.getChildAt(0).getContentDescription().toString().split(" ");
        return shown[shown.length - 1];
    }

    private static KeyEvent down(int keyCode) {
        return new KeyEvent(KeyEvent.ACTION_DOWN, keyCode);
    }

    private static Object defaultFor(Class<?> type) {
        if (type == boolean.class) return false;
        if (type == int.class) return 0;
        if (type == float.class) return 0f;
        if (type == long.class) return 0L;
        return null;
    }

    private static final class Host implements TerminalFindCoordinator.Host {
        private final FrameLayout mBar = new FrameLayout(RuntimeEnvironment.getApplication());
        @Nullable String copied;

        @Override public ViewGroup findBarHost() { return mBar; }
        @Override public TerminalView terminalView() { return null; }
        @Override public void placeBar(@NonNull ViewGroup strip, int heightPx) { }
        @Override public void giveBackDock() { }
        @Override public void releaseBar(@NonNull ViewGroup strip) { }
        @NonNull @Override public int[] barColors() { return new int[] {0, 0, 0}; }
        @Override public boolean ensureTypingKeyboard() { return true; }
        @Override public void installFindInterceptor(
            @Nullable TerminalKeyEventHandler.KeyValueInterceptor interceptor) { }
        @Override public void showFallbackSearch() { }
        @Override public void copyToClipboard(@NonNull String text) { copied = text; }
        @Override public void onYanked(@NonNull String text) { }
        @Override public void showModeHint(@Nullable TerminalModeHintCard.Mode mode) { }
        @Override public boolean isReducedMotionEnabled() { return true; }
    }
}
