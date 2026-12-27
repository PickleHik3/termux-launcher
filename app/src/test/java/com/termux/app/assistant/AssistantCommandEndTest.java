package com.termux.app.assistant;

import static com.termux.app.assistant.AssistantCommandEnd.Verdict.ENDED;
import static com.termux.app.assistant.AssistantCommandEnd.Verdict.GOING;
import static com.termux.app.assistant.AssistantCommandEnd.Verdict.RUNNING;
import static com.termux.app.assistant.AssistantCommandEnd.Verdict.UNFINISHED;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** When the online model hears that its command ended, runs on, or never ran. */
public class AssistantCommandEndTest {

    private static AssistantCommandEnd.Look prompt(boolean marks, int count) {
        AssistantCommandEnd.Look is = new AssistantCommandEnd.Look();
        is.marks = marks;
        is.ended = is.prompts = marks ? count : 0;
        is.idle = true;
        is.midLine = true;
        is.line = "4 ~ $";
        is.place = count + " " + is.line;
        return is;
    }

    private static AssistantCommandEnd.Look program(boolean marks, int count, String line) {
        AssistantCommandEnd.Look is = prompt(marks, count);
        is.running = marks;
        is.idle = false;
        is.midLine = !line.isEmpty();
        is.line = line.length() + " " + line;
        is.place = "9 " + is.line;
        return is;
    }

    @Test
    public void theNextPromptEndsACommandHoweverShortItWas() {
        AssistantCommandEnd end = new AssistantCommandEnd(prompt(true, 1), 0);
        assertEquals(GOING, end.at(prompt(true, 2), 100));
        assertEquals(ENDED, end.at(prompt(true, 2), 200));
        // A line typed ahead starts at that prompt.
        end = new AssistantCommandEnd(prompt(true, 1), 0);
        end.at(prompt(true, 2), 100);
        assertEquals(GOING, end.at(program(true, 2, ""), 200));
        AssistantCommandEnd.Look half = prompt(true, 1);
        half.ended = 2;
        assertEquals("The command's end comes before the prompt it is read up to", GOING,
            new AssistantCommandEnd(prompt(true, 1), 0).at(half, 100));
    }

    @Test
    public void aProgramThatAsksIsToldOfBeforeASilentOne() {
        AssistantCommandEnd end = new AssistantCommandEnd(prompt(true, 1), 0);
        AssistantCommandEnd.Look asks = program(true, 1, "Your name?");
        assertEquals(GOING, end.at(asks, 100));
        assertEquals(GOING, end.at(asks, 3_900));
        assertEquals(RUNNING, end.at(asks, 4_200));
        end = new AssistantCommandEnd(prompt(true, 1), 0);
        AssistantCommandEnd.Look silent = program(true, 1, "");
        end.at(silent, 100);
        assertEquals(GOING, end.at(silent, 14_000));
        assertEquals(RUNNING, end.at(silent, 15_200));
    }

    /** At the shell's second prompt no mark comes, and the last command's output would be told as this one's. */
    @Test
    public void anOpenQuoteIsNoEndedCommand() {
        AssistantCommandEnd end = new AssistantCommandEnd(prompt(true, 1), 0);
        AssistantCommandEnd.Look open = prompt(true, 1);
        open.line = "2 >";
        open.place = "2 2 >";
        assertEquals(GOING, end.at(open, 100));
        assertEquals(UNFINISHED, end.at(open, 2_700));
        // Over ssh the program is not seen, and a shell may mark its prompts alone.
        end = new AssistantCommandEnd(prompt(true, 1), 0);
        for (int at = 100; at < 8_000; at += 100) {
            AssistantCommandEnd.Look prints = prompt(true, 1);
            prints.line = "9 compiling";
            prints.place = at / 1_000 + " " + prints.line;
            assertEquals(GOING, end.at(prints, at));
        }
        AssistantCommandEnd.Look bare = prompt(false, 0);
        bare.line = "2 >";
        end = new AssistantCommandEnd(prompt(false, 0), 0);
        end.at(bare, 100);
        assertEquals(UNFINISHED, end.at(bare, 800));
    }

    @Test
    public void aShellWithoutMarksEndsACommandBySittingAtItsPrompt() {
        AssistantCommandEnd end = new AssistantCommandEnd(prompt(false, 0), 0);
        assertEquals(GOING, end.at(program(false, 0, ""), 100));
        assertEquals(GOING, end.at(prompt(false, 1), 200));
        assertEquals(ENDED, end.at(prompt(false, 1), 900));
    }
}
