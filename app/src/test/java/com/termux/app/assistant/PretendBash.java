package com.termux.app.assistant;

import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalSession;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** A pretend bash over a real screen, that sends the app's marks. It reads lines as bash does: an open quote goes on at a second prompt, ctrl+c drops it. */
class PretendBash extends TerminalSession {
    final TerminalEmulator emulator = new TerminalEmulator(this, false, 60, 20, 10, 20, 2000, null);
    final List<String> ran = new ArrayList<>();
    final StringBuilder line = new StringBuilder();
    boolean loaded, inFront;
    /** Its process group: 0 for the one the terminal started, another for one that opened in it. */
    int self;
    /** For what its start-up file runs, in its own group. */
    boolean busyInFile;
    /** Not seen since the launcher started. */
    boolean unseen;
    /** Marks its prompts, and not when a command starts. */
    boolean silentStarts;
    /** Killed by the page. */
    boolean killed;
    int status;

    @Override public synchronized int getExitStatus() { return status; }

    /** What runs has a question, and ends with the answer. */
    private boolean asking;
    /** Its start-up file runs until then; what is typed meanwhile is echoed and waits. */
    private long startsAt;
    private final StringBuilder waiting = new StringBuilder();
    /** It leaves a line it refuses standing at the new prompt, and drops one without a mark. */
    boolean fish;
    String prompt = "~ $ ";

    PretendBash(boolean ownMarks, long startMs) {
        super("/bin/bash", "/", new String[0], new String[0], 2000, null);
        loaded = ownMarks;
        startsAt = System.nanoTime() + startMs * 1_000_000L;
        started();
    }

    private void started() {
        if (startsAt == 0L || System.nanoTime() < startsAt) return;
        startsAt = 0L;
        prompt(0);
        byte[] typed = waiting.toString().getBytes(StandardCharsets.UTF_8);
        if (typed.length > 0) write(typed, 0, typed.length);
    }

    void print(String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        emulator.append(bytes, bytes.length);
    }

    private void prompt(int exit) {
        print((loaded ? "\033]133;D;" + exit + "\007\033]133;A\007" : "") + prompt);
    }

    @Override public void write(byte[] data, int offset, int count) {
        String typed = new String(data, offset, count, StandardCharsets.UTF_8);
        if (typed.equals("\033[A")) typed = "rm -r old";
        for (char c : typed.toCharArray()) {
            if (startsAt != 0L) {
                if (c == 3) waiting.setLength(0);
                else waiting.append(c);
                print(c == 3 ? "^C" : c == '\r' ? "\r\n" : String.valueOf(c));
            } else if (c == 3 && fish) {
                line.setLength(0);
                print("\r\033[K" + prompt);
            } else if (c == 3) {
                line.setLength(0);
                inFront = false;
                print("^C\r\n");
                prompt(130);
            } else if (c != '\r' && c != '\n') {
                line.append(c);
                print(String.valueOf(c));
            } else if (asking) {
                print("\r\nyou said " + line + "\r\n");
                line.setLength(0);
                inFront = asking = false;
                prompt(0);
            } else if (fish && line.indexOf("; do ") > 0) {
                print("\r\nfish: 'do' is no command\r\n\033]133;A\007~ $ " + line);
            } else if (line.chars().filter(q -> q == '\'').count() % 2 == 1) {
                line.append('\n');
                print("\r\n> ");
            } else {
                run(line.toString());
                line.setLength(0);
            }
        }
    }

    private void run(String command) {
        print("\r\n" + (loaded && !silentStarts && !command.isEmpty() ? "\033]133;C\007" : ""));
        if (command.isEmpty()) {
            prompt(0);
            return;
        }
        if (command.equals(CommandShell.FIRST_LINE.replace("\r", ""))) {
            loaded = true;
            print("\033[H\033[2J\033[3J");
        } else {
            ran.add(command);
            if (command.equals("exec bash")) loaded = false;
            if (command.equals("fish")) {
                self++;
                print("\033]133;A\007~ $ ");
                return;
            }
            if (command.startsWith("serve")) {
                inFront = true;
                print("serving on 3000\r\n");
                return;
            }
            if (command.equals("su")) {
                inFront = true;
                print(":/ # ");
                return;
            }
            if (command.startsWith("exit ")) {
                status = Integer.parseInt(command.substring(5));
                print("bye\r\nexit\r\n[Process completed (code " + status + ") - press Enter]");
                killed = true;
                return;
            }
            if (command.startsWith("ask")) {
                inFront = asking = true;
                print("Continue? [Y/n] ");
                return;
            }
            print("ran " + command + "\r\n");
        }
        prompt(command.startsWith("fail ") ? Integer.parseInt(command.substring(5)) : 0);
    }

    /** What the user types in it does not come through here: a test says when. */
    long typedMs;

    @Override public long getLastTypedUptimeMs() { return typedMs; }

    @Override public void printToScreen(byte[] data, int count) { emulator.append(data, count); }

    boolean waits, sizeKept;

    /** A shell at its prompt that hears of another size draws the prompt again where it stands. */
    @Override public void updateSize(int columns, int rows, int width, int height) {
        sizeKept = waits;
        if (!waits) print("\r\033[K" + prompt);
    }

    @Override public void setShellWaits(boolean waits) {
        this.waits = waits;
        if (!waits && sizeKept) updateSize(0, 0, 0, 0);
    }

    String shows() { return AssistantShellText.tail(emulator, 20); }

    @Override public void onColorsChanged() { }

    @Override public TerminalEmulator getEmulator() {
        if (unseen) return null;
        if (emulator != null) started();
        return emulator;
    }

    @Override public synchronized boolean isRunning() {
        return !killed;
    }
}
