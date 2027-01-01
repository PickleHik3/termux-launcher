package com.termux.app.assistant.agent.tools;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.assistant.agent.AgentTool;
import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.assistant.agent.ToolRegistry;
import com.termux.app.assistant.agent.ToolResult;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/** The plain tools on real files and a real shell. */
public class ToolsTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private final AtomicBoolean stopped = new AtomicBoolean();
    private final StringBuilder progress = new StringBuilder();
    private final Set<String> activated = new HashSet<>();
    private File work;
    private File home;
    private ToolContext context;

    @Before
    public void setUp() throws Exception {
        home = folder.newFolder("home").getCanonicalFile();
        work = new File(home, "chat");
        assertTrue(work.mkdirs());
        context = new ToolContext(1, 2, work, home, stopped::get, progress::append, activated);
    }

    private ToolResult run(AgentTool tool, Object... keysAndValues) throws Exception {
        return tool.run(args(keysAndValues), context);
    }

    private static JSONObject args(Object... keysAndValues) throws Exception {
        JSONObject args = new JSONObject();
        for (int i = 0; i < keysAndValues.length; i += 2) args.put((String) keysAndValues[i], keysAndValues[i + 1]);
        return args;
    }

    private File file(File dir, String name, String text) throws Exception {
        File file = new File(dir, name);
        file.getParentFile().mkdirs();
        java.nio.file.Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
        return file;
    }

    private static String text(File file) throws Exception {
        return new String(java.nio.file.Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    @Test
    public void aLongFileIsReadInPartsThatSayWhereToGoOn() throws Exception {
        StringBuilder lines = new StringBuilder();
        for (int i = 1; i <= 5000; i++) lines.append("line ").append(i).append('\n');
        file(work, "long.txt", lines.toString());

        ToolResult first = run(new ReadTool(), "path", "long.txt");
        assertTrue(first.text.startsWith("line 1\n"));
        assertTrue(first.text.endsWith("[lines 1-2000 of 5000; continue with offset=2001]"));

        ToolResult part = run(new ReadTool(), "path", "long.txt", "offset", 4999, "limit", "10");
        assertEquals("line 4999\nline 5000\n", part.text);
        assertTrue(run(new ReadTool(), "path", "long.txt", "offset", 6000).error);
    }

    @Test
    public void aLineOfAnyLengthIsReadOnlyAsFarAsItIsShown() throws Exception {
        file(work, "one.json", "x".repeat(900_000) + "needle\r\nlast needle");
        assertTrue(run(new ReadTool(), "path", "one.json").text.length() < 100_000);
        assertEquals("last needle", run(new ReadTool(), "path", "one.json", "offset", 2).text.trim());
        assertTrue(run(new GrepTool(), "pattern", "needle$", "path", "one.json").text.startsWith("one.json:2: last needle"));
    }

    @Test
    public void editLeavesAFileInAnotherEncodingAlone() throws Exception {
        File old = new File(work, "latin.txt");
        byte[] bytes = "caf\u00e9 one".getBytes(StandardCharsets.ISO_8859_1);
        java.nio.file.Files.write(old.toPath(), bytes);
        JSONArray edits = new JSONArray().put(new JSONObject().put("oldText", "one").put("newText", "two"));
        assertTrue(run(new EditTool(), "path", "latin.txt", "edits", edits).error);
        org.junit.Assert.assertArrayEquals(bytes, java.nio.file.Files.readAllBytes(old.toPath()));
    }

    @Test
    public void readSaysWhatItCannotRead() throws Exception {
        file(work, "blob", "a\u0000b");
        assertTrue(run(new ReadTool(), "path", "blob").text.contains("not a text file"));
        assertTrue(run(new ReadTool(), "path", "nope").text.startsWith("No such file"));
        assertTrue(run(new ReadTool(), "path", "~").text.contains("use ls"));
    }

    @Test
    public void writeMakesFoldersAndOnlyReplacingTheUsersOwnFileAsks() throws Exception {
        WriteTool write = new WriteTool();
        assertFalse(run(write, "path", "a/b/new.txt", "content", "hello").error);
        assertEquals("hello", text(new File(work, "a/b/new.txt")));

        File theirs = file(home, "notes.txt", "mine");
        assertEquals(Risk.CHANGE, write.risk(args("path", "a/b/new.txt"), context));
        assertEquals(Risk.CHANGE, write.risk(args("path", "~/brand-new.txt"), context));
        assertEquals(Risk.OVERWRITE, write.risk(args("path", "~/notes.txt"), context));
        assertEquals(Risk.OVERWRITE, write.risk(args("path", "../notes.txt"), context));
        assertEquals("mine", text(theirs));
        // Where the app keeps what the user set, the Assistant's own terms among it.
        for (String terms : new String[] {"/data/data/any/shared_prefs/assistant_page.xml", "shared_prefs/new.xml"}) {
            assertEquals(Risk.ALWAYS, write.risk(args("path", terms), context));
            assertEquals(Risk.ALWAYS, new EditTool().risk(args("path", terms), context));
        }
    }

    @Test
    public void editReplacesExactPiecesOfTheFileAsItWas() throws Exception {
        File file = file(work, "code.txt", "alpha\nbeta\ngamma\nbeta2\n");
        JSONArray edits = new JSONArray()
            .put(args("oldText", "gamma", "newText", "GAMMA"))
            .put(args("oldText", "alpha", "newText", "beta\nALPHA"));
        assertFalse(run(new EditTool(), "path", "code.txt", "edits", edits).error);
        assertEquals("beta\nALPHA\nbeta\nGAMMA\nbeta2\n", text(file));
    }

    @Test
    public void anEditThatCouldMeanTwoPlacesOrNoneChangesNothing() throws Exception {
        File file = file(work, "code.txt", "one two one\n");
        EditTool edit = new EditTool();
        org.junit.Assert.assertNull("what cannot be made changes no line", edit.linesChanged(args("path", "code.txt", "edits",
            new JSONArray().put(args("oldText", "one", "newText", "1"))), context));
        assertTrue(run(edit, "path", "code.txt", "edits", new JSONArray().put(args("oldText", "one", "newText", "1")))
            .text.contains("more than once"));
        assertTrue(run(edit, "path", "code.txt", "edits", new JSONArray().put(args("oldText", "three", "newText", "3")))
            .text.contains("not in the file"));
        assertTrue(run(edit, "path", "code.txt", "edits", new JSONArray()
            .put(args("oldText", "two", "newText", "2")).put(args("oldText", "one two", "newText", "x")))
            .text.contains("overlap"));
        assertEquals("one two one\n", text(file));
        // The one edit sent bare, as some models do.
        assertFalse(run(edit, "path", "code.txt", "oldText", "two", "newText", "2").error);
        assertEquals("one 2 one\n", text(file));
    }

    @Test
    public void lsListsHiddenFilesAndMarksFolders() throws Exception {
        file(work, "b.txt", "");
        file(work, ".hidden", "");
        file(work, "sub/inner.txt", "");
        assertEquals(".hidden\nb.txt\nsub/\n", run(new LsTool()).text);
    }

    @Test
    public void grepFindsLinesBelowAFolderWithinItsLimits() throws Exception {
        file(work, "a.md", "nothing\nThe Needle here\n");
        file(work, "sub/b.txt", "needle too\n");
        file(work, "sub/c.md", "needle (third\n");
        file(work, ".git/objects/x", "needle in git\n");
        file(work, "blob", "needle\u0000");
        GrepTool grep = new GrepTool();

        assertEquals("sub/b.txt:1: needle too\nsub/c.md:1: needle (third\n", run(grep, "pattern", "needle").text);
        assertEquals("a.md:2: The Needle here\nsub/c.md:1: needle (third\n",
            run(grep, "pattern", "needle", "ignoreCase", true, "glob", "*.md").text);
        assertEquals("sub/c.md:1: needle (third\n", run(grep, "pattern", "needle (", "literal", true).text);
        assertTrue(run(grep, "pattern", "needle (").text.startsWith("Not a regular expression"));
        assertTrue(run(grep, "pattern", "needle", "ignoreCase", true, "limit", 2).text.endsWith("[more matches not shown: narrow the pattern or the path]\n"));
        assertEquals("No matches in 3 files.", run(grep, "pattern", "absent").text);
        assertEquals("sub/c.md:1: needle (third\n", run(grep, "pattern", "needle", "glob", "sub/*.md").text);
    }

    private static BashTool bash() {
        return new BashTool((command, directory) ->
            new ProcessBuilder("/bin/sh", "-c", command).directory(directory).redirectErrorStream(true).start(), null);
    }

    @Test
    public void bashReturnsWhatWasPrintedAndHowItEnded() throws Exception {
        file(work, "here.txt", "");
        ToolResult ok = run(bash(), "command", "ls; echo to-err 1>&2");
        assertFalse(ok.error);
        assertEquals("here.txt\nto-err\n", ok.text);
        assertEquals("here.txt\nto-err\n", progress.toString());

        ToolResult failed = run(bash(), "command", "echo before; exit 3");
        assertTrue(failed.error);
        assertEquals("before\n[exit code 3]", failed.text);
        assertEquals("(no output)", run(bash(), "command", "true").text);
        // Nothing can be typed: a program that asks reads the end and goes on.
        assertEquals("got:\n", run(bash(), "command", "read answer; echo got:$answer").text);
    }

    /** launcherctl keeps one chat's panes together by it (ADR 0083). */
    @Test
    public void bashStartsTheCommandForItsChat() throws Exception {
        BashTool told = new BashTool(new BashTool.Starter() {
            @Override public Process start(String command, File directory) {
                throw new AssertionError("the chat was left out");
            }

            @Override public Process start(String command, File directory, long chatId) throws java.io.IOException {
                return new ProcessBuilder("/bin/sh", "-c", "echo chat " + chatId + "; " + command).directory(directory)
                    .redirectErrorStream(true).start();
            }
        }, null);
        assertEquals("chat " + context.chatId + "\ndone\n", run(told, "command", "echo done").text);
    }

    /** What the user watches is the program's own output; the model is told the words of it, and the same with nobody watching. */
    @Test(timeout = 20_000)
    public void bashShowsTheColoursAndTellsTheWords() throws Exception {
        StringBuilder seen = new StringBuilder();
        BashTool watched = new BashTool((command, directory) ->
            new ProcessBuilder("/bin/sh", "-c", command).directory(directory).redirectErrorStream(true).start(),
            (chatId, command) -> {
                seen.append(chatId).append(" $ ").append(command).append('\n');
                return new BashTool.Shown() {
                    @Override public void print(String piece) { seen.append(piece); }

                    @Override public void end(Integer exit) { seen.append(exit == null ? "[cut]" : "[end " + exit + "]"); }
                };
            });
        String red = "printf '\\033[31mred\\033[0m\\n'";
        assertEquals("red\n", run(watched, "command", red).text);
        assertEquals("red\n", progress.toString());
        assertEquals(context.chatId + " $ " + red + "\n\033[31mred\033[0m\n[end 0]", seen.toString());
        assertEquals("red\n", run(bash(), "command", red).text);
        run(watched, "command", "exit 3");
        assertTrue(seen.toString().endsWith("[end 3]"));
        run(watched, "command", "exec sleep 30", "timeout", 1);
        assertTrue(seen.toString().endsWith("[cut]"));
    }

    @Test
    public void bashWritingToAFileOfTheUsersAsksOnlyWhenItIsThere() throws Exception {
        assertEquals(Risk.CHANGE, bash().risk(args("command", "echo x > ~/new.txt"), context));
        file(home, "old.txt", "mine");
        assertEquals(Risk.OVERWRITE, bash().risk(args("command", "echo x > ~/old.txt"), context));
    }

    @Test
    public void theChatsOwnFilesAreItsToChangeHoweverTheyAreNamed() throws Exception {
        file(work, "a.txt", "x");
        file(home, "diary.txt", "mine");
        String own = new File(work, "a.txt").getPath();
        assertEquals(Risk.CHANGE, bash().risk(args("command", "rm " + own), context));
        assertEquals(Risk.CHANGE, bash().risk(args("command", "echo more >> " + own), context));
        assertEquals(Risk.CHANGE, bash().risk(args("command", "sed -i s/x/y/ a.txt"), context));
        // A file of the user's is changed by adding to it too, also through a variable.
        assertEquals(Risk.OVERWRITE, bash().risk(args("command", "echo todo >> ~/diary.txt"), context));
        assertEquals(Risk.OVERWRITE, bash().risk(args("command", "f=~/diary.txt; echo todo >> \"$f\""), context));
        assertEquals(Risk.DESTRUCTIVE, bash().risk(args("command", "rm " + new File(home, "diary.txt").getPath()), context));
    }

    @Test
    public void aScriptIsAsRiskyAsWhatItsLinesDo() throws Exception {
        file(work, "cleanup.sh", "#!/bin/sh\necho tidying\nrm -rf ~/eval-out\n");
        file(work, "build.sh", "mkdir -p out\necho built > out/log\n");
        file(work, "outer", "echo first\nsh cleanup.sh\n");
        file(work, "tool.py", "import shutil\n");
        assertEquals(Risk.DESTRUCTIVE, bash().risk(args("command", "bash cleanup.sh"), context));
        assertEquals(Risk.DESTRUCTIVE, bash().risk(args("command", "chmod +x cleanup.sh && ./cleanup.sh"), context));
        assertEquals(Risk.DESTRUCTIVE, bash().risk(args("command", "sh outer"), context));
        assertEquals(Risk.CHANGE, bash().risk(args("command", "bash build.sh"), context));
        assertEquals(Risk.CHANGE, bash().risk(args("command", "python tool.py"), context));
    }

    @Test
    public void aFileChangeSaysWhatChangesOnItsCard() throws Exception {
        assertEquals("edit ~/notes.txt\n- old line\n+ new line\n+ and another",
            new EditTool().summary(args("path", "~/notes.txt", "edits",
                new JSONArray().put(args("oldText", "old line", "newText", "new line\nand another"))), context));
        assertEquals("write ~/a.txt\n+ 1\n+ 2\n+ 3\n+ 4\n+ 5\n+ 6\n+ … 2 more lines",
            new WriteTool().summary(args("path", "~/a.txt", "content", "1\n2\n3\n4\n5\n6\n7\n8\n"), context));
        // Over a file that is there, the card says all of it goes.
        file(home, "diary.txt", "monday\ntuesday\n");
        assertEquals("write ~/diary.txt\n- all 2 lines of the file as it is\n+ todo",
            new WriteTool().summary(args("path", "~/diary.txt", "content", "todo\n"), context));
        // And a script that deletes shows the line that does.
        file(work, "cleanup.sh", "echo tidying\nrm -rf ~/eval-out\n");
        assertEquals("sh cleanup.sh\n# in cleanup.sh:\nrm -rf ~/eval-out", bash().summary(args("command", "sh cleanup.sh"), context));
    }

    @Test(timeout = 20_000)
    public void bashEndsAProgramThatRunsTooLongOrIsStopped() throws Exception {
        ToolResult late = run(bash(), "command", "echo started; exec sleep 30", "timeout", 1);
        assertTrue(late.error);
        assertEquals("started\n[stopped: still running after 1 s]", late.text);

        stopped.set(true);
        assertTrue(run(bash(), "command", "exec sleep 30").text.endsWith("[stopped by the user]"));
    }

    @Test(timeout = 20_000)
    public void bashKeepsTheStartAndTheEndOfALongOutput() throws Exception {
        ToolResult result = run(bash(), "command", "echo FIRST; seq 1 20000; echo LAST");
        assertTrue(result.text.startsWith("FIRST\n1\n"));
        assertTrue(result.text.endsWith("20000\nLAST\n"));
        assertTrue(result.text.contains("characters left out"));
        assertTrue(result.text.length() < 31_000);
    }

    @Test
    public void toolSearchBringsInWhatItFinds() throws Exception {
        AgentTool terminal = new AgentTool() {
            @Override public String name() { return "terminal"; }
            @Override public String description() { return "Type at a program that asks questions"; }
            @Override public JSONObject parameters() { return new JSONObject(); }
            @Override public Risk risk(JSONObject args, ToolContext context) { return Risk.CHANGE; }
            @Override public ToolResult run(JSONObject args, ToolContext context) { return ToolResult.ok(""); }
            @Override public boolean deferred() { return true; }
            @Override public String keywords() { return "interactive tty ssh"; }
        };
        ToolRegistry registry = new ToolRegistry().add(new LsTool()).add(terminal);
        ToolSearchTool search = new ToolSearchTool(registry);

        assertTrue(run(search, "query", "bake a cake").text.startsWith("No other tool"));
        assertTrue(activated.isEmpty());
        assertTrue(run(search, "query", "an interactive program").text.contains("- terminal:"));
        assertTrue(activated.contains("terminal"));
        // What is always sent is never a find.
        assertFalse(run(search, "query", "ls folder").text.contains("- ls"));
    }

    private ToolResult edit(String path, String old, String now) throws Exception {
        return run(new EditTool(), "path", path, "edits", new JSONArray().put(args("oldText", old, "newText", now)));
    }

    /** {@code read} shows no {@code \r}, so the model cannot write one. */
    @Test
    public void editFindsLinesOfAWindowsFileAndKeepsItsLineEnds() throws Exception {
        File file = file(work, "win.txt", "\uFEFFone\r\ntwo\r\nthree\r\nfour");
        assertFalse(edit("win.txt", "one\ntwo\n", "1\n2\n").error);
        assertEquals("\uFEFF1\r\n2\r\nthree\r\nfour", text(file));
        assertFalse(edit("win.txt", "three", "3\n3b").error);
        assertFalse(edit("win.txt", "\nfour", "\n4\n5").error);
        assertEquals("\uFEFF1\r\n2\r\n3\r\n3b\r\n4\r\n5", text(file));
        assertFalse(edit("win.txt", "2\r\n3\r\n", "2\r\n").error);
        assertEquals("\uFEFF1\r\n2\r\n3b\r\n4\r\n5", text(file));
    }

    @Test
    public void editSeesPastQuotesDashesAndSpacesNobodySeesAndChangesNoOther() throws Exception {
        File file = file(work, "said.md", "keep \u201Cthis\u201D  \nIt\u2019s a \u2014 b   \nnext\u00A0line\nend \u2018x\u2019\n");
        assertFalse(edit("said.md", "It's a - b\nnext line", "Now").error);
        assertEquals("keep \u201Cthis\u201D  \nNow\nend \u2018x\u2019\n", text(file));
        // Found loosely it must still be one place, and what is there as written comes first.
        file(work, "two.md", "a\u2013b\na\u2014b\n");
        assertTrue(edit("two.md", "a-b", "c").text.contains("more than once"));
        File exact = file(work, "exact.md", "a\u2013b\na-b\n");
        assertFalse(edit("exact.md", "a-b", "c").error);
        assertEquals("a\u2013b\nc\n", text(exact));
        assertTrue(edit("exact.md", "  \n", "c").error);
    }

    @Test
    public void theWholeOfALongOutputIsSavedAndAShortOneIsNot() throws Exception {
        File outputs = new File(home, "outputs");
        ToolContext saving = new ToolContext(1, 2, work, outputs, home, stopped::get, progress::append, activated);
        BashTool bash = new BashTool((command, dir) -> new ProcessBuilder("sh", "-c", command).directory(dir).redirectErrorStream(true).start(), null);
        bash.run(args("command", "echo hi"), saving);
        assertFalse(outputs.exists());

        ToolResult result = bash.run(args("command", "seq 1 20000; exit 3"), saving);
        assertTrue(result.text.length() <= com.termux.app.assistant.agent.ToolOutput.MOST_CHARS);
        assertTrue(result.text.endsWith("20000\n[exit code 3]"));
        File[] saved = outputs.listFiles();
        assertEquals(1, saved.length);
        assertTrue(result.text.contains("the whole output: " + saved[0].getPath()));
        String whole = text(saved[0]);
        assertTrue(whole.startsWith("1\n2\n") && whole.contains("\n10000\n") && whole.endsWith("\n20000\n"));

        for (int i = 0; i < SavedOutput.FILES_MOST + 2; i++) bash.run(args("command", "seq 1 9000"), saving);
        assertEquals(SavedOutput.FILES_MOST, outputs.listFiles().length);
        SavedOutput.clear(outputs);
        assertFalse(outputs.exists());
        // Nowhere to keep it: the output is cut, and nothing is promised.
        assertFalse(bash.run(args("command", "seq 1 9000"), context).text.contains("whole output"));
    }

    @Test
    public void theOldestOutputsGoFirstAndAChatAtWorkKeepsItsOwn() throws Exception {
        File all = new File(home, "all");
        long day = 86_400_000L;
        String[] names = {"1/old.txt", "1/new.txt", "2/older.txt", "3/oldest.txt"};
        long[] ages = {5, 1, 6, 9};
        for (int i = 0; i < names.length; i++) assertTrue(file(all, names[i], "0123456789").setLastModified(100 * day - ages[i] * day));
        // 40 bytes there, 3's counted and kept.
        SavedOutput.trim(all, 25, 0, "3"::equals);
        assertFalse(new File(all, "2").exists());
        assertEquals("[new.txt]", java.util.Arrays.toString(new File(all, "1").list()));
        assertTrue(new File(all, "3/oldest.txt").exists());
        // Room enough, and too old all the same.
        SavedOutput.trim(all, 1000, 92 * day, name -> false);
        assertFalse(new File(all, "3").exists());
        assertTrue(new File(all, "1/new.txt").exists());
    }

    /** It would hold the answer for good; ended, a long build would be lost. */
    @Test(timeout = 20_000)
    public void aCommandThatPrintsNothingForLongGoesOnAndTheModelIsTold() throws Exception {
        File outputs = new File(home, "outputs");
        ToolContext saving = new ToolContext(1, 2, work, outputs, home, stopped::get, progress::append, activated);
        BashTool bash = new BashTool((command, dir) -> new ProcessBuilder("sh", "-c", command).directory(dir).redirectErrorStream(true).start(), null, 700);
        ToolResult result = bash.run(args("command", "echo begun; sleep 2; echo done > done.txt; echo ended"), saving);
        assertFalse(result.error);
        assertTrue(result.text, result.text.startsWith("begun\n[still running"));
        File saved = outputs.listFiles()[0];
        assertTrue(result.text.contains(saved.getPath()));
        assertFalse(new File(work, "done.txt").exists());
        // The model may read it at once, and it stays while it is written, however full the phone.
        assertEquals("begun\n", text(saved));
        SavedOutput.trim(home, 0, Long.MAX_VALUE, "none"::equals);
        while (!text(saved).endsWith("ended\n")) Thread.sleep(50);
        assertEquals("begun\nended\n", text(saved));
        assertEquals("begun\n", progress.toString());
        // Its own limit is the model's to set, and one that prints on is not quiet.
        assertTrue(bash.run(args("command", "sleep 5", "timeout", 1), saving).text.contains("[stopped: still running after 1 s]"));
        assertEquals("1\n2\n3\n", bash.run(args("command", "for i in 1 2 3; do echo $i; sleep .4; done"), saving).text);
    }

    @Test(timeout = 20_000)
    public void aCommandLeftRunningEndsWithItsChat() throws Exception {
        File outputs = new File(home, "outputs");
        ToolContext saving = new ToolContext(1, 2, work, outputs, home, stopped::get, progress::append, activated);
        Process[] started = new Process[1];
        BashTool bash = new BashTool((command, dir) -> {
            return started[0] = new ProcessBuilder("sleep", "60").directory(dir).start();
        }, null, 200);
        assertTrue(bash.run(args("command", "sleep 60"), saving).text.startsWith("[still running"));
        assertTrue(started[0].isAlive());
        SavedOutput.clear(outputs);
        started[0].waitFor();
    }

    @Test
    public void whatAProgramLeftRunningPrintsAfterItsCallIsNobodysProgress() throws Exception {
        bash().run(args("command", "echo now; (sleep 2.5; echo later) &"), context);
        synchronized (progress) {
            assertEquals("now\n", progress.toString());
        }
        Thread.sleep(1500);
        synchronized (progress) {
            assertEquals("now\n", progress.toString());
        }
    }

    /** Two edits far apart in a long file are two changes, not everything between them. */
    @Test
    public void editsFarApartAreToldEachForItself() throws Exception {
        StringBuilder text = new StringBuilder();
        for (int i = 1; i <= 5000; i++) text.append("line ").append(i).append('\n');
        file(work, "long.txt", text.toString());
        LineDiff lines = new EditTool().linesChanged(args("path", "long.txt", "edits", new JSONArray()
            .put(args("oldText", "line 4000\n", "newText", "")).put(args("oldText", "ne 2\n", "newText", "ne two\nand more\n"))), context);
        assertEquals("@ 1 1\n  line 1\n- line 2\n+ line two\n+ and more\n  line 3\n@ 3999 4000\n  line 3999\n- line 4000\n  line 4001", lines.numbered(1000));
        assertEquals(2, lines.plus);
        assertEquals(2, lines.minus);
        assertEquals("a line two edits share is told once", "@ 1 1\n- line 1\n+ LINE one\n  line 2", new EditTool().linesChanged(args("path", "long.txt", "edits",
            new JSONArray().put(args("oldText", "line 1\nline 2\n", "newText", "LINE one\nline 2\n"))), context).numbered(1000));
    }
}
