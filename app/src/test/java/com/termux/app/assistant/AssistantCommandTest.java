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

    /** Found in review: a commit message lost the empty line between its subject and its body. */
    @Test
    public void whatACommandGoesOnInStaysAsItIs() {
        String message = "git commit -m \"Title\n\n# Part\nBody\"";
        assertEquals(message + "\nls", AssistantCommand.typed(message + "\n\n# then\nls"));
        assertEquals("docker run \\\n    -v a:b image\nls",
            AssistantCommand.typed("$ docker run \\\n    -v a:b image\nit runs\n$ ls\na.txt"));
        assertEquals("cat <<-'E' > a\n\n# x\nE\nls", AssistantCommand.typed("$ cat <<-'E' > a\n\n# x\nE\nout\n$ ls"));
        assertEquals("cat <<< a\nls", AssistantCommand.typed("cat <<< a\n\nls"));
        assertEquals("echo a # it's\nls", AssistantCommand.typed("echo a # it's\n\nls"));
        assertEquals("echo \\\"\nls", AssistantCommand.typed("echo \\\"\n\nls"));
    }
}
