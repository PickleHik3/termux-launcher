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

    /** What the browser is told holds the tool's words, and none of the route's; the script reads the exit code off the last line. */
    @Test
    public void aStepOnAWebPageIsPassedOnAsItWasSaid() throws Exception {
        String[] seen = new String[2];
        TerminalRoutes.answeredBy(() -> (TerminalsByName) java.lang.reflect.Proxy.newProxyInstance(TerminalsByName.class.getClassLoader(),
            new Class<?>[] {TerminalsByName.class}, (self, method, args) -> {
                assertEquals("browse", method.getName());
                seen[0] = (String) args[1];
                seen[1] = args[2].toString();
                return new TerminalsByName.Answer(1, "It said no", "", new org.json.JSONObject().put("ok", false));
            }));
        TerminalRoutes.Reply reply = TerminalRoutes.browse(org.robolectric.RuntimeEnvironment.getApplication(),
            "{\"action\":\"look\",\"chat\":\"p\",\"caller\":\"assistant-4\",\"format\":\"text\"}", () -> false);
        assertEquals("assistant-4", seen[0]);
        assertEquals("{\"action\":\"look\",\"chat\":\"p\"}", seen[1]);
        assertEquals("It said no\n1 \n", reply.text);
    }

    @Test
    public void everyNameSharesOneAllowance() {
        assertTrue(TerminalRoutes.handles("/v1/terminals") && TerminalRoutes.handles("/v1/terminals/web/run"));
        assertFalse(TerminalRoutes.handles("/v1/terminalsx"));
        assertEquals("GET:/v1/terminals", TerminalRoutes.rateLimitKey("GET", "/v1/terminals"));
        assertEquals("POST:/v1/terminals/*/run", TerminalRoutes.rateLimitKey("POST", "/v1/terminals/web/run"));
    }
}
