package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.LauncherAppEntry;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

/** The terminal's app search state: the word, its matches, the focus, and leaving. */
public class PrefixSearchModelTest {

    private static LauncherAppEntry app(String name) {
        return new LauncherAppEntry(new AppRef("pkg." + name, "pkg." + name + ".Main"), name, null);
    }

    private final List<LauncherAppEntry> three = Arrays.asList(app("a"), app("b"), app("c"));

    @Test public void normalizeKeepsAPlainWordAndDropsWhatIsNotOne() {
        assertEquals("ch", PrefixSearchModel.normalize(" ch "));
        assertEquals("", PrefixSearchModel.normalize(null));
        assertEquals("", PrefixSearchModel.normalize("two words"));
        assertEquals("", PrefixSearchModel.normalize("a/b"));
        assertEquals("", PrefixSearchModel.normalize("a.b"));
        assertEquals("", PrefixSearchModel.normalize("a-b"));
        assertEquals("", PrefixSearchModel.normalize("a_b"));
        assertEquals("", PrefixSearchModel.normalize("a:b"));
        assertEquals("abcdefghij", PrefixSearchModel.normalize("abcdefghij"));
        assertEquals("", PrefixSearchModel.normalize("abcdefghijk"));
    }

    @Test public void aWordEntersThenUpdatesThenExits() {
        PrefixSearchModel m = new PrefixSearchModel();
        assertEquals(PrefixSearchModel.Change.NONE, m.setQuery(""));
        assertEquals(PrefixSearchModel.Change.ENTER, m.setQuery("c"));
        assertEquals(PrefixSearchModel.Change.NONE, m.setQuery("c"));
        assertEquals(PrefixSearchModel.Change.UPDATE, m.setQuery("ch"));
        assertEquals(PrefixSearchModel.Change.EXIT, m.setQuery(""));
        assertFalse(m.active());
    }

    @Test public void matchesShowOnlyForTheWordStillTypedAndFocusTheFirst() {
        PrefixSearchModel m = new PrefixSearchModel();
        m.setQuery("ch");
        assertFalse(m.visible());
        assertFalse("a late answer for an old word", m.setResults("c", three, 5));
        assertTrue(m.setResults("ch", three, 2));
        assertTrue(m.visible());
        assertEquals(2, m.results().size());
        assertEquals(0, m.focus());
        m.setQuery("chr");
        assertFalse("the old matches go with the old word", m.visible());
    }

    @Test public void focusMovesRoundTheEndsAndTapsFocusDirectly() {
        PrefixSearchModel m = new PrefixSearchModel();
        m.setQuery("x");
        m.setResults("x", three, 5);
        assertTrue(m.moveFocus(-1));
        assertEquals(2, m.focus());
        assertTrue(m.moveFocus(1));
        assertEquals(0, m.focus());
        assertTrue(m.setFocus(1));
        assertEquals("b", m.focused().label);
        assertFalse(m.setFocus(3));
    }

    @Test public void noMatchesMeansNothingShowsAndNothingToFocus() {
        PrefixSearchModel m = new PrefixSearchModel();
        m.setQuery("zz");
        m.setResults("zz", java.util.Collections.emptyList(), 5);
        assertTrue(m.active());
        assertFalse(m.visible());
        assertFalse(m.moveFocus(1));
        assertNull(m.focused());
    }

    @Test public void exitClearsEverything() {
        PrefixSearchModel m = new PrefixSearchModel();
        m.setQuery("x");
        m.setResults("x", three, 5);
        m.exit();
        assertFalse(m.active());
        assertTrue(m.results().isEmpty());
        assertEquals(-1, m.focus());
    }
}
