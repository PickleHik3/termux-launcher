package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.assistant.agent.tools.BashTool;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

@RunWith(RobolectricTestRunner.class)
public class TerminalStepTest {
    private static final TerminalStep.Paper DARK = new TerminalStep.Paper(20, 0x0A1110, 0xE6E9E8, 0x9ED0C8);

    /** The text alone; {@code |} where the ground goes on to the edge. */
    private static String words(String head) {
        return head.replace("\033[K", "|").replaceAll("\033\\[[0-9;]*m", "").replace("\r\n", "\n");
    }

    @Test
    public void theFolderItGoesToIsPartOfThePrompt() {
        assertEquals("site", TerminalStep.folder("cd site && npm test"));
        assertEquals("~/my site", TerminalStep.folder("cd \"~/my site\" && ls"));
        assertEquals("npm test && ls", TerminalStep.command("cd site && npm test && ls"));
        for (String other : new String[]{"npm test", "cd site", "cd site; ls", "cd $(pwd) && ls", "cd a* && ls", "echo cd site && ls", "cd site || ls"}) {
            assertNull(other, TerminalStep.folder(other));
            assertEquals(other, TerminalStep.command(other));
        }
    }

    @Test
    public void everyLineOfTheCommandIsLitToTheEdge() {
        assertEquals("❯ ls|\n", words(TerminalStep.head("ls", DARK)));
        assertEquals("site ❯ ls|\n  pwd|\n", words(TerminalStep.head("cd site && ls\r\npwd", DARK)));
        // A full row has no edge left, and clearing there would take its last letter.
        assertEquals("❯ 123456789012345678\n", words(TerminalStep.head("123456789012345678", DARK)));
        assertEquals("❯ 1234567890123456789|\n", words(TerminalStep.head("1234567890123456789", DARK)));
    }

    @Test
    public void ofALongScriptTheFirstLinesShow() {
        assertEquals("❯ 1|\n  2|\n  3|\n  4|\n", words(TerminalStep.head("1\n2\n3\n4", DARK)));
        assertEquals("❯ 1|\n  2|\n  3|\n  … 3|\n", words(TerminalStep.head("1\n2\n3\n4\n5\n6", DARK)));
    }

    @Test
    public void theLineIsReadInAnyColours() {
        // A light that is nearly the ground, on both kinds of ground.
        assertTrue(TerminalStep.head("ls", new TerminalStep.Paper(20, 0xFFFFFF, 0x222222, 0xF4F4F4)).contains("\033[22;38;2;0;0;0m"));
        assertTrue(TerminalStep.head("ls", new TerminalStep.Paper(20, 0x000000, 0xDDDDDD, 0x202020)).contains("\033[22;38;2;255;255;255m"));
        assertTrue(TerminalStep.head("ls", DARK).contains("\033[22;38;2;158;208;200m"));
        assertFalse(TerminalStep.head("ls", DARK).contains("38;2;255;255;255"));
    }

    @Test
    public void theLastLineSaysHowItEnded() {
        assertEquals("✓ 8.4 s", words(TerminalStep.foot(0, 8_400)));
        assertEquals("✕ exit 127 · 0.1 s", words(TerminalStep.foot(127, 96)));
        assertEquals("■ 2 min 5 s", words(TerminalStep.foot(null, 125_000)));
        assertEquals("… 10 min", words(TerminalStep.foot(BashTool.Shown.GOES_ON, 600_000)));
    }
}
