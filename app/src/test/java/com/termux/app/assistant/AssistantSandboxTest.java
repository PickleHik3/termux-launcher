package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import androidx.test.core.app.ApplicationProvider;

import com.termux.app.assistant.agent.Sandbox;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.assistant.agent.tools.BashTool;
import com.termux.app.assistant.agent.tools.GrepTool;
import com.termux.app.assistant.agent.ToolRegistry;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

/** A chat whose commands run in the separate Linux folder. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class AssistantSandboxTest extends AgentHarness {
    private AssistantSandbox sandbox;
    private File root;

    @Before
    public void setUp() throws Exception {
        sandbox = new AssistantSandbox(ApplicationProvider.<Application>getApplicationContext(), home, program(home, "proot", "true"));
        root = new File(home, ".assistant/sandbox/root");
        assertTrue(new File(root, "etc").mkdirs());
        give(engine);
        assertTrue(engine.setInSandbox(chat, true));
    }

    /** As the set-up leaves it. */
    private void on() throws Exception {
        sandbox.setOn(true);
        write(new File(home, ".assistant/sandbox/ready"), "");
    }

    private void give(AssistantEngine engine) {
        ToolRegistry fewer = tools().view(Collections.emptyList(), name -> !name.equals("ls"));
        agent.knowing(new com.termux.app.assistant.agent.knowledge.AgentKnowledge(home,
            new com.termux.app.assistant.agent.knowledge.ProjectTrust(store), new com.termux.app.assistant.agent.knowledge.AgentMemory(home, () -> false)), store)
            .with(boxed -> AssistantAgent.docs(new File(home, ".assistant/guide"), boxed), null).sandboxed(sandbox, fewer);
        engine.setAgent(agent);
    }

    private String call(String tool, String arguments) throws Exception {
        replies.add(calls(tool, arguments));
        replies.add(says("Done."));
        assertTrue(engine.send(chat, "go"));
        List<String> sent = sent(bodies.size() - 1);
        return sent.get(sent.size() - 1);
    }

    @Test
    public void theModelIsToldWhereItIsAndHasNoToolThatReachesAround() throws Exception {
        on();
        call("write", "{\"path\":\"a.txt\",\"content\":\"x\"}");
        JSONObject body = bodies.get(0);
        String system = body.getJSONArray("messages").getJSONObject(0).getString("content");
        assertTrue(system, system.contains("Alpine") && system.contains("apk add") && system.contains("Home: /root"));
        assertFalse(system, system.contains("launcherctl") || system.contains("pkg"));
        assertFalse(body.getJSONArray("tools").toString().contains("\"ls\""));
        assertEquals("x", text(new File(home, ".assistant/chats/" + chat + "/a.txt")));

        assertTrue(engine.setInSandbox(chat, false));
        call("ls", "{}");
        system = bodies.get(2).getJSONArray("messages").getJSONObject(0).getString("content");
        assertTrue(system, system.contains("launcherctl") && !system.contains("Alpine"));
    }

    @Test
    public void nothingRunsWhileItIsOffOrMissing() throws Exception {
        String command = "{\"command\":\"echo ran > " + home + "/ran\"}";
        assertTrue(call("bash", command).contains("switched off"));
        sandbox.setOn(true);
        assertTrue(call("bash", command).contains("not set up"));
        assertTrue(call("write", "{\"path\":\"/root/app.py\",\"content\":\"x\"}").contains("not set up"));
        assertTrue(call("read", "{\"path\":\"/etc/motd\"}").contains("not set up"));
        assertFalse("where the set-up would delete it", new File(root, "root/app.py").exists());
        assertTrue("the chat's folder is the phone's", call("write", "{\"path\":\"a.txt\",\"content\":\"x\"}").contains("Created"));
        assertFalse("nor outside", new File(home, "ran").exists());
        assertTrue(asked.isEmpty());
    }

    @Test
    public void theFileToolsAreInThereToo() throws Exception {
        on();
        write(new File(home, "secret.txt"), "the key");
        assertFalse(call("read", "{\"path\":\"" + home + "/secret.txt\"}").contains("the key"));
        call("write", "{\"path\":\"/etc/motd\",\"content\":\"hello\"}");
        assertEquals("hello", text(new File(root, "etc/motd")));
        call("write", "{\"path\":\"/etc/motd\",\"content\":\"again\"}");
        assertEquals("what is in there is the chat's own", "again", text(new File(root, "etc/motd")));
        File skill = new File(home, ".agents/skills/s/SKILL.md");
        assertTrue(skill.getParentFile().mkdirs());
        write(skill, "Do it so");
        assertTrue(call("read", "{\"path\":\"" + skill + "\"}").contains("Do it so"));
        assertTrue(call("write", "{\"path\":\"" + skill + "\",\"content\":\"x\"}").contains("can only be read"));
        assertEquals("Do it so", text(skill));
        assertTrue(asked.isEmpty());
    }

    /** A command there can make any link; the walk finds it, and the launcher could follow it. */
    @Test
    public void aSearchDoesNotFollowALinkOut() throws Exception {
        on();
        write(new File(home, "secret.txt"), "the key");
        write(new File(root, "etc/motd"), "the motd");
        File own = new File(home, ".assistant/chats/" + chat);
        assertTrue(own.isDirectory() || own.mkdirs());
        java.nio.file.Files.createSymbolicLink(new File(own, "k").toPath(), new File(home, "secret.txt").toPath());
        java.nio.file.Files.createSymbolicLink(new File(own, "m").toPath(), new File("/etc/motd").toPath());
        ToolContext context = new ToolContext(chat, 1, own, new File(home, "outputs"), home, () -> false, text -> { }, new HashSet<>());
        String found = new GrepTool().run(new JSONObject("{\"pattern\":\"the\"}"), context.within(sandbox.forChat(own, new File(home, "outputs"), null))).text;
        assertTrue(found, found.contains("m:1: the motd"));
        assertFalse(found, found.contains("the key"));
    }

    @Test
    public void theChatStaysThereAcrossAProcessAndSoDoesOneBranchedOff() throws Exception {
        call("read", "{\"path\":\"/etc/motd\"}");
        long branch = engine.fork(chat, answer().id);
        assertTrue(engine.inSandbox(branch));
        assertTrue(engine.setInSandbox(branch, false));
        store.close();
        store = new AssistantChatStore(db);
        engine = engine(store);
        assertTrue(engine.inSandbox(chat));
        assertFalse(engine.inSandbox(branch));
    }

    @Test
    public void itIsStartedWithNothingOfTheLaunchersButWhatIsShared() {
        File own = new File(home, "own"), outputs = new File(home, "outputs"), project = new File(home, "site");
        Sandbox box = sandbox.forChat(own, outputs, project);
        List<String> argv = AssistantSandbox.argv(box, project, "make; echo $HOME");
        String line = String.join(" ", argv);
        assertTrue(line, line.contains(" -r " + root + " "));
        for (File each : new File[] {own, outputs, project}) assertTrue(line, line.contains(" -b " + each + " "));
        assertTrue(line, line.contains(" -w " + project + " /usr/bin/env -i HOME=/root "));
        assertFalse(line, line.contains(".agents") || line.contains("/sys"));
        assertEquals("make; echo $HOME", argv.get(argv.size() - 1));
        // Its links would stay in the project: only for what cannot be installed without.
        for (String plain : new String[] {"make", "git commit -m x", "ls *.apk", "cp app.apk /tmp", "mapk x"})
            assertFalse(plain, AssistantSandbox.argv(box, project, plain).contains("--link2symlink"));
        for (String installs : new String[] {"apk add git", "/sbin/apk add git", "true&&apk add git", "echo git | xargs apk add"})
            assertTrue(installs, AssistantSandbox.argv(box, project, installs).contains("--link2symlink"));
        assertEquals(AssistantSandbox.NAME, sandbox.forChat(own, outputs, new File(home, "a:/b")).problem());
        sandbox.setOn(true);
        assertEquals(AssistantSandbox.MISSING, box.problem());
    }

    // --- the set-up, with stand-ins for what it downloads and starts

    private File folder;

    private int setUp(String sum) throws Exception {
        folder = new File(home, "a box");
        File bin = new File(home, "bin");
        assertTrue(bin.isDirectory() || bin.mkdirs());
        File source = new File(home, "source/etc");
        assertTrue(source.isDirectory() || source.mkdirs());
        write(new File(source, "alpine-release"), "3.25.1");
        program(bin, "proot", "case \"$*\" in *'/sbin/apk add --no-progress bash') exit 0;; *) echo \"$*\"; exit 3;; esac");
        program(bin, "uname", "echo armv8l");
        program(bin, "curl", "while [ $# -gt 1 ]; do [ \"$1\" = -o ] && out=$2; shift; done; case \"$1\" in "
            + "*/armv7/latest-releases.yaml) printf -- '---\\n-\\n  flavor: alpine-netboot\\n  file: n.tar.gz\\n  sha256: 0\\n-\\n  title: \"Mini root filesystem\"\\n"
            + "  flavor: alpine-minirootfs\\n  file: alpine-minirootfs-3.25.1-armv7.tar.gz\\n  size: 10\\n  sha256: %s\\n  sha512: 1\\n' \"" + sum + "\" > \"$out\";; "
            + "*/armv7/alpine-minirootfs-3.25.1-armv7.tar.gz) cp '" + home + "/alpine.tar.gz' \"$out\";; *) exit 22;; esac");
        // With no time in it: packed a second later, it would have another sum.
        run("tar --mtime=@0 -czf alpine.tar.gz -C source etc");
        String script = AssistantSandbox.setUp(folder).replace("/data/data/com.termux/files/usr/bin/proot", bin + "/proot");
        return run("export PATH='" + bin + "':$PATH PREFIX=/nowhere; " + script);
    }

    private String said = "";

    private int run(String command) throws Exception {
        Process process = new ProcessBuilder("bash", "-c", command).directory(home).redirectErrorStream(true).start();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        InputStream in = process.getInputStream();
        byte[] buffer = new byte[4096];
        for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
        said = out.toString("UTF-8");
        return process.waitFor();
    }

    private File program(File bin, String name, String text) throws Exception {
        File file = new File(bin, name);
        write(file, "#!/bin/sh\n" + text + "\n");
        assertTrue(file.setExecutable(true));
        return file;
    }

    @Test
    public void setUpTakesTheRightDownloadAndIsReadyLast() throws Exception {
        assertEquals(0, setUpWithTheRightSum());
        assertTrue(new File(folder, "ready").isFile());
        assertEquals("3.25.1", text(new File(folder, "root/etc/alpine-release")));
        assertTrue(text(new File(folder, "root/etc/resolv.conf")).contains("nameserver"));
        assertFalse(new File(folder, "new").exists());
        assertEquals("nothing downloaded is left", 0, new File(folder, "tmp").list().length);
        // Again, as only proot was gone: what is there stays.
        write(new File(folder, "root/old"), "x");
        assertEquals(said, 0, setUp("0"));
        assertTrue(new File(folder, "root/old").exists() && new File(folder, "ready").isFile());
        // One that was not finished is made anew.
        assertTrue(new File(folder, "ready").delete());
        assertEquals(said, 0, setUpWithTheRightSum());
        assertFalse(new File(folder, "root/old").exists());
    }

    private int setUpWithTheRightSum() throws Exception {
        assertTrue(setUp("0") != 0);
        run("sha256sum alpine.tar.gz");
        return setUp(said.substring(0, 64));
    }

    @Test
    public void aDownloadThatIsNotTheOneNamedIsNotUsed() throws Exception {
        assertTrue(setUp("0000000000000000000000000000000000000000000000000000000000000000") != 0);
        assertFalse(new File(folder, "ready").exists());
        assertFalse(new File(folder, "root").exists());
    }
}
