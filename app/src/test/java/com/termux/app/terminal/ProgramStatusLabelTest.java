package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;

import com.termux.terminal.ProgramStatus;
import com.termux.terminal.ProgramStatusStore;

import org.junit.Test;

public class ProgramStatusLabelTest {

    // The library's numbers: idle 0, working 1, done 2, blocked 3, error 4.
    private static final int IDLE = 0, WORKING = 1, DONE = 2, BLOCKED = 3, ERROR = 4;

    private static ProgramStatus record(int state, int progress, String id, String app, String title) {
        ProgramStatusStore store = new ProgramStatusStore();
        store.apply(state, 0, progress, id, app, title, "");
        return store.get(id);
    }

    @Test
    public void oneLineCutsAndFlattens() {
        assertEquals("a b", ProgramStatusLabel.oneLine("a\nb", 200));
        assertEquals("", ProgramStatusLabel.oneLine(null, 200));
        assertEquals("abc…", ProgramStatusLabel.oneLine("abcdef", 3));
    }

}
