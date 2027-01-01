package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.os.Build;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalOutput;
import com.termux.view.TerminalView;
import com.termux.view.TerminalViewClient;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The Workspace cursor on the chrome: a left press there is a finger's touch handed to the desktop
 * (down, moves, up; a cancel when the mode goes off), a right click does a long press's work at
 * once, a sideways scroll pans the columns, and a press on a pane's body still goes to the pane.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class WorkspaceTrackpadTest {

    /** Pane 1 at 0..400 × 0..1000 with its pill at its top middle, a gap's strip at 400..424, pane 2 beyond. */
    private static final float GAP_X = 412f;
    private static final float GAP_Y = 500f;
    private static final float PILL_X = 200f;
    private static final float PILL_Y = 6f;

    private final List<String> calls = new ArrayList<>();
    private WorkspaceTrackpad trackpad;
    private WorkspaceCursor cursor;
    private boolean pickUpTakes = true;
    @Nullable private View content;
    private android.widget.FrameLayout room;

    @Before public void setUp() {
        cursor = new WorkspaceCursor(RuntimeEnvironment.getApplication());
        trackpad = new WorkspaceTrackpad(new FakeDesk(), cursor);
        trackpad.setActive(true);
    }

    @Test public void aLeftPressOnAGapIsAFingersTouchToItsRelease() {
        trackpad.warpForTest(GAP_X, GAP_Y);
        trackpad.button(TrackpadGesture.LEFT, true, 100L);
        trackpad.moveForTest(GAP_X + 50f, GAP_Y, 116L);
        trackpad.moveForTest(GAP_X + 80f, GAP_Y + 10f, 132L);
        trackpad.button(TrackpadGesture.LEFT, false, 148L);

        assertEquals(Arrays.asList("touch down 412,500", "touch move 462,500", "touch move 492,510",
            "touch up 492,510"), calls);
    }

    @Test public void aClickOnAPillIsATapThere() {
        trackpad.warpForTest(PILL_X, PILL_Y);
        trackpad.button(TrackpadGesture.LEFT, true, 100L);
        trackpad.button(TrackpadGesture.LEFT, false, 100L);

        assertEquals(Arrays.asList("touch down 200,6", "touch up 200,6"), calls);
    }

    @Test public void theModeGoingOffMidTouchCancelsIt() {
        trackpad.warpForTest(GAP_X, GAP_Y);
        trackpad.button(TrackpadGesture.LEFT, true, 100L);
        trackpad.moveForTest(GAP_X + 30f, GAP_Y, 116L);
        trackpad.setActive(false);
        trackpad.button(TrackpadGesture.LEFT, false, 148L);

        assertEquals(Arrays.asList("touch down 412,500", "touch move 442,500", "touch cancel 442,500"), calls);
    }

    @Test public void aPressOnAPanesBodyStillGoesToThePane() {
        trackpad.warpForTest(100f, 500f);
        trackpad.button(TrackpadGesture.LEFT, true, 100L);
        trackpad.button(TrackpadGesture.LEFT, false, 116L);

        assertEquals(Arrays.asList("press 1"), calls);
    }

    /** A terminal on the screen whose program listens to the mouse; {@code written} is what the program hears. */
    private TerminalView listeningTerminal(java.io.ByteArrayOutputStream written) {
        TerminalView terminal = new TerminalView(RuntimeEnvironment.getApplication(), null);
        terminal.setTerminalViewClient((TerminalViewClient) java.lang.reflect.Proxy.newProxyInstance(
            TerminalViewClient.class.getClassLoader(), new Class<?>[] {TerminalViewClient.class},
            (proxy, method, args) -> method.getName().equals("onLinkTap") && calls.add("link") ? null
                : method.getReturnType() == boolean.class ? (Object) false
                : method.getReturnType() == int.class ? (Object) 0 : null));
        terminal.setTextSize(24);
        android.app.Activity activity = org.robolectric.Robolectric.buildActivity(android.app.Activity.class)
            .setup().get();
        room = new android.widget.FrameLayout(activity);
        activity.setContentView(room);
        room.addView(terminal);
        terminal.layout(0, 0, 400, 1000);
        terminal.mEmulator = new TerminalEmulator(new TerminalOutput() {
            @Override public void write(byte[] data, int offset, int count) { written.write(data, offset, count); }
            @Override public void titleChanged(String oldTitle, String newTitle) { }
            @Override public void onCopyTextToClipboard(String text) { }
            @Override public void onPasteTextFromClipboard() { }
            @Override public void onBell() { }
            @Override public void onColorsChanged() { }
        }, false, 25, 30, 14, 28, 100, null);
        byte[] mouse = "\u001b[?1002h\u001b[?1006h".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        terminal.mEmulator.append(mouse, mouse.length);
        return terminal;
    }

    /** What the program heard of the buttons: M for a press, m for a lift; a drag's moves are left out. */
    private static String buttons(java.io.ByteArrayOutputStream written) {
        StringBuilder out = new StringBuilder();
        for (String each : written.toString().split("\u001b\\[<"))
            if (each.startsWith("0;")) out.append(each.charAt(each.length() - 1));
        return out.toString();
    }

    /** A key took the user to another Workspace while the button was held: its program hears that it came up. */
    @Test public void aHeldButtonComesUpInAPaneThatLeftTheScreen() {
        java.io.ByteArrayOutputStream written = new java.io.ByteArrayOutputStream();
        TerminalView terminal = listeningTerminal(written);
        content = terminal;
        for (boolean kept : new boolean[] {false, true}) {
            written.reset();
            trackpad.warpForTest(200f, 500f);
            trackpad.button(TrackpadGesture.LEFT, true, 100L);
            trackpad.moveForTest(220f, 520f, 116L);
            assertEquals("M", buttons(written));
            room.removeView(terminal);
            content = kept ? terminal : null;
            trackpad.moveForTest(260f, 560f, 132L);
            trackpad.button(TrackpadGesture.LEFT, false, 148L);
            assertEquals("Mm", buttons(written));
            room.addView(terminal);
            content = terminal;
            trackpad.button(TrackpadGesture.LEFT, false, 164L);
            assertEquals("it comes up once", "Mm", buttons(written));
        }
    }

    /** Its view shows another pane by then: that one's program held nothing. */
    @Test public void aViewThatShowsAnotherProgramByThenHearsNothing() {
        java.io.ByteArrayOutputStream written = new java.io.ByteArrayOutputStream();
        TerminalView terminal = listeningTerminal(written);
        content = terminal;
        trackpad.warpForTest(200f, 500f);
        trackpad.button(TrackpadGesture.LEFT, true, 100L);
        content = null;
        java.io.ByteArrayOutputStream other = new java.io.ByteArrayOutputStream();
        terminal.mEmulator = listeningTerminal(other).mEmulator;
        trackpad.button(TrackpadGesture.LEFT, false, 148L);
        assertEquals("", other.toString());
    }

    /** What is not a terminal hears a mouse's touch: its lift where it stands, a cancel once it is gone. */
    @Test public void aHeldButtonComesUpInAWindowThatLeftTheScreen() {
        android.app.Activity activity = org.robolectric.Robolectric.buildActivity(android.app.Activity.class).setup().get();
        room = new android.widget.FrameLayout(activity);
        activity.setContentView(room);
        List<String> heard = new ArrayList<>();
        View window = new View(activity);
        window.setOnTouchListener((v, e) -> heard.add(MotionEvent.actionToString(e.getActionMasked()).substring(7) + " " + e.getButtonState()));
        room.addView(window);
        content = window;
        press(200f, 500f);
        assertEquals(Arrays.asList("DOWN 1", "UP 0"), heard);

        heard.clear();
        trackpad.warpForTest(200f, 500f);
        trackpad.button(TrackpadGesture.LEFT, true, 100L);
        room.removeView(window);
        content = null;
        trackpad.button(TrackpadGesture.LEFT, false, 148L);
        assertEquals(Arrays.asList("DOWN 1", "CANCEL 0"), heard);
    }

    /** A press on a link opens it when it is lifted, and not when Android takes the touch away. */
    @Test public void aPressThatIsTakenAwayIsNoClick() {
        TerminalView terminal = listeningTerminal(new java.io.ByteArrayOutputStream());
        content = terminal;
        byte[] text = "\u001b[?1002l\u001b[2J\u001b[Hhttps://example.com".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        terminal.mEmulator.append(text, text.length);
        terminal.setUrlTapEnabled(true);
        float x = 0f;
        while (x < 400f && !terminal.workspacePointerOverLink(x, 20f)) x++;
        trackpad.warpForTest(x + 2f, 20f);
        long time = 1000L;
        for (int end : new int[] {MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP}) {
            touch(MotionEvent.ACTION_DOWN, 300f, 600f, time += 2000L);
            touch(MotionEvent.ACTION_UP, 300f, 600f, time += 30L);
            touch(MotionEvent.ACTION_DOWN, 300f, 600f, time += 80L);
            calls.clear();
            touch(end, 300f, 600f, time += 90L);
            assertEquals(end == MotionEvent.ACTION_UP ? Arrays.asList("link") : new ArrayList<String>(), calls);
        }
    }

    /** Presses, moves, panes that go and come back, and each way a touch ends: no button stays down. */
    @Test public void noButtonStaysDownOnceTheFingerIsGone() {
        java.io.ByteArrayOutputStream written = new java.io.ByteArrayOutputStream();
        TerminalView terminal = listeningTerminal(written);
        content = terminal;
        long time = 1000L;
        for (int seed = 0; seed < 400; seed++) {
            java.util.Random random = new java.util.Random(seed);
            StringBuilder said = new StringBuilder("seed " + seed + ":");
            written.reset();
            trackpad.warpForTest(200f, 500f);
            // A tap, and the finger down again at once: the left button is held.
            touch(MotionEvent.ACTION_DOWN, 300f, 600f, time += 2000L);
            touch(MotionEvent.ACTION_UP, 300f, 600f, time += 30L);
            touch(MotionEvent.ACTION_DOWN, 300f, 600f, time += 80L);
            assertEquals(said.toString(), "MmM", buttons(written));
            for (int step = random.nextInt(6); step > 0; step--) {
                int what = random.nextInt(4);
                if (what == 0 && terminal.getParent() != null) {
                    room.removeView(terminal);
                    if (random.nextBoolean()) content = null;
                    said.append(" leaves");
                } else if (what == 1 && terminal.getParent() == null) {
                    room.addView(terminal);
                    content = terminal;
                    said.append(" returns");
                } else {
                    touch(MotionEvent.ACTION_MOVE, 300f + random.nextInt(60), 600f + random.nextInt(60), time += 16L);
                    said.append(" move");
                }
            }
            int end = random.nextInt(3);
            said.append(end == 0 ? " lifted" : end == 1 ? " taken" : " mode off");
            if (end == 2) trackpad.setActive(false);
            else touch(end == 0 ? MotionEvent.ACTION_UP : MotionEvent.ACTION_CANCEL, 300f, 600f, time += 16L);
            trackpad.setActive(true);
            assertEquals(said.toString(), "MmMm", buttons(written));
            if (terminal.getParent() == null) room.addView(terminal);
            content = terminal;
        }
    }

    private void touch(int action, float x, float y, long time) {
        MotionEvent event = MotionEvent.obtain(time, time, action, x, y, 0);
        trackpad.onTouch(event);
        event.recycle();
    }

    /** On a bent picture the click goes to the cell that shows under the cursor, as a finger's does. */
    @Test public void aClickOnABentTerminalPressesTheCellShownThere() {
        java.io.ByteArrayOutputStream written = new java.io.ByteArrayOutputStream();
        TerminalView terminal = listeningTerminal(written);
        int[] shownAt = {200, 500};
        TerminalView.PictureMap map = new TerminalView.PictureMap() {
            @Override public void shown(@NonNull float[] point) { }
            @Override public void source(@NonNull float[] point) {
                assertEquals(40f, point[0], 0f);
                assertEquals(60f, point[1], 0f);
                point[0] = shownAt[0];
                point[1] = shownAt[1];
            }
        };
        content = terminal;
        press(200f, 500f);
        String flat = written.toString();
        assertTrue(flat, flat.startsWith("\u001b[<0;"));

        written.reset();
        terminal.setPictureMap(map);
        press(40f, 60f);
        assertEquals("the cell drawn there", flat, written.toString());
    }

    private void press(float x, float y) {
        trackpad.warpForTest(x, y);
        trackpad.button(TrackpadGesture.LEFT, true, 100L);
        trackpad.button(TrackpadGesture.LEFT, false, 116L);
    }

    @Test public void aRightClickOnAPillLiftsItAndTheNextClickPutsItDown() {
        trackpad.warpForTest(PILL_X, PILL_Y);
        trackpad.button(TrackpadGesture.RIGHT, true, 100L);
        trackpad.button(TrackpadGesture.RIGHT, false, 100L);
        assertTrue(trackpad.carrying());
        assertEquals(CursorShape.GRABBING, cursor.shape());

        trackpad.moveForTest(600f, 300f, 200L);
        trackpad.button(TrackpadGesture.LEFT, true, 300L);
        trackpad.button(TrackpadGesture.LEFT, false, 300L);

        assertEquals("the long press's lift, the cursor's carry, the click's drop; no touch",
            Arrays.asList("pickUp 1 at 200", "carry 600,300", "drop 600,300"), calls);
        assertFalse(trackpad.carrying());
    }

    @Test public void aSidewaysScrollOverAGapPansTheColumnsAndAnUpAndDownOneDoesNothing() {
        trackpad.warpForTest(GAP_X, GAP_Y);
        trackpad.scroll(0f, 30f, 100L);
        trackpad.scroll(0f, 0f, 116L);
        assertTrue("up and down over the chrome does nothing", calls.isEmpty());

        trackpad.scroll(20f, 0f, 200L);
        trackpad.scroll(5f, 3f, 216L);
        trackpad.scroll(0f, 0f, 232L);

        assertEquals(Arrays.asList("pan 20", "pan 5", "panEnded"), calls);
    }

    @Test public void theShapeTellsWhatAPressDoes() {
        trackpad.warpForTest(GAP_X, GAP_Y);
        assertEquals(CursorShape.RESIZE_EW, cursor.shape());
        trackpad.warpForTest(PILL_X, PILL_Y);
        assertEquals(CursorShape.GRAB, cursor.shape());
        trackpad.warpForTest(100f, 500f);
        assertEquals(CursorShape.DEFAULT, cursor.shape());
    }

    private final class FakeDesk implements WorkspaceTrackpad.Desk {
        @Override public void fillScene(@NonNull CursorTarget.Scene scene) {
            scene.clear();
            scene.addPane(1L, 0f, 0f, 400f, 1000f);
            scene.addPane(2L, 424f, 0f, 824f, 1000f);
            scene.addHeader(1L, 160f, 0f, 240f, 12f, 0f, 0f);
            scene.addGap(400f, 0f, 424f, 1000f, true);
        }

        @Override public void cursorArea(@NonNull float[] out) {
            out[0] = 0f;
            out[1] = 0f;
            out[2] = 1000f;
            out[3] = 2000f;
        }

        @Nullable @Override public View contentOf(long paneId) {
            return content;
        }

        @Override public int headerPartAt(long paneId, float localX) {
            return TabStripLayout.ON_GRIP;
        }

        @Override public void pointerTouch(int action, float x, float y, long time) {
            String name = action == MotionEvent.ACTION_DOWN ? "down" : action == MotionEvent.ACTION_MOVE ? "move"
                : action == MotionEvent.ACTION_UP ? "up" : action == MotionEvent.ACTION_CANCEL ? "cancel" : "?";
            calls.add("touch " + name + " " + Math.round(x) + "," + Math.round(y));
        }

        @Override public void panColumns(float dx, long time) {
            calls.add("pan " + Math.round(dx));
        }

        @Override public void panColumnsEnded(long time) {
            calls.add("panEnded");
        }

        @Override public boolean carrying() {
            return false;
        }

        @Override public boolean pickUp(long paneId, float localX, float x, float y) {
            calls.add("pickUp " + paneId + " at " + Math.round(localX));
            return pickUpTakes;
        }

        @Override public void carryMoved(float x, float y) {
            calls.add("carry " + Math.round(x) + "," + Math.round(y));
        }

        @Override public void carryEnded(boolean drop, float x, float y) {
            calls.add((drop ? "drop " : "putBack ") + Math.round(x) + "," + Math.round(y));
        }

        @Override public void pressPane(long paneId) {
            calls.add("press " + paneId);
        }

        @Override public void locationInWindow(@NonNull int[] out) {
            out[0] = 0;
            out[1] = 0;
        }

        @Override public boolean isTerminal(long paneId) {
            return false;
        }

        @Override public boolean isLinux(long paneId) {
            return false;
        }
    }
}
