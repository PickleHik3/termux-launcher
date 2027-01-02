package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.database.sqlite.SQLiteDatabase;

import androidx.test.core.app.ApplicationProvider;

import com.termux.app.assistant.AssistantStorage.Kind;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/** What the Assistant keeps on the phone: counted, let go after its time, and deleted when the user says so. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class AssistantStorageTest {
    private final File cache = ApplicationProvider.getApplicationContext().getCacheDir();
    private final File db = new File(cache, "storage_" + System.nanoTime() + ".db");
    private final File home = new File(cache, "home_" + System.nanoTime());
    private final File pictures = new File(cache, "pictures_" + System.nanoTime());
    private final AtomicLong clock = new AtomicLong(TimeUnit.DAYS.toMillis(100));
    private final List<Integer> planned = new ArrayList<>();
    private final AssistantChatStore store = new AssistantChatStore(db);
    private final AssistantStorage storage = new AssistantStorage(store, home, pictures, null, id -> false);
    private AssistantEngine engine;
    private long chat;

    @Before
    public void setUp() {
        engine = new AssistantEngine(store, (body, sink) -> null, () -> 4096, Runnable::run, Runnable::run, Runnable::run,
            clock::get, null, new AssistantCards(), () -> "remote/model");
        engine.setStorage(storage, planned::add);
        store.setHome(home);
        chat = store.createChat(1);
    }

    @After
    public void tearDown() {
        store.close();
    }

    private File file(File root, String name, int bytes) throws Exception {
        File file = new File(root, name);
        assertTrue(file.getParentFile().isDirectory() || file.getParentFile().mkdirs());
        Files.write(file.toPath(), new byte[bytes]);
        return file;
    }

    private File made(long chat, String name, int bytes) throws Exception {
        return file(store.folder(home, chat), name, bytes);
    }

    @Test
    public void whatIsKeptIsCountedByKindAndChat() throws Exception {
        long other = store.createChat(2);
        store.appendMessage(chat, AssistantMessage.ROLE_USER, "Fix it", AssistantMessage.STATE_COMPLETE, 3);
        store.appendAgentStep(chat, 1, "0123456789");
        made(chat, "small.txt", 10);
        for (int i = 1; i <= 6; i++) made(other, "deep/f" + i, 100 * i);
        made(999, "left.txt", 50);
        made(other, "../notes/mine.txt", 5000);
        file(pictures, other + "/a.jpg", 7);
        file(home, ".assistant/output/" + chat + "/1-bash-2.txt", 8);

        AssistantStorage.Kept kept = storage.read();
        assertEquals(2160, kept.bytes(Kind.FILES));
        List<AssistantStorage.Item> files = kept.of(Kind.FILES);
        assertEquals(Arrays.asList(other, 999L, chat), Arrays.asList(files.get(0).chatId, files.get(1).chatId, files.get(2).chatId));
        assertEquals(6, files.get(0).files);
        assertEquals(Arrays.asList("deep/f6", "deep/f5", "deep/f4", "deep/f3", "deep/f2"), files.get(0).largest);
        assertEquals("", files.get(0).title);
        assertNull(files.get(1).title);
        assertEquals("Fix it", files.get(2).title);
        assertEquals(7, kept.bytes(Kind.PICTURES));
        assertEquals(8, kept.bytes(Kind.OUTPUT));
        // A chat with nothing in it is a chat all the same.
        assertEquals(2, kept.of(Kind.CHATS).size());
        assertEquals(16, kept.bytes(Kind.CHATS));
        assertTrue(kept.mostlyTools);
        assertEquals(2160 + 7 + 8 + 16, kept.bytes());
        assertEquals(1, storage.files(Collections.singleton(chat), Long.MAX_VALUE).files);
        assertEquals(8, storage.files(null, Long.MAX_VALUE).files);
    }

    /** A project the chat linked to is not the chat's, and what a tool write-protected is. */
    @Test
    public void deletingWhatWasMadeFollowsNoLinkAndLeavesTheChatItsFolder() throws Exception {
        File project = file(home, "project/main.c", 20);
        File locked = made(chat, "go/pkg/mod/x.go", 30).getParentFile();
        assertTrue(locked.setWritable(false));
        Files.createSymbolicLink(new File(home, "chats/" + chat + "/project").toPath(), project.getParentFile().toPath());

        assertEquals(2, storage.files(Collections.singleton(chat), Long.MAX_VALUE).files);
        storage.delete(Kind.FILES, chat);
        assertTrue(project.exists());
        assertEquals(0, new File(home, "chats/" + chat).list().length);
        // The chat itself is a link: that goes, and nothing behind it.
        long linked = store.createChat(3);
        Files.createSymbolicLink(new File(home, "chats/" + linked).toPath(), project.getParentFile().toPath());
        storage.deleteFiles(linked);
        assertTrue(project.exists());
        assertFalse(Files.isSymbolicLink(new File(home, "chats/" + linked).toPath()));
    }

    @Test
    public void nothingGoesFromUnderAChatAtWork() throws Exception {
        AssistantStorage busy = new AssistantStorage(store, home, pictures, null, id -> id == chat);
        File file = made(chat, "report.md", 10), left = made(chat + 1, "old.md", 10);
        // Its answer began while the question to delete stood open.
        busy.delete(AssistantStorage.Kind.FILES, chat);
        busy.delete(AssistantStorage.Kind.FILES, chat + 1);
        assertTrue(file.exists());
        assertFalse(left.exists());
    }

    @Test
    public void whatPagesKeepIsCountedAndItsBrowserDeletesIt() throws Exception {
        assertEquals(0, storage.read().webBytes);
        file(home, ".assistant/web/data/Cookies", 300);
        assertEquals(300, storage.read().webBytes);
        assertEquals("in the whole too", 300, storage.read().bytes());
        storage.deleteWeb();
        int[] deleted = {0};
        storage.setWeb(() -> deleted[0]++);
        storage.deleteWeb();
        assertEquals(1, deleted[0]);
    }

    @Test
    public void theSandboxIsCountedAndDeletedButNotFromUnderAChat() throws Exception {
        assertEquals(0, storage.read().sandboxBytes);
        file(home, ".assistant/sandbox/root/usr/bin/bash", 700);
        File shut = file(home, ".assistant/sandbox/root/var/empty/x", 40).getParentFile();
        assertTrue(shut.setWritable(false));
        made(chat, "a", 10);
        assertEquals(740, storage.read().sandboxBytes);
        assertEquals(750, storage.read().bytes());
        assertTrue(store.setInSandbox(chat, true));
        AssistantStorage atWork = new AssistantStorage(store, home, pictures, null, id -> id == chat);
        assertTrue(atWork.read().sandboxWorks);
        atWork.deleteSandbox();
        assertEquals(740, storage.read().sandboxBytes);
        assertFalse(storage.read().sandboxWorks);
        storage.deleteSandbox();
        assertFalse(new File(home, ".assistant/sandbox").exists());
        assertEquals("the chat's own files stay", 10, storage.read().bytes());
    }

    @Test
    public void aChatIsDeletedWithItsFilesOnlyWhenAsked() throws Exception {
        File stays = made(chat, "a.txt", 1);
        engine.deleteChat(chat, false);
        assertNull(store.chat(chat));
        assertTrue(stays.exists());

        long other = store.createChat(2);
        File goes = made(other, "b.txt", 1);
        engine.deleteChat(other, true);
        gone(goes.getParentFile());
        assertTrue(stays.exists());
    }

    @Test
    public void allOfItGoesWithTheFilesOfChatsDeletedBefore() throws Exception {
        File before = made(77, "old.txt", 1), now = made(chat, "new.txt", 1);
        File notes = file(home, ".assistant/chats/notes/mine.txt", 1), memory = file(home, ".assistant/memory.md", 1);
        File picture = file(pictures, "77/a.jpg", 1), output = file(home, ".assistant/output/77/1-bash-1.txt", 1);
        engine.deleteAllChats(false);
        assertTrue(before.exists() && now.exists());
        assertFalse(picture.exists() || output.exists());

        long later = store.createChat(5);
        File kept = made(later, "c.txt", 1);
        engine.deleteAllChats(true);
        gone(before.getParentFile());
        gone(now.getParentFile());
        gone(kept.getParentFile());
        assertTrue(notes.exists() && memory.exists());
    }

    /** ~/chats is the user's to have too: what stands there is neither worked in nor counted nor deleted. */
    @Test
    public void aFolderOfTheUsersIsNeverTakenForAChats() throws Exception {
        File taken = file(home, "chats/" + (chat + 1) + "/mine.txt", 3), gone = file(home, "chats/500/mine.txt", 3);
        long next = store.nextChatId();
        assertEquals(chat + 1, next);
        assertEquals(next, store.createChat(2));
        assertEquals("the older place, which is the app's alone", new File(home, ".assistant/chats/" + next), store.folder(home, next));
        long after = store.createChat(3);
        assertEquals(new File(home, "chats/" + after), store.folder(home, after));
        made(after, "a.txt", 1);
        // Theirs, though the chat's number would fit by now: it was decided.
        assertEquals(1, storage.read().bytes(Kind.FILES));
        storage.deleteFiles(next);
        engine.deleteAllChats(true);
        gone(new File(home, "chats/" + after));
        assertTrue(taken.exists() && gone.exists());
    }

    /** Another start of the launcher, and a chat from before the folders were there. */
    @Test
    public void aChatKeepsTheFolderItHas() throws Exception {
        File now = store.folder(home, chat);
        long waits = store.nextChatId();
        store.close();
        try (android.database.sqlite.SQLiteDatabase raw = android.database.sqlite.SQLiteDatabase.openDatabase(db.getPath(), null, 0)) {
            raw.execSQL("INSERT INTO chats (id, title, created_ms, updated_ms) VALUES (90, '', 1, 1)");
        }
        AssistantChatStore again = new AssistantChatStore(db);
        again.setHome(home);
        file(home, "chats/" + waits + "/a.txt", 1);
        assertEquals(now, again.folder(home, chat));
        assertEquals("known before its first question", new File(home, "chats/" + waits), again.folder(home, waits));
        again.close();
        try (android.database.sqlite.SQLiteDatabase raw = android.database.sqlite.SQLiteDatabase.openDatabase(db.getPath(), null, 0)) {
            raw.execSQL("DROP TABLE chat_folders");
        }
        AssistantChatStore before = new AssistantChatStore(db);
        before.setHome(home);
        before.createChat(4);
        long made = before.createChat(5);
        assertEquals(new File(home, ".assistant/chats/" + chat), before.folder(home, chat));
        assertEquals(new File(home, "chats/" + made), before.folder(home, made));
        before.close();
    }

    /** What a project on shared storage would bring, or a file of that name. */
    @Test
    public void chatsIsAFolderInTheHomeFolderOrItIsNotUsed() throws Exception {
        file(home, "chats", 1);
        long next = store.createChat(2);
        assertEquals(new File(home, ".assistant/chats/" + next), store.folder(home, next));
        assertTrue(new File(home, "chats").delete());
        Files.createSymbolicLink(new File(home, "chats").toPath(), cache.toPath());
        long after = store.createChat(3);
        assertEquals(new File(home, ".assistant/chats/" + after), store.folder(home, after));
    }

    /** The chats list, a chat's row in Settings, all of them in Settings: whichever way, nothing of it is left. */
    @Test
    public void whicheverWayAChatIsDeletedAllOfItGoes() throws Exception {
        File earlier = new File(cache, "earlier_" + System.nanoTime());
        AssistantApprovals approvals = new AssistantApprovals();
        engine.setTerminal(null, approvals);
        engine.setImages(pictures);
        engine.setStorage(new AssistantStorage(store, home, pictures, earlier, id -> false), planned::add);
        for (int way = 0; way < 3; way++) {
            long its = store.createChat(way), stays = store.createChat(way);
            List<File> goes = Arrays.asList(file(pictures, its + "/a.jpg", 1), file(earlier, its + "/b", 1), made(its, "c", 1));
            File other = file(pictures, stays + "/a.jpg", 1);
            approvals.open(way + 1, 0);
            assertTrue(approvals.answer(way + 1, 0, AssistantApprovals.Answer.ALLOW_CHAT));
            assertTrue(approvals.await(its, 0, way + 1, () -> false));
            assertTrue(approvals.isAllowed(its, 0));
            if (way == 0) {
                store.deleteChat(its);
                engine.chatDeleted(its, true);
            } else if (way == 1) engine.deleteChat(its, true);
            else engine.deleteAllChats(true);
            for (File each : goes) gone(each.getParentFile());
            assertFalse("way " + way, approvals.isAllowed(its, 0));
            assertEquals("way " + way, way < 2, other.exists());
        }
    }

    /** The Storage page counts again when it hears that chats changed, and it stays open after the last of it. */
    @Test
    public void whoCountsWhatIsKeptIsToldAfterTheLastOfItWent() throws Exception {
        for (boolean all : new boolean[] {false, true}) {
            List<Runnable> line = new ArrayList<>(), main = new ArrayList<>();
            AssistantEngine engine = new AssistantEngine(store, (body, sink) -> null, () -> 4096, Runnable::run, line::add, main::add,
                clock::get, null, new AssistantCards(), () -> "remote/model");
            engine.setImages(pictures);
            engine.setStorage(storage, planned::add);
            long its = store.createChat(4);
            file(pictures, its + "/a.jpg", 7);
            List<Long> counted = new ArrayList<>();
            engine.addListener(new AssistantEngine.Listener() {
                @Override public void onMessageChanged(long chatId, long messageId) { }

                @Override public void onChatsChanged() {
                    counted.add(storage.read().bytes(Kind.PICTURES));
                }
            });
            if (all) engine.deleteAllChats(false);
            else engine.deleteChat(its, false);
            while (!line.isEmpty() || !main.isEmpty()) (line.isEmpty() ? main : line).remove(0).run();
            assertEquals("all " + all, 0L, (long) counted.get(counted.size() - 1));
        }
    }

    /** A chat that cannot be taken out is still in the list: what is of it stays with it. */
    @Test
    public void aPhoneWithNoRoomLeftKeepsTheChatWhole() throws Exception {
        engine.setImages(pictures);
        File picture = file(pictures, chat + "/a.jpg", 1);
        try (SQLiteDatabase other = SQLiteDatabase.openDatabase(db.getPath(), null, SQLiteDatabase.OPEN_READWRITE)) {
            other.execSQL("CREATE TRIGGER full BEFORE DELETE ON chats BEGIN SELECT RAISE(ABORT, 'no room'); END");
        }
        engine.deleteChat(chat, false);
        engine.deleteAllChats(false);
        assertNotNull(store.chat(chat));
        assertTrue(picture.exists());
    }

    private static void gone(File file) throws Exception {
        long until = System.currentTimeMillis() + 10_000;
        while (file.exists() && System.currentTimeMillis() < until) Thread.sleep(10);
        assertFalse(file.exists());
    }

    @Test
    public void oldToolOutputKeepsItsEndsOnceItsTimeIsOver() throws Exception {
        String lines = String.join("\n", Collections.nCopies(2000, "a line"));
        String result = new JSONObject().put("role", "tool").put("tool_call_id", "a").put("content", lines).toString();
        long recent = store.createChat(2);
        for (long each : new long[] {chat, recent}) {
            store.appendMessage(each, AssistantMessage.ROLE_USER, lines, AssistantMessage.STATE_COMPLETE,
                each == chat ? 5 : clock.get() - TimeUnit.DAYS.toMillis(8));
            store.appendAgentStep(each, 1, result);
        }
        File orphan = file(pictures, "77/a.jpg", 1);

        // The user keeps everything.
        engine.setKeepDays(0);
        engine.cleanUp(() -> false);
        assertEquals(result, store.agentSteps(chat).get(1L).get(0));
        assertTrue(orphan.exists());

        engine.setKeepDays(30);
        assertEquals(Arrays.asList(0, 30), planned);
        engine.cleanUp(() -> false);
        String cut = new JSONObject(store.agentSteps(chat).get(1L).get(0)).getString("content");
        assertTrue(cut, cut.length() < 2200 && cut.startsWith("a line\n") && cut.endsWith("\na line"));
        assertEquals(result, store.agentSteps(recent).get(1L).get(0));
        assertEquals(lines, store.messages(chat).get(0).text);
        assertFalse(orphan.exists());
        assertTrue(store.longSteps(Long.MAX_VALUE, 4000).equals(Collections.singletonList(recent)));

        engine.setKeepDays(7);
        engine.cleanUp(() -> true);
        assertEquals(result, store.agentSteps(recent).get(1L).get(0));
        engine.cleanUp(() -> false);
        assertTrue(store.agentSteps(recent).get(1L).get(0).length() < 2500);
    }
}
