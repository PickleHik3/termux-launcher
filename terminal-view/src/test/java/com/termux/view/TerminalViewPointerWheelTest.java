package com.termux.view;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;

import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalOutput;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.ByteArrayOutputStream;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;

/**
 * The Workspace pointer's wheel reports where the pointer is now, on every notch, and goes sideways
 * as well; a finger's wheel keeps its start cell (see {@link TerminalViewTouchScrollTest}).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class TerminalViewPointerWheelTest {

    private final ByteArrayOutputStream mWritten = new ByteArrayOutputStream();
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
        TerminalRenderer renderer = mView.mRenderer;
        // The grid and cell size the view itself would give the session (see updateSize).
        int columns = (int) (1080 / renderer.mFontWidth);
        int rows = (1600 - renderer.mFontLineSpacingAndAscent) / renderer.mFontLineSpacing;
        mEmulator = new TerminalEmulator(new TerminalOutput() {
            @Override public void write(byte[] data, int offset, int count) { mWritten.write(data, offset, count); }
            @Override public void titleChanged(String oldTitle, String newTitle) { }
            @Override public void onCopyTextToClipboard(String text) { }
            @Override public void onPasteTextFromClipboard() { }
            @Override public void onBell() { }
            @Override public void onColorsChanged() { }
        }, false, columns, rows, (int) renderer.getFontWidth(), renderer.getFontLineSpacing(), 200, null);
        mView.setEmulatorForTest(mEmulator);
    }

    @Test
    public void twoScrollsAtTwoPositionsReportTwoCells() {
        enter("\u001b[?1000h\u001b[?1006h");
        float line = mView.mRenderer.mFontLineSpacing;
        long t = SystemClock.uptimeMillis();
        mView.workspacePointer(TerminalView.POINTER_MOVE, 0, xInCell(7, 0.5f), yInCell(5, 0.5f), t);
        mView.workspacePointer(TerminalView.POINTER_SCROLL, 0, 0f, line, t + 1);
        mView.workspacePointer(TerminalView.POINTER_SCROLL, 0, 0f, 0f, t + 2);
        mView.workspacePointer(TerminalView.POINTER_MOVE, 0, xInCell(20, 0.5f), yInCell(12, 0.5f), t + 3);
        mView.workspacePointer(TerminalView.POINTER_SCROLL, 0, 0f, line, t + 4);
        assertEquals("ESC[<65;8;6MESC[<65;21;13M", printable(written()));
    }

    @Test
    public void notchesOfOneScrollStayAtThePointerAfterItMoves() {
        enter("\u001b[?1000h\u001b[?1006h");
        float line = mView.mRenderer.mFontLineSpacing;
        long t = SystemClock.uptimeMillis();
        mView.workspacePointer(TerminalView.POINTER_MOVE, 0, xInCell(2, 0.5f), yInCell(2, 0.5f), t);
        mView.workspacePointer(TerminalView.POINTER_SCROLL, 0, 0f, line, t + 1);
        mView.workspacePointer(TerminalView.POINTER_MOVE, 0, xInCell(9, 0.5f), yInCell(4, 0.5f), t + 2);
        // No end signal and no click between: the next notch is still at the pointer.
        mView.workspacePointer(TerminalView.POINTER_SCROLL, 0, 0f, -line, t + 3);
        assertEquals("ESC[<65;3;3MESC[<64;10;5M", printable(written()));
    }

    @Test
    public void aSidewaysScrollSendsTheWheelButtonsSixtySixAndSixtySeven() {
        enter("\u001b[?1000h\u001b[?1006h");
        float cell = mView.mRenderer.mFontWidth;
        long t = SystemClock.uptimeMillis();
        mView.workspacePointer(TerminalView.POINTER_MOVE, 0, xInCell(4, 0.5f), yInCell(3, 0.5f), t);
        // Half a column twice makes one; positive x is leftwards.
        mView.workspacePointer(TerminalView.POINTER_SCROLL, 0, cell / 2f, 0f, t + 1);
        assertEquals("", written());
        mView.workspacePointer(TerminalView.POINTER_SCROLL, 0, cell / 2f, 0f, t + 2);
        mView.workspacePointer(TerminalView.POINTER_SCROLL, 0, -cell, 0f, t + 3);
        assertEquals("ESC[<66;5;4MESC[<67;5;4M", printable(written()));
    }

    @Test
    public void aSidewaysScrollWithNoTrackingMovesNothing() {
        float cell = mView.mRenderer.mFontWidth;
        mView.workspacePointer(TerminalView.POINTER_SCROLL, 0, cell * 3f, 0f, SystemClock.uptimeMillis());
        assertEquals("", written());
    }

    private float xInCell(int column, float fraction) {
        return mView.getHorizontalContentOffset() + (column + fraction) * mView.mRenderer.mFontWidth;
    }

    /** The view y a fraction of the way into a row. */
    private float yInCell(int row, float fraction) {
        return mView.getVerticalContentOffset() + mView.mRenderer.mFontLineSpacingAndAscent
            + (row + fraction) * mView.mRenderer.mFontLineSpacing;
    }

    private void enter(String sequence) {
        byte[] bytes = sequence.getBytes(StandardCharsets.UTF_8);
        mEmulator.append(bytes, bytes.length);
        mWritten.reset();
    }

    private String written() {
        return new String(mWritten.toByteArray(), StandardCharsets.UTF_8);
    }

    private static String printable(String s) {
        return s.replace("\u001b", "ESC");
    }

    private static Object defaultFor(Class<?> type) {
        if (type == boolean.class) return false;
        if (type == int.class) return 0;
        if (type == float.class) return 0f;
        if (type == long.class) return 0L;
        if (type == double.class) return 0d;
        if (type == short.class) return (short) 0;
        if (type == byte.class) return (byte) 0;
        if (type == char.class) return (char) 0;
        return null;
    }
}
