package com.termux.app.assistant.agent.tools;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.agent.ToolContext;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.io.File;
import java.util.HashSet;

public class PlanToolTest {
    private final PlanTool tool = new PlanTool();
    private final ToolContext context = new ToolContext(1, 2, new File("/tmp"), new File("/tmp"), () -> false, piece -> { }, new HashSet<>());

    private String shown(String args) throws Exception {
        assertNull(tool.refusal(new JSONObject(args), context));
        return tool.summary(new JSONObject(args), context);
    }

    @Test
    public void theLineSaysWhereTheWorkIsAndTheListIsUnderIt() throws Exception {
        assertEquals("2/3 Write the tests\n✓\tLook\n●\tWrite the tests\n○\tRun them", shown("{\"plan\":["
            + "{\"step\":\"Look\",\"status\":\"completed\"},{\"step\":\"Write the  tests\",\"status\":\"in_progress\"},"
            + "{\"step\":\"Run them\",\"status\":\"pending\"}]}"));
        // Between two steps it is at the next one, and at the end there is none.
        assertEquals("2/2 b", shown("{\"plan\":[{\"step\":\"a\",\"status\":\"completed\"},{\"step\":\"b\",\"status\":\"pending\"}]}").split("\n")[0]);
        assertEquals("2/2 ✓", shown("{\"plan\":[{\"step\":\"a\",\"status\":\"completed\"},{\"step\":\"b\",\"status\":\"completed\"}]}").split("\n")[0]);
    }

    @Test
    public void whatOtherModelsCallThingsIsReadToo() throws Exception {
        String same = "1/2 b\n●\tb\n○\tc";
        assertEquals(same, shown("{\"todos\":[{\"content\":\"b\",\"status\":\"in-progress\",\"activeForm\":\"Doing b\"},{\"content\":\"c\",\"status\":\"todo\"}]}"));
        assertEquals(same, shown("{\"steps\":[{\"title\":\"b\",\"status\":\"In Progress\"},\"c\"]}"));
        assertEquals("a list written as text", same,
            shown(new JSONObject().put("plan", "[{\"step\":\"b\",\"status\":\"active\"},{\"step\":\"c\"}]").toString()));
        assertEquals("2/2 ✓\n✓\ta\n–\tb", shown("{\"items\":[{\"text\":\"a\",\"done\":true},{\"text\":\"b\",\"status\":\"cancelled\"}]}"));
    }

    @Test
    public void whatIsNoPlanIsToldToTheModelAndLeavesTheOldOneStanding() throws Exception {
        JSONArray many = new JSONArray();
        for (int i = 0; i <= PlanTool.STEPS_MOST; i++) many.put("step " + i);
        for (String args : new String[] {"{}", "{\"plan\":[]}", "{\"plan\":\"first this, then that\"}", new JSONObject().put("plan", many).toString()}) {
            assertNotNull(args, tool.refusal(new JSONObject(args), context));
            assertNull(args, tool.standing(args));
        }
        assertNull(tool.standing("{\"plan\":[{\"st"));
    }

    @Test
    public void aPlanStandsUntilAllOfItIsDone() {
        assertEquals("[Your plan, as you last sent it with update_plan]\n- completed: a\n- in_progress: b",
            tool.standing("{\"plan\":[{\"step\":\"a\",\"status\":\"completed\"},{\"step\":\"b\",\"status\":\"in_progress\"}]}"));
        assertEquals("", tool.standing("{\"plan\":[{\"step\":\"a\",\"status\":\"completed\"}]}"));
    }

    /** It goes with every request of every chat. */
    @Test
    public void itIsAskedAboutInNoModeAndCostsARequestLittle() throws Exception {
        assertEquals(Risk.READ, tool.risk(new JSONObject(), context));
        assertTrue(tool.parallelSafe());
        int chars = new ToolRegistryLength().of(tool);
        assertTrue(chars + " characters", chars < 800);
    }

    private static final class ToolRegistryLength {
        int of(PlanTool tool) throws Exception {
            return new com.termux.app.assistant.agent.ToolRegistry().add(tool).schemas(new HashSet<>()).toString().length();
        }
    }
}
