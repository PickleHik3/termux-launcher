package com.termux.app.state;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.TreeSet;

/** What a chat changed of the launcher goes back, and what anyone else changed stays. */
@RunWith(RobolectricTestRunner.class)
@Config(application = android.app.Application.class)
public class LauncherStatesTest {
    private static final String CONF = "file/.config/terl/terl.conf";

    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private FakeLauncher launcher;
    private Map<String, String> held;
    private Collection<String> stuck;
    private Map<String, String> repacked;
    private LauncherStates states;

    @Before
    public void setUp() {
        launcher = new FakeLauncher(new File(folder.getRoot(), "states"));
        held = launcher.held;
        stuck = launcher.stuck;
        repacked = launcher.repacked;
        held.put("main/size", "1");
        held.put("dock/home", "row");
        states = opened();
    }

    /** As the launcher has it after a restart. */
    private LauncherStates opened() {
        return launcher.states();
    }

    private void set(String entry, @Nullable String value) {
        launcher.set(entry, value);
    }

    private void changes(long chat, long answer, String entry, @Nullable String value) {
        try {
            states.by(chat, answer, entry.startsWith("wallpaper/"), () -> {
                set(entry, value);
                return null;
            });
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    private LauncherStates.Back everything(long chat) {
        return states.backTo(states.saved().ofChat(chat), null);
    }

    @Test
    public void allAChatChangedGoesBack_andWhatTheUserChangedSinceStays() {
        Map<String, String> before = new TreeMap<>(held);
        changes(7, 70, "main/size", "2");
        changes(7, 71, "main/size", "3");
        changes(7, 71, "main/new", "on");
        changes(7, 72, "dock/home", null);
        LauncherStates.Back back = everything(7);
        assertEquals(before, held);
        assertTrue(back.kept.isEmpty());
        assertNull("there is nothing left to put back", states.saved().ofChat(7));

        changes(7, 73, "main/size", "9");
        changes(7, 73, "main/new", "on");
        set("main/size", "user's");
        back = everything(7);
        assertEquals("user's", held.get("main/size"));
        assertFalse(held.containsKey("main/new"));
        assertEquals(new TreeSet<>(Arrays.asList("main/size")), back.kept);
    }

    /** A damaged termux.properties reads as no properties: they are not gone, and nothing takes them away. */
    @Test
    public void whatCannotBeReadIsNotTakenForGone() throws Exception {
        set("property/a", "1");
        set("property/b", "1");
        states.save("mine");
        changes(7, 70, "property/a", "2");
        changes(7, 70, "main/size", "2");
        Map<String, String> then = new TreeMap<>(held);
        launcher.unread.add("property");
        changes(8, 80, "main/size", "9");
        assertEquals(Collections.singleton("main/size"), states.saved().ofChat(8).changes().keySet());
        everything(8);
        assertEquals(then, held);
        LauncherStates.Back back = everything(7);
        assertEquals("it cannot be told, and is said", Collections.singleton("property/a"), back.failed);
        assertEquals("2", held.get("property/a"));
        states.save("half");
        assertEquals(new TreeSet<>(Arrays.asList("property/a", "property/b")), states.backTo(named("mine"), null).failed);
        launcher.unread.clear();
        // What was not read when it was saved is not taken away either, also after a start.
        states = launcher.states();
        assertEquals("it has none of them, and says so", Collections.singleton("property"), states.backTo(named("half"), null).failed);
        assertEquals("2", held.get("property/a"));
        everything(7);
        assertEquals("it can be tried again", "1", held.get("property/a"));
    }

    /** Two steps of one answer: the first leaves the file so that it cannot be read, the second repairs it. */
    @Test
    public void whatAStepDamagedAndTheNextRepairedGoesBack() {
        set("file/a", "1");
        Setup before = states.files();
        set("file/a", "3");
        launcher.unread.add("file");
        before = states.byFiles(7, 70, before);
        assertNull("nobody knows yet what it changed", states.saved().ofChat(7));
        assertEquals("1", states.files().or(before).entries.get("file/a"));
        set("file/a", "4");
        launcher.unread.clear();
        states.byFiles(7, 70, before);
        everything(7);
        assertEquals("1", held.get("file/a"));
    }

    /** One step gets to a folder and the next to a folder in it: what was there all along is nobody's change. */
    @Test
    public void whatIsReadBitByBitWasThereBefore() {
        for (String[] hidden : new String[][] {{"file/a", "file/a/b"}, {"file/a/b", "file/a"}}) {
            set("file/a/b/x", "user's");
            set("file/a/y", "user's");
            launcher.unread.add(hidden[0]);
            Setup last = states.files();
            launcher.unread.clear();
            launcher.unread.add(hidden[1]);
            last = states.byFiles(7, 70, last);
            launcher.unread.clear();
            states.byFiles(7, 70, last);
            assertNull(states.saved().ofChat(7));
        }
    }

    /** "same" says whose picture the lock screen shows, and not which: where it got a copy of its own, other states still mean Home's. */
    @Test
    public void thatTheLockScreenShowsHomesPictureStaysSoInEveryState() throws Exception {
        set("wallpaper/home", "photo:A");
        set("wallpaper/lock", "same");
        states.save("mine");
        changes(7, 70, "wallpaper/lock", "photo:C");
        launcher.repacked.put("same", "photo:A:same");
        everything(7);
        assertEquals("same", named("mine").whole.entries.get("wallpaper/lock"));
    }

    private SavedStates.State named(String name) {
        for (SavedStates.State each : states.saved().list()) if (each.name.equals(name)) return each;
        throw new AssertionError(name);
    }

    /** Between two answers the user set it to 5: that is theirs, and where it goes back to. */
    @Test
    public void whatTheUserSetBetweenTwoAnswersIsWhatItGoesBackTo() {
        changes(7, 70, "main/size", "2");
        set("main/size", "5");
        changes(7, 71, "main/size", "3");
        everything(7);
        assertEquals("5", held.get("main/size"));
    }

    @Test
    public void undoIsOfOneAnswer() {
        changes(7, 70, "main/size", "2");
        changes(7, 71, "dock/home", "other");
        states.undo(7, 70);
        assertEquals("1", held.get("main/size"));
        assertEquals("other", held.get("dock/home"));
        assertEquals(Arrays.asList(71L), new ArrayList<>(states.saved().ofChat(7).answers()));
        assertTrue(states.undo(7, 99).back.isEmpty());
        assertTrue(states.undo(8, 71).back.isEmpty());
    }

    /** Undoing the earlier of two that changed the same leaves it, and the later one's Undo leads back to it. */
    @Test
    public void anEarlierAnswerIsUndoneOnceTheLaterOneIs() {
        changes(7, 70, "main/size", "2");
        changes(7, 71, "main/size", "3");
        assertEquals(new TreeSet<>(Arrays.asList("main/size")), states.undo(7, 70).kept);
        assertEquals("3", held.get("main/size"));
        states.undo(7, 71);
        assertEquals("2", held.get("main/size"));
        states.undo(7, 70);
        assertEquals("1", held.get("main/size"));
        assertNull(states.saved().ofChat(7));
    }

    @Test
    public void whatOneChatChangedIsNotAnothers() {
        changes(7, 70, "main/size", "2");
        changes(8, 80, "dock/home", "8's");
        everything(7);
        assertEquals("1", held.get("main/size"));
        assertEquals("8's", held.get("dock/home"));
        assertNotNull(states.saved().ofChat(8));
    }

    @Test
    public void aStepThatFailsIsKeptForWhatItDid() {
        try {
            states.by(7, 70, false, () -> {
                set("main/size", "half");
                throw new IllegalStateException("no");
            });
            throw new AssertionError("it was to throw");
        } catch (Exception e) {
            assertEquals("no", e.getMessage());
        }
        everything(7);
        assertEquals("1", held.get("main/size"));
    }

    @Test
    public void whatCannotBeWrittenIsSaid_andCanBeTriedAgain() {
        changes(7, 70, "dock/home", "other");
        stuck.add("dock/home");
        LauncherStates.Back back = states.undo(7, 70);
        assertEquals(new TreeSet<>(Arrays.asList("dock/home")), back.failed);
        assertTrue(back.back.isEmpty());
        stuck.clear();
        states.undo(7, 70);
        assertEquals("row", held.get("dock/home"));
    }

    /** A launcher that does not answer would read as one that holds nothing, and its Undo would take every setting away. */
    @Test
    public void withoutALookNothingIsChanged() throws Exception {
        Map<String, String> was = new TreeMap<>(held);
        launcher.answers = 0;
        try {
            states.by(7, 70, false, () -> {
                set("main/size", "2");
                return null;
            });
            throw new AssertionError("it was to throw");
        } catch (LauncherStates.Unread e) {
            assertEquals(was, held);
        }
        try {
            states.save("Mine");
            throw new AssertionError("it was to throw");
        } catch (LauncherStates.Unread e) {
            assertTrue(states.saved().list().isEmpty());
        }
        // The user's own settings file applies all the same, and is nobody's doing.
        states.byConf(folder.newFile("terl.conf"), () -> set("main/size", "5"));
        assertEquals("5", held.get("main/size"));
        // The look after it fails: what was changed stays and is not taken for anything else.
        launcher.answers = 1;
        changes(7, 70, "main/size", "2");
        assertNull(states.saved().ofChat(7));
        launcher.answers = Integer.MAX_VALUE;
        changes(7, 71, "dock/home", "other");
        everything(7);
        assertEquals("2", held.get("main/size"));
        assertEquals("row", held.get("dock/home"));
    }

    @Test
    public void withoutALookNothingGoesBack_andItCanBeTriedAgain() throws Exception {
        SavedStates.State mine = states.save("Mine");
        Map<String, String> was = new TreeMap<>(held);
        held.put("wallpaper/home", "A");
        changes(7, 70, "main/size", "2");
        changes(7, 71, "wallpaper/home", "B");
        Map<String, String> changed = new TreeMap<>(held);
        launcher.answers = 0;
        for (LauncherStates.Back back : Arrays.asList(states.undo(7, 70), states.backTo(states.saved().ofChat(7), "Before"), states.backTo(mine, "Before"))) {
            assertTrue(back.unread);
            assertTrue(back.back.isEmpty());
        }
        assertEquals(changed, held);
        assertEquals("no state of nothing was saved", 2, states.saved().list().size());
        // It goes back, and how it reads then is not known: the answers before hold what they held.
        launcher.answers = 1;
        states.undo(7, 71);
        assertEquals("A", held.get("wallpaper/home"));
        launcher.answers = Integer.MAX_VALUE;
        everything(7);
        was.put("wallpaper/home", "A");
        assertEquals(was, held);
    }

    /** What could not be written of all a chat changed is still there to go back. */
    @Test
    public void whatOfAChatDidNotGoBackCanBeTriedAgain() {
        changes(7, 70, "main/size", "2");
        changes(7, 71, "dock/home", "other");
        stuck.add("dock/home");
        assertEquals(new TreeSet<>(Arrays.asList("dock/home")), everything(7).failed);
        assertEquals("1", held.get("main/size"));
        stuck.clear();
        set("main/size", "user's");
        everything(7);
        assertEquals("row", held.get("dock/home"));
        assertEquals("user's", held.get("main/size"));
        assertNull(states.saved().ofChat(7));
    }

    /** A picture put back is packed anew and has another name: it is the same one to the answers before. */
    @Test
    public void whatReadsOtherwiseOnceItIsBackIsStillTheSame() {
        held.put("wallpaper/home", "A");
        changes(7, 70, "wallpaper/home", "B");
        changes(7, 71, "wallpaper/home", "C");
        repacked.put("B", "B again");
        states.undo(7, 71);
        assertEquals("B again", held.get("wallpaper/home"));
        states.undo(7, 70);
        assertEquals("A", held.get("wallpaper/home"));
    }

    @Test
    public void aStateSavedByNameIsAllThereWas_andThereIsAWayBackFromIt() throws Exception {
        SavedStates.State mine = states.save("Mine");
        Map<String, String> then = new TreeMap<>(held);
        set("main/size", "4");
        set("main/new", "on");
        set("dock/home", null);
        Map<String, String> later = new TreeMap<>(held);
        states.backTo(mine, "Before Mine");
        assertEquals(then, held);
        assertEquals("Before Mine", states.saved().list().get(0).name);
        states.backTo(mine, "Again");
        assertEquals("nothing changed, and so nothing was saved", "Before Mine", states.saved().list().get(0).name);
        states.backTo(states.saved().list().get(0), null);
        assertEquals(later, held);
        set("main/size", "6");
        states.save("Mine");
        assertEquals("one of a name", 2, states.saved().list().size());
    }

    @Test
    public void theLastTenStay_alsoAfterARestart() {
        for (int chat = 1; chat <= 12; chat++) changes(chat, chat * 10L, "main/" + chat, "on");
        states = opened();
        List<Long> chats = new ArrayList<>();
        for (SavedStates.State each : states.saved().list()) chats.add(each.chat);
        assertEquals(Arrays.asList(12L, 11L, 10L, 9L, 8L, 7L, 6L, 5L, 4L, 3L), chats);
        everything(5);
        assertFalse(held.containsKey("main/5"));
        assertEquals("on", held.get("main/2"));
        changes(3, 31, "main/3", "again");
        assertEquals("the one that changed last is the newest", 3, states.saved().list().get(0).chat);
    }

    /** Going back saves what is there first, and that takes the place of the oldest: the very one gone back to. */
    @Test
    public void theOldestOfTheTenGoesBackWithItsFiles() throws Exception {
        File font = folder.newFile("font.ttf");
        Files.write(font.toPath(), "mine".getBytes(StandardCharsets.UTF_8));
        String copy = launcher.keep(font);
        set("file/font", copy);
        SavedStates.State oldest = states.save("oldest");
        set("file/font", null);
        for (int i = 1; i < 10; i++) {
            set("main/size", "later " + i);
            states.save("later " + i);
        }
        launcher.ages(copy, 9);
        LauncherStates.Back back = states.backTo(oldest, "Before oldest");
        assertTrue(back.failed.isEmpty());
        assertEquals(copy, held.get("file/font"));
        assertEquals("Before oldest", states.saved().list().get(0).name);
        assertTrue(states.saved().list().stream().noneMatch(each -> each.id.equals(oldest.id)));
    }

    /** The launcher reads its settings file a moment after it was written, before or after the step that wrote it has ended. */
    @Test
    public void whatTheSettingsFileChangesIsItsWritersDoing() throws Exception {
        File file = folder.newFile("terl.conf");
        for (boolean late : new boolean[] {false, true}) {
            held.put("main/size", "1");
            held.remove(CONF);
            Setup before = states.files();
            Files.write(file.toPath(), (late ? "text = 9\n" : "text = 2\n").getBytes(StandardCharsets.UTF_8));
            held.put(CONF, new KeptFiles(folder.newFolder()).keep(file));
            if (late) states.byFiles(7, 70, before);
            states.byConf(file, () -> set("main/size", "2"));
            if (!late) states.byFiles(7, 70, before);
            everything(7);
            assertEquals("late " + late, "1", held.get("main/size"));
            assertFalse(held.containsKey(CONF));
        }
        // Written by hand: nobody's.
        Files.write(file.toPath(), "text = 3\n".getBytes(StandardCharsets.UTF_8));
        states.byConf(file, () -> set("main/size", "3"));
        changes(7, 71, "dock/home", "other");
        everything(7);
        assertEquals("3", held.get("main/size"));
    }

    /** Each Undo, from the last answer to the first, leads to what stood before that answer. */
    @Test
    public void undoneFromTheLastToTheFirst() {
        for (int seed = 0; seed < 200; seed++) {
            Random random = new Random(seed);
            held.clear();
            List<Map<String, String>> stood = new ArrayList<>();
            for (int answer = 1; answer <= 5; answer++) {
                stood.add(new TreeMap<>(held));
                for (int i = random.nextInt(4); i >= 0; i--) {
                    changes(7, answer, "main/" + random.nextInt(3), random.nextInt(3) == 0 ? null : "v" + random.nextInt(3));
                }
            }
            for (int answer = 5; answer >= 1; answer--) {
                states.undo(7, answer);
                assertEquals("seed " + seed + " before " + answer, stood.get(answer - 1), held);
            }
            assertNull(states.saved().ofChat(7));
        }
    }

    /** Any order of changes, undos, restarts and hands of the user: put back, every entry holds what the user last gave it. */
    @Test
    public void inAnyOrder() {
        for (int seed = 0; seed < 1500; seed++) {
            Random random = new Random(seed);
            held.clear();
            for (SavedStates.State each : states.saved().list()) states.saved().remove(each.id);
            Map<String, String> users = new TreeMap<>();
            String[] entries = {"main/a", "main/b", "dock/c"};
            for (String entry : entries) if (random.nextBoolean()) users.put(entry, entry + "0");
            held.putAll(users);
            StringBuilder did = new StringBuilder("seed " + seed);
            long answer = 1;
            for (int step = 0; step < 14; step++) {
                String entry = entries[random.nextInt(3)], value = random.nextInt(4) == 0 ? null : "v" + step;
                switch (random.nextInt(7)) {
                    case 6:
                        // The launcher does not answer: nothing is changed, and nothing goes back.
                        launcher.answers = 0;
                        try {
                            long silent = answer;
                            states.by(7, silent, false, () -> {
                                set(entry, "lost");
                                return null;
                            });
                            throw new AssertionError("it was to throw");
                        } catch (Exception e) {
                            assertTrue(e instanceof LauncherStates.Unread);
                        }
                        states.undo(7, answer);
                        launcher.answers = Integer.MAX_VALUE;
                        did.append("; silent");
                        break;
                    case 0:
                        // By hand; to what it holds is no change.
                        value = "u" + step;
                        set(entry, value);
                        users.put(entry, value);
                        did.append("; user ").append(entry);
                        break;
                    case 1:
                        long which = 1 + random.nextInt((int) answer);
                        states.undo(7, which);
                        did.append("; undo ").append(which);
                        break;
                    case 2:
                        states = opened();
                        break;
                    case 3:
                        answer++;
                        // falls through
                    default:
                        // A command of an earlier answer may still run.
                        long by = random.nextInt(4) == 0 ? 1 + random.nextInt((int) answer) : answer;
                        changes(7, by, entry, value);
                        did.append("; ").append(by).append(" sets ").append(entry).append(" ").append(value);
                }
            }
            if (states.saved().ofChat(7) != null) everything(7);
            assertEquals(did.toString(), users, held);
        }
    }
}
