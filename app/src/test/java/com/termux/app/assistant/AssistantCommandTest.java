package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class AssistantCommandTest {

    @Test
    public void enterIsNeverTyped() {
        assertEquals("pkg install fish", AssistantCommand.typed("pkg install fish\n"));
        assertEquals("a\nb", AssistantCommand.typed("\r\na\r\n\r\nb\r\n\r\n"));
        assertEquals("rm x", AssistantCommand.typed("rm x\u0003\u001b"));
        assertEquals("# only words", AssistantCommand.typed("# only words\n"));
        assertEquals("", AssistantCommand.typed("\n \n"));
    }

    @Test
    public void promptsAreNotTyped() {
        assertEquals("ls\npwd", AssistantCommand.typed("$ ls\na.txt\n$ pwd\n/home"));
        assertEquals("ls\npwd", AssistantCommand.copied("$ ls\n$ pwd"));
        assertEquals("$ ls\na.txt", AssistantCommand.copied("$ ls\na.txt"));
        assertEquals("echo $ x", AssistantCommand.copied("echo $ x"));
    }

    @Test
    public void commentsStayWhereACommandReadsThem() {
        assertEquals("pkg update", AssistantCommand.typed("# first\npkg update"));
        String text = "cat > a <<'E'\n# head\n\nx\nE";
        assertEquals(text, AssistantCommand.typed(text));
    }
}
