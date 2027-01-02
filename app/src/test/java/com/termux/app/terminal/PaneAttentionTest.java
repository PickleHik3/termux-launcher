package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.page.WindowStateMark;

import org.junit.Test;

import java.util.Collections;

/** Which panes are asking for the user: any cause holds it, focus or clearing drops it. */
public class PaneAttentionTest {

    @Test
    public void aPaneAsksWhileAnyCauseHolds() {
        PaneAttention attention = new PaneAttention();
        attention.set(1, PaneAttention.Cause.BELL, true);
        attention.set(1, PaneAttention.Cause.BLOCKED, true);
        attention.set(1, PaneAttention.Cause.BELL, false);
        assertTrue("still blocked", attention.isSet(1));
        attention.set(1, PaneAttention.Cause.BLOCKED, false);
        assertFalse(attention.isSet(1));
    }

    @Test
    public void theListenerHearsOnlyTheFlips() {
        PaneAttention attention = new PaneAttention();
        int[] calls = {0};
        attention.setListener(id -> calls[0]++);
        attention.set(2, PaneAttention.Cause.BELL, true);
        attention.set(2, PaneAttention.Cause.PROGRESS_ERROR, true);
        assertEquals("a second cause is not news", 1, calls[0]);
        attention.clear(2);
        assertEquals(2, calls[0]);
        attention.clear(2);
        assertEquals("clearing nothing is silent", 2, calls[0]);
    }

    @Test
    public void retainForgetsDeadPanes() {
        PaneAttention attention = new PaneAttention();
        attention.set(3, PaneAttention.Cause.BELL, true);
        attention.retain(Collections.<Integer>emptySet());
        assertFalse(attention.isSet(3));
    }

    @Test
    public void aLinuxWindowsUrgencyIsOneCauseAnsweredByClear() {
        PaneAttention attention = new PaneAttention();
        int[] calls = {0};
        attention.setListener(id -> calls[0]++);
        attention.set(7, PaneAttention.Cause.URGENT, true);
        assertTrue(attention.isSet(7));
        attention.set(7, PaneAttention.Cause.URGENT, true);
        assertEquals("asking twice is not news", 1, calls[0]);
        attention.clear(7);
        assertFalse(attention.isSet(7));
        assertEquals(2, calls[0]);
    }

    @Test
    public void aFinishedPaneIsMarkedButNotAsking() {
        PaneAttention attention = new PaneAttention();
        attention.setFinished(4, true);
        assertFalse("finished is no request: the rim does not glow", attention.isSet(4));
        assertEquals(WindowStateMark.FINISHED, attention.mark(4));
        attention.set(4, PaneAttention.Cause.BELL, true);
        assertEquals("asking wins", WindowStateMark.ATTENTION, attention.mark(4));
        attention.set(4, PaneAttention.Cause.BELL, false);
        assertEquals(WindowStateMark.FINISHED, attention.mark(4));
        assertEquals(WindowStateMark.NONE, attention.mark(5));
    }

    @Test
    public void focusingThePaneClearsBothMarks() {
        PaneAttention attention = new PaneAttention();
        attention.setFinished(6, true);
        attention.set(6, PaneAttention.Cause.BLOCKED, true);
        attention.clear(6);
        assertEquals(WindowStateMark.NONE, attention.mark(6));
        attention.setFinished(8, true);
        attention.retain(Collections.<Integer>emptySet());
        assertEquals("a gone pane keeps no mark", WindowStateMark.NONE, attention.mark(8));
    }

    @Test
    public void theListenerHearsEveryChangeOfMark() {
        PaneAttention attention = new PaneAttention();
        int[] calls = {0};
        attention.setListener(id -> calls[0]++);
        attention.setFinished(9, true);
        assertEquals(1, calls[0]);
        attention.setFinished(9, true);
        assertEquals("finishing twice is not news", 1, calls[0]);
        attention.set(9, PaneAttention.Cause.BELL, true);
        assertEquals(2, calls[0]);
        attention.setFinished(9, false);
        assertEquals("asking still wins: the mark did not change", 2, calls[0]);
        attention.setFinished(9, true);
        attention.set(9, PaneAttention.Cause.BELL, false);
        assertEquals("attention gone, finished shows", 3, calls[0]);
        attention.clear(9);
        assertEquals(4, calls[0]);
        attention.clear(9);
        assertEquals(4, calls[0]);
    }
}
