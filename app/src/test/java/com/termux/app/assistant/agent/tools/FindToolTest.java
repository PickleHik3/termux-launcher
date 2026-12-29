package com.termux.app.assistant.agent.tools;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.assistant.agent.AgentTool;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.assistant.agent.ToolResult;

import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.concurrent.atomic.AtomicBoolean;

public class FindToolTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private final AtomicBoolean stopped = new AtomicBoolean();
    private File work;
    private ToolContext context;

    @Before
    public void setUp() throws Exception {
        work = folder.newFolder("work").getCanonicalFile();
        context = new ToolContext(1, 2, work, work, stopped::get, piece -> { }, new HashSet<>());
    }

    private void file(String name, String text) throws Exception {
        File file = new File(work, name);
        file.getParentFile().mkdirs();
        java.nio.file.Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
    }

    private ToolResult run(AgentTool tool, Object... keysAndValues) throws Exception {
        JSONObject args = new JSONObject();
        for (int i = 0; i < keysAndValues.length; i += 2) args.put((String) keysAndValues[i], keysAndValues[i + 1]);
        return tool.run(args, context);
    }

    private String find(String pattern) throws Exception {
        return run(new FindTool(), "pattern", pattern).text;
    }

    @Test
    public void aNameIsFoundAtAnyDepthAndAPathBelowTheFolderOnly() throws Exception {
        file("a.md", "");
        file("docs/b.md", "");
        file("docs/deep/c.md", "");
        file("docs/deep/c.txt", "");
        file(".hidden.md", "");

        assertEquals(".hidden.md\na.md\ndocs/b.md\ndocs/deep/c.md\n", find("*.md"));
        assertEquals("docs/b.md\n", find("docs/*.md"));
        assertEquals("docs/b.md\ndocs/deep/c.md\n", find("docs/**/*.md"));
        assertEquals("docs/deep/\n", find("**/deep/"));
        assertEquals("docs/deep/\n", find("deep/"));
        assertEquals("a.md\ndocs/deep/c.txt\n", find("{a.md,c.t[wx]t}"));
        assertEquals("No files found.", find("*.java"));
        assertTrue(run(new FindTool(), "pattern", "*", "path", "a.md").error);
    }

    @Test
    public void whatGitignoreLeavesOutIsLeftOutByFindAndGrepButNotWhatIsNamed() throws Exception {
        file(".git/config", "needle");
        file(".gitignore", "# built\nbuild/\n*.log\n!keep.log\n/top.txt\nsrc/gen\n");
        file("build/out.txt", "needle");
        file("x.log", "needle");
        file("keep.log", "needle");
        file("top.txt", "needle");
        file("src/top.txt", "needle");
        file("src/gen/g.txt", "needle");
        file("src/.gitignore", "secret\n");
        file("src/secret", "needle");
        file("secret", "needle");

        assertEquals(".gitignore\nkeep.log\nsecret\nsrc/\nsrc/.gitignore\nsrc/top.txt\n", find("*"));
        String found = run(new GrepTool(), "pattern", "needle").text;
        assertEquals("keep.log:1: needle\nsecret:1: needle\nsrc/top.txt:1: needle\n", found);
        // The repository's rules hold below it too.
        assertFalse(run(new FindTool(), "pattern", "*", "path", "src").text.contains("secret"));
        file("src/inner.log", "needle");
        assertFalse(run(new GrepTool(), "pattern", "needle", "path", "src").text.contains("inner.log"));
        // Named, it is searched.
        assertTrue(run(new GrepTool(), "pattern", "needle", "path", "x.log").text.startsWith("x.log:1"));
        assertTrue(run(new GrepTool(), "pattern", "needle", "path", "build").text.startsWith("out.txt:1"));
    }

    @Test
    public void aLinkBackUpIsListedAndNotEntered() throws Exception {
        file("dir/f.txt", "needle");
        java.nio.file.Files.createSymbolicLink(new File(work, "dir/loop").toPath(), work.toPath());

        assertEquals("dir/\ndir/f.txt\ndir/loop/\n", find("*"));
        assertEquals("dir/f.txt:1: needle\n", run(new GrepTool(), "pattern", "needle").text);
    }

    @Test
    public void itIsBoundedAndStops() throws Exception {
        for (int i = 0; i < 5; i++) file("f" + i, "");

        assertEquals("f0\nf1\n[more not shown: narrow the pattern or the path]\n",
            run(new FindTool(), "pattern", "f*", "limit", 2).text);
        stopped.set(true);
        assertEquals("[the search stopped early: name a smaller folder]\n", find("*"));
    }
}
