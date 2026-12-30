package com.termux.launcherctl;

import org.json.JSONArray;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** What {@code launcherctl run} sends, read back into the line a shell is given. */
@RunWith(RobolectricTestRunner.class)
public class TerminalRoutesTest {

    @Test
    public void oneWordIsALineAndSeveralAreAProgramAndItsArguments() {
        assertEquals("cd app && ls | wc -l", TerminalRoutes.commandLine(new JSONArray().put("cd app && ls | wc -l")));
        assertEquals("make -j4 test", TerminalRoutes.commandLine(new JSONArray().put("make").put("-j4").put("test")));
        assertEquals("grep 'a b' '$HOME' '' 'it'\\''s' ./x", TerminalRoutes.commandLine(
            new JSONArray().put("grep").put("a b").put("$HOME").put("").put("it's").put("./x")));
        assertEquals("ls", TerminalRoutes.commandLine("ls"));
        assertEquals("", TerminalRoutes.commandLine(null));
    }

    @Test
    public void everyNameSharesOneAllowance() {
        assertTrue(TerminalRoutes.handles("/v1/terminals") && TerminalRoutes.handles("/v1/terminals/web/run"));
        assertFalse(TerminalRoutes.handles("/v1/terminalsx"));
        assertEquals("GET:/v1/terminals", TerminalRoutes.rateLimitKey("GET", "/v1/terminals"));
        assertEquals("POST:/v1/terminals/*/run", TerminalRoutes.rateLimitKey("POST", "/v1/terminals/web/run"));
    }
}
