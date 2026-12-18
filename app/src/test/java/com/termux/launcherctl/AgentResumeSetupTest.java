package com.termux.launcherctl;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;

/** Save's Set up resume: which agents still need their hook, and writing it. */
public class AgentResumeSetupTest {

    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void anAgentSetUpOnceIsNoLongerOffered() {
        AgentResumeSetup setup = new AgentResumeSetup(folder.getRoot(), "/p/bin/launcherctl");
        assertEquals(Arrays.asList("claude", "opencode"),
            setup.notSetUp(Arrays.asList("claude", "opencode")));
        assertTrue(setup.setUp(Collections.singletonList("claude")));
        assertEquals(Collections.singletonList("opencode"),
            setup.notSetUp(Arrays.asList("claude", "opencode")));
    }

    @Test
    public void aSettingsFileItCannotReadIsLeftAloneAndSaysSo() throws Exception {
        File settings = new File(folder.getRoot(), ".claude/settings.json");
        assertTrue(settings.getParentFile().mkdirs());
        try (FileOutputStream out = new FileOutputStream(settings)) {
            out.write("not json".getBytes(StandardCharsets.UTF_8));
        }
        AgentResumeSetup setup = new AgentResumeSetup(folder.getRoot(), "/p/bin/launcherctl");
        assertFalse(setup.setUp(Collections.singletonList("claude")));
        assertEquals(Collections.singletonList("claude"), setup.notSetUp(Collections.singletonList("claude")));
    }
}
