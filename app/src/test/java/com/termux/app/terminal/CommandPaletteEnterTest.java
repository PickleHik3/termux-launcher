package com.termux.app.terminal;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.os.Looper;
import android.view.KeyEvent;
import android.widget.FrameLayout;
import android.widget.ImageView;

import com.termux.R;
import com.termux.launcherctl.LauncherToolRegistry;
import com.termux.terminal.TerminalSession;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.util.ReflectionHelpers;

import java.lang.reflect.Proxy;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * ⏎ on words that are not an action's name never throws anything away unasked: a reset found by a
 * synonym waits for a tap, a close found by one asks first.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class CommandPaletteEnterTest {

    private int resets;
    private TerminalHost terminal;
    private FakeCommandPaletteHost host;

    @Before
    public void aTerminalInFront() {
        TerminalSession session = new TerminalSession("/bin/sh", "/", new String[0],
            new String[0], 2000, null);
        terminal = (TerminalHost) Proxy.newProxyInstance(getClass().getClassLoader(),
            new Class<?>[] {TerminalHost.class}, (proxy, method, args) -> {
                switch (method.getName()) {
                    case "isHostAlive":
                    case "isVisible": return true;
                    case "currentSession":
                    case "typingShell": return session;
                    case "isSplitPanesEnabled": return true;
                    case "resetCurrentSession": resets++; return true;
                    case "hashCode": return System.identityHashCode(proxy);
                    case "equals": return proxy == args[0];
                    default:
                        Class<?> type = method.getReturnType();
                        return type == boolean.class ? false
                            : type.isPrimitive() && type != void.class ? 0 : null;
                }
            });
        TerminalActionDispatcher.getInstance().attach(terminal);
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        FrameLayout paletteHost = new FrameLayout(activity);
        paletteHost.setId(R.id.command_palette_host);
        FrameLayout glass = new FrameLayout(activity);
        glass.setId(R.id.command_palette_glass);
        ImageView blur = new ImageView(activity);
        blur.setId(R.id.command_palette_blur);
        paletteHost.addView(glass);
        paletteHost.addView(blur);
        root.addView(paletteHost);
        activity.setContentView(root);
        host = new FakeCommandPaletteHost(activity);
        host.viewRoot = root;
    }

    @After
    public void detach() {
        TerminalActionDispatcher.getInstance().detach(terminal);
    }

    /** The palette with {@code query} typed and its synonym rows in. */
    private TerminalCommandPaletteController search(String query) throws InterruptedException {
        TerminalCommandPaletteController palette = typed(query);
        waitForSynonyms(palette);
        return palette;
    }

    private TerminalCommandPaletteController typed(String query) {
        TerminalCommandPaletteController palette =
            new TerminalCommandPaletteController(host, () -> "");
        palette.setTrmxHost(new CommandPaletteTrmxHost() {
            @Override public CommandPaletteDoor.Front front() {
                return CommandPaletteDoor.Front.TERMINAL;
            }
        });
        palette.show();
        for (char c : query.toCharArray()) palette.handleSoftKeyboardCodePoint(c, false);
        return palette;
    }

    private static void waitForSynonyms(TerminalCommandPaletteController palette) throws InterruptedException {
        for (int i = 0; i < 500 && ReflectionHelpers.getField(palette, "mExtras") == null; i++) {
            Thread.sleep(10);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
        }
    }

    private static void press(TerminalCommandPaletteController palette, int key) {
        palette.handleHardwareKey(key, new KeyEvent(KeyEvent.ACTION_DOWN, key));
    }

    private static List<CommandPaletteFilter.Entry> rows(TerminalCommandPaletteController palette) {
        return ReflectionHelpers.getField(palette, "mRowEntries");
    }

    @Test
    public void aResetFoundByASynonymWaitsForTheArrowsOrATap() throws InterruptedException {
        TerminalCommandPaletteController palette = search("clear screen");
        assertEquals(LauncherToolRegistry.TOOL_TERMINAL_RESET, rows(palette).get(0).toolName);

        press(palette, KeyEvent.KEYCODE_ENTER);
        assertEquals(0, resets);
        assertTrue(palette.isOpen());

        press(palette, KeyEvent.KEYCODE_DPAD_DOWN);
        press(palette, KeyEvent.KEYCODE_ENTER);
        assertEquals(1, resets);
    }

    @Test
    public void aRowPickedBeforeTheSynonymsArriveIsNotSwappedForAReset() throws InterruptedException {
        TerminalCommandPaletteController palette = typed("clear screen");
        press(palette, KeyEvent.KEYCODE_DPAD_DOWN);
        waitForSynonyms(palette);
        assertEquals(LauncherToolRegistry.TOOL_TERMINAL_RESET, rows(palette).get(0).toolName);

        press(palette, KeyEvent.KEYCODE_ENTER);

        assertEquals(0, resets);
    }

    @Test
    public void aResetTypedByNameRunsFromEnterAsBefore() throws InterruptedException {
        press(search("reset term"), KeyEvent.KEYCODE_ENTER);
        assertEquals(1, resets);
    }

    @Test
    public void aCloseFoundByASynonymAsksFirst() throws InterruptedException {
        press(search("quit shell"), KeyEvent.KEYCODE_ENTER);
        assertEquals(1, host.confirmsAsked.size());
    }

    /** A synonym for another action that ends or wipes something has to be one of these two. */
    @Test
    public void everySynonymActionThatThrowsSomethingAwayAsksOrWaits() {
        for (String tool : CommandPaletteSynonyms.load(host.context()).keySet()) {
            if (!tool.matches(".*(close|kill|delete|remove|reset|restart|clear).*")) continue;
            LauncherToolRegistry.ToolRisk risk =
                LauncherToolRegistry.getInstance().getTool(tool).risk;
            assertTrue(tool, risk == LauncherToolRegistry.ToolRisk.HIGH
                || risk == LauncherToolRegistry.ToolRisk.CRITICAL
                || CommandPaletteExtras.needsTap(new CommandPaletteFilter.Entry(tool, "", "", "",
                    java.util.Collections.<String>emptyList(), true, null, false, risk)));
        }
    }

    /** Typed letter by letter, a shell's plugin would close the bracket and leave the line open. */
    @Test
    public void aCommandForTheShellGoesInAsAPaste() {
        StringBuilder written = new StringBuilder();
        class Shell extends TerminalSession {
            final com.termux.terminal.TerminalEmulator emulator =
                new com.termux.terminal.TerminalEmulator(this, false, 40, 10, 10, 20, 100, null);

            Shell() {
                super("/bin/sh", "/", new String[0], new String[0], 100, null);
            }

            @Override public com.termux.terminal.TerminalEmulator getEmulator() { return emulator; }

            @Override public void onColorsChanged() { }

            @Override public void write(byte[] data, int offset, int count) {
                written.append(new String(data, offset, count, java.nio.charset.StandardCharsets.UTF_8));
            }
        }
        Shell shell = new Shell();
        byte[] asks = "\033[?2004h".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        shell.emulator.append(asks, asks.length);
        host.session = shell;
        press(typed("!echo '["), KeyEvent.KEYCODE_ENTER);
        assertEquals("\033[200~echo '[\033[201~\r", written.toString());
    }
}
