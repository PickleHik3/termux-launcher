package com.termux.app.assistant;

import static com.termux.app.assistant.extensions.FakeExtensionHost.object;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import androidx.annotation.NonNull;

import com.termux.app.assistant.agent.AgentCompaction;
import com.termux.app.assistant.agent.knowledge.AgentKnowledge;
import com.termux.app.assistant.agent.knowledge.AgentMemory;
import com.termux.app.assistant.agent.knowledge.ProjectTrust;
import com.termux.app.assistant.extensions.AssistantExtensions;
import com.termux.app.assistant.extensions.FakeExtensionHost;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** What an extension sees of a question, a command, a summary and a tool's picture, through the engine. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class AssistantExtensionInputTest extends ExtensionHarness {
    private final FakeExtensionHost host = new FakeExtensionHost();
    private final List<String> handled = new ArrayList<>();
    private final List<String> rejectedFiles = new ArrayList<>();
    /** The texts the input hook was shown, in order. */
    private final List<String> shown = new ArrayList<>();

    @NonNull @Override protected AssistantExtensions.Hosts hosts() {
        return host;
    }

    @Before
    public void listen() throws Exception {
        enable("x.ts", "export default function () {}\n");
        engine.addListener(new AssistantEngine.Listener() {
            @Override public void onMessageChanged(long chatId, long messageId) { }
            @Override public void onChatsChanged() { }
            @Override public void onHandled(long chatId, @NonNull String text) { handled.add(text); }
            @Override public void onSendRejected(long chatId, @NonNull String text, @NonNull List<File> images) {
                for (File image : images) rejectedFiles.add(image.getName());
            }
        });
    }

    /** "drop …" is handled, "?…" is rewritten without the mark, anything else goes on. */
    private void filtersInput() {
        host.on("input", (params, waiting) -> {
            String text = params.getJSONObject("event").getString("text");
            shown.add(text);
            if (text.startsWith("drop")) return object("action", "handled");
            return text.startsWith("?") ? object("action", "transform", "text", "Briefly: " + text.substring(1))
                : object("action", "continue");
        });
    }

    @Test
    public void aHandledQuestionIsToldByItsOwnEventAndLeavesNothing() {
        filtersInput();
        engine.send(chat, "drop this");
        assertEquals(Collections.singletonList("drop this"), handled);
        assertTrue(store.messages(chat).isEmpty());
        assertEquals("", store.chat(chat).title);
        assertTrue(bodies.isEmpty());
        assertFalse(engine.isGenerating(chat));
    }

    /** A file sent again in its chat is the copy that is there already, which the first question still names. */
    @Test
    public void aHandledQuestionLeavesTheChatsFilesWhereTheyAre() throws Exception {
        filtersInput();
        File chats = new File(home, AssistantChatStore.CHATS), report = new File(home, "report.csv");
        engine.setImages(new File(home, "kept"));
        engine.setAttached(new AttachedCopies(chat -> store.folder(home, chat), new File(home, "notes")));
        java.nio.file.Files.write(report.toPath(), new byte[] {1});
        replies.add("Read.");
        engine.send(chat, "read it", Collections.singletonList(report));
        File copy = new File(chats, chat + "/attached/report.csv");
        assertTrue(copy.isFile());
        engine.send(chat, "drop it", Collections.singletonList(copy));
        assertEquals(Collections.singletonList("drop it"), handled);
        assertTrue(copy.isFile());
    }

    @Test
    public void theQuestionIsStoredWhileTheInputHookLooksAndTakesWhatItMade() throws Exception {
        List<String> stored = new ArrayList<>();
        host.on("input", (params, waiting) -> {
            for (AssistantMessage message : store.messages(chat)) stored.add(message.text);
            return object("action", "transform", "text", "Briefly: what?");
        });
        replies.add("This.");
        engine.send(chat, "?what");
        assertEquals(java.util.Arrays.asList("?what", ""), stored);
        assertEquals("Briefly: what?", store.messages(chat).get(0).text);
        assertEquals("Briefly: what?", store.chat(chat).title);
        // The hook saw a session without the question it was looking at, which joined it before the answer.
        assertFalse(host.paramsOf("open").getJSONArray("entries").toString().contains("\"type\":\"message\""));
        StringBuilder appended = new StringBuilder();
        for (int i = 0; i < host.heard.size(); i++) if (host.heard.get(i).equals("append")) appended.append(host.params.get(i));
        assertTrue(appended.toString(), appended.toString().contains("\"role\":\"user\",\"content\":\"Briefly: what?\""));
    }

    @Test
    public void theExtensionsAreLoadedOnceForAQuestion() throws Exception {
        filtersInput();
        replies.add("One.");
        engine.send(chat, "first");
        replies.add("Two.");
        engine.send(chat, "second");
        assertEquals(1, Collections.frequency(host.heard, "open"));
        assertEquals(1, Collections.frequency(host.heard, "sync"));
    }

    @Test
    public void aHeldQuestionIsShownToInputOnceWhenItIsSent() {
        filtersInput();
        engine.setModelReady(false);
        assertTrue(engine.hold(chat, "?held"));
        assertTrue(shown.isEmpty());
        replies.add("Yes.");
        engine.setModelReady(true);
        assertEquals(Collections.singletonList("?held"), shown);
        assertEquals("Briefly: held", store.messages(chat).get(0).text);
        replies.add("Again.");
        assertTrue(engine.retry(answer().id));
        assertEquals(1, shown.size());
    }

    @Test
    public void aHeldQuestionAnExtensionHandlesIsDropped() {
        filtersInput();
        engine.setModelReady(false);
        engine.hold(chat, "drop held");
        engine.setModelReady(true);
        assertEquals(Collections.singletonList("drop held"), handled);
        assertTrue(store.messages(chat).isEmpty());
        assertTrue(bodies.isEmpty());
    }

    @Test
    public void steeredQuestionsPassInputAsTheyAreDeliveredOnceEach() throws Exception {
        filtersInput();
        replies.add((Runnable) () -> {
            assertTrue(engine.steer(chat, "?more"));
            assertTrue(engine.steer(chat, "drop me"));
            assertTrue(shown.size() == 1);
        });
        replies.add("First.");
        replies.add("Second.");
        engine.send(chat, "go");
        assertEquals(java.util.Arrays.asList("go", "?more", "drop me"), shown);
        assertEquals(Collections.singletonList("drop me"), handled);
        assertTrue(bodies.get(1).toString().contains("Briefly: more"));
        assertFalse(bodies.get(1).toString().contains("drop me"));
        assertEquals("Briefly: more", engine.steered(answer().id).get(0).text);
        replies.add("Third.");
        assertTrue(engine.retry(answer().id));
        assertEquals(3, shown.size());
    }

    @Test
    public void aCommandOfAnExtensionTypedIsRunAndNotAsked() throws Exception {
        host.commands.put(object("name", "pirate", "description", "Arr", "path", "/x/pirate.ts"));
        host.on("command", (params, waiting) -> {
            host.say("type", "action", "chat", chat, "action", "send_user_message", "text", "say arr");
            return new JSONObject();
        });
        replies.add("Arr.");
        engine.send(chat, "/pirate  loud ");
        assertEquals("loud", host.paramsOf("command").getString("args"));
        assertEquals(Collections.singletonList("/pirate  loud "), handled);
        // What the command asked follows once the chat is free.
        waitFor(() -> store.messages(chat).size() == 2 && !engine.isGenerating(chat));
        assertEquals("say arr", store.messages(chat).get(0).text);
        assertEquals(1, bodies.size());
    }

    @Test
    public void theUsersTemplateOfANameComesBeforeAnExtensionsCommandAndThatIsSaid() throws Exception {
        agent.knowing(new AgentKnowledge(home, new ProjectTrust(store), new AgentMemory(home, () -> true)), store);
        write(".assistant/prompts/pirate.md", "Talk like a sailor: $@");
        host.commands.put(object("name", "pirate", "description", "Arr", "path", "/x/pirate.ts"));
        host.commands.put(object("name", "parrot", "description", "Squawk", "path", "/x/pirate.ts"));
        replies.add("Ahoy.");
        engine.send(chat, "/pirate now");
        assertTrue(bodies.get(0).toString().contains("Talk like a sailor: now"));
        assertFalse(host.heard.contains("command"));
        assertTrue(extensions.diagnostics().toString(), extensions.diagnostics().stream()
            .anyMatch(each -> each.message.contains("/pirate") && each.message.contains("template")));
        engine.send(chat, "/parrot");
        assertTrue(host.heard.contains("command"));
        assertEquals(1, bodies.size());
    }

    @Test
    public void aSummaryRunsTheExtensionHooks() throws Exception {
        boolean[] due = {false};
        agent.asking(() -> new AgentCompaction.Settings(true, 16_384, 10, due[0] ? 40 : 0), Collections::emptyMap);
        List<String> reasons = new ArrayList<>();
        host.on("session_before_compact", (params, waiting) -> {
            reasons.add(params.getJSONObject("event").getString("reason"));
            return object("compaction", object("summary", "THEIR SUMMARY"));
        }).on("session_compact", (params, waiting) -> new JSONObject());
        replies.add("one");
        engine.send(chat, "first");
        replies.add("two");
        engine.send(chat, "second");
        due[0] = true;
        replies.add("three");
        engine.send(chat, "third");
        assertEquals(Collections.singletonList("threshold"), reasons);
        assertTrue(host.heard.contains("event session_compact"));
        // No request of the model's own for the summary.
        assertEquals(3, bodies.size());
        assertTrue(store.agentSteps(chat).toString().contains("THEIR SUMMARY"));
    }

    @Test
    public void anAnswerThatBreaksStillEndsForTheExtensions() throws Exception {
        host.on("agent_start", (params, waiting) -> new JSONObject());
        replies.add((Runnable) () -> {
            throw new StackOverflowError("deep");
        });
        replies.add("unused");
        engine.send(chat, "break");
        replies.clear();
        replies.add("Asked.");
        host.say("type", "action", "chat", chat, "action", "send_user_message", "text", "later");
        waitFor(() -> store.messages(chat).size() == 4);
    }

    private File png(String name) throws Exception {
        android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(8, 8, android.graphics.Bitmap.Config.ARGB_8888);
        File file = new File(home, name);
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(file)) {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 90, out);
        }
        return file;
    }

    private void toolReturnsPictures() throws Exception {
        String data = java.util.Base64.getEncoder().encodeToString(java.nio.file.Files.readAllBytes(png("shot.png").toPath()));
        host.tool("snap", null).on("execute", (params, waiting) -> object("content", new JSONArray()
            .put(object("type", "text", "text", "Here."))
            .put(object("type", "image", "mimeType", "image/png", "data", data))
            .put(object("type", "image", "mimeType", "image/png", "data", data))));
        replies.add(new String[] {"snap", "{}"});
        replies.add("Seen.");
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void aPictureAToolReturnsReachesAModelThatTakesImages() throws Exception {
        engine.setImages(new File(home, "kept"));
        agent.seeing(() -> true);
        toolReturnsPictures();
        engine.send(chat, "snap");
        assertTrue(lastResult(), lastResult().startsWith("Here.\n[image image/png]\n[image image/png: not passed to the model]"));
        String sent = bodies.get(1).toString();
        assertEquals(sent, 1, sent.split("\"image_url\":\\{", -1).length - 1);
        File[] kept = new File(home, "kept/" + chat).listFiles();
        assertEquals(1, kept.length);
    }

    @Test
    public void aModelThatTakesNoImagesIsToldInWords() throws Exception {
        engine.setImages(new File(home, "kept"));
        toolReturnsPictures();
        engine.send(chat, "snap");
        assertTrue(lastResult(), lastResult().startsWith("Here.\n[image image/png: not passed to the model]"));
        assertFalse(bodies.get(1).toString().contains("image_url"));
    }

    @Test
    public void aRejectedQuestionHandsItsPicturesBack() {
        engine.setImages(new File(home, "kept"));
        engine.send(chat, "see", Collections.singletonList(new File(home, "gone.png")));
        engine.hold(chat, "see later", Collections.singletonList(new File(home, "lost.png")));
        assertEquals(java.util.Arrays.asList("gone.png", "lost.png"), rejectedFiles);
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void aHeldQuestionKeepsItsPictures() throws Exception {
        engine.setImages(new File(home, "kept"));
        agent.seeing(() -> true);
        engine.setModelReady(false);
        assertTrue(engine.hold(chat, "see", Collections.singletonList(png("one.png"))));
        replies.add("A picture.");
        engine.setModelReady(true);
        assertTrue(bodies.get(0).toString().contains("image_url"));
    }

    @Test
    public void aCopyOfAChatKeepsWhatExtensionsSaidBeforeItsFirstMessage() {
        store.appendExtensionEntry(chat, 0, "{\"kind\":\"entry\",\"entry\":{\"id\":\"e0\"}}");
        replies.add("Hi.");
        engine.send(chat, "hi");
        long copy = engine.fork(chat, answer().id);
        assertEquals(1, store.extensionEntries(copy).size());
        replies.add("Again.");
        engine.send(chat, "again");
        long back = engine.goBack(chat, store.messages(chat).get(2).id).chatId;
        assertEquals(1, store.extensionEntries(back).size());
    }

    private static void waitFor(java.util.function.BooleanSupplier done) throws InterruptedException {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!done.getAsBoolean()) {
            assertTrue("waited too long", System.nanoTime() < end);
            Thread.sleep(10);
        }
    }

    @Test
    public void theCommandsOfAnExtensionThatIsSwitchedOffAreForgottenAtOnce() throws Exception {
        AgentKnowledge knowledge = new AgentKnowledge(home, new ProjectTrust(store), new AgentMemory(home, () -> true));
        agent.knowing(knowledge, store);
        host.commands.put(object("name", "pirate", "description", "Arr", "path", "/x/pirate.ts"));
        engine.send(chat, "/pirate");
        assertTrue(knowledge.commands(null).stream().anyMatch(each -> each.name.equals("pirate")));
        extensions.disable(extensions.list().get(0).path);
        assertFalse(knowledge.commands(null).stream().anyMatch(each -> each.name.equals("pirate")));
    }
}
