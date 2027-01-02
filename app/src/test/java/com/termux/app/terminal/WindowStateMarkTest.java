package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import com.termux.terminal.ProgramStatus;

import org.junit.Test;

/** A window's state mark (#488): which signal draws which mark, and which wins. */
public class WindowStateMarkTest {

    @Test
    public void askingWinsOverFinished() {
        assertEquals(WindowStateMark.NONE, WindowStateMark.of(false, false));
        assertEquals(WindowStateMark.FINISHED, WindowStateMark.of(false, true));
        assertEquals(WindowStateMark.ATTENTION, WindowStateMark.of(true, false));
        assertEquals(WindowStateMark.ATTENTION, WindowStateMark.of(true, true));
    }

    @Test
    public void aWindowOfSeveralPanesWearsItsMostUrgentMark() {
        assertEquals(WindowStateMark.ATTENTION,
            WindowStateMark.fold(WindowStateMark.FINISHED, WindowStateMark.ATTENTION));
        assertEquals(WindowStateMark.ATTENTION,
            WindowStateMark.fold(WindowStateMark.ATTENTION, WindowStateMark.NONE));
        assertEquals(WindowStateMark.FINISHED,
            WindowStateMark.fold(WindowStateMark.NONE, WindowStateMark.FINISHED));
        assertEquals(WindowStateMark.NONE, WindowStateMark.fold(WindowStateMark.NONE, WindowStateMark.NONE));
    }

    @Test
    public void aProgramReportingDoneFinishesAndWorkingAgainUnfinishes() {
        assertEquals(Boolean.TRUE, WindowStateMark.finishedBy(ProgramStatus.State.DONE));
        assertEquals(Boolean.FALSE, WindowStateMark.finishedBy(ProgramStatus.State.WORKING));
        assertEquals(Boolean.FALSE, WindowStateMark.finishedBy(ProgramStatus.State.BLOCKED));
        assertNull("idle says nothing new", WindowStateMark.finishedBy(ProgramStatus.State.IDLE));
        assertNull("an error is not a finish", WindowStateMark.finishedBy(ProgramStatus.State.ERROR));
    }
}
