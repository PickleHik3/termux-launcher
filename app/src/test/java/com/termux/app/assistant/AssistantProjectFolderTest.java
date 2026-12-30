package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import com.termux.app.assistant.agent.ApprovalMode;
import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.assistant.agent.tools.BashRisk;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.util.List;

/** A chat that works in a folder of the user's: what is there stays theirs. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class AssistantProjectFolderTest extends AgentHarness {
    private File project;

    @Before
    public void setUp() throws Exception {
        project = new File(home, "site");
        assertTrue(project.mkdirs());
        write(new File(project, "a.txt"), "mine");
        write(new File(project, "b.txt"), "mine");
        assertTrue(engine.setFolder(chat, "~/site"));
    }

    private void call(String tool, String arguments) {
        replies.add(calls(tool, arguments));
        replies.add(says("Done."));
        assertTrue(engine.send(chat, "go"));
    }

    @Test
    public void itStartsThereAndTheChatKeepsItAcrossAProcess() throws Exception {
        call("bash", "{\"command\":\"pwd\"}");

        assertEquals("tool: " + project.getPath(), sent(1).get(2).trim());
        String system = bodies.get(0).getJSONArray("messages").getJSONObject(0).getString("content");
        assertTrue(system.contains("where commands start and relative paths lead: " + project.getPath()));
        assertTrue(system.contains("the user's own project"));
        call("write", "{\"path\":\"new.txt\",\"content\":\"x\"}");
        assertEquals("x", text(new File(project, "new.txt")));
        assertTrue("a new file asks nothing", asked.isEmpty());
        store.close();
        store = new AssistantChatStore(db);
        assertEquals(project.getPath(), store.folder(chat));
        engine = engine(store);
        assertTrue(engine.setFolder(chat, null));
        assertEquals(null, engine.folder(chat));
    }

    @Test
    public void writingOverOrDeletingThereAsksInAutoAsForAnyFileOfTheUsers() throws Exception {
        word = AssistantApprovals.Answer.REFUSE;
        mode = ApprovalMode.AUTO;
        call("write", "{\"path\":\"a.txt\",\"content\":\"x\"}");
        call("edit", "{\"path\":\"a.txt\",\"edits\":[{\"oldText\":\"mine\",\"newText\":\"x\"}]}");
        call("bash", "{\"command\":\"echo x > a.txt\"}");
        call("bash", "{\"command\":\"rm a.txt\"}");
        call("bash", "{\"command\":\"git reset --hard\"}");

        assertEquals(5, asked.size());
        assertEquals("mine", text(new File(project, "a.txt")));
    }

    @Test
    public void inFullWhatIsLostThereStillAsks() throws Exception {
        word = AssistantApprovals.Answer.REFUSE;
        mode = ApprovalMode.FULL;
        call("write", "{\"path\":\"a.txt\",\"content\":\"over\"}");
        assertTrue("writing over is no loss in Full", asked.isEmpty());
        call("bash", "{\"command\":\"rm a.txt\"}");
        call("bash", "{\"command\":\"mv b.txt c.txt\"}");
        call("bash", "{\"command\":\"git checkout .\"}");

        assertEquals(3, asked.size());
        assertTrue(new File(project, "a.txt").exists());
        assertTrue(new File(project, "b.txt").exists());
    }

    @Test
    public void theChatsOwnFolderIsStillItsOwnAndNoRelativePathOfTheProjectIs() throws Exception {
        File own = new File(home, ".assistant/chats/" + chat);
        assertTrue(own.mkdirs());
        write(new File(own, "mine.sh"), "x");
        write(new File(project, "clean.sh"), "rm b.txt\n");
        ToolContext context = new ToolContext(chat, 1, own, home, () -> false, piece -> { }, new java.util.HashSet<>())
            .startingIn(project);

        for (String command : List.of("rm a.txt", "rm ./a.txt", "rm -rf .", "rm *", "rm $f", "cd sub && rm x",
            "sh clean.sh", "find . -delete", "ls | xargs rm", "python3 -c \"import os; os.remove('a.txt')\"")) {
            assertTrue(command, BashRisk.of(command, true, context).compareTo(Risk.DESTRUCTIVE) >= 0);
        }
        // A script a terminal is given is found in the project: what it deletes by a bare name is the user's.
        assertEquals(Risk.DESTRUCTIVE, BashRisk.of("sh clean.sh", false, context));
        assertEquals(Risk.CHANGE, BashRisk.of("rm " + own.getPath() + "/mine.sh", true, context));
        assertEquals(Risk.CHANGE, BashRisk.of("cd " + own.getPath() + " && rm mine.sh", true, context));
        assertFalse(context.inOwnDir(context.resolve("a.txt")));
    }

    @Test
    public void onlyAFolderIsTakenAndOneThatWentIsNotMadeAnew() throws Exception {
        assertFalse(engine.setFolder(chat, "~/site/a.txt"));
        assertFalse(engine.setFolder(chat, "relative"));
        assertTrue(new File(project, "a.txt").delete() && new File(project, "b.txt").delete() && project.delete());

        call("bash", "{\"command\":\"pwd\"}");

        assertTrue(sent(1).get(2).contains("is not there"));
        assertFalse(project.exists());
        engine.chatDeleted(chat, false);
    }
}
