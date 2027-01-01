package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.Rect;
import android.os.Build;
import android.os.Looper;
import android.view.KeyEvent;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.util.ReflectionHelpers;

import java.util.ArrayList;
import java.util.List;

/**
 * The command palette as the Trmx control bar's search opens it (Trmx decisions 2026-11-28),
 * driven through its hosts alone: it opens on its list with All apps first, pairs with the keyboard
 * it raised, wears the glass the Trmx host gives it, keeps one height while typing, and its rows
 * run through the Trmx host.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w411dp-h891dp")
@ConscryptMode(ConscryptMode.Mode.OFF)
public class CommandPaletteControlBarTest {

    @Test
    public void theBarsSearchOpensOnItsListWithAllAppsFirst() {
        FakeCommandPaletteHost host = hostWithViews();
        TerminalCommandPaletteController palette = new TerminalCommandPaletteController(host, () -> "");
        RecordingTrmxHost trmx = new RecordingTrmxHost();
        palette.setTrmxHost(trmx);

        palette.toggle();

        assertTrue(palette.isOpen());
        List<CommandPaletteFilter.Entry> entries = rowEntries(palette);
        CommandPaletteFilter.Entry first = firstEntry(entries);
        assertEquals(CommandPaletteTrmxSet.TOOL_ALL_APPS, first.toolName);
        assertEquals("Open the drawer", first.shortcutLabel());
        assertEquals("the focus starts on All apps", entries.indexOf(first), (int) focus(palette));

        // Enter on it opens the drawer through the Trmx host, and the palette goes.
        assertTrue(palette.handleHardwareKey(KeyEvent.KEYCODE_ENTER,
            new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER)));
        assertFalse(palette.isOpen());
        assertEquals(1, trmx.drawers);
    }

    /** Up walks the lines away from the best match, Down back to it, and then Left and Right along one. */
    @Test
    public void theArrowsWalkTheTilesFromTheBestMatch() {
        FakeCommandPaletteHost host = hostWithViews();
        TerminalCommandPaletteController palette = new TerminalCommandPaletteController(host, () -> "");
        palette.setTrmxHost(new RecordingTrmxHost());
        palette.toggle();
        // The actions, which this host has more than one of.
        palette.handleSoftKeyboardCodePoint('>', false);
        int best = focus(palette);

        // Something is typed: Left and Right are the caret's until Up or Down is pressed.
        press(palette, KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals(best, (int) focus(palette));
        press(palette, KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals("nothing nearer than the best match", best, (int) focus(palette));
        press(palette, KeyEvent.KEYCODE_DPAD_UP);
        int above = focus(palette);
        assertTrue("Up takes a later tile", above > best);
        press(palette, KeyEvent.KEYCODE_DPAD_DOWN);
        press(palette, KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals("Right goes along the line", best + 1, (int) focus(palette));
        // Typing gives them back to the caret.
        palette.handleSoftKeyboardCodePoint('s', false);
        int first = focus(palette);
        press(palette, KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals(first, (int) focus(palette));
    }

    @Test
    public void aSecondTapPutsItAwayAndTheKeyboardItRaisedGoesWithIt() {
        FakeCommandPaletteHost host = hostWithViews();
        TerminalCommandPaletteController palette = new TerminalCommandPaletteController(host, () -> "");
        RecordingTrmxHost trmx = new RecordingTrmxHost();
        trmx.raises = true;
        palette.setTrmxHost(trmx);

        palette.toggle();
        assertFalse("it waits a frame for the keyboard it raised", palette.isOpen());
        trmx.raises = false;
        palette.toggle();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertTrue(palette.isOpen());
        assertEquals(0, trmx.lowers);

        palette.toggle();

        assertFalse(palette.isOpen());
        assertEquals(1, trmx.lowers);
        palette.dismissImmediately();
        assertEquals("lowered once", 1, trmx.lowers);
    }

    @Test
    public void aKeyboardAlreadyUpStaysUp() {
        FakeCommandPaletteHost host = hostWithViews();
        TerminalCommandPaletteController palette = new TerminalCommandPaletteController(host, () -> "");
        RecordingTrmxHost trmx = new RecordingTrmxHost();
        palette.setTrmxHost(trmx);

        palette.toggle();
        palette.collapse();

        assertEquals(0, trmx.lowers);
    }

    @Test
    public void itWearsTheTrmxHostsGlassAndV1sPaletteKeepsTheKeyboards() {
        FakeCommandPaletteHost host = hostWithViews();
        TerminalCommandPaletteController palette = new TerminalCommandPaletteController(host, () -> "");
        RecordingTrmxHost trmx = new RecordingTrmxHost();
        trmx.material = new CommandPaletteTrmxHost.Material(0xFF102030, 200, 12, 30f);
        palette.setTrmxHost(trmx);

        palette.toggle();
        CommandPaletteView view = ReflectionHelpers.getField(palette, "mView");
        assertEquals(200, (int) ReflectionHelpers.<Integer>getField(view, "mGlassAlpha"));
        assertEquals(0xFF102030, (int) ReflectionHelpers.<Integer>getField(view, "mGlassBase"));
        assertEquals("Global's Corners, not the palette's own setting", 30f,
            ReflectionHelpers.<Float>getField(palette, "mOpenRadiusPx"), 0f);
        assertEquals("v1's Corners are not read from the bar", 0, host.cornersReads);
        palette.dismissImmediately();

        // Off Trmx the same host has no material: the palette stands on its own glass.
        trmx.material = null;
        palette.show();
        assertEquals(CommandPaletteView.DEFAULT_GLASS_ALPHA,
            (int) ReflectionHelpers.<Integer>getField(view, "mGlassAlpha"));
    }

    /**
     * Review P2: under Trmx the glass is the glass service's panel whatever it is granted; v1's
     * frost (its own radius) is never asked for, and the stored frame stands beneath at Global's
     * blur without putting the panel's surface away.
     */
    @Test
    public void theStoredFrameStandsAtGlobalsBlurAndNeverClosesThePanel() {
        FakeCommandPaletteHost host = hostWithViews();
        ImageView frost = new ImageView(host.context());
        frost.setId(R.id.command_palette_wallpaper_backdrop);
        ((FrameLayout) host.viewRoot.findViewById(R.id.command_palette_host)).addView(frost, 0);
        host.frostLays = true;
        TerminalCommandPaletteController palette = new TerminalCommandPaletteController(host, () -> "");
        RecordingTrmxHost trmx = new RecordingTrmxHost();
        trmx.material = new CommandPaletteTrmxHost.Material(0xFF102030, 200, 12, 30f);
        palette.setTrmxHost(trmx);

        palette.toggle();

        assertEquals("v1's frost is not the Trmx palette's", 0, host.v1FrostCalls);
        assertEquals(java.util.Collections.singletonList(12), host.frostBlursDp);
        assertEquals("the panel's surface stays up over the stored frame", android.view.View.VISIBLE,
            host.viewRoot.findViewById(R.id.command_palette_blur).getVisibility());
        palette.dismissImmediately();

        // v1's palette (no material off Trmx) keeps v1's frost.
        trmx.material = null;
        palette.show();
        assertEquals(1, host.v1FrostCalls);
    }

    @Test
    public void itStandsInTheDocksPlaceAndGrowsWithItsResults() {
        FakeCommandPaletteHost host = hostWithViews();
        TerminalCommandPaletteController palette = new TerminalCommandPaletteController(host, () -> "");
        RecordingTrmxHost trmx = new RecordingTrmxHost();
        FrameLayout paletteHost = host.viewRoot.findViewById(R.id.command_palette_host);
        int[] at = new int[2];
        paletteHost.getLocationOnScreen(at);
        int barTop = at[1] + paletteHost.getHeight() - 300;
        trmx.bar = new Rect(at[0], barTop, at[0] + paletteHost.getWidth(), barTop + 200);
        palette.setTrmxHost(trmx);

        palette.toggle();

        float anchor = ReflectionHelpers.<Float>getField(palette, "mAnchorY");
        assertTrue("the glass stands in the Dock's place, never below its foot",
            anchor <= paletteHost.getHeight() - 100);
        float height = target(palette);
        for (char c : "zzzz".toCharArray()) palette.handleSoftKeyboardCodePoint(c, false);
        // The empty query offers only a few most-used tiles; a query with no match shows its one
        // notice row, so the height follows the content either way and stays inside the room.
        assertTrue("the height follows the content", target(palette) > 0f);
        assertTrue("and stays inside the room above the bar", target(palette) <= anchor);
    }

    @Test
    public void underTrmxTheDoorsThatTypeOpenThePaletteWithWhatWasTyped() {
        FakeCommandPaletteHost host = hostWithViews();
        TerminalCommandPaletteController palette = new TerminalCommandPaletteController(host, () -> "");
        RecordingTrmxHost trmx = new RecordingTrmxHost();
        palette.setTrmxHost(trmx);

        palette.open("fi");
        assertTrue(palette.isOpen());
        assertEquals("fi", palette.query());
        palette.dismissImmediately();

        palette.open();
        assertTrue(palette.isOpen());
        palette.dismissImmediately();

        assertTrue(palette.openWithTypedText("g"));
        assertEquals("g", palette.query());
        palette.dismissImmediately();
    }

    @Test
    public void aKeyTypedOnTerlsHomeOpensThePaletteWithIt() {
        FakeCommandPaletteHost host = hostWithViews();
        TerminalCommandPaletteController palette = new TerminalCommandPaletteController(host, () -> "");
        RecordingTrmxHost trmx = new RecordingTrmxHost();
        palette.setTrmxHost(trmx);

        // Emulator, 094beada9: a printable key on Trmx's Home (keyboard not "always on", a v1
        // setting) went past the palette into the hidden shell.
        assertTrue(CommandPaletteHomeTyping.offer('g', false, true, false, palette));
        assertTrue(palette.isOpen());
        assertEquals("g", palette.query());
        assertFalse("open: the next key is the palette's own",
            CommandPaletteHomeTyping.offer('h', false, true, false, palette));
        palette.dismissImmediately();

        assertFalse("a Workspace in front keeps its keys",
            CommandPaletteHomeTyping.offer('g', false, false, false, palette));
        assertFalse("a chord is not text",
            CommandPaletteHomeTyping.offer('g', true, true, false, palette));
        assertFalse("a space is the caller's",
            CommandPaletteHomeTyping.offer(' ', false, true, false, palette));
        assertFalse(palette.isOpen());
    }

    @Test
    public void whatIsTypedWhileItWaitsForItsKeyboardIsInTheQuery() {
        TerminalCommandPaletteController palette = new TerminalCommandPaletteController(hostWithViews(), () -> "");
        RecordingTrmxHost trmx = new RecordingTrmxHost();
        trmx.raises = true;
        palette.setTrmxHost(trmx);
        assertFalse("shut, it takes nothing", palette.handleSoftKeyboardCodePoint('x', false));

        assertTrue(CommandPaletteHomeTyping.offer('g', false, true, false, palette));
        for (char typed : "o on".toCharArray())
            assertTrue(palette.handleSoftKeyboardCodePoint(typed, false));
        assertFalse("a chord is not text", palette.handleSoftKeyboardCodePoint('v', true));
        assertFalse(palette.isOpen());
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        assertTrue(palette.isOpen());
        assertEquals("go on", palette.query());
        palette.dismissImmediately();
        assertFalse(palette.handleSoftKeyboardCodePoint('x', false));
    }

    @Test
    public void anUnmatchedSearchReachesTheShellOnlyWhenAsked() {
        FakeCommandPaletteHost host = hostWithViews();
        TerminalCommandPaletteController palette = new TerminalCommandPaletteController(host, () -> "");
        RecordingTrmxHost trmx = new RecordingTrmxHost();
        palette.setTrmxHost(trmx);

        trmx.front = CommandPaletteDoor.Front.DISPLAY;
        // The space-bar swipe's tool, as the in-app keyboard over the Display hands it on.
        palette.toggle();
        assertTrue(palette.isOpen());
        typeAndEnter(palette, "zqxjvwq");
        assertTrue("no shell in front to offer", rowEntries(palette).stream().noneMatch(
            row -> row != null && TerminalCommandPalette.TOOL_RUN_IN_SHELL.equals(row.toolName)));
        palette.dismissImmediately();
        palette.toggle();
        typeAndEnter(palette, "!zqxjvwq");
        assertEquals("nothing is written behind the Display", 0, host.sessionAsks);
        palette.dismissImmediately();

        trmx.front = CommandPaletteDoor.Front.TERMINAL;
        palette.toggle();
        typeAndEnter(palette, "zqxjvwq");
        assertTrue("Enter alone runs nothing", palette.isOpen());
        assertEquals(0, host.sessionAsks);
        press(palette, KeyEvent.KEYCODE_DPAD_UP);
        press(palette, KeyEvent.KEYCODE_ENTER);
        assertFalse(palette.isOpen());
        assertEquals("Up, then Enter, goes to the shell", 1, host.sessionAsks);

        palette.toggle();
        type(palette, "zqxjvwq");
        press(palette, KeyEvent.KEYCODE_DPAD_UP);
        typeAndEnter(palette, "z");
        assertEquals("typing on takes the selection back off the shell", 1, host.sessionAsks);
        palette.dismissImmediately();

        palette.toggle();
        typeAndEnter(palette, "!zqxjvwq");
        assertEquals("a leading ! is a command", 2, host.sessionAsks);

        palette.toggle();
        type(palette, "!zqxjvwq");
        // A leader chord moves to the Display with the palette still up.
        trmx.front = CommandPaletteDoor.Front.DISPLAY;
        press(palette, KeyEvent.KEYCODE_ENTER);
        assertEquals("nothing is written to a shell gone out of sight", 2, host.sessionAsks);
        palette.dismissImmediately();

        trmx.front = CommandPaletteDoor.Front.TERMINAL;
        palette.toggle();
        type(palette, "zqxjvwq");
        for (int i = 0; i < rowEntries(palette).size(); i++) palette.onRowLongPressed(i);
        press(palette, KeyEvent.KEYCODE_ENTER);
        assertEquals("holding the row does not pick it", 2, host.sessionAsks);
        assertTrue(palette.isOpen());
    }

    private static void typeAndEnter(TerminalCommandPaletteController palette, String text) {
        type(palette, text);
        press(palette, KeyEvent.KEYCODE_ENTER);
    }

    private static void type(TerminalCommandPaletteController palette, String text) {
        for (int i = 0; i < text.length(); i++) palette.handleSoftKeyboardCodePoint(text.charAt(i), false);
    }

    private static void press(TerminalCommandPaletteController palette, int keyCode) {
        palette.handleHardwareKey(keyCode, new KeyEvent(KeyEvent.ACTION_DOWN, keyCode));
    }

    @Test
    public void overATerminalTheTerminalsRowsAreListedAndOverTheDisplayTheyAreNot() {
        FakeCommandPaletteHost host = hostWithViews();
        TerminalCommandPaletteController palette = new TerminalCommandPaletteController(host, () -> "");
        RecordingTrmxHost trmx = new RecordingTrmxHost();
        trmx.front = CommandPaletteDoor.Front.TERMINAL;
        palette.setTrmxHost(trmx);

        palette.toggle();
        assertTrue("a terminal pane in front lists the terminal's own actions",
            terminalOnlyRows(palette) > 0);
        palette.dismissImmediately();

        trmx.front = CommandPaletteDoor.Front.DISPLAY;
        palette.toggle();
        assertTrue(palette.isOpen());
        assertEquals("nothing over the Display acts on the hidden terminal", 0,
            terminalOnlyRows(palette));
        palette.dismissImmediately();
    }

    /** Emulator 12-26: typing "mouse" over the Display found nothing, though Trackpad works there. */
    @Test
    public void trackpadIsListedOverEveryWindowOfAWorkspaceAndNotOnHome() {
        TerminalCommandPaletteController palette = new TerminalCommandPaletteController(hostWithViews(), () -> "");
        RecordingTrmxHost trmx = new RecordingTrmxHost();
        palette.setTrmxHost(trmx);
        for (CommandPaletteDoor.Front front : CommandPaletteDoor.Front.values()) {
            trmx.front = front;
            assertTrue(front.name(), listsTrackpad(palette));
        }
        trmx.home = true;
        assertFalse("it does nothing on Home", listsTrackpad(palette));
    }

    private static boolean listsTrackpad(TerminalCommandPaletteController palette) {
        palette.toggle();
        List<CommandPaletteFilter.Entry> entries = ReflectionHelpers.getField(palette, "mEntries");
        boolean listed = entries.stream().anyMatch(entry -> "mouse.toggle".equals(entry.toolName));
        palette.dismissImmediately();
        return listed;
    }

    private static int terminalOnlyRows(TerminalCommandPaletteController palette) {
        List<CommandPaletteFilter.Entry> entries = ReflectionHelpers.getField(palette, "mEntries");
        int count = 0;
        for (CommandPaletteFilter.Entry entry : entries) {
            com.termux.launcherctl.LauncherToolRegistry.ToolMetadata tool =
                com.termux.launcherctl.LauncherToolRegistry.getInstance().getTool(entry.toolName);
            if (tool != null && tool.terminalOnly) count++;
        }
        return count;
    }

    private static float target(TerminalCommandPaletteController palette) {
        Object spring = ReflectionHelpers.getField(palette, "mHeight");
        return ReflectionHelpers.<Float>getField(spring, "target");
    }

    private static List<CommandPaletteFilter.Entry> rowEntries(TerminalCommandPaletteController palette) {
        return ReflectionHelpers.getField(palette, "mRowEntries");
    }

    private static Integer focus(TerminalCommandPaletteController palette) {
        return ReflectionHelpers.getField(palette, "mFocus");
    }

    @NonNull
    private static CommandPaletteFilter.Entry firstEntry(List<CommandPaletteFilter.Entry> entries) {
        for (CommandPaletteFilter.Entry entry : entries) if (entry != null) return entry;
        throw new AssertionError("no rows");
    }

    private static final class RecordingTrmxHost implements CommandPaletteTrmxHost {
        CommandPaletteDoor.Front front = CommandPaletteDoor.Front.OTHER;
        boolean home;
        boolean raises;
        int lowers;
        int drawers;
        @Nullable Material material;
        @Nullable Rect bar;
        final List<String> opened = new ArrayList<>();

        @Override public boolean raiseKeyboard() { return raises; }

        @NonNull @Override public CommandPaletteDoor.Front front() { return front; }

        @Override public boolean homeInFront() { return home; }

        @Override public void lowerKeyboard() { lowers++; }

        @Override public void openDrawer() { drawers++; }

        @Nullable @Override public Material material() { return material; }

        @Override public boolean barOnScreen(@NonNull Rect out) {
            if (bar == null) return false;
            out.set(bar);
            return true;
        }

        @Override public void open(@NonNull com.termux.app.launcher.model.LauncherAppEntry entry) {
            opened.add(entry.label);
        }
    }

    /** A host over the three views the palette binds, in a plain activity's window. */
    private static FakeCommandPaletteHost hostWithViews() {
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
        root.addView(paletteHost, new FrameLayout.LayoutParams(-1, -1));
        activity.setContentView(root);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        FakeCommandPaletteHost host = new FakeCommandPaletteHost(activity);
        host.viewRoot = root;
        return host;
    }
}
