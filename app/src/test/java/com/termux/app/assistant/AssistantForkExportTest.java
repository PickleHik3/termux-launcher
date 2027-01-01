package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Bitmap;

import com.termux.app.assistant.agent.AgentImage;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/** A chat forked, gone back in and written out. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AssistantForkExportTest extends AgentHarness {
    private void twoQuestions() {
        replies.add(calls("bash", "{\"command\":\"echo '```one'\"}"));
        replies.add(says("Ran it."));
        assertTrue(engine.send(chat, "run one"));
        replies.add(says("Second."));
        assertTrue(engine.send(chat, "and two"));
    }

    private List<String> texts(long of) {
        List<String> out = new ArrayList<>();
        for (AssistantMessage m : store.messages(of)) out.add(m.text);
        return out;
    }

    @Test
    public void aForkHasEverythingUpToThereAndGoesItsOwnWay() throws Exception {
        twoQuestions();
        assertTrue(engine.setFolder(chat, home.getPath()));

        long fork = engine.fork(chat, store.messages(chat).get(1).id);

        assertNotEquals(chat, fork);
        assertEquals(List.of("run one", "Ran it."), texts(fork));
        assertEquals("run one", store.chat(fork).title);
        assertEquals(home.getPath(), store.folder(fork));
        assertFalse(AssistantJob.fromJson(store.messages(fork).get(1).job).isEmpty());
        replies.add(says("Forked."));
        assertTrue(engine.send(fork, "go on"));
        List<String> sent = sent(bodies.size() - 1);
        assertEquals("tool: ```one", sent.get(2).trim());
        assertEquals("user: go on", sent.get(4));
        assertEquals(4, store.messages(chat).size());

        engine.chatDeleted(chat, false);
        store.deleteChat(chat);
        assertEquals("its steps outlive the chat it came from", 2, store.agentSteps(fork).size());
        assertEquals(-1L, engine.fork(chat, store.messages(fork).get(0).id));
    }

    @Test
    public void goingBackKeepsWhatCameAfterAndHandsTheQuestionBack() throws Exception {
        twoQuestions();
        AssistantMessage second = store.messages(chat).get(2);
        AssistantMessage first = store.messages(chat).get(0);

        AssistantEngine.GoneBack back = engine.goBack(chat, second.id);

        assertEquals("and two", back.question);
        assertEquals(List.of("run one", "Ran it."), texts(back.chatId));
        assertEquals(4, store.messages(chat).size());
        AssistantEngine.GoneBack start = engine.goBack(chat, first.id);
        assertEquals("run one", start.question);
        assertEquals("nothing comes before it: no empty chat is made", -1L, start.chatId);
        assertNull("an answer is no question", engine.goBack(chat, store.messages(chat).get(1).id));
    }

    @Test
    public void whatIsStillBeingAnsweredIsNotForked() {
        List<Long> got = new ArrayList<>();
        replies.add(says("One."));
        engine.send(chat, "first");
        replies.add(says("Two.").during(() -> {
            List<AssistantMessage> all = store.messages(chat);
            got.add(engine.fork(chat, all.get(3).id));
            assertNull(engine.goBack(chat, -1));
            got.add(engine.fork(chat, all.get(1).id));
        }));
        engine.send(chat, "second");

        assertEquals(-1L, (long) got.get(0));
        assertTrue(got.get(1) > 0);
    }

    @Test
    public void eachChatKeepsItsOwnPictures() throws Exception {
        engine.setImages(new File(home, "kept"));
        agent.seeing(() -> true);
        File picture = new File(home, "p.png");
        try (FileOutputStream out = new FileOutputStream(picture)) {
            Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        replies.add(says("Seen."));
        engine.send(chat, "see", List.of(picture));
        replies.add(says("Two."));
        engine.send(chat, "more");

        long fork = engine.fork(chat, store.messages(chat).get(1).id);
        AssistantEngine.GoneBack back = engine.goBack(chat, store.messages(chat).get(0).id);
        engine.chatDeleted(chat, false);

        String path = AgentImage.read(store.messages(fork).get(0).images).get(0).path;
        assertTrue(path, path.contains("/kept/" + fork + "/"));
        assertTrue(new File(path).isFile());
        assertEquals(1, back.images.size());
        assertNotNull(back.images.get(0));
    }

    /** A file of any kind lies in the folder of its chat, and of each chat made from that, and the model is told where. */
    @Test
    public void eachChatKeepsItsOwnFiles() throws Exception {
        engine.setImages(new File(home, "kept"));
        engine.setAttached(new AttachedCopies(new File(home, AssistantAgent.CHATS), new File(home, "notes")));
        File paper = new File(home, "report.pdf");
        java.nio.file.Files.write(paper.toPath(), new byte[] {'%', 'P', 'D', 'F'});
        replies.add(says("Read."));
        assertTrue(engine.send(chat, "see", List.of(paper)));
        File copy = new File(AssistantAgent.folder(home, chat), "attached/report.pdf");
        assertTrue(copy.isFile());
        assertTrue(sent(0).toString(), sent(0).get(0).endsWith("see\n\nAttached file: " + copy));
        assertEquals("the user sees their own words", "see", store.messages(chat).get(0).text);

        long fork = engine.fork(chat, store.messages(chat).get(1).id);
        engine.chatDeleted(chat, false);
        assertFalse(copy.exists());
        File other = new File(AssistantAgent.folder(home, fork), "attached/report.pdf");
        assertEquals(other.getPath(), AgentImage.read(store.messages(fork).get(0).images).get(0).path);
        assertTrue(other.isFile());
        assertTrue("the user's own stays", paper.isFile());
    }

    @Test
    public void itIsWrittenOutToReadAndLineByLine() throws Exception {
        twoQuestions();

        String markdown = engine.export(chat, AssistantChatExport.Format.MARKDOWN);
        assertTrue(markdown, markdown.startsWith("# run one\n\n## User\n\nrun one\n\n## Assistant\n"));
        assertTrue(markdown, markdown.contains("**bash**"));
        // A fence longer than what it holds.
        assertTrue(markdown, markdown.contains("\n````\n```one\n````\n"));
        assertTrue(markdown, markdown.indexOf("Ran it.") < markdown.indexOf("and two"));

        String[] lines = engine.export(chat, AssistantChatExport.Format.JSONL).split("\n");
        List<String> kinds = new ArrayList<>();
        for (String line : lines) {
            JSONObject each = new JSONObject(line);
            kinds.add(each.getString("type") + " " + each.optString("role"));
            assertFalse(line, line.contains("_tai"));
        }
        assertEquals(List.of("chat ", "message user", "message assistant", "message tool", "message assistant", "message user",
            "message assistant"), kinds);
        assertNull(engine.export(999, AssistantChatExport.Format.JSONL));
    }
}
