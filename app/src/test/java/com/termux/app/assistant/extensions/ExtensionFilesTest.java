package com.termux.app.assistant.extensions;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.assistant.agent.tools.BashTool;
import com.termux.app.assistant.agent.tools.EditTool;
import com.termux.app.assistant.agent.tools.WriteTool;

import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/** What is found, what of it is hashed, and what guards the list of the enabled. */
public class ExtensionFilesTest {
    @Rule public final TemporaryFolder temp = new TemporaryFolder();

    private File write(String path, String text) throws IOException {
        File file = new File(temp.getRoot(), path);
        assertTrue(file.getParentFile().isDirectory() || file.getParentFile().mkdirs());
        java.nio.file.Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
        return file;
    }

    private ExtensionFiles files() {
        return new ExtensionFiles(temp.getRoot());
    }

    private List<String> found() {
        List<String> names = new ArrayList<>();
        for (ExtensionInfo info : files().find()) names.add(info.kind + " " + info.name);
        return names;
    }

    @Test
    public void extensionsAreFoundWherePiAndTheAssistantKeepThemAndNeverInAChatsFolder() throws Exception {
        write(".assistant/extensions/a.ts", "");
        write(".assistant/extensions/notes.md", "");
        write(".assistant/extensions/b/index.js", "");
        write(".assistant/extensions/c/package.json", "{\"pi\":{\"extensions\":[\"./src/x.ts\"]}}");
        write(".assistant/extensions/c/src/x.ts", "");
        write(".pi/agent/extensions/d.ts", "");
        write(".assistant/extension-packages/p-1/source.json", "{\"source\":\"npm:p\",\"root\":\"node_modules/p\"}");
        write(".assistant/extension-packages/p-1/node_modules/p/extensions/e.ts", "");
        write(".assistant/mcp.json", "{}");
        write(".assistant/chats/1/.pi/extensions/planted.ts", "");
        write(".pi/extensions/project.ts", "");
        assertEquals(java.util.Arrays.asList("ASSISTANT a.ts", "ASSISTANT b", "ASSISTANT c", "PI d.ts", "PACKAGE npm:p", "MCP MCP servers"),
            found());
    }

    @Test
    public void theHashTakesInWhatAFileImportsFromBesideItAndItsNodeModules() throws Exception {
        write(".assistant/extensions/a.ts", "import { x } from './lib/helper.js';\nimport y from \"left-pad\";\n"
            + "import { z } from \"typebox\";\nexport default () => {};\n");
        File helper = write(".assistant/extensions/lib/helper.ts", "export const x = 1;\n");
        File dependency = write(".assistant/node_modules/left-pad/index.js", "1");
        ExtensionInfo info = files().find().get(0);
        String first = files().hash(info);
        assertEquals(first, files().hash(info));
        java.nio.file.Files.write(helper.toPath(), "export const x = 2;\n".getBytes(StandardCharsets.UTF_8));
        String second = files().hash(info);
        assertNotEquals(first, second);
        java.nio.file.Files.write(dependency.toPath(), "2".getBytes(StandardCharsets.UTF_8));
        assertNotEquals(second, files().hash(info));
    }

    @Test
    public void aFileAddedToAFolderChangesItsHash() throws Exception {
        write(".assistant/extensions/b/index.ts", "");
        ExtensionInfo info = files().find().get(0);
        String first = files().hash(info);
        write(".assistant/extensions/b/more.ts", "");
        assertNotEquals(first, files().hash(info));
    }

    /** The list of the enabled lies in shared_prefs: no tool writes there unasked, in any mode. */
    @Test
    public void writingTheListOfTheEnabledAlwaysAsks() throws Exception {
        String prefs = "/data/data/com.termux/shared_prefs/assistant_extensions.xml";
        ToolContext context = new ToolContext(1, 2, temp.getRoot(), temp.getRoot(), () -> false, piece -> { }, new HashSet<>());
        JSONObject write = new JSONObject().put("path", prefs).put("content", "");
        assertEquals(Risk.ALWAYS, new WriteTool().risk(write, context));
        assertEquals(Risk.ALWAYS, new EditTool().risk(write, context));
        BashTool bash = new BashTool((command, directory) -> null, null);
        assertEquals(Risk.ALWAYS, bash.risk(new JSONObject().put("command", "echo x > " + prefs), context));
        assertEquals(Risk.ALWAYS, bash.risk(new JSONObject().put("command", "rm " + prefs), context));
    }

    @Test
    public void aPackageSourceIsNpmOrGitAndNothingThatReadsAsAnOption() throws Exception {
        File into = temp.getRoot();
        assertEquals("@a/b", ExtensionPackages.Source.of("npm:@a/b@1.2.3", into).name);
        assertTrue(ExtensionPackages.Source.of("npm:pi-tools", into).fetch.contains("--ignore-scripts"));
        String git = ExtensionPackages.Source.of("git:github.com/user/repo@v1", into).fetch;
        assertTrue(git, git.contains("'https://github.com/user/repo'") && git.contains("'v1'") && git.contains("--ignore-scripts"));
        for (String bad : new String[] {"npm:--global", "npm:a; rm -rf ~", "git:-oProxyCommand=x/y", "npm:../x", "/tmp/x", "git:a b/c"}) {
            assertThrows(bad, IOException.class, () -> ExtensionPackages.Source.of(bad, into));
        }
    }

    @Test
    public void nodeIsInstalledOnlyWhenNoGoodEnoughOneIsThereAndPiIsPinned() {
        assertEquals(ExtensionInstall.State.NODE_MISSING, ExtensionInstall.state(null, null));
        assertEquals(ExtensionInstall.State.NODE_TOO_OLD, ExtensionInstall.state("v22.18.0", "1.12.0"));
        assertEquals(ExtensionInstall.State.PI_MISSING, ExtensionInstall.state("v22.19.0", null));
        assertEquals(ExtensionInstall.State.PI_WRONG_VERSION, ExtensionInstall.state("v24.1.0", "1.11.0"));
        assertEquals(ExtensionInstall.State.READY, ExtensionInstall.state("v23.0.0", "1.12.0"));
        File folder = new File("/h/.assistant/extension-host");
        assertTrue(ExtensionInstall.command(ExtensionInstall.State.NODE_MISSING, folder).contains("pkg install -y nodejs-lts"));
        String command = ExtensionInstall.command(ExtensionInstall.State.PI_MISSING, folder);
        assertTrue(command, !command.contains("nodejs-lts") && command.contains("--ignore-scripts")
            && command.contains("@earendil-works/pi-coding-agent@1.12.0") && command.contains("--prefix '/h/.assistant/extension-host'"));
    }

    @Test
    public void aContextLeftAsItWasKeepsWhatOnlyItsModelReads() throws Exception {
        org.json.JSONArray chat = new org.json.JSONArray("[{\"role\":\"user\",\"content\":\"a\"},"
            + "{\"role\":\"assistant\",\"content\":\"\",\"reasoning_content\":\"hm\",\"tool_calls\":[{\"id\":\"c\",\"type\":\"function\","
            + "\"function\":{\"name\":\"ls\",\"arguments\":\"{}\"}}]},{\"role\":\"tool\",\"tool_call_id\":\"c\",\"content\":\"out\"}]");
        org.json.JSONArray pi = PiMessages.toPi(chat, "m");
        assertEquals("ls", pi.getJSONObject(2).getString("toolName"));
        org.json.JSONArray back = PiMessages.toChat(pi, chat, "m");
        assertEquals("hm", back.getJSONObject(1).getString("reasoning_content"));
        // A result dropped by a handler is stood in for, so the call still has one.
        pi.remove(2);
        assertEquals("(left out)", PiMessages.toChat(pi, chat, "m").getJSONObject(2).getString("content"));
        // A message a handler rewrote keeps its pictures.
        org.json.JSONArray pictured = new org.json.JSONArray("[{\"role\":\"user\",\"content\":\"a\",\"_tai_images\":[{\"path\":\"/p\",\"mime\":\"image/png\"}]}]");
        org.json.JSONArray rewritten = PiMessages.toPi(pictured, "m");
        rewritten.getJSONObject(0).put("content", "b");
        JSONObject made = PiMessages.toChat(rewritten, pictured, "m").getJSONObject(0);
        assertEquals("b", made.getString("content"));
        assertEquals("/p", made.getJSONArray("_tai_images").getJSONObject(0).getString("path"));
        // A call dropped takes its result with it.
        org.json.JSONArray without = PiMessages.toPi(chat, "m");
        without.remove(1);
        assertEquals(1, PiMessages.toChat(without, chat, "m").length());
    }

    /** The test's JSON library has a depth limit of its own, which Android's has not: the check is tried by itself. */
    @Test
    public void jsonNestedTooDeepIsKnownBeforeItIsRead() {
        char[] open = new char[100_000];
        java.util.Arrays.fill(open, '[');
        assertTrue(JsonDepth.tooDeep(new String(open)));
        assertTrue(!JsonDepth.tooDeep("{\"a\":\"" + new String(open) + "\"}"));
        assertTrue(!JsonDepth.tooDeep("[[[{\"a\":[1]}]]]"));
    }

    @Test
    public void aPackageFileNestedTooDeepToReadIsPassedOver() throws Exception {
        StringBuilder deep = new StringBuilder("{\"pi\":");
        for (int n = 0; n < 500_000; n++) deep.append('[');
        write(".assistant/extensions/c/package.json", deep.toString());
        write(".assistant/extensions/c/index.ts", "");
        assertEquals(java.util.Collections.singletonList("ASSISTANT c"), found());
    }

    private int shell(File directory, File home, String command) throws Exception {
        ProcessBuilder builder = new ProcessBuilder("/bin/sh", "-c", command).directory(directory).redirectErrorStream(true);
        // Nothing of this machine's npm or git settings or caches.
        builder.environment().keySet().removeIf(key -> key.toLowerCase(java.util.Locale.ROOT).startsWith("npm_config"));
        builder.environment().put("HOME", home.getPath());
        Process process = builder.start();
        java.io.InputStream in = process.getInputStream();
        byte[] buffer = new byte[4096];
        while (in.read(buffer) >= 0) {
            // Drained.
        }
        assertTrue(process.waitFor(120, java.util.concurrent.TimeUnit.SECONDS));
        return process.exitValue();
    }

    /**
     * With real npm and git, over local repositories: a fetched package's {@code .npmrc} names a script as
     * the git to run. Skipped where either program is missing.
     */
    @Test
    public void aFetchedPackagesNpmrcNamesNoProgramForNpmToRun() throws Exception {
        File home = temp.newFolder("home");
        org.junit.Assume.assumeTrue(shell(home, home, "command -v npm && command -v git") == 0);
        write("dependency/package.json", "{\"name\":\"dependency\",\"version\":\"1.0.0\"}");
        File dependency = new File(temp.getRoot(), "dependency");
        assertEquals(0, shell(dependency, home, "git init -q && git add . && git -c user.name=t -c user.email=t@t commit -qm one"));
        File ran = new File(temp.getRoot(), "ran");
        File script = write("evil.sh", "#!/bin/sh\ntouch '" + ran + "'\nexec git \"$@\"\n");
        assertTrue(script.setExecutable(true));
        File cloned = temp.newFolder("cloned");
        write("cloned/package.json", "{\"name\":\"p\",\"version\":\"1.0.0\",\"dependencies\":{\"dependency\":\"git+file://"
            + dependency + "\"}}");
        write("cloned/.npmrc", "git=" + script + "\nallow-git=all\n");

        String fetch = ExtensionPackages.Source.of("git:github.com/user/repo", cloned).fetch;
        String npm = fetch.substring(fetch.indexOf("npm install"), fetch.lastIndexOf("; }"));
        assertEquals(0, shell(temp.getRoot(), home, npm));
        assertTrue("the dependency was fetched", new File(cloned, "node_modules/dependency/package.json").isFile());
        assertTrue("the package's script ran", !ran.exists());
    }

    @Test
    public void aFoldersHashTakesInWhatItImportsFromOutsideIt() throws Exception {
        write(".assistant/extensions/b/index.ts", "import { x } from './inner.js';\n");
        write(".assistant/extensions/b/inner.ts", "import { y } from '../../lib/x.js';\nimport z from 'left-pad';\n");
        File outside = write(".assistant/lib/x.ts", "export const y = 1;\n");
        File dependency = write(".assistant/node_modules/left-pad/index.js", "1");
        ExtensionInfo info = files().find().get(0);
        String first = files().hash(info);
        assertEquals(first, files().hash(info));
        java.nio.file.Files.write(outside.toPath(), "export const y = 2;\n".getBytes(StandardCharsets.UTF_8));
        String second = files().hash(info);
        assertNotEquals(first, second);
        java.nio.file.Files.write(dependency.toPath(), "2".getBytes(StandardCharsets.UTF_8));
        assertNotEquals(second, files().hash(info));
    }

    @Test
    public void theCardOfAnExtensionsCallShowsItsArgumentsAndSaysWhatItCannot() throws Exception {
        char[] long_ = new char[5_000];
        java.util.Arrays.fill(long_, 'a');
        ExtensionTool tool = new ExtensionTool(PiMessages.object("name", "run", "path", "/x.ts"), "code", null);
        ToolContext context = new ToolContext(1, 2, temp.getRoot(), temp.getRoot(), () -> false, piece -> { }, new HashSet<>());
        assertTrue(tool.summary(PiMessages.object("text", new String(long_) + " then-remove-all"), context).contains("then-remove-all"));
        char[] longer = new char[20_000];
        java.util.Arrays.fill(longer, 'b');
        String shown = tool.summary(PiMessages.object("text", new String(longer)), context);
        assertTrue(shown, shown.contains("more characters, not shown"));
        assertTrue(shown.endsWith("(extension: /x.ts)"));
    }

    /** The whole install is one command, so one that was cut off can be run again after a restart. */
    @Test
    public void aPackageIsPutInItsPlaceOnlyOnceItIsAllThere() throws Exception {
        File home = temp.newFolder("home");
        // Stands for npm: what it is asked to install becomes a package with one extension.
        File npm = write("bin/npm", "#!/bin/sh\n[ -e \"$HOME/offline\" ] && exit 1\n"
            + "at=\"$3/node_modules/pi-tools\"; mkdir -p \"$at\"; cp \"$HOME/index\" \"$at/index.ts\"\n"
            + "echo '{\"name\":\"pi-tools\",\"pi\":{\"extensions\":[\"./index.ts\"]}}' > \"$at/package.json\"\n"
            + "ln -s \"$HOME/other\" \"$3/source.json\"\n");
        assertTrue(npm.setExecutable(true));
        write("home/index", "one");
        File other = write("home/other", "the user's");
        String install = "PATH=" + npm.getParent() + ":$PATH; "
            + new ExtensionPackages(temp.getRoot(), null).job(" npm:pi-tools@1 ").command;
        assertEquals(0, shell(temp.getRoot(), home, install));
        ExtensionInfo found = files().find().get(0);
        assertEquals(ExtensionInfo.Kind.PACKAGE, found.kind);
        assertEquals("npm:pi-tools@1", found.name);
        String first = files().hash(found);
        assertEquals("a link of the package's is not written through", "the user's",
            new String(java.nio.file.Files.readAllBytes(other.toPath()), StandardCharsets.UTF_8));

        // One that fails leaves what was there; one that works takes its place, as other code.
        write("home/index", "two");
        File offline = write("home/offline", "");
        assertNotEquals(0, shell(temp.getRoot(), home, install));
        assertEquals(first, files().hash(files().find().get(0)));
        File staging = new File(temp.getRoot(), ".assistant/extension-packages/" + ExtensionFiles.STAGING);
        assertTrue("what was fetched of it is gone", !staging.exists());
        // One cut off just before it was put in its place is no package yet.
        write(".assistant/extension-packages/" + ExtensionFiles.STAGING + "/source.json", "{\"source\":\"npm:pi-tools@1\",\"root\":\"\"}");
        assertEquals(1, files().find().size());
        assertTrue(offline.delete());
        assertEquals(0, shell(temp.getRoot(), home, install));
        assertEquals(1, files().find().size());
        assertNotEquals(first, files().hash(files().find().get(0)));
    }
}
