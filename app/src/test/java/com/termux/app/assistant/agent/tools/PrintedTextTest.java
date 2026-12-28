package com.termux.app.assistant.agent.tools;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** What a program prints, for the model and for the chat's terminal. */
public class PrintedTextTest {

    private static String all(PrintedText text, String printed) {
        StringBuilder out = new StringBuilder();
        // As it comes in the worst case: a character at a time.
        for (char c : printed.toCharArray()) out.append(text.take(String.valueOf(c)));
        return out.toString();
    }

    @Test
    public void theModelGetsTheWordsWithoutTheirColours() {
        assertEquals("a.txt\n10%\r20%\n", all(PrintedText.forModel(), "\033[01;31m\033[Ka.txt\033[m\033[K\n10%\r20%\n"));
        // Nothing else is touched.
        String other = "\033]0;title\007\033[2J\033[?25l\u0007 \033(B";
        assertEquals(other, all(PrintedText.forModel(), other));
    }

    @Test
    public void theTerminalGetsLinesAndColoursAndNothingThatWouldChangeItOrMakeItAnswer() {
        assertEquals("\033[1;32mok\033[0m\r\n10%\r\033[K20%\r\n\033[2Aup",
            all(PrintedText.forTerminal(), "\033[1;32mok\033[0m\n10%\r\033[K20%\n\033[2Aup"));
        assertEquals("abcdefg", all(PrintedText.forTerminal(),
            "a\033[6nb\033[?1049hc\033]0;title\007d\033P+q\033\\e\033cf\u0007\033[>cg\033(B"));
    }
}
