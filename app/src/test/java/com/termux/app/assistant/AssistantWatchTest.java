package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;

import com.termux.app.assistant.face.BotDirector.Bearing;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalOutput;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Where the small face looks while a command runs: calm, and at what matters. */
@RunWith(RobolectricTestRunner.class)
public class AssistantWatchTest {
    private final TerminalEmulator screen = new TerminalEmulator(new TerminalOutput() {
        @Override public void write(byte[] data, int offset, int count) { }
        @Override public void titleChanged(String oldTitle, String newTitle) { }
        @Override public void onCopyTextToClipboard(String text) { }
        @Override public void onPasteTextFromClipboard() { }
        @Override public void onBell() { }
        @Override public void onColorsChanged() { }
    }, false, 48, 10, 10, 20, 2000, null);
    private final List<Float> rows = new ArrayList<>();
    private final List<Bearing> bearings = new ArrayList<>();
    private boolean up;
    private final AssistantWatch watch = new AssistantWatch(new AssistantWatch.Face() {
        @Override public void lookAt(float col, float row) {
            rows.add(row);
            up = false;
        }

        @Override public void lookUp() {
            up = true;
        }

        @Override public void show(@NonNull Bearing bearing) {
            if (bearings.isEmpty() || bearings.get(bearings.size() - 1) != bearing) bearings.add(bearing);
        }
    });

    private void print(String text) {
        byte[] bytes = text.replace("\n", "\r\n").getBytes(StandardCharsets.UTF_8);
        screen.append(bytes, bytes.length);
    }

    private static AssistantJob.Step step(AssistantJob.State state, Integer exit) {
        return AssistantJob.NONE.with("npm run build", AssistantJob.State.RUNNING, null, 0, false).lastBecame(state, exit, "").last();
    }

    /** Ten lines a second scroll by for {@code seconds}; how often the eyes went back down. */
    private int watchScroll(int seconds) {
        int down = 0;
        for (int i = 0; i < seconds * 10; i++) {
            print("\ntransforming page " + i);
            if (i % 3 == 0) watch.look(screen, 100L * i);
        }
        for (int i = 1; i < rows.size(); i++) if (rows.get(i) > rows.get(i - 1)) down++;
        return down;
    }

    @Test
    public void itKeepsToALineWhileItScrollsUpAndGoesDownSeldom() {
        print("$ npm run build");
        watch.onStep(step(AssistantJob.State.RUNNING, null), screen, 0L);
        int down = watchScroll(12);
        assertTrue("went down " + down + " times in 12 s", down >= 4 && down <= 13);
        int follows = 0;
        for (int i = 1; i < rows.size(); i++) if (rows.get(i) < rows.get(i - 1)) follows++;
        assertTrue("follows a line up", follows >= down);
    }

    @Test
    public void whatWentWrongTakesItsEyesAndItsMood() {
        print("$ npm run build\none\nERROR in keys.md\n  see line 41\n$ ");
        watch.onStep(step(AssistantJob.State.RUNNING, null), screen, 0L);
        watch.onStep(step(AssistantJob.State.DONE, 1), screen, 2000L);
        assertEquals(2f, rows.get(rows.size() - 1), 0f);
        assertEquals(Bearing.CONCERN, bearings.get(bearings.size() - 1));
        // The next command is met with a thought, which passes.
        watch.onStep(step(AssistantJob.State.RUNNING, null), screen, 5000L);
        assertEquals(Bearing.PONDER, bearings.get(bearings.size() - 1));
        watch.look(screen, 5000L + AssistantWatch.PONDER_MS);
        assertEquals(Bearing.WATCH, bearings.get(bearings.size() - 1));
    }

    @Test
    public void aStillScreenKeepsItStill() {
        print("$ sleep 60");
        watch.onStep(step(AssistantJob.State.RUNNING, null), screen, 0L);
        int looks = rows.size();
        for (long t = 300; t < 60_000; t += 300) watch.look(screen, t);
        assertEquals(looks, rows.size());
    }

    @Test
    public void itLooksUpToAskAndAtTheEnd() {
        print("$ ls\na\n$ ");
        watch.onStep(step(AssistantJob.State.ASKING, null), screen, 0L);
        assertTrue(up);
        watch.onStep(step(AssistantJob.State.RUNNING, null), screen, 100L);
        assertFalse(up);
        watch.onStep(step(AssistantJob.State.DONE, 0), screen, 200L);
        watch.onEnd();
        assertTrue(up);
        assertEquals(Bearing.CONTENT, bearings.get(bearings.size() - 1));
    }
}
