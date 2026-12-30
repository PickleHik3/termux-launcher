package com.termux.app.assistant.agent.tools;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.agent.Sandbox;
import com.termux.app.assistant.agent.ToolContext;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.util.Collections;
import java.util.HashSet;

/** What a command of a chat in the sandbox is asked about: all there is the chat's own, but for the user's project. */
public class SandboxRiskTest {
    @Rule public final TemporaryFolder disk = new TemporaryFolder();
    private File home;
    private ToolContext with, without;

    @Before
    public void setUp() throws Exception {
        home = disk.newFolder("home").getCanonicalFile();
        File root = folder(".assistant/sandbox/root"), chat = folder(".assistant/chats/5"), project = folder("site");
        for (String each : new String[] {"tmp", "root/cache", "etc"}) folder(".assistant/sandbox/root/" + each);
        assertTrue(new File(project, "index.html").createNewFile());
        ToolContext context = new ToolContext(5, 1, chat, folder(".assistant/output/5"), home, () -> false, text -> { }, new HashSet<>());
        with = context.within(new Sandbox(root, Collections.singletonList(chat), project, Collections.emptyList(), () -> null));
        without = context.within(new Sandbox(root, Collections.singletonList(chat), null, Collections.emptyList(), () -> null));
    }

    private File folder(String path) {
        File made = new File(home, path);
        assertTrue(made.isDirectory() || made.mkdirs());
        return made;
    }

    private static void is(Risk risk, ToolContext context, String... commands) {
        for (String command : commands) assertEquals(command, risk, BashRisk.of(command, true, context));
    }

    @Test
    public void whatReachesTheProjectAsksAsItDoesOutside() {
        is(Risk.DESTRUCTIVE, with, "rm -rf " + home + "/site", "rm -rf " + home, "rm -rf /", "cd " + home + " && rm -rf site",
            "cd /tmp && find / -name '*.log' -delete", "cd /tmp && find " + home + " -type f -exec rm {} +", "find / -name '*.log' | xargs rm",
            "rm -rf " + home + "/site{,.old}", "rm -rf " + home + "/sit?", "rm -rf " + home + "/s[i]te", "rm -rf " + home + "/s*", "rm -rf {/tmp," + home + "}/site");
        is(Risk.OVERWRITE, with, "tar -xzf site.tar.gz -C " + home, "unzip -o site.zip -d " + home, "tar -xzf x.tgz -C /", "echo x > " + home + "/site/index.html");
    }

    @Test
    public void theRestOfItIsTheChats() {
        is(Risk.CHANGE, with, "rm -rf /root/cache", "rm -rf /root/{a,b}", "rm -rf /root/cache/*", "cd /tmp && find /root -name '*.log' -delete",
            "tar -xzf a.tgz -C /root/cache", "echo x > /etc/motd", "rm -rf build");
        is(Risk.CHANGE, without, "cd /tmp && find / -name '*.log' -delete", "tar -xzf x.tgz -C /");
    }

    @Test
    public void anotherTerminalIsWrittenToOnlyWhenAsked() {
        is(Risk.OVERWRITE, with, "echo hi > /dev/pts/3", "echo hi | tee /dev/pts/3", "echo 5 > /proc/1/oom_adj");
        is(Risk.CHANGE, with, "echo hi > /dev/shm/a");
        is(Risk.READ, with, "ls > /dev/null");
    }
}
