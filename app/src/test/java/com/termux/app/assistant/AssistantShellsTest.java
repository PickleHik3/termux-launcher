package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.terminal.HostedFloatSlot;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalSession;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** The Assistant's shell, over a real screen and a pretend bash that sends the app's marks. */
@RunWith(RobolectricTestRunner.class)
public class AssistantShellsTest {

    /** Reads lines as bash does: an open quote goes on at a second prompt, ctrl+c drops it. */
    private static class Bash extends TerminalSession {
        final TerminalEmulator emulator = new TerminalEmulator(this, false, 60, 20, 10, 20, 2000, null);
        final List<String> ran = new ArrayList<>();
        private final StringBuilder line = new StringBuilder();
        private boolean loaded, inFront;
        /** Its process group: 0 for the one the terminal started, another for one that opened in it. */
        private int self;
        /** For what its start-up file runs, in its own group. */
        private boolean busyInFile;
        /** Not seen since the launcher started. */
        private boolean unseen;
        /** Marks its prompts, and not when a command starts. */
        private boolean silentStarts;
        /** Killed by the page. */
        private boolean killed;
        private int status;

        @Override public synchronized int getExitStatus() { return status; }

        /** What runs has a question, and ends with the answer. */
        private boolean asking;
        /** Its start-up file runs until then; what is typed meanwhile is echoed and waits. */
        private long startsAt;
        private final StringBuilder waiting = new StringBuilder();
        /** It leaves a line it refuses standing at the new prompt, and drops one without a mark. */
        private boolean fish;
        private String prompt = "~ $ ";

        Bash(boolean ownMarks, long startMs) {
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

        private void print(String text) {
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
            if (command.equals(AssistantShells.FIRST_LINE.replace("\r", ""))) {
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

        private boolean waits, sizeKept;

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

    private Bash bash;
    private final AssistantShells shells = new AssistantShells(new Handler(Looper.getMainLooper()));
    private final AssistantShells.Host host = new AssistantShells.Host() {
        @Override public boolean shellsReady() { return true; }

        @Override public boolean hasOwnBash() { return ownBash; }

        @Nullable @Override public TerminalSession createBeside(@Nullable String handle, boolean own, @Nullable String cwd,
                                                                @NonNull String name) {
            beside.add(handle + " " + cwd + " " + name);
            return createShell(own, cwd, name, null);
        }

        @Override public void closeShell(@NonNull TerminalSession shell) { ((Bash) shell).killed = true; }

        @Nullable @Override public TerminalSession createShell(boolean own, @Nullable String cwd, @Nullable String name,
                                                               @Nullable String caller) {
            asked.add(own);
            if (room == 0) {
                refused++;
                return null;
            }
            room--;
            if (next.isEmpty()) return bash;
            started.add(next.remove(0));
            return started.get(started.size() - 1);
        }

        @Override public void killShell(@NonNull TerminalSession shell) { ((Bash) shell).killed = true; }

        @Nullable @Override public Integer inFront(@NonNull TerminalSession shell) {
            return ((Bash) shell).inFront ? 99 : ((Bash) shell).busyInFile ? 98 : ((Bash) shell).self;
        }

        /** 99 is a program, 98 a shell whose start-up file runs one. */
        @Nullable @Override public String shellAt(int pid) { return pid >= 98 ? null : shellName != null ? shellName : bash != null && bash.fish ? "fish" : "bash"; }

        @NonNull @Override public List<OpenTerminal> openTerminals() { return open; }

        @Override public boolean showShell(@NonNull TerminalSession shell, @NonNull HostedFloatSlot slot) { return false; }

        @Override public void hideShell(@NonNull TerminalSession shell, @NonNull HostedFloatSlot slot) { }

        @Override public boolean openInWorkspace(@NonNull TerminalSession shell) {
            if (opens) wentTo.add(shell);
            return opens;
        }

        @Override public long addToWorkspace(@NonNull TerminalSession shell, long uid, @NonNull String name) {
            placed.add(uid + " " + name + " " + started.indexOf(shell));
            whenPlaced.run();
            return closed ? 0L : 40L;
        }

        @Override public boolean onScreen(@NonNull TerminalSession shell, @NonNull android.graphics.Rect text,
                                          @NonNull android.graphics.Rect corner) { return false; }

        @Override public void openPage() { }

    };
    /** The shells to start, for a Workspace, and those started; and where each was put. */
    private final List<Bash> next = new ArrayList<>(), started = new ArrayList<>();
    private final List<String> placed = new ArrayList<>(), beside = new ArrayList<>();
    /** The user's terminals. */
    private final List<OpenTerminal> open = new ArrayList<>();
    /** What every shell at its prompt is called; null for what {@link #bash} is. */
    @Nullable private String shellName;
    /** Whether a shell can be gone to in a Workspace, and those gone to. */
    private boolean opens;
    private final List<TerminalSession> wentTo = new ArrayList<>();
    private Runnable whenPlaced = () -> { };
    /** Whether there is a bash for a chat of its own, and for each shell whether that was asked for. */
    private boolean ownBash;
    private final List<Boolean> asked = new ArrayList<>();
    private boolean closed;
    /** How many more terminals may be opened, and how often one was refused. */
    private int room = 99, refused;

    private AssistantTerminal.Result run(String command) {
        return shells.run(1, 0, command, 300, () -> false);
    }

    private final NamedTerminals named = new NamedTerminals(shells);

    private NamedTerminals.Answer named(String caller, String name, String command, boolean start) throws Exception {
        return named.run(caller, name, command, null, 20_000, start, () -> false);
    }

    /** Why nothing was done; null when it was. */
    private static String code(NamedTerminals.Answer answer) {
        return answer.fields.has("error") ? answer.fields.optString("error") : null;
    }

    /** {@code count} shells that say when a command ends, for the terminals that open next. */
    private void ready(int count) {
        ownBash = true;
        for (int i = 0; i < count; i++) next.add(new Bash(true, 0L));
        shells.attach(host);
    }

    @Test
    public void aNamedTerminalGivesOutputAndExitCodeAndIsThereForTheNextCommand() throws Exception {
        ready(2);
        NamedTerminals.Answer failed = named("assistant-1", "tests", "fail 2", false);
        assertEquals("ran fail 2", failed.text.trim());
        assertEquals(2, failed.exit);
        assertEquals("exit 2", failed.note);
        assertTrue(failed.lines(), failed.lines().matches("(?s)ran fail 2\\s*\n2 exit 2\n"));
        assertEquals(0, named("assistant-1", "tests", "ls", false).exit);
        assertEquals("one terminal for one name", 1, started.size());
        assertEquals("ran ls", named.read("assistant-1", "tests", 0).text.trim());
        assertTrue("out of sight until it is shown", shells.owns(started.get(0)) && placed.isEmpty() && beside.isEmpty());

        assertEquals("what its pane is called once it is shown", "tests", shells.nameOf(started.get(0)));

        // Another chat has names of its own.
        assertEquals("no_such_terminal", code(named.read("assistant-2", "tests", 0)));
        assertEquals("no_such_terminal", code(named.stop("assistant-2", "tests")));
        // What a script in that terminal asks, its chat asks.
        assertEquals("ran ls", named.read(started.get(0).mHandle, "tests", 0).text.trim());

        for (String wrong : new String[] {"12", "a b", "-x", "a/b", "abcdefghijklmnopqrstuvwxyz1234567"}) {
            assertEquals(wrong, "bad_name", code(named("assistant-1", wrong, "ls", false)));
        }
        shells.endChat(1);
        assertTrue("it goes with its chat", started.get(0).killed);
    }

    @Test
    public void whatIsStartedGoesOnAndTheTerminalTakesNothingElse() throws Exception {
        ready(1);
        NamedTerminals.Answer web = named("assistant-1", "web", "serve 3000", true);
        assertEquals(web.note, 0, web.exit);
        assertEquals("serving on 3000", web.text.trim());
        assertEquals("web is running", web.note);
        // The step that ran it leads there.
        AssistantShells.Worked in = shells.workedIn(1, System.currentTimeMillis() - 60_000L);
        AssistantJob.Step step = AssistantJob.NONE.with("launcherctl start web", AssistantJob.State.RUNNING, null, 0, false)
            .worksIn(0, in.name, in.pane).away();
        assertEquals("web 1", step.workspace + " " + step.pane);
        assertEquals("an earlier step does not", null, shells.workedIn(1, System.currentTimeMillis() + 1_000L));
        assertEquals("another chat does not", null, shells.workedIn(2, 0L));
        NamedTerminals.Answer second = named("assistant-1", "web", "ls", false);
        assertEquals("busy", code(second));
        assertEquals(NamedTerminals.REFUSED, second.exit);
        assertTrue(second.note, second.note.contains("serve 3000"));

        assertEquals("serving on 3000", named.await("assistant-1", "web", "on 3000", 5_000, () -> false).text.trim());
        NamedTerminals.Answer still = named.await("assistant-1", "web", null, 300, () -> false);
        assertEquals(NamedTerminals.GOES_ON, still.exit);
        assertEquals("running", still.fields.getString("state"));
        String status = named.status("assistant-1", "Home 1").text;
        assertTrue(status, status.startsWith("In front: Home 1\nweb  running ") && status.contains("serve 3000  | serving on 3000"));

        assertEquals(130, code(named.send("assistant-1", "web", null, "ctrl+c", () -> false)) == null
            ? named.await("assistant-1", "web", null, 5_000, () -> false).exit : -1);
        assertEquals("not_running", code(named.send("assistant-1", "web", "ls", null, () -> false)));
        assertEquals("bad_request", code(named.send("assistant-1", "web", null, "f13", () -> false)));
        assertEquals(0, named.stop("assistant-1", "web").exit);
        assertTrue(started.get(0).killed);
        assertEquals("no_such_terminal", code(named.read("assistant-1", "web", 0)));
    }

    /** An agent must not read a failure as a success because the shell went with it. */
    @Test
    public void aCommandThatEndsItsShellStillGivesItsCode() throws Exception {
        ready(4);
        NamedTerminals.Answer left = named("assistant-1", "tests", "exit 4", false);
        assertEquals(4, left.exit);
        assertEquals("bye", left.text.trim());
        assertEquals("exit 4; tests is closed", left.note);
        assertEquals("whoever comes later is told as well", 4, named.await("assistant-1", "tests", null, 1_000, () -> false).exit);
        assertEquals("bye", named.await("assistant-1", "tests", "by", 1_000, () -> false).text.trim());
        assertEquals("not a success", 1, named.await("assistant-1", "tests", "passed", 1_000, () -> false).exit);
        assertEquals("bye", named.read("assistant-1", "tests", 0).text.trim());
        assertEquals("another chat never had it", "no_such_terminal", code(named.await("assistant-2", "tests", null, 1_000, () -> false)));
        assertEquals("and the name is free again", 0, named("assistant-1", "tests", "fail 0", false).exit);
        assertEquals("ran fail 0", named.read("assistant-1", "tests", 0).text.trim());

        started.get(1).status = -9;
        started.get(1).killed = true;
        assertEquals("it had ended before the terminal closed", 0, named.await("assistant-1", "tests", null, 1_000, () -> false).exit);
        assertEquals("web is running", named("assistant-1", "web", "serve", true).note);
        started.get(2).status = -9;
        started.get(2).killed = true;
        assertEquals("killed at work", 137, named.await("assistant-1", "web", null, 1_000, () -> false).exit);
        String told = AssistantTerminalTools.told(shells.run(1, 0, "exit 3", 5_000, () -> false));
        assertTrue(told, told.endsWith("(exit code 3, and the terminal closed with it)"));
    }

    /** Sent together, neither reports what the other did, and none is typed into the other. */
    @Test
    public void twoCommandsForOneNameAreRunInTurnOrTheSecondIsToldSo() throws Exception {
        ready(4);
        for (int round = 0; round < 3; round++) {
            String name = "t" + round;
            NamedTerminals.Answer[] answers = new NamedTerminals.Answer[2];
            String[] commands = {"fail 3", round == 2 ? "serve" : "fail 4"};
            Thread[] both = new Thread[2];
            for (int i = 0; i < 2; i++) {
                int at = i;
                both[i] = new Thread(() -> {
                    try {
                        answers[at] = named("assistant-1", name, commands[at], at == 1 && commands[1].equals("serve"));
                    } catch (Exception e) {
                        throw new AssertionError(e);
                    }
                });
                both[i].start();
            }
            for (Thread each : both) until(() -> !each.isAlive());
            for (int i = 0; i < 2; i++) {
                if ("busy".equals(code(answers[i]))) continue;
                assertEquals(answers[i].note, i == 0 ? 3 : round == 2 ? 0 : 4, answers[i].exit);
                assertEquals(i == 0 ? "ran fail 3" : round == 2 ? "serving on 3000" : "ran fail 4", answers[i].text.trim());
            }
            assertTrue(code(answers[0]) == null || code(answers[1]) == null);
            assertFalse("nothing was interrupted", started.get(round).shows().contains("^C"));
        }
        assertEquals("one terminal for each name", 3, started.size());
    }

    /** A shell of root's that a program opened is one the terminal tools ask about each time as well. */
    @Test
    public void aShellThatReachesPastTheAppIsKnownHoweverItWasOpened() throws Exception {
        ready(2);
        assertEquals("a refused one leaves nothing", 0, named("assistant-1", "phone", "rish", false).exit);
        assertFalse(shells.reaches(1, 1));
        named("assistant-1", "phone", "su", true);
        assertTrue(shells.reaches(1, shells.paneCalled(1, "phone")));
        assertEquals("asks_the_person", code(named.send("assistant-1", "phone", "reboot", null, () -> false)));
        assertEquals("asks_the_person", code(named("assistant-1", "phone", "reboot", false)));

        java.io.File dir = new java.io.File(System.getProperty("java.io.tmpdir"));
        com.termux.app.assistant.agent.ToolContext context = new com.termux.app.assistant.agent.ToolContext(1, 2, dir, dir, () -> false,
            piece -> { }, new java.util.HashSet<>());
        com.termux.app.assistant.agent.ToolRegistry tools = new com.termux.app.assistant.agent.ToolRegistry();
        AssistantTerminalTools.addTo(tools, shells);
        org.json.JSONObject words = new org.json.JSONObject().put("name", "phone").put("text", "id").put("command", "id");
        assertEquals(com.termux.app.assistant.agent.Risk.ALWAYS, tools.find(AssistantTerminalTools.TYPE).risk(words, context));
        shells.type(1, 1, "exit\r", () -> false);
        assertFalse(shells.reaches(1, 1));
        assertTrue(tools.find(AssistantTerminalTools.TYPE).risk(words, context) != com.termux.app.assistant.agent.Risk.ALWAYS);
    }

    @Test
    public void aRootShellInAWorkspaceTheAssistantBuildsIsKnownAsWell() {
        ready(2);
        shells.build(1, "Phone", java.util.Arrays.asList("su", "ls"), () -> false);
        assertTrue(shells.reaches(1, 1));
        assertFalse(shells.reaches(1, 2));
    }

    /** What a chat's command does is the chat's, wherever its terminal stands; what the user types there is theirs. */
    @Test
    public void aTerminalInAWorkspaceIsTheUsersOnceTheirOwnCommandRunsThere() throws Exception {
        ready(2);
        named("assistant-1", "web", "serve", true);
        Bash web = started.get(0);
        shells.onMovedOut(web);
        assertEquals(1, shells.behind(web.mHandle).owner);
        assertFalse("shown, by the chat itself perhaps", shells.behind(web.mHandle).usersOwn);
        web.write(new byte[] {3}, 0, 1);
        web.write("serve\r".getBytes(StandardCharsets.UTF_8), 0, 6);
        assertTrue(shells.behind(web.mHandle).usersOwn);
        assertEquals(0, shells.behind("somebody-else").owner);

        assertEquals(0, named("pane-7", "tests", "ls", false).exit);
        assertEquals("a pane's terminal is a pane, with names of its own", "no_such_terminal",
            code(named.read(started.get(1).mHandle, "tests", 0)));
    }

    /** While the user reads a question of the command's own launcherctl, its time stands still. */
    @Test
    public void whatTheUserTakesToAnswerIsNoTimeOfTheCommands() throws Exception {
        ready(1);
        java.io.File dir = new java.io.File(System.getProperty("java.io.tmpdir"));
        com.termux.app.assistant.agent.ToolContext context = new com.termux.app.assistant.agent.ToolContext(1, 2, dir, dir, () -> false,
            piece -> { }, new java.util.HashSet<>());
        AssistantApprovals approvals = new AssistantApprovals();
        AssistantAgentTurn turn = new AssistantAgentTurn(approvals, 1, 2, () -> false, job -> { }, () -> 0, () -> { }, () -> context)
            .answersFor(() -> com.termux.app.assistant.agent.ApprovalMode.AUTO);
        try {
            turn.onCall("a", new com.termux.app.assistant.agent.tools.BashTool((command, folder) -> null, null),
                new org.json.JSONObject().put("command", "sh a.sh"), com.termux.app.assistant.agent.Risk.CHANGE);
            String[] said = {"nothing"};
            Thread asks = new Thread(() -> said[0] = turn.refuses("launcherctl run x -- 'rm -rf /sdcard/x'", null,
                com.termux.app.assistant.agent.Risk.READ, () -> false));
            asks.start();
            until(turn::asksWithin);
            Thread reads = new Thread(() -> {
                try {
                    Thread.sleep(1_500);
                } catch (InterruptedException ignored) {
                    return;
                }
                approvals.answer(2, 2, AssistantApprovals.Answer.RUN);
            });
            reads.start();
            assertTrue(shells.run(1, 0, "serve", 300, () -> false).running);
            until(() -> !asks.isAlive());
            assertNull(said[0], said[0]);
            assertEquals("a terminal keeps what its command was let do", com.termux.app.assistant.agent.Risk.CHANGE,
                shells.behind(started.get(0).mHandle).let);
        } finally {
            turn.end();
        }
    }

    /** A question that stands for ten minutes takes none of the command's time, however much passes between two looks. */
    @Test
    public void aQuestionThatStandsLongTakesNoTimeAtAll() {
        AssistantShells.OwnTime time = new AssistantShells.OwnTime(1_000);
        assertEquals(1_100, time.at(1_100, false));
        long now = 1_100;
        for (int i = 0; i < 6_000; i++) assertEquals(1_100, time.at(now += 100 + i % 7, true));
        assertEquals("and goes on after it", 1_200, time.at(now + 100, false));
    }

    /** What rushed by, what wraps and what is drawn over is seen; what an earlier command said is none of this one's. */
    @Test
    public void aTextIsFoundInWhatAProgramPrintsAsItRuns() {
        TerminalEmulator screen = new Bash(true, 0L).getEmulator();
        java.util.function.Consumer<String> print = text -> {
            byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
            screen.append(bytes, bytes.length);
        };
        String[] printed = {""};
        int[] whole = {0};
        java.util.function.Supplier<String> all = () -> {
            whole[0]++;
            return printed[0];
        };
        print.accept("$ make\r\nBUILD SUCCESSFUL\r\n$ make # not yet built 7\r\n");
        AssistantTextWatch watch = new AssistantTextWatch("BUILD SUCCESSFUL");
        assertFalse(watch.finds(screen, false, all, 1_000));
        print.accept("compiling\r\n");
        assertFalse(watch.finds(screen, false, all, 1_100));
        assertFalse("the last build said that, and its line still stands there", watch.finds(screen, false, all, 1_600));
        assertEquals("nothing new, nothing read", 2, whole[0]);
        assertFalse(watch.finds(screen, false, all, 2_600));
        assertEquals(2, whole[0]);
        print.accept((printed[0] = "0123456789012345678901234567890123456789012345678 BUILD SUCC"));
        assertFalse(watch.finds(screen, false, all, 3_000));
        print.accept("ESSFUL\r\n");
        printed[0] += "ESSFUL\n";
        assertTrue("over the edge of the screen", watch.finds(screen, false, all, 3_600));

        AssistantTextWatch drawn = new AssistantTextWatch("100%");
        print.accept("downloading 99%\r\n[ctrl+c stops it]");
        assertFalse(drawn.finds(screen, false, all, 4_000));
        print.accept("\033[A\rdownloading 100%\033[B");
        printed[0] = "downloading 100%";
        assertTrue("above the line the cursor is in", drawn.finds(screen, false, all, 4_600));

        AssistantTextWatch late = new AssistantTextWatch("built 7");
        assertFalse(late.finds(screen, false, all, 5_000));
        StringBuilder rush = new StringBuilder("\r\nbuilt 7\r\n");
        for (int i = 0; i < 1_500; i++) rush.append("line ").append(i).append("\r\n");
        print.accept(rush.toString());
        printed[0] = rush.toString();
        assertFalse("not twice in half a second", late.finds(screen, false, all, 5_100));
        assertTrue("gone by between two looks", late.finds(screen, false, all, 5_500));
    }

    /** The same through the command: the words of the build before do not end the wait for this one. */
    @Test
    public void aWaitIsNotEndedByWhatTheTerminalSaidBefore() throws Exception {
        ready(1);
        assertEquals("ran fail 0", named("assistant-1", "tests", "fail 0", false).text.trim());
        named("assistant-1", "tests", "serve", true);
        java.util.function.BooleanSupplier printsOn = () -> {
            started.get(0).print("tick\r\n");
            return false;
        };
        assertEquals(NamedTerminals.GOES_ON, named.await("assistant-1", "tests", "ran fail 0", 1_300, printsOn).exit);
        assertEquals("tick", named.await("assistant-1", "tests", "tick", 5_000, printsOn).text.trim());
    }

    @Test
    public void aQuestionEndsTheWaitAndTakesItsAnswer() throws Exception {
        ready(1);
        NamedTerminals.Answer asks = named("assistant-1", "tests", "ask", false);
        assertEquals(asks.note, NamedTerminals.GOES_ON, asks.exit);
        assertEquals("asks", asks.fields.getString("state"));
        assertTrue(asks.note, asks.note.contains("launcherctl send tests"));
        named.send("assistant-1", "tests", "y", null, () -> false);
        assertEquals(0, named.await("assistant-1", "tests", null, 5_000, () -> false).exit);
        assertTrue(named.read("assistant-1", "tests", 0).text.contains("you said y"));
    }

    @Test
    public void aProgramInAPaneGetsAWindowBesideItAndOutlivesTheChats() throws Exception {
        ready(2);
        assertEquals(0, named("pane-7", "tests", "ls", false).exit);
        assertEquals("[pane-7 null tests]", beside.toString());
        assertFalse("it stands in a Workspace, where the user has it", shells.owns(started.get(0)));
        assertEquals(0, named("assistant-1", "tests", "ls", false).exit);
        assertEquals("another caller, another terminal", 2, started.size());
        shells.endAllChats();
        assertFalse(started.get(0).killed);
        assertTrue(started.get(1).killed);
        assertEquals(0, named.stop("pane-7", "tests").exit);
        assertTrue(started.get(0).killed);
    }

    private void open(boolean ownMarks) {
        open(ownMarks, 0L);
    }

    private void open(boolean ownMarks, long startMs) {
        bash = new Bash(ownMarks, startMs);
        shells.attach(host);
    }

    /** A program beside the shell that printed {@code output} and ended; waits until its terminal is done with it. */
    private com.termux.app.assistant.agent.tools.BashTool.Shown program(long chatId, String command, String output) {
        com.termux.app.assistant.agent.tools.BashTool.Shown program = shells.screen().show(chatId, command);
        program.print(output);
        program.end(0);
        until(((AssistantShown) program)::isDone);
        return program;
    }

    /** The screen, with every time taken said as none. */
    private String shown() {
        return bash.shows().replaceAll("(?m) +$", "").replaceAll("\\d+\\.\\d s", "0 s").trim();
    }

    private static void until(java.util.function.BooleanSupplier done) {
        for (long end = System.nanoTime() + 10_000_000_000L; !done.getAsBoolean(); ) {
            assertTrue("in time", System.nanoTime() < end);
            org.robolectric.shadows.ShadowLooper.idleMainLooper();
            try {
                Thread.sleep(5);
            } catch (InterruptedException e) {
                throw new AssertionError(e);
            }
        }
    }

    /** Seen with fish and autopair: a closed bracket too many kept the line open, and the command became its second line. */
    @Test
    public void theFirstLineHoldsNothingAPluginAnswers() {
        assertTrue(AssistantShells.FIRST_LINE, AssistantShells.FIRST_LINE.matches(" \\. ~/[a-z./-]+\r"));
        assertFalse(AssistantShells.FIRST_LINE.contains(".."));
    }

    @Test
    public void theSetUpIsAFileTheAppBrings() throws Exception {
        String home = com.termux.shared.termux.TermuxConstants.TERMUX_HOME_DIR_PATH;
        List<String> own = AssistantBash.terminal(true, null);
        for (String file : new String[] {AssistantShells.FIRST_LINE.trim().substring(2).replace("~", home), own.get(own.indexOf("--rcfile") + 1)}) {
            assertEquals(home + "/.termux/shell-integration", new java.io.File(file).getParent());
            assertTrue(file, java.util.Arrays.asList(androidx.test.core.app.ApplicationProvider.getApplicationContext()
                .getAssets().list("shell-integration")).contains(new java.io.File(file).getName()));
        }
    }

    @Test
    public void aChatsOwnBashIsTypedNothingButItsCommands() {
        ownBash = true;
        open(true);
        assertEquals("ran ls", run("ls").output);
        assertEquals(java.util.Collections.singletonList("ls"), bash.ran);
        assertFalse(bash.shows(), bash.shows().contains("shell-integration"));
        assertEquals(java.util.Collections.singletonList(true), asked);
    }

    @Test
    public void aChatsOwnBashWithoutItsMarksIsStillUsed() {
        ownBash = true;
        open(false);
        assertEquals("ran ls", shells.run(1, 0, "ls", 5_000, () -> false).output);
    }

    @Test
    public void aPaneOpensTheShellTheUserHas() {
        ownBash = true;
        open(true);
        next.add(new Bash(true, 0));
        shells.build(1, "Site", java.util.Collections.singletonList("htop"), () -> false);
        assertEquals(java.util.Collections.singletonList(false), asked);
        assertEquals(java.util.Collections.singletonList("htop"), started.get(0).ran);
    }

    /** It says something and works on, and looks like a shell at its prompt: ctrl+c would end the user's own file half way. */
    @Test
    public void aStartThatSaysItIsLoadingIsNotInterrupted() {
        open(true, 7_000L);
        bash.print("Loading... ");
        assertEquals("ran make", run("make").output);
        assertFalse(bash.shows(), bash.shows().contains("^C"));
    }

    @Test
    public void aProgramShowsInTheChatsShellWhichRunsNoneOfIt() {
        open(true);
        program(1, "git status", "\033[31mM a.txt\033[0m\n");
        program(1, "printf x", "x");
        assertTrue(shells.takesPrograms(1));
        assertEquals("❯ git status\nM a.txt\n✓ 0 s\n\n❯ printf x\nx\n✓ 0 s\n~ $", shown());
        assertTrue(bash.ran.isEmpty());
        // What runs in the shell after it has its own output and end.
        AssistantTerminal.Result next = run("ls");
        assertEquals("ran ls", next.output);
        assertEquals(Integer.valueOf(0), next.exitCode);
    }

    @Test
    public void aProgramSaysHowItEnded() {
        open(true);
        com.termux.app.assistant.agent.tools.BashTool.Shown failed = shells.screen().show(1, "cd site && npm test");
        failed.print("1 failed\n");
        failed.end(1);
        until(((AssistantShown) failed)::isDone);
        com.termux.app.assistant.agent.tools.BashTool.Shown cut = shells.screen().show(1, "sleep 99");
        cut.end(null);
        until(((AssistantShown) cut)::isDone);
        assertEquals("site ❯ npm test\n1 failed\n✕ exit 1 · 0 s\n\n❯ sleep 99\n■ 0 s\n~ $", shown());
    }

    @Test
    public void aShellThatIsBusyOrTheUsersShowsNoProgram() {
        open(true);
        run("serve");
        program(1, "echo hidden", "hidden\n");
        assertFalse(shells.takesPrograms(1));
        assertFalse(bash.shows().contains("hidden"));
        bash.write(new byte[] {3}, 0, 1);
        program(1, "echo seen", "seen\n");
        assertTrue(shells.takesPrograms(1));
        shells.onMovedOut(bash);
        program(1, "echo hidden", "hidden\n");
        assertFalse(shells.takesPrograms(1));
        assertFalse(bash.shows().contains("hidden"));
    }

    @Test
    public void nothingIsLaidOverWhatTheUserTypes() {
        open(true);
        com.termux.app.assistant.agent.tools.BashTool.Shown program = shells.screen().show(1, "make");
        program.print("one\n");
        until(() -> bash.shows().contains("one"));
        bash.typedMs = 5L;
        program.print("two\n");
        until(() -> !shells.takesPrograms(1));
        assertFalse(bash.shows().contains("two"));
    }

    /** Another chat's first command ends the shells that sit idle; one that shows a program only looks so. */
    @Test
    public void aShellThatShowsAProgramIsNotEndedForAnotherChats() {
        Bash first = new Bash(true, 0L), second = new Bash(true, 0L);
        next.add(first);
        next.add(second);
        next.add(new Bash(true, 0L));
        bash = first;
        shells.attach(host);
        com.termux.app.assistant.agent.tools.BashTool.Shown program = shells.screen().show(1, "make");
        program.print("working\n");
        until(() -> first.shows().contains("working"));
        AssistantTerminal.Result other = shells.run(2, 0, "ls", 300, () -> false);
        assertEquals("ran ls", other.output);
        assertFalse(first.killed);
        program.end(0);
        until(((AssistantShown) program)::isDone);
        shells.endChat(2);
        assertEquals("ran ls", shells.run(3, 0, "ls", 300, () -> false).output);
        assertTrue(first.killed);
    }

    /** Its folder and variables are what the chat's next command runs on, also while the model thinks or a card waits. */
    @Test
    public void anotherChatsFirstCommandEndsNoShellOfAChatAtWork() {
        Bash first = new Bash(true, 0L);
        next.add(first);
        next.add(new Bash(true, 0L));
        next.add(new Bash(true, 0L));
        bash = first;
        shells.attach(host);
        java.util.Set<Long> atWork = new java.util.HashSet<>(java.util.Collections.singleton(1L));
        shells.setAtWork(atWork::contains);
        assertEquals("ran cd project", run("cd project").output);
        assertEquals("ran ls", shells.run(2, 0, "ls", 300, () -> false).output);
        assertFalse(first.killed);
        atWork.clear();
        shells.endChat(2);
        assertEquals("ran ls", shells.run(3, 0, "ls", 300, () -> false).output);
        assertTrue("its answer has ended, so it may go", first.killed);
    }

    /** Seen on an emulator: with the keyboard put away the window grew, and a prompt stood amid what the command printed. */
    @Test
    public void aNewSizePutsNoPromptAmongWhatAProgramPrints() {
        open(true);
        AssistantShown program = (AssistantShown) shells.screen().show(1, "make");
        program.print("one\n");
        until(() -> bash.shows().contains("one"));
        bash.updateSize(80, 12, 10, 20);
        program.print("two\n");
        program.end(0);
        until(program::isDone);
        assertEquals("❯ make\none\ntwo\n✓ 0 s\n~ $", shown());
        assertFalse("the shell hears of it afterwards", bash.waits || bash.sizeKept);
    }

    @Test
    public void aDeletedChatsProgramOpensNoShell() {
        open(true);
        shells.detach(host);
        AssistantShown program = (AssistantShown) shells.screen().show(1, "make");
        // It is past its own look at whether the chat is there, and waits for the main thread.
        for (long end = System.nanoTime() + 10_000_000_000L; org.robolectric.shadows.ShadowLooper.shadowMainLooper().isIdle(); Thread.yield()) {
            assertTrue("in time", System.nanoTime() < end);
        }
        shells.endAllChats();
        shells.attach(host);
        until(program::isDone);
        assertNull(shells.shellOf(1));
    }

    @Test
    public void aCommandLeftOpenRunsNeitherAloneNorInsideTheNext() {
        open(false);
        assertEquals("ran ls", run("ls").output);
        AssistantTerminal.Result open = shells.run(1, 0, "git commit -m 'don't'", 5_000, () -> false);
        assertEquals(AssistantShells.UNFINISHED, open.problem);
        AssistantTerminal.Result next = run("pwd");
        assertEquals("ran pwd", next.output);
        assertEquals(Integer.valueOf(0), next.exitCode);
        assertEquals(java.util.Arrays.asList("ls", "pwd"), bash.ran);
    }

    /** The user's own rc file may load the marks: the first line's end is not the first command's. */
    @Test
    public void theFirstCommandIsToldFromTheShellsOwnFirstLine() {
        open(true);
        AssistantTerminal.Result first = run("make");
        assertEquals("ran make", first.output);
        assertEquals(Integer.valueOf(0), first.exitCode);
    }

    /** With nvm or conda in it, the rc file runs for seconds, and the shell looks idle all the while. */
    @Test
    public void aSlowStartIsWaitedForNotInterrupted() {
        open(false, 2_000L);
        AssistantTerminal.Result first = run("make");
        assertEquals("ran make", first.output);
        assertEquals(Integer.valueOf(0), first.exitCode);
    }

    @Test
    public void aShellThatTookItsPlaceWithoutMarksIsNotBusyForGood() {
        open(false);
        run("ls");
        assertFalse(shells.run(1, 0, "exec bash", 5_000, () -> false).running);
        AssistantTerminal.Result next = shells.run(1, 0, "pwd", 5_000, () -> false);
        assertEquals("ran pwd", next.output);
        assertFalse(next.running);
    }

    /** "fish" as the last line of ~/.bashrc: the shell the user works in is not the one the terminal started. */
    @Test
    public void aShellOpenedInTheFirstOneIsNoProgramInFront() {
        open(false);
        bash.self = 7;
        assertEquals(Integer.valueOf(0), run("ls").exitCode);
        // Nor one that a command opens, whose first prompt comes with no ended command.
        assertFalse(shells.run(1, 0, "fish", 5_000, () -> false).running);
        assertEquals("ran pwd", run("pwd").output);
        assertEquals(java.util.Arrays.asList("ls", "fish", "pwd"), bash.ran);
        assertFalse(shells.type(1, 0, "fish\r", () -> false).running);
    }

    /** The second line's program stood in front when the first one's prompt was marked, and was taken for the shell. */
    @Test
    public void aProgramOfALineTypedAheadIsNotTheShell() {
        open(false);
        run("ls");
        assertTrue(shells.type(1, 0, "cd site\nserve\r", () -> false).running);
        Bash first = bash;
        bash = new Bash(false, 0L);
        shells.run(2, 0, "ls", 300, () -> false);
        assertFalse(first.killed);
        shells.interrupt(1);
        assertFalse(first.inFront);
        assertEquals("ran pwd", run("pwd").output);
        assertEquals(java.util.Arrays.asList("ls", "cd site", "serve", "pwd"), first.ran);
    }

    /** The user typed "exit" in the shell a command had opened, in the Workspace they took it to. */
    @Test
    public void aShellLeftByTheUserGivesTheFirstOneBack() {
        open(false);
        shells.run(1, 0, "fish", 5_000, () -> false);
        assertEquals("ran ls", run("ls").output);
        bash.self = 0;
        bash.write("\r");
        assertEquals("ran pwd", run("pwd").output);
    }

    /** Taken for a line left open, it got ctrl+c in the middle. */
    @Test
    public void aProgramIsKnownToRunWhereOnlyPromptsAreMarked() {
        open(false);
        bash.silentStarts = true;
        assertTrue(shells.run(1, 0, "serve", 3_500, () -> false).running);
        assertTrue(bash.inFront);
        assertEquals(AssistantShells.BUSY, run("ls").problem);
    }

    @Test
    public void stopReachesAProgramThatWasTypedAtThePrompt() {
        open(false);
        run("ls");
        assertTrue(shells.type(1, 0, "serve\r", () -> false).running);
        shells.interrupt(1);
        assertFalse(bash.inFront);
        // Again after one that was stopped.
        run("serve");
        shells.interrupt(1);
        assertTrue(shells.type(1, 0, "serve\r", () -> false).running);
        shells.interrupt(1);
        assertFalse(bash.inFront);
    }

    /** What a key brought back to the line would run joined to the next command. */
    @Test
    public void whatAKeyLeftOnTheLineIsNotRunWithTheCommand() {
        open(false);
        run("ls");
        shells.run(1, 0, "exec bash", 5_000, () -> false);
        shells.type(1, 0, "\033[A", () -> false);
        shells.run(1, 0, "pwd", 5_000, () -> false);
        assertEquals(java.util.Arrays.asList("ls", "exec bash", "pwd"), bash.ran);
    }

    @Test
    public void whatTheUserLeftOnTheLineIsNotRunWithTheCommand() {
        open(false);
        run("ls");
        bash.write("rm -r ");
        assertEquals("ran pwd", run("pwd").output);
        assertEquals(java.util.Arrays.asList("ls", "pwd"), bash.ran);
    }

    @Test
    public void stopReachesACommandLeftRunningButNothingAtThePrompt() {
        open(false);
        AssistantTerminal.Result serves = run("serve");
        assertTrue(serves.running);
        assertNull(serves.exitCode);
        shells.interrupt(1);
        assertFalse(bash.inFront);
        int prompts = bash.emulator.getPromptsBegun();
        shells.interrupt(1);
        run("ls");
        shells.interrupt(1);
        assertEquals(prompts + 1, bash.emulator.getPromptsBegun());
    }

    private void panes(int count) {
        open(false);
        for (int i = 0; i < count; i++) next.add(new Bash(false, 0L));
    }

    @Test
    public void aWorkspaceGetsAPaneForEachCommandAndSaysWhatEachShows() {
        panes(2);
        AssistantTerminal.Result built = shells.build(1, "Show", java.util.Arrays.asList("serve", "ls"), () -> false);
        assertEquals(java.util.Arrays.asList("0 Show 0", "40 Show 1"), placed);
        assertNull(built.problem);
        assertTrue(built.output, built.output.contains("Pane 1 (60 columns, 20 rows): serve\nRunning. It shows:\n~ $ serve\nserving on 3000"));
        assertTrue(built.output, built.output.contains("Pane 2 (60 columns, 20 rows): ls\nEnded with exit code 0. It shows:\n~ $ ls\nran ls"));
        assertEquals("Show", shells.workspaceOf(1, 2));
        assertNull(shells.workspaceOf(1, 3));

        // They are the user's: the answer's end, and the chat's, leave them alone.
        shells.interrupt(1);
        assertTrue(started.get(0).inFront);
        assertFalse(shells.owns(started.get(0)));
        assertFalse(shells.type(1, 1, "\u0003", () -> false).running);
        assertEquals("ran htop", shells.run(1, 1, "htop", 5_000, () -> false).output);
        assertTrue(shells.run(1, 2, "serve 2", 300, () -> false).running);
        shells.interrupt(1);
        assertTrue(started.get(1).inFront);
        shells.endChat(1);
        assertFalse(started.get(0).killed);
        assertNull(shells.workspaceOf(1, 1));
    }

    /** Another chat's first command ends this one's idle shell, and its own next command opens a new one. */
    @Test
    public void aChatKeepsItsWorkspaceWhenItsOwnShellIsEnded() {
        open(false);
        run("ls");
        next.add(new Bash(false, 0L));
        shells.build(1, "Show", java.util.Collections.singletonList("serve"), () -> false);
        Bash own = bash;
        bash = new Bash(false, 0L);
        shells.run(2, 0, "ls", 5_000, () -> false);
        assertTrue(own.killed);
        assertEquals("Show", shells.workspaceOf(1, 1));
        bash = new Bash(false, 0L);
        run("ls");
        assertEquals("Show", shells.workspaceOf(1, 0));

        // A closed one keeps its number.
        started.get(0).killed = true;
        assertNull(shells.workspaceOf(1, 0));
        next.add(new Bash(false, 0L));
        assertTrue(shells.build(1, "More", java.util.Collections.singletonList("ls"), () -> false).output.contains("Pane 2 ("));
        assertEquals("More", shells.workspaceOf(1, 2));
    }

    @Test
    public void aStopWhileItIsSetUpEndsWhatItStartedAndLaterOnesDoNot() {
        panes(2);
        java.util.function.BooleanSupplier stop = () -> !started.isEmpty() && started.get(0).inFront;
        assertTrue(shells.build(1, "Show", java.util.Arrays.asList("serve", "serve 2"), stop).output.contains("The user stopped it"));
        shells.interrupt(1);
        assertFalse(started.get(0).inFront);

        assertTrue(shells.type(1, 1, "serve\r", () -> false).running);
        shells.interrupt(1);
        assertTrue(started.get(0).inFront);
    }

    @Test
    public void withNoRoomForMoreTerminalsItSaysSoAtOnce() {
        panes(3);
        room = 2;
        assertEquals(AssistantShells.FULL, shells.build(1, "Show", java.util.Arrays.asList("a", "b", "c"), () -> false).problem);
        assertEquals(1, refused);
        assertTrue(started.get(0).killed && started.get(1).killed);
        assertEquals(AssistantShells.FULL, run("ls").problem);
        assertEquals(2, refused);
    }

    /** A terminal of the user's, with something half typed in it; the chat has pane 1 of it. */
    private void share(boolean ownMarks, boolean fish) {
        open(ownMarks);
        bash.fish = fish;
        bash.write("rm -r ");
        open.add(new OpenTerminal(bash, "~", 1, null));
        assertEquals(open, shells.toShare(AssistantShells.NEW_CHAT));
        shells.share(AssistantShells.NEW_CHAT, open.get(0));
        assertTrue(shells.toShare(AssistantShells.NEW_CHAT).isEmpty());
        shells.beginChat(1);
        assertTrue(shells.sharedWith(AssistantShells.NEW_CHAT).isEmpty());
        assertTrue(shells.isShared(1, 1));
    }

    @Test
    public void whatTheUserHalfTypedInATerminalTheyShareIsNotRunWithTheCommand() {
        for (boolean fish : new boolean[]{false, true}) {
            open.clear();
            shells.endChat(1);
            share(fish, fish);
            assertEquals("ran ls", shells.run(1, 1, "ls", 5_000, () -> false).output);
            // They went on in it: its prompt is another one now.
            bash.prompt = "~/site $ ";
            bash.write("cd site\rgit ");
            assertEquals("ran pwd", shells.run(1, 1, "pwd", 5_000, () -> false).output);
            assertEquals(java.util.Arrays.asList("ls", "cd site", "pwd"), bash.ran);
        }
    }

    @Test
    public void aSharedTerminalStaysTheUsers() {
        share(true, false);
        AssistantTerminal.Shared shown = shells.shared(1).get(0);
        assertEquals("~ $ rm -r", shown.shows.trim());
        assertFalse(shown.running);
        bash.write("\u0003serve\r");
        assertTrue(shells.shared(1).get(0).running);
        assertEquals(AssistantShells.BUSY, shells.run(1, 1, "ls", 300, () -> false).problem);
        shells.interrupt(1);
        shells.endChat(1);
        assertTrue("What they run and the terminal itself are not the chat's to end", bash.inFront && !bash.killed);
    }

    /** The chip, the question and the link back name it as its title bar does now. */
    @Test
    public void aSharedTerminalIsCalledWhatItIsCalledNow() {
        share(true, false);
        assertEquals("~", shells.workspaceOf(1, 1));
        open.set(0, new OpenTerminal(bash, "npm run dev", 2, "Site"));
        assertEquals("npm run dev", shells.workspaceOf(1, 1));
        assertEquals(open, shells.sharedWith(1));
        assertTrue(shells.stillThere(1, 1, "~"));
        assertFalse(shells.stillThere(1, 1, "htop"));
        assertNull("It is no Workspace the chat set up", shells.workspaceOf(1, 0));
    }

    @Test
    public void takenBackWhileACommandRunsNothingMoreIsRead() {
        share(true, false);
        AssistantTerminal.Result left = shells.run(1, 1, "serve", 5_000, () -> {
            if (bash.inFront) assertEquals(1, shells.unshare(1, bash));
            return false;
        });
        assertTrue(left.closed);
        assertEquals(AssistantTerminal.Result.takenBack().problem, left.problem);
        assertEquals("", left.output);
        assertTrue(bash.inFront);
        assertTrue(shells.shared(1).isEmpty());
        assertEquals(AssistantShells.NONE_OPEN, shells.read(1, 1, 20, 0, () -> false).problem);
        shells.share(1, open.get(0));
        assertTrue("Under a number of its own", shells.isShared(1, 2));
    }

    /** The chat may read and use it already: a chip's "Stop sharing" would not hold for it. */
    @Test
    public void aPaneItSetUpIsNotOfferedToShare() {
        panes(1);
        shells.build(1, "Show", java.util.Collections.singletonList("ls"), () -> false);
        open.add(new OpenTerminal(started.get(0), "~", 1, "Show"));
        assertTrue(shells.toShare(1).isEmpty());
        assertEquals(open, shells.toShare(2));
    }

    /** The card shows what is typed, and the shell would run what stands on the line with it. */
    @Test
    public void whatIsTypedAtTheUsersPromptRunsAloneAndAKeyDoesNothing() {
        share(true, false);
        for (String key : new String[]{"\r", "\u001b[A", "\u0003", "\u0004"}) {
            assertEquals(AssistantShells.AT_PROMPT, shells.type(1, 1, key, () -> false).problem);
        }
        assertEquals("ran ls", shells.type(1, 1, "ls\r", () -> false).output);
        assertEquals(java.util.Collections.singletonList("ls"), bash.ran);
        bash.write("serve\r");
        shells.type(1, 1, "\u0003", () -> false);
        assertFalse("A program still takes keys", bash.inFront);
    }

    /** What fish does not take, it leaves on the line: the next command would be typed behind it. */
    @Test
    public void aLineTheShellRefusesIsDroppedAndToldAsNotRun() {
        open(true);
        bash.fish = true;
        assertEquals("ran ls", run("ls").output);
        AssistantTerminal.Result refused = shells.run(1, 0, "while true; do date; done", 5_000, () -> false);
        assertTrue(refused.problem, refused.problem.startsWith(AssistantShells.REFUSED));
        assertTrue(refused.problem, refused.problem.contains("'do' is no command"));
        assertEquals("ran pwd", run("pwd").output);
        assertEquals(java.util.Arrays.asList("ls", "pwd"), bash.ran);

        panes(2);
        for (Bash each : next) each.fish = true;
        AssistantTerminal.Result built = shells.build(1, "Show", java.util.Arrays.asList("for i in 1; do top; done", "git commit -m 'don't'"), () -> false);
        assertTrue(built.output, built.output.contains("done\n" + AssistantShells.REFUSED));
        assertTrue(built.output, built.output.contains("'don't'\n" + AssistantShells.UNFINISHED));
        assertEquals("ran htop", shells.run(1, 1, "htop", 5_000, () -> false).output);
        assertEquals("ran htop", shells.run(1, 2, "htop", 5_000, () -> false).output);
    }

    @Test
    public void whatWasStartedForAWorkspaceButNeverPutThereEnds() {
        panes(3);
        boolean[] stopped = new boolean[1];
        whenPlaced = () -> stopped[0] = true;
        AssistantTerminal.Result built = shells.build(1, "Show", java.util.Arrays.asList("a", "b", "c"), () -> stopped[0]);
        assertEquals(1, placed.size());
        assertTrue(built.output, built.output.contains("1 of 3 panes"));
        assertFalse(started.get(0).killed);
        assertTrue(started.get(0).ran.isEmpty());
        assertTrue(started.get(1).killed && started.get(2).killed);

        closed = true;
        next.add(new Bash(false, 0L));
        assertEquals(AssistantShells.NOT_READY, shells.build(1, "Show", java.util.Collections.singletonList("a"), () -> false).problem);
        assertTrue(started.get(3).killed);
    }

    // -------------------------------------------------------------- typing at a prompt of the user's

    private static final String PASTES_WHOLE = "\033[?2004h";

    /** What {@code command} came to: "typed" or "copied". */
    private String typeAtPrompt(String command) {
        boolean[] copied = {false};
        opens = true;
        shells.attach(host);
        shells.typeAtPrompt(command, () -> copied[0] = true);
        org.robolectric.shadows.ShadowLooper.idleMainLooper(6, java.util.concurrent.TimeUnit.SECONDS);
        return copied[0] ? "copied" : "typed";
    }

    @Test
    public void aCommandIsTypedInTheTerminalLookedAtLastAndNotRun() {
        Bash last = new Bash(true, 0), other = new Bash(true, 0);
        last.print(PASTES_WHOLE);
        open.add(new OpenTerminal(last, "bash", 1, null));
        open.add(new OpenTerminal(other, "bash", 2, null));
        assertEquals("typed", typeAtPrompt("pkg install fish"));
        assertEquals("\033[200~pkg install fish\033[201~", last.line.toString());
        assertTrue(last.ran.isEmpty());
        assertEquals("", other.line.toString());
        assertTrue("no new one", asked.isEmpty());
        assertEquals(java.util.Collections.singletonList(last), wentTo);
    }

    @Test
    public void whereAProgramRunsItGetsATerminalOfItsOwn() {
        Bash busy = new Bash(true, 0);
        busy.inFront = true;
        open.add(new OpenTerminal(busy, "vim", 1, null));
        Bash fresh = new Bash(true, 0);
        fresh.print(PASTES_WHOLE);
        next.add(fresh);
        assertEquals("typed", typeAtPrompt("ls"));
        assertEquals("", busy.line.toString());
        assertEquals("\033[200~ls\033[201~", fresh.line.toString());
        assertEquals("the user's own shell", java.util.Collections.singletonList(false), asked);
    }

    /** Such a shell would run each line as it comes. */
    @Test
    public void severalLinesAreCopiedForAShellThatTakesThemOneByOne() {
        Bash plain = new Bash(true, 0);
        open.add(new OpenTerminal(plain, "sh", 1, null));
        assertEquals("copied", typeAtPrompt("cd x\nrm -r y"));
        assertTrue(plain.ran.isEmpty());
        assertEquals("", plain.line.toString());
        assertEquals("one line has no Enter in it", "typed", typeAtPrompt("ls"));
        assertEquals("ls", plain.line.toString());
        assertTrue(plain.ran.isEmpty());
        open.clear();
        room = 0;
        assertEquals("no terminal to be had", "copied", typeAtPrompt("ls"));
        assertEquals("nothing to type", "typed", typeAtPrompt(" \n"));
    }

    /** tmux in a start-up file takes a paste as one piece itself, and hands its lines on one by one. */
    @Test
    public void aProgramThatTakesPastesIsNoPrompt() {
        Bash fresh = new Bash(true, 0);
        fresh.print(PASTES_WHOLE);
        fresh.inFront = true;
        next.add(fresh);
        assertEquals("copied", typeAtPrompt("cd x\nrm -r y"));
        assertEquals("", fresh.line.toString());
        next.add(fresh);
        assertEquals("nor is one line typed into it", "copied", typeAtPrompt("ls"));
        // Found on an emulator: bash gives what its start-up file runs no group of its own, so it looked like the shell.
        fresh.inFront = false;
        fresh.busyInFile = true;
        next.add(fresh);
        assertEquals("copied", typeAtPrompt("cd x\nrm -r y"));
        // Where the phone does not tell what a shell waits for, a program's own screen does.
        fresh.busyInFile = false;
        fresh.print("\033[?1049h");
        next.add(fresh);
        assertEquals("copied", typeAtPrompt("cd x\nrm -r y"));
        open.add(new OpenTerminal(fresh, "tmux", 1, null));
        Bash other = new Bash(true, 0);
        other.print(PASTES_WHOLE);
        next.add(other);
        assertEquals("typed", typeAtPrompt("ls"));
        assertEquals("nor is it a prompt later on", "\033[200~ls\033[201~", other.line.toString());
        assertEquals("", fresh.line.toString());
        assertTrue(fresh.ran.isEmpty());
    }

    /** After a restart a terminal starts when it is first gone to: that one is used, no second one opened beside it. */
    @Test
    public void aTerminalThatHasYetToStartIsWaitedFor() {
        Bash last = new Bash(true, 0);
        last.unseen = true;
        open.add(new OpenTerminal(last, "bash", 1, null));
        main().postDelayed(() -> last.unseen = false, 300L);
        main().postDelayed(() -> last.print(PASTES_WHOLE), 900L);
        assertEquals("typed", typeAtPrompt("ls"));
        assertEquals("once it takes pastes", "\033[200~ls\033[201~", last.line.toString());
        assertEquals(java.util.Collections.singletonList(last), wentTo);
        assertTrue("no second one", asked.isEmpty());
        assertTrue(!last.killed);
    }

    private static android.os.Handler main() {
        return new android.os.Handler(android.os.Looper.getMainLooper());
    }

    /** What a dropped connection left on does not make a shell take several lines as one piece. */
    @Test
    public void severalLinesGoOnlyToAShellThatIsKnownToTakeThem() {
        Bash dash = new Bash(true, 0);
        dash.print(PASTES_WHOLE);
        shellName = "dash";
        open.add(new OpenTerminal(dash, "dash", 1, null));
        assertEquals("copied", typeAtPrompt("cd x\nrm -r y"));
        assertEquals("", dash.line.toString());
        assertEquals("typed", typeAtPrompt("ls"));
        assertTrue(dash.ran.isEmpty());
        Bash zsh = new Bash(true, 0);
        zsh.print(PASTES_WHOLE);
        shellName = "zsh";
        open.set(0, new OpenTerminal(zsh, "zsh", 1, null));
        assertEquals("typed", typeAtPrompt("cd x\nrm -r y"));
    }

    @Test
    public void aNewTerminalThatNobodyCanGoToIsNotLeftRunning() {
        Bash fresh = new Bash(true, 0);
        next.add(fresh);
        boolean[] copied = {false};
        shells.attach(host);
        shells.typeAtPrompt("ls", () -> copied[0] = true);
        assertTrue(copied[0]);
        assertTrue(fresh.killed);
        // The user's own stays.
        Bash last = new Bash(true, 0);
        open.add(new OpenTerminal(last, "bash", 1, null));
        shells.typeAtPrompt("ls", () -> { });
        assertFalse(last.killed);
    }

    private static Bash in(String folder) {
        Bash bash = new Bash(true, 0) {
            @Override public String getCwd() { return folder; }
        };
        bash.print(PASTES_WHOLE);
        return bash;
    }

    @Test
    public void toAFolderItGoesWhereAPromptStandsInItAlready() throws Exception {
        String folder = java.nio.file.Files.createTempDirectory("there").toString();
        opens = true;
        shells.attach(host);
        Bash busy = in(folder), there = in(folder);
        busy.inFront = true;
        open.add(new OpenTerminal(busy, "vim", 1, null));
        open.add(new OpenTerminal(in("/"), "bash", 2, null));
        open.add(new OpenTerminal(there, "bash", 3, null));
        shells.goTo(new java.io.File(folder + "/../" + new java.io.File(folder).getName()));
        assertEquals(java.util.Collections.singletonList(there), wentTo);
        assertTrue("no new one", asked.isEmpty());

        open.remove(2);
        Bash fresh = in(folder);
        next.add(fresh);
        shells.goTo(new java.io.File(folder));
        assertEquals("the user's own shell", java.util.Collections.singletonList(false), asked);
        assertEquals(java.util.Arrays.asList(there, fresh), wentTo);

        // One nobody can be shown is not left behind.
        opens = false;
        Bash lost = in(folder);
        next.add(lost);
        room = 1;
        shells.goTo(new java.io.File(folder));
        assertTrue(lost.killed);
    }
}
