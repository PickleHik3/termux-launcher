package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** How tall the chat stands in the Dock: every height the Dock takes sizes the terminals over it anew. */
public class AssistantDockFitTest {

    private final AssistantDockFit fit = new AssistantDockFit();

    @Test
    public void whileAnAnswerIsWrittenItGrowsAFewLinesAtOnceAndNeverGoesDown() {
        assertEquals("it opens at what there is", 130, fit.next(130, 900, 60, true));
        assertEquals("a line more: room for a few", 190, fit.next(140, 900, 60, true));
        assertEquals("the next lines are in it already", 190, fit.next(188, 900, 60, true));
        assertEquals("a line that is shown another way", 190, fit.next(120, 900, 60, true));
        assertEquals(250, fit.next(191, 900, 60, true));
        assertEquals("over, it is as tall as what there is to read", 205, fit.next(205, 900, 60, false));
    }

    @Test
    public void itTakesNoMoreThanItsRoom() {
        assertEquals(400, fit.next(2000, 400, 60, true));
        assertEquals("the keyboard came", 220, fit.next(2000, 220, 60, true));
        assertEquals(0, fit.next(-5, 400, 60, false));
    }

    @Test
    public void anotherChatStartsFromItsOwnHeight() {
        fit.next(700, 900, 60, true);
        fit.startOver();
        assertEquals(80, fit.next(80, 900, 60, true));
    }
}
