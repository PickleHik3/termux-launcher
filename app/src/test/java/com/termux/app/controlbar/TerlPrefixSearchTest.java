package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.view.KeyEvent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.LauncherAppEntry;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The Terl bar's app search from the terminal: what it hears, shows, opens and leaves. */
public class TerlPrefixSearchTest {

    private static LauncherAppEntry app(String name) {
        return new LauncherAppEntry(new AppRef("pkg." + name, "pkg." + name + ".Main"), name, null);
    }

    /** A terminal line the test sets, a ranking that is the apps starting with the word, a queue for the "threads". */
    private final class FakeHost implements TerlPrefixSearch.Host {
        boolean canShow = true;
        char prefix = '%';
        /** What the screen holds after the prefix now (the Fast engine's snapshot may trail the keys). */
        String screen = "";
        boolean prefixOnLine = true;
        boolean alternate;
        boolean launchWorks = true;
        final List<Runnable> offMain = new ArrayList<>();
        final List<String> events = new ArrayList<>();
        List<LauncherAppEntry> shown = new ArrayList<>();
        int shownFocus = -1;
        final List<LauncherAppEntry> catalogue = Arrays.asList(app("Chrome"), app("Chat"), app("Maps"));

        @Override public boolean barCanShowResults() { return canShow; }
        @Override public char prefixChar() { return prefix; }
        @Nullable @Override public String typedAfterPrefix(@Nullable Character pending) {
            return pending == null ? screen : screen + pending;
        }
        @Override public boolean prefixOnLine() { return prefixOnLine; }
        @Override public boolean alternateBuffer() { return alternate; }
        @Override public void clearTypedLine() { events.add("clear"); }
        @NonNull @Override public List<LauncherAppEntry> catalogue() { return catalogue; }
        @NonNull @Override public List<LauncherAppEntry> rank(@NonNull List<LauncherAppEntry> all,
                                                               @NonNull String query) {
            List<LauncherAppEntry> out = new ArrayList<>();
            for (LauncherAppEntry e : all) {
                if (e.label.toLowerCase().startsWith(query.toLowerCase())) out.add(e);
            }
            return out;
        }
        @Override public void runOffMain(@NonNull Runnable task) { offMain.add(task); }
        @Override public void runOnMain(@NonNull Runnable task) { task.run(); }
        @Override public boolean launch(@NonNull LauncherAppEntry entry) {
            events.add("launch " + entry.label);
            return launchWorks;
        }
        @Override public int capacity() { return 4; }
        @Override public void showResults(@NonNull List<LauncherAppEntry> results, int focus) {
            shown = new ArrayList<>(results);
            shownFocus = focus;
            events.add("show " + results.size());
        }
        void settle() {
            List<Runnable> run = new ArrayList<>(offMain);
            offMain.clear();
            for (Runnable r : run) r.run();
        }
    }

    private final FakeHost host = new FakeHost();
    private final TerlPrefixSearch search = new TerlPrefixSearch(host);

    private void type(String word) {
        search.onChar('%');
        for (char c : word.toCharArray()) {
            search.onChar(c);
            host.screen += c;
        }
        host.settle();
    }

    @Test public void thePrefixAndAWordShowTheMatchesWithTheFirstFocused() {
        type("ch");
        assertEquals(2, host.shown.size());
        assertEquals("Chrome", host.shown.get(0).label);
        assertEquals(0, host.shownFocus);
    }

    @Test public void itHearsNothingWithTheBarUnableToShowOrThePrefixOff() {
        host.canShow = false;
        assertFalse(search.listening('%'));
        host.canShow = true;
        host.prefix = ' ';
        assertFalse(search.listening('%'));
        host.prefix = '%';
        assertTrue(search.listening('%'));
        assertFalse(search.listening('a'));
    }

    @Test public void aTrailingScreenIsFollowedOnceTheEchoLands() {
        // The Fast engine's snapshot lags: the line still shows "%c" when "h" is typed.
        search.onChar('%');
        host.screen = "";
        search.onChar('c');
        host.screen = "c";
        search.onChar('h');
        host.settle();
        // The snapshot only now catches up to both keys.
        host.screen = "ch";
        search.onScreenChanged();
        host.settle();
        assertEquals(2, host.shown.size());
        // A Backspace the screen has not shown yet, then the echo.
        search.onKey(true, false);
        host.screen = "c";
        search.onScreenChanged();
        host.settle();
        assertEquals("Chrome", host.shown.get(0).label);
        assertEquals("c", search.model().query());
    }

    @Test public void enterOpensTheFocusedAppClearsTheLineAndLeaves() {
        type("ma");
        assertTrue(search.onKeyDown(KeyEvent.KEYCODE_ENTER));
        assertTrue(host.events.contains("launch Maps"));
        assertTrue(host.events.contains("clear"));
        assertFalse(search.model().active());
        assertEquals(0, host.shown.size());
    }

    @Test public void aLaunchThatFailedKeepsTheTextAndTheSearch() {
        host.launchWorks = false;
        type("ma");
        assertTrue(search.onKeyDown(KeyEvent.KEYCODE_ENTER));
        assertFalse(host.events.contains("clear"));
        assertTrue(search.model().active());
    }

    @Test public void enterWithNoMatchIsAnEnterAndEndsTheSearch() {
        type("zz");
        assertFalse(search.onKeyDown(KeyEvent.KEYCODE_ENTER));
        search.onKey(false, true);
        assertFalse(search.model().active());
        assertFalse(host.events.contains("clear"));
    }

    @Test public void escapeEndsTheSearchAndLeavesTheText() {
        type("ch");
        assertFalse(search.onKeyDown(KeyEvent.KEYCODE_ESCAPE));
        assertFalse(search.model().active());
        assertEquals(0, host.shown.size());
        assertFalse(host.events.contains("clear"));
    }

    @Test public void arrowsAndTabMoveTheFocus() {
        type("ch");
        assertTrue(search.onKeyDown(KeyEvent.KEYCODE_DPAD_RIGHT));
        assertEquals(1, host.shownFocus);
        assertTrue(search.onKeyDown(KeyEvent.KEYCODE_TAB));
        assertEquals(0, host.shownFocus);
        assertTrue(search.onKeyDown(KeyEvent.KEYCODE_DPAD_LEFT));
        assertEquals(1, host.shownFocus);
    }

    @Test public void aTapOnAMatchOpensIt() {
        type("ch");
        search.onResultTapped(1);
        assertTrue(host.events.contains("launch Chat"));
        assertTrue(host.events.contains("clear"));
    }

    @Test public void deletingThePrefixLeaves() {
        type("ch");
        host.prefixOnLine = false;
        host.screen = "";
        search.onKey(true, false);
        assertFalse(search.model().active());
        assertEquals(0, host.shown.size());
    }

    @Test public void aLateRankingForAnOldWordNeverShows() {
        search.onChar('%');
        host.screen = "";
        search.onChar('c');
        host.screen = "c";
        search.onChar('h');
        host.screen = "ch";
        // Both rankings finish after the word moved on: only the last shows.
        host.settle();
        assertEquals("ch", search.model().query());
        assertEquals(2, host.shown.size());
    }

    @Test public void anAlternateScreenGivesTheKeysBack() {
        type("ch");
        host.alternate = true;
        assertFalse(search.onKeyDown(KeyEvent.KEYCODE_ENTER));
    }
}
