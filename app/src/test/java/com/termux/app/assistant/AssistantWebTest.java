package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Map;

/** How the installed browser is run. */
public class AssistantWebTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    /** All of the browser's folders: one left out would hold the user's sign-ins, or lay ours in theirs. */
    @Test
    public void itsOwnProfileIsApartFromTheUsers() {
        File home = new File("/home/me");
        Map<String, String> own = AssistantWeb.environment(home, false), mine = AssistantWeb.environment(home, true);
        assertEquals("/home/me/.assistant/web", own.get("TERMINAL_BROWSER_APPDATA"));
        for (String each : new String[] {"XDG_DATA_HOME", "XDG_STATE_HOME", "XDG_CACHE_HOME", "XDG_CONFIG_HOME"}) {
            assertTrue(each, own.get(each).startsWith("/home/me/.assistant/web/"));
            assertFalse(each, mine.containsKey(each));
        }
        assertFalse(mine.containsKey("TERMINAL_BROWSER_APPDATA"));
        assertEquals("pages as a phone has them", "termux-launcher", mine.get("TERM_PROGRAM"));
    }

    @Test
    public void whatItDownloadsStaysWithIt() throws Exception {
        File own = new File(folder.getRoot(), "web");
        AssistantWeb.prepare(own);
        AssistantWeb.prepare(own);
        assertTrue(new File(own, "downloads").isDirectory());
        assertEquals("XDG_DOWNLOAD_DIR=\"" + own + "/downloads\"\n", new String(Files.readAllBytes(new File(own, "config/user-dirs.dirs").toPath()), StandardCharsets.UTF_8));
    }

    @Test
    public void anOlderOneHasNoPagesWithoutAWindow() {
        for (String is : new String[] {"v0.19.0", "0.19.0+87eedb0.1\n", "v0.20", "1.0.0", ""}) assertTrue(is, AssistantWeb.isNew(is));
        for (String is : new String[] {"v0.16.4", "0.18.9", "no version"}) assertFalse(is, AssistantWeb.isNew(is));
    }
}
