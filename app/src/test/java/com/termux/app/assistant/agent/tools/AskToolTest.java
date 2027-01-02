package com.termux.app.assistant.agent.tools;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.assistant.agent.ToolResult;

import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.file.Files;
import java.util.HashSet;

public class AskToolTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private String chosen = "";
    private final AskTool tool = new AskTool(context -> chosen);
    private final ToolContext context = new ToolContext(1, 2, new File("/tmp"), new File("/tmp"), () -> false, piece -> { }, new HashSet<>());

    private String shown(String args) throws Exception {
        assertNull(args, tool.refusal(new JSONObject(args), context));
        return tool.summary(new JSONObject(args), context);
    }

    @Test
    public void theAnswersAreLinesUnderTheQuestion() throws Exception {
        assertEquals("Which one?\nVim\tThe one you know\nNano", shown("{\"question\":\"Which\\n one?\",\"options\":["
            + "{\"label\":\"Vim\",\"description\":\"The one\\nyou know\"},{\"label\":\"Nano\"}]}"));
    }

    @Test
    public void whatOtherModelsCallThingsIsReadToo() throws Exception {
        String same = "Which one?\nVim\nNano";
        assertEquals(same, shown("{\"question\":\"Which one?\",\"options\":[\"Vim\",\"Nano\"]}"));
        assertEquals(same, shown("{\"question\":\"Which one?\",\"choices\":[{\"title\":\"Vim\"},{\"title\":\"Nano\"}]}"));
        assertEquals("a list written as text", same, shown("{\"question\":\"Which one?\",\"options\":\"[\\\"Vim\\\",\\\"Nano\\\"]\"}"));
        assertEquals("two alike are one", same, shown("{\"question\":\"Which one?\",\"options\":[\"Vim\",\"Nano\",\" Vim \"]}"));
    }

    @Test
    public void whatIsNoChoiceIsToldToTheModel() throws Exception {
        for (String args : new String[] {"{}", "{\"question\":\"Which?\"}", "{\"question\":\"Which?\",\"options\":[\"a\"]}",
            "{\"question\":\"\",\"options\":[\"a\",\"b\"]}", "{\"question\":\"Which?\",\"options\":\"a or b\"}",
            "{\"question\":\"Which?\",\"options\":[\"a\",\"a\"]}", "{\"question\":\"Which?\",\"options\":[1,2,3,4,5,6,7]}"}) {
            assertNotNull(args, tool.refusal(new JSONObject(args), context));
        }
    }

    /** A picture goes by its whole path to what shows it, and one that is not there is asked for before the user is. */
    @Test
    public void anAnswerMayBeShown() throws Exception {
        File calm = folder.newFile("calm.png");
        Files.write(calm.toPath(), new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0, 0, 0, 0, 0});
        ToolContext there = new ToolContext(1, 2, folder.getRoot(), folder.getRoot(), () -> false, piece -> { }, new HashSet<>());
        JSONObject args = new JSONObject("{\"question\":\"Which one?\",\"options\":[{\"label\":\"Calm\",\"picture\":\"calm.png\"},"
            + "{\"label\":\"Same\",\"description\":\"As it is\",\"picture\":\"~/calm.png\"},{\"label\":\"Neither\",\"description\":null,\"picture\":null}]}");
        assertNull(tool.refusal(args, there));
        String path = calm.getCanonicalPath();
        assertEquals("Which one?\nCalm\t\t" + path + "\nSame\tAs it is\t" + path + "\nNeither", tool.summary(args, there));
        for (String no : new String[] {"gone.png", "notes.png"}) {
            if (no.startsWith("notes")) Files.write(folder.newFile(no).toPath(), "words".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            args.getJSONArray("options").getJSONObject(0).put("picture", no);
            String why = tool.refusal(args, there);
            assertTrue(why, why != null && why.contains("no picture at") && why.contains(no));
        }
    }

    @Test
    public void theModelIsToldWhatWasChosenOrToReadOn() throws Exception {
        chosen = "Vim";
        assertEquals("The user chose: Vim", tool.run(new JSONObject(), context).text);
        chosen = "";
        ToolResult own = tool.run(new JSONObject(), context);
        assertTrue(own.text, own.text.contains("next message"));
        assertFalse(own.error);
        chosen = null;
        assertTrue(tool.run(new JSONObject(), context).error);
    }

    @Test
    public void itNeedsNoYesAndRunsAlone() {
        assertEquals(Risk.READ, tool.risk(new JSONObject(), context));
        assertFalse(tool.parallelSafe());
    }
}
