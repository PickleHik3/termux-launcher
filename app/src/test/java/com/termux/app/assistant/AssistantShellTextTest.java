package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;

import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalOutput;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.nio.charset.StandardCharsets;

/** What the online model is told a command printed: that command's output, and nothing round it. */
@RunWith(RobolectricTestRunner.class)
public class AssistantShellTextTest {
    /** The marks the app's own bash and zsh scripts send. */
    private static final String PROMPT = "\033]133;A\007~/site $ ";
    private static final String RUN = "\r\n\033]133;C\007";

    private final TerminalEmulator terminal = new TerminalEmulator(new TerminalOutput() {
        @Override public void write(byte[] data, int offset, int count) { }
        @Override public void titleChanged(String oldTitle, String newTitle) { }
        @Override public void onCopyTextToClipboard(String text) { }
        @Override public void onPasteTextFromClipboard() { }
        @Override public void onBell() { }
        @Override public void onColorsChanged() { }
    }, false, 40, 10, 10, 20, 2000, null);

    private void print(String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        terminal.append(bytes, bytes.length);
    }

    private static String ended(int exit) {
        return "\033]133;D;" + exit + "\007" + PROMPT;
    }

    @Test
    public void onlyTheLastCommandsOutputIsRead() {
        print(PROMPT + "ls" + RUN + "keys.md\r\n" + ended(0) + "npm run links" + RUN + "keys.md: broken link\r\n" + ended(1));
        assertEquals("keys.md: broken link", AssistantShellText.output(terminal, "npm run links", true));
        assertEquals(2, terminal.getCommandsEnded());
        assertEquals(3, terminal.getPromptsBegun());
    }

    @Test
    public void aRunningCommandGivesWhatItPrintedSoFar() {
        print(PROMPT + "npm start" + RUN + "serving on 3000\r\n");
        assertEquals("serving on 3000", AssistantShellText.output(terminal, "npm start", false));
    }

    @Test
    public void aCommandWiderThanTheScreenIsNotOutput() {
        String command = "grep -rn 'keyboard shortcuts' docs/en docs/de docs/fr docs/es";
        print(PROMPT + command + RUN + "one\r\ntwo\r\n" + ended(0));
        assertEquals("one\ntwo", AssistantShellText.output(terminal, command, true));
    }

    @Test
    public void aPromptOfTwoLinesAndACommandOfTwoLines() {
        String prompt = "\033]133;A\007~/site on main\r\n> ";
        print(prompt + "for f in a b\r\n> do echo $f; done" + RUN + "a\r\nb\r\n\033]133;D;0\007" + prompt);
        assertEquals("a\nb", AssistantShellText.output(terminal, "for f in a b\ndo echo $f; done", true));
    }

    @Test
    public void noOutputIsNone() {
        print(PROMPT + "mkdir site" + RUN + ended(0));
        assertEquals("", AssistantShellText.output(terminal, "mkdir site", true));
    }

    @Test
    public void aLongOutputKeepsItsEnd() {
        StringBuilder lines = new StringBuilder();
        for (int i = 1; i <= 1000; i++) lines.append("line ").append(i).append("\r\n");
        print(PROMPT + "seq" + RUN + lines + ended(0));
        String read = AssistantShellText.output(terminal, "seq", true);
        assertEquals(AssistantShellText.ROWS_MOST, read.split("\n").length);
        assertEquals("line 1000", read.substring(read.lastIndexOf('\n') + 1));
    }

    @Test
    public void aShellThatMarksNothingIsReadFromTheCommandOn() {
        print("$ ls\r\nold\r\n$ pwd\r\n/home\r\n$ ");
        assertEquals("/home\n$", AssistantShellText.output(terminal, "pwd", true));
    }
}
