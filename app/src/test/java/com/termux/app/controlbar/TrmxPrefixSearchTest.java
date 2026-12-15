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

/** The Trmx bar's app search from the terminal: what it hears, shows, opens and leaves. */
public class TrmxPrefixSearchTest {

    private static LauncherAppEntry app(String name) {
        return new LauncherAppEntry(new AppRef("pkg." + name, "pkg." + name + ".Main"), name, null);
    }

    /** A terminal line the test sets, a ranking that is the apps starting with the word, a queue for the "threads". */
    private final class FakeHost implements TrmxPrefixSearch.Host {
        boolean canShow = true;
        char prefix = '%';
        /** What the screen holds after the prefix now (the Fast engine's snapshot may trail the keys). */
        String screen = "";
        boolean prefixOnLine = true;
        boolean alternate;
        boolean launchWorks = true;
        /** How many matches the bar's row really draws. */
        int cells = 6;
        final List<Runnable> offMain = new ArrayList<>();
        final List<String> events = new ArrayList<>();
        List<LauncherAppEntry> shown = new ArrayList<>();
        int shownFocus = -1;
        List<LauncherAppEntry> catalogue = Arrays.asList(app("Chrome"), app("Chat"), app("Maps"));
        void catalogue6() {
            catalogue = Arrays.asList(app("Alpha"), app("Alps"), app("Alto"), app("Also"), app("Alma"), app("Alba"));
        }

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
        @Override public int showResults(@NonNull List<LauncherAppEntry> results, int focus) {
            int drawn = Math.min(results.size(), cells);
            shown = new ArrayList<>(results.subList(0, drawn));
            shownFocus = focus;
            events.add("show " + results.size());
            return drawn;
        }
        void settle() {
            List<Runnable> run = new ArrayList<>(offMain);
            offMain.clear();
            for (Runnable r : run) r.run();
        }
    }

    private final FakeHost host = new FakeHost();
    private final TrmxPrefixSearch search = new TrmxPrefixSearch(host);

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

    @Test public void withTheSwitchOffNeitherThePrefixNorASpaceStartsASearch() {
        host.prefix = ' ';
        search.onChar('%');
        search.onChar(' ');
        search.onChar('c');
        host.settle();
        assertFalse(search.model().active());
        assertFalse(search.listeningKey());
        assertTrue(host.shown.isEmpty());
        assertFalse(search.listening('%'));
        assertFalse(search.listening(' '));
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

    @Test public void keysAheadOfThePrefixEchoDoNotEndTheSearch() {
        // Fast typing: the prefix is not on the line yet when the next key comes down.
        host.prefixOnLine = false;
        search.onChar('%');
        assertFalse(search.onKeyDown(KeyEvent.KEYCODE_A));
        assertTrue(search.listeningKey());
        search.onChar('c');
        host.screen = "c";
        search.onScreenChanged();
        search.onChar('h');
        host.screen = "ch";
        host.prefixOnLine = true;
        search.onScreenChanged();
        host.settle();
        assertTrue(search.listeningKey());
        assertEquals("ch", search.model().query());
        assertEquals(2, host.shown.size());
    }

    @Test public void aScreenUpdateBeforeTheEchoDoesNotEndTheSearch() {
        host.prefixOnLine = false;
        search.onChar('%');
        search.onScreenChanged();
        assertTrue(search.listeningKey());
        host.prefixOnLine = true;
        search.onScreenChanged();
        // Once seen, losing it ends the search.
        host.prefixOnLine = false;
        search.onScreenChanged();
        assertFalse(search.listeningKey());
    }

    @Test public void aPrefixThatNeverEchoesStillEndsWithEnterOrEscape() {
        host.prefixOnLine = false;
        search.onChar('%');
        assertFalse(search.onKeyDown(KeyEvent.KEYCODE_ESCAPE));
        assertFalse(search.listeningKey());
        search.onChar('%');
        search.onKey(false, true);
        assertFalse(search.listeningKey());
    }

    @Test public void focusAndEnterStayOnTheMatchesTheBarDraws() {
        host.cells = 4;
        host.catalogue6();
        search.onChar('%');
        host.screen = "";
        search.onChar('a');
        host.screen = "a";
        host.settle();
        // The model asked for up to 4 (capacity), the row draws 2.
        host.cells = 2;
        search.onChar('l');
        host.screen = "al";
        host.settle();
        assertEquals(2, host.shown.size());
        assertEquals(2, search.model().results().size());
        for (int i = 0; i < 5; i++) {
            assertTrue(search.onKeyDown(KeyEvent.KEYCODE_DPAD_RIGHT));
            assertTrue(host.shownFocus < 2);
        }
        assertTrue(search.onKeyDown(KeyEvent.KEYCODE_ENTER));
        String launched = host.events.get(host.events.indexOf("clear") - 1);
        assertTrue(launched.equals("launch Alpha") || launched.equals("launch Alps"));
    }
}
