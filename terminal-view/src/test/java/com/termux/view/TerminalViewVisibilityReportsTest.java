package com.termux.view;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.widget.FrameLayout;

import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalOutput;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;

import java.io.ByteArrayOutputStream;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

/**
 * A program that enabled visibility reports (DECSET 2033) hears one report per change of the single
 * "can this pane be seen" answer: visible at once, hidden only after it stayed hidden for the dwell,
 * and never twice for inputs that change together.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class TerminalViewVisibilityReportsTest {

    private static final String VISIBLE = "\u001b[?999;1n";
    private static final String HIDDEN = "\u001b[?999;2n";

    private final ByteArrayOutputStream mWritten = new ByteArrayOutputStream();
    private TerminalView mView;

    @Before
    public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).create().start().resume().visible().get();
        mView = new TerminalView(activity, null);
        mView.setTerminalViewClient((TerminalViewClient) Proxy.newProxyInstance(
            TerminalViewClient.class.getClassLoader(), new Class<?>[] { TerminalViewClient.class },
            (proxy, method, args) -> method.getReturnType() == boolean.class ? Boolean.FALSE
                : method.getReturnType() == int.class ? Integer.valueOf(0) : null));
        mView.setTextSize(24);
        TerminalEmulator emulator = new TerminalEmulator(new TerminalOutput() {
            @Override public void write(byte[] data, int offset, int count) { mWritten.write(data, offset, count); }
            @Override public void titleChanged(String oldTitle, String newTitle) { }
            @Override public void onCopyTextToClipboard(String text) { }
            @Override public void onPasteTextFromClipboard() { }
            @Override public void onBell() { }
            @Override public void onColorsChanged() { }
        }, false, 20, 10, 10, 20, 100, null);
        mView.setEmulatorForTest(emulator);
        byte[] enable = "\u001b[?2033h".getBytes(StandardCharsets.UTF_8);
        emulator.append(enable, enable.length);
        mWritten.reset();
        FrameLayout root = new FrameLayout(activity);
        activity.setContentView(root);
        root.addView(mView);
        ShadowLooper.idleMainLooper();
        // Attached and shown: visible, which the program already believed.
        mWritten.reset();
    }

    private String written() {
        String s = new String(mWritten.toByteArray(), StandardCharsets.UTF_8);
        mWritten.reset();
        return s;
    }

    private static void dwell(long ms) {
        ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS);
    }

    @Test
    public void hiddenIsReportedOnceAfterTheDwell() {
        mView.setPaneHiddenBy(TerminalView.HIDDEN_BY_LINUX_WINDOW, true);
        dwell(TerminalView.HIDDEN_REPORT_DWELL_MS - 50);
        assertEquals("not before the dwell", "", written());
        dwell(100);
        assertEquals(HIDDEN, written());
        dwell(1000);
        assertEquals("once", "", written());
    }

    @Test
    public void visibleIsReportedAtOnce() {
        mView.setPaneHiddenBy(TerminalView.HIDDEN_BY_LINUX_WINDOW, true);
        dwell(TerminalView.HIDDEN_REPORT_DWELL_MS + 10);
        written();
        mView.setPaneHiddenBy(TerminalView.HIDDEN_BY_LINUX_WINDOW, false);
        assertEquals(VISIBLE, written());
    }

    @Test
    public void comingBackInsideTheDwellReportsNothing() {
        mView.setWallPageOffScreen(true);
        dwell(100);
        mView.setWallPageOffScreen(false);
        dwell(1000);
        assertEquals("", written());
    }

    @Test
    public void twoInputsChangingTogetherGiveOneReport() {
        mView.setPaneHiddenBy(TerminalView.HIDDEN_BY_LINUX_WINDOW, true);
        mView.setPaneHiddenBy(TerminalView.HIDDEN_BY_TRMX_COLUMN, true);
        mView.setWallPageOffScreen(true);
        dwell(1000);
        assertEquals(HIDDEN, written());
        mView.setPaneHiddenBy(TerminalView.HIDDEN_BY_LINUX_WINDOW, false);
        assertEquals("another input still hides it", "", written());
        mView.setPaneHiddenBy(TerminalView.HIDDEN_BY_TRMX_COLUMN, false);
        mView.setWallPageOffScreen(false);
        assertEquals(VISIBLE, written());
    }

    @Test
    public void aRepeatedInputWritesNothing() {
        mView.setPaneHiddenBy(TerminalView.HIDDEN_BY_LINUX_WINDOW, true);
        mView.setPaneHiddenBy(TerminalView.HIDDEN_BY_LINUX_WINDOW, true);
        dwell(1000);
        assertEquals(HIDDEN, written());
    }
}
