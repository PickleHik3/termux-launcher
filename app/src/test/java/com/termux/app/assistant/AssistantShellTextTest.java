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

    private String output(String command, boolean ended) {
        return AssistantShellText.output(terminal, command, ended, terminal.hasShellIntegration(), "$");
    }

    private static String ended(int exit) {
        return "\033]133;D;" + exit + "\007" + PROMPT;
    }

    /** The first line kept moves as well then, and a row counted from it names a later line. */
    @Test
    public void whatCameAfterAnAnswerIsFoundInAFullHistory() {
        StringBuilder much = new StringBuilder(PROMPT + "make" + RUN);
        for (int i = 0; i < 2100; i++) much.append("step ").append(i).append("\r\n");
        print(much + "Install? [y/N] ");
        AssistantShellText.Place place = AssistantShellText.cursor(terminal);
        print("y\r\none\r\ntwo\r\nthree\r\n" + ended(0));
        assertEquals("Install? [y/N] y\none\ntwo\nthree\n~/site $", AssistantShellText.since(terminal, place, 60));
    }

    /** The list of open terminals tells two of one name apart by it: a prompt of two lines would say nothing. */
    @Test
    public void whatWasLastSaidStandsOverThePrompt() {
        print("\033]133;A\007\uE5FF ~/site\r\n> ");
        assertEquals("", AssistantShellText.lastSaid(terminal));
        print("make\r\n\033]133;C\007\uF00C  built keys.md\r\n");
        assertEquals("built keys.md", AssistantShellText.lastSaid(terminal));
        print("\r\n\033]133;D;0\007\033]133;A\007\uE5FF ~/site\r\n> ");
        assertEquals("built keys.md", AssistantShellText.lastSaid(terminal));
    }

    @Test
    public void onlyTheLastCommandsOutputIsRead() {
        print(PROMPT + "ls" + RUN + "keys.md\r\n" + ended(0) + "npm run links" + RUN + "keys.md: broken link\r\n" + ended(1));
        assertEquals("keys.md: broken link", output("npm run links", true));
        assertEquals(2, terminal.getCommandsEnded());
        assertEquals(3, terminal.getPromptsBegun());
    }

    @Test
    public void aRunningCommandGivesWhatItPrintedSoFar() {
        print(PROMPT + "npm start" + RUN + "serving on 3000\r\n");
        assertEquals("serving on 3000", output("npm start", false));
    }

    @Test
    public void aCommandWiderThanTheScreenIsNotOutput() {
        String command = "grep -rn 'keyboard shortcuts' docs/en docs/de docs/fr docs/es";
        print(PROMPT + command + RUN + "one\r\ntwo\r\n" + ended(0));
        assertEquals("one\ntwo", output(command, true));
    }

    @Test
    public void aPromptOfTwoLinesAndACommandOfTwoLines() {
        String prompt = "\033]133;A\007~/site on main\r\n> ";
        print(prompt + "for f in a b\r\n> do echo $f; done" + RUN + "a\r\nb\r\n\033]133;D;0\007" + prompt);
        assertEquals("a\nb", output("for f in a b\ndo echo $f; done", true));
    }

    @Test
    public void noOutputIsNone() {
        print(PROMPT + "mkdir site" + RUN + ended(0));
        assertEquals("", output("mkdir site", true));
    }

    @Test
    public void aLongOutputKeepsItsEnd() {
        StringBuilder lines = new StringBuilder();
        for (int i = 1; i <= 1000; i++) lines.append("line ").append(i).append("\r\n");
        print(PROMPT + "seq" + RUN + lines + ended(0));
        String read = output("seq", true);
        assertEquals(AssistantShellText.ROWS_MOST, read.split("\n").length);
        assertEquals("line 1000", read.substring(read.lastIndexOf('\n') + 1));
    }

    @Test
    public void aShellThatMarksNothingIsReadFromTheCommandOn() {
        print("$ ls\r\nold\r\n$ pwd\r\n/home\r\n$ ");
        assertEquals("/home", output("pwd", true));
    }

    @Test
    public void aFileNamedLikeTheCommandDoesNotHideWhatStandsAboveIt() {
        print("$ ls\r\nold\r\n$ ls\r\nkeys.md\r\ntools.txt\r\n$ ");
        assertEquals("keys.md\ntools.txt", output("ls", true));
    }
}
