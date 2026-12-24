package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.widget.FrameLayout;
import android.widget.PopupWindow;

import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalOutput;
import com.termux.view.TerminalView;
import com.termux.view.TerminalViewClient;
import com.termux.view.textselection.TextSelectionHandleView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.util.ReflectionHelpers;

import java.lang.reflect.Proxy;

/** A selection's handle keeps its size when the terminal draws again before the handle's first layout. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = android.app.Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class TextSelectionHandleSizeTest {

    @Test
    public void aHandleMovedBeforeItsFirstLayoutIsNotEmpty() {
        Activity activity = Robolectric.buildActivity(Activity.class).create().start().resume().visible().get();
        TerminalView terminal = new TerminalView(activity, null);
        terminal.setTerminalViewClient((TerminalViewClient) Proxy.newProxyInstance(
            TerminalViewClient.class.getClassLoader(), new Class<?>[] { TerminalViewClient.class },
            (proxy, method, args) -> method.getReturnType() == boolean.class ? Boolean.FALSE
                : method.getReturnType() == int.class ? Integer.valueOf(0) : null));
        terminal.setTextSize(24);
        terminal.mEmulator = new TerminalEmulator(new TerminalOutput() {
            @Override public void write(byte[] data, int offset, int count) { }
            @Override public void titleChanged(String oldTitle, String newTitle) { }
            @Override public void onCopyTextToClipboard(String text) { }
            @Override public void onPasteTextFromClipboard() { }
            @Override public void onBell() { }
            @Override public void onColorsChanged() { }
        }, false, 20, 10, 10, 20, 100, null);
        FrameLayout root = new FrameLayout(activity);
        activity.setContentView(root);
        root.addView(terminal);
        ShadowLooper.idleMainLooper();

        TextSelectionHandleView handle =
            new TextSelectionHandleView(terminal, null, TextSelectionHandleView.RIGHT);
        handle.positionAtCursor(3, 2, true);
        handle.positionAtCursor(3, 2, false);

        PopupWindow window = ReflectionHelpers.getField(handle, "mHandle");
        assertEquals(handle.getHandleWidth(), window.getWidth());
        assertEquals(handle.getHandleHeight(), window.getHeight());
    }
}
