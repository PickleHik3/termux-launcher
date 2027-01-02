package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import com.termux.app.state.FakeLauncher;
import com.termux.app.state.LauncherStates;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** What a chat changes of the launcher stands on the card of its answer, and goes back from there. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class AssistantChangesTest {
    private static final long CHAT = 7;
    private static final String GAP = FakeLauncher.entry("windows.gap"), MODE = FakeLauncher.entry("theme.mode");

    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private final Context app = ApplicationProvider.getApplicationContext();
    private final AssistantCards cards = new AssistantCards();
    private final List<String> told = new ArrayList<>();
    private FakeLauncher launcher;
    private LauncherStates states;
    private AssistantChanges changes;

    @Before
    public void setUp() {
        launcher = new FakeLauncher(folder.getRoot());
        launcher.set(GAP, "4");
        launcher.set(MODE, "system");
        launcher.set("dock/home", "a b");
        launcher.set("dock/terminal", "c");
        launcher.set("file/.termux/colors.properties", "blue");
        states = launcher.states();
        changes = new AssistantChanges(states, cards);
        states.hear(changes);
        changes.setOnCard((chat, answer) -> told.add(chat + ":" + answer));
    }

    private void does(long answer, String entry, String value) throws Exception {
        changes.by(CHAT, answer, () -> {
            launcher.set(entry, value);
            return null;
        });
    }

    private static List<String> lines(SettingsCard card) {
        List<String> lines = new ArrayList<>();
        for (SettingsCard.Item each : card.items) lines.add(each.id + (each.isPart() ? "" : " " + each.oldValue + ">" + each.newValue));
        return lines;
    }

    /** What is done off the main thread, and told on it. */
    private LauncherStates.Back waits(java.util.function.Consumer<AssistantChanges.After> starts) throws Exception {
        LauncherStates.Back[] came = new LauncherStates.Back[1];
        starts.accept(back -> came[0] = back);
        CountDownLatch done = new CountDownLatch(1);
        AssistantChanges.work(done::countDown);
        assertTrue(done.await(10, TimeUnit.SECONDS));
        ShadowLooper.idleMainLooper();
        return came[0];
    }

    @Test
    public void whateverChangesItStandsOnTheCard() throws Exception {
        does(70, GAP, "9");
        does(70, GAP, "12");
        does(70, "dock/terminal", "c d");
        does(70, "dock/home", null);
        does(70, "layout/home/portrait", "{}");
        does(70, "file/.termux/colors.properties", "red");
        SettingsCard card = cards.get(70);
        assertTrue(card.recorded);
        assertEquals(SettingsCard.State.APPLIED, card.state());
        assertEquals("one line for a setting changed twice, and one for the Dock",
            Arrays.asList("windows.gap 4>12", "dock/all", "file/.termux/colors.properties", "layout/home"), lines(card));
        assertEquals("7:70", told.get(told.size() - 1));
        assertEquals("Applied: " + card.items.get(0).line() + "; The Dock's buttons; ~/.termux/colors.properties; The layout home", card.note());
        for (SettingsCard.Item each : card.items) assertFalse(each.id, AssistantChanges.nameOf(app, each.id, each.title).isEmpty());

        SettingsCard read = SettingsCard.fromJson(card.toJson());
        assertTrue(read.recorded);
        assertEquals(lines(card), lines(read));
    }

    /** The look's margin and the windows' gap are one number. */
    @Test
    public void aValueWithTwoNamesIsListedOnce() {
        java.util.Map<String, LauncherStates.Value> before = new java.util.TreeMap<>(), after = new java.util.TreeMap<>();
        for (com.termux.shared.termux.settings.registry.SettingsRegistry.Entry each : com.termux.app.settings.LauncherSettings.registry(app, com.termux.app.settings.LauncherSettingsAdapters::forDevice).list()) {
            if (!each.declaration.id.equals("look.margin") && !each.declaration.id.equals("windows.gap")) continue;
            before.put(each.declaration.id, new LauncherStates.Value(each.declaration, "8", "8"));
            after.put(each.declaration.id, new LauncherStates.Value(each.declaration, "16", "16"));
        }
        assertEquals(2, after.size());
        LauncherStates.Changed changed = new LauncherStates.Changed(java.util.Collections.emptyMap(), before, after);
        List<SettingsCard.Item> items = AssistantChanges.items(java.util.Collections.emptyList(), changed, Arrays.asList(GAP));
        assertEquals(1, items.size());
        assertEquals(1, AssistantChanges.items(items, changed, Arrays.asList(GAP)).size());
    }

    @Test
    public void anAnswerThatTakesItBackItselfHasNoCard() throws Exception {
        does(70, GAP, "9");
        does(70, GAP, "4");
        assertNull(cards.get(70));
        assertNull("and nothing is left to undo", states.saved().ofChat(CHAT));
        does(71, GAP, "4");
        assertNull("what reads as before is no change", cards.get(71));
    }

    /** An agent that goes back to a saved state did that like anything else: what it took back itself is on no card, and the rest can go back. */
    @Test
    public void goingBackIsAChangeOfItsChatToo() throws Exception {
        com.termux.app.state.SavedStates.State mine = changes.save("Mine");
        does(70, GAP, "9");
        does(70, "dock/home", "z");
        launcher.set(MODE, "dark");
        changes.by(CHAT, 71, () -> changes.backTo(mine, "Before"));
        assertEquals("4", launcher.held.get(GAP));
        SettingsCard card = cards.get(71);
        assertEquals(new java.util.TreeSet<>(Arrays.asList("windows.gap 9>4", "theme.mode dark>system", "dock/all")), new java.util.TreeSet<>(lines(card)));
        waits(after -> changes.undo(CHAT, 71, after));
        assertEquals("9", launcher.held.get(GAP));
        assertEquals("z", launcher.held.get("dock/home"));
        assertEquals("dark", launcher.held.get(MODE));
        // Within one answer there is nothing left of it.
        com.termux.app.state.SavedStates.State now = changes.save("Now");
        does(72, GAP, "20");
        changes.by(CHAT, 72, () -> changes.backTo(now, "Before"));
        assertNull(cards.get(72));
        assertEquals("9", launcher.held.get(GAP));
        // Back to before this very chat: its cards are undone, and this step can be as well.
        com.termux.app.state.SavedStates.State first = states.saved().ofChat(CHAT);
        changes.by(CHAT, 73, () -> changes.backTo(first, "Before"));
        assertEquals("4", launcher.held.get(GAP));
        assertEquals(SettingsCard.State.UNDONE, cards.get(70).state());
        waits(after -> changes.undo(CHAT, 73, after));
        assertEquals("9", launcher.held.get(GAP));
    }

    /** While the launcher is drawn anew the cards keep their Undo, and the user is told. */
    @Test
    public void whatCannotGoBackNowKeepsItsCard() throws Exception {
        does(70, GAP, "9");
        does(71, MODE, "dark");
        launcher.answers = 0;
        String says = AssistantChanges.failed(app, waits(after -> changes.undo(CHAT, 70, after)));
        assertEquals(app.getString(com.termux.R.string.launcher_state_not_now), says);
        LauncherStates.Back back = waits(after -> changes.backAll(CHAT, 71, "Before", after));
        assertEquals(says, AssistantChanges.failed(app, back));
        assertEquals(says, AssistantChanges.cameTo(app, back));
        for (long answer : new long[] {70, 71}) assertEquals(SettingsCard.State.APPLIED, cards.get(answer).state());
        launcher.answers = Integer.MAX_VALUE;
        waits(after -> changes.backAll(CHAT, 71, "Before", after));
        for (long answer : new long[] {70, 71}) assertEquals(SettingsCard.State.UNDONE, cards.get(answer).state());
        assertEquals("4", launcher.held.get(GAP));
    }

    @Test
    public void undoPutsOneAnswerBack_andNamesWhatStays() throws Exception {
        does(70, GAP, "9");
        does(70, MODE, "dark");
        does(71, "dock/home", "z");
        launcher.set(GAP, "20");
        LauncherStates.Back back = waits(after -> changes.undo(CHAT, 70, after));
        assertNull("what stayed is on the card", AssistantChanges.failed(app, back));
        assertEquals("the user's own", "20", launcher.held.get(GAP));
        assertEquals("system", launcher.held.get(MODE));
        assertEquals("z", launcher.held.get("dock/home"));
        SettingsCard card = cards.get(70);
        assertEquals(SettingsCard.State.UNDONE, card.state());
        assertEquals(Arrays.asList("windows.gap"), card.left);
        assertEquals(Arrays.asList("windows.gap"), SettingsCard.fromJson(card.toJson()).left);
        assertNull("the model hears of nothing that is gone", card.note());
        assertEquals(SettingsCard.State.APPLIED, cards.get(71).state());

        assertNull("a second tap does nothing", waits(after -> changes.undo(CHAT, 70, after)));
    }

    @Test
    public void everythingAChatChangedGoesBackAtOnce() throws Exception {
        java.util.Map<String, String> was = new java.util.TreeMap<>(launcher.held);
        does(70, GAP, "9");
        does(71, MODE, "dark");
        does(72, "dock/home", "z");
        waits(after -> changes.undo(CHAT, 71, after));
        waits(after -> changes.backAll(CHAT, 72, "Before going back", after));
        assertEquals(was, launcher.held);
        for (long answer = 70; answer <= 72; answer++) assertEquals(SettingsCard.State.UNDONE, cards.get(answer).state());
        assertEquals("what was there is a state too", "Before going back", changes.saved().get(0).name);
        assertNull(states.saved().ofChat(CHAT));
    }

    @Test
    public void whatCannotBeWrittenIsSaid() throws Exception {
        does(70, GAP, "9");
        launcher.stuck.add(GAP);
        LauncherStates.Back back = waits(after -> changes.undo(CHAT, 70, after));
        assertTrue(AssistantChanges.failed(app, back).contains(AssistantChanges.nameOf(app, "windows.gap", "")));
        assertEquals("it can be tried again", SettingsCard.State.APPLIED, cards.get(70).state());
    }

    /** A step leaves a file that cannot be read, and the next repairs it: Undo has what was there before both. */
    @Test
    public void whatOneStepDamagedAndTheNextRepairedGoesBack() throws Exception {
        String colors = "file/.termux/colors.properties";
        AssistantChanges.Steps steps = changes.new Steps(CHAT, 70);
        steps.goes("a");
        launcher.set(colors, "broken");
        launcher.unread.add(colors);
        steps.ended("a");
        assertNull("nobody knows yet what it changed", cards.get(70));
        steps.goes("b");
        launcher.set(colors, "red");
        launcher.unread.clear();
        steps.ended("b");
        assertEquals(Arrays.asList(colors), lines(cards.get(70)));
        waits(after -> changes.undo(CHAT, 70, after));
        assertEquals("blue", launcher.held.get(colors));
    }

    private void wallpapers(long answer, String home, String lock) throws Exception {
        states.by(CHAT, answer, true, () -> {
            launcher.set("wallpaper/home", home);
            launcher.set("wallpaper/lock", lock);
            return null;
        });
    }

    /** Android gives a lock screen the picture that was on both as its own once Home alone is set: for the user nothing changed there. */
    @Test
    public void aLockScreenThatKeptItsPictureIsNotOnTheCard() throws Exception {
        for (String[] each : new String[][] {{"photo:A", "photo:A:same"}, {"photo:A", "elsewhere:-:9:same"}, {"elsewhere:-:8", "photo:A:same"}}) {
            launcher.set("wallpaper/home", each[0]);
            launcher.set("wallpaper/lock", "same");
            wallpapers(70, "photo:B", each[1]);
            assertEquals(Arrays.asList("wallpaper/home"), lines(cards.get(70)));
            // Home's old one cannot be read: the lock screen still shows it.
            launcher.stuck.add("wallpaper/home");
            launcher.stuck.add("wallpaper/lock");
            assertEquals(Collections.singleton("wallpaper/home"), waits(after -> changes.undo(CHAT, 70, after)).failed);
            assertEquals("it can be tried again", SettingsCard.State.APPLIED, cards.get(70).state());
            launcher.stuck.clear();
            waits(after -> changes.undo(CHAT, 70, after));
            assertEquals(each[0], launcher.held.get("wallpaper/home"));
            assertEquals("same", launcher.held.get("wallpaper/lock"));
            cards.remove(70);
        }
    }

    @Test
    public void aLockScreenThatGotAnotherPictureIs() throws Exception {
        launcher.set("wallpaper/home", "photo:A");
        launcher.set("wallpaper/lock", "same");
        wallpapers(70, "photo:B", "same");
        wallpapers(70, "photo:C", "photo:B:same");
        assertEquals("it shows B", Arrays.asList("wallpaper/home", "wallpaper/lock"), lines(cards.get(70)));
        wallpapers(71, "photo:C", "photo:D");
        assertEquals(Arrays.asList("wallpaper/lock"), lines(cards.get(71)));
    }

    /** One of two is put back: the card says which one is not. */
    @Test
    public void whatCouldNotGoBackIsOnTheCard() throws Exception {
        does(70, GAP, "9");
        does(70, MODE, "dark");
        launcher.stuck.add(GAP);
        waits(after -> changes.undo(CHAT, 70, after));
        SettingsCard card = cards.get(70);
        assertEquals(SettingsCard.State.UNDONE, card.state());
        assertEquals(Arrays.asList("windows.gap"), card.failed);
        assertEquals(Arrays.asList("windows.gap"), SettingsCard.fromJson(card.toJson()).failed);
        assertTrue(card.left.isEmpty());
    }

    @Test
    public void aStateThatIsGoneIsSaid() throws Exception {
        does(70, GAP, "9");
        for (int i = 0; i < 11; i++) states.save("state " + i);
        LauncherStates.Back back = waits(after -> changes.undo(CHAT, 70, after));
        assertEquals(app.getString(com.termux.R.string.launcher_state_gone), AssistantChanges.failed(app, back));
        assertEquals("9", launcher.held.get(GAP));
        assertEquals(SettingsCard.State.CHANGED_SINCE, cards.get(70).state());
    }
}
