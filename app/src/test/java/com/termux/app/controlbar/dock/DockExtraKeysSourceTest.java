package com.termux.app.controlbar.dock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.HashMap;
import java.util.Map;

/** What counts as the user's own extra keys: a written line, not the shipped default. */
@RunWith(RobolectricTestRunner.class)
public class DockExtraKeysSourceTest {

    private final Map<String, String> lines = new HashMap<>();

    private DockExtraKeysSource.Pages read() {
        return DockExtraKeysSource.read(lines::get);
    }

    @Test
    public void nothingWrittenIsNotTheUsersKeys() {
        assertNull(read());
    }

    @Test
    public void blankLinesAreNothingWritten() {
        lines.put("extra-keys", "  ");
        lines.put("extra-keys2", "");
        lines.put("extra-keys-terminal", "\t");
        assertNull(read());
    }

    @Test
    public void aStyleAloneIsNotKeys() {
        lines.put("extra-keys-style", "all");
        assertNull(read());
    }

    @Test
    public void theGeneralPairIsReadWithItsSecondPage() {
        lines.put("extra-keys", "[[ESC,TAB]]");
        lines.put("extra-keys2", "[[F1]]");
        DockExtraKeysSource.Pages pages = read();
        assertNotNull(pages);
        assertEquals(2, pages.page1.getMatrix()[0].length);
        assertEquals("F1", pages.page2.getMatrix()[0][0].getKey());
    }

    @Test
    public void theTerminalSetWinsOverTheGeneralOne() {
        lines.put("extra-keys", "[[ESC]]");
        lines.put("extra-keys-terminal", "[[TAB]]");
        lines.put("extra-keys2", "[[F1]]");
        DockExtraKeysSource.Pages pages = read();
        assertEquals("TAB", pages.page1.getMatrix()[0][0].getKey());
        assertNull(pages.page2);
    }

    @Test
    public void aBlankTerminalLineFollowsTheGeneralOne() {
        lines.put("extra-keys", "[[ESC]]");
        lines.put("extra-keys-terminal", " ");
        assertEquals("ESC", read().page1.getMatrix()[0][0].getKey());
    }

    @Test
    public void aValueThatDoesNotParseIsNone() {
        lines.put("extra-keys", "[[ESC,");
        assertNull(read());
        lines.put("extra-keys", "[[ESC]]");
        lines.put("extra-keys2", "not json");
        DockExtraKeysSource.Pages pages = read();
        assertNotNull(pages);
        assertNull(pages.page2);
    }

    @Test
    public void aBrokenFirstPageLeavesTheSecondAsTheOnlyOne() {
        lines.put("extra-keys", "{");
        lines.put("extra-keys2", "[[F1]]");
        assertEquals("F1", read().page1.getMatrix()[0][0].getKey());
    }

    @Test
    public void anEmptyListIsNone() {
        lines.put("extra-keys", "[]");
        assertNull(read());
    }

    @Test
    public void theStyleShapesTheDisplay() {
        lines.put("extra-keys", "[[LEFT]]");
        lines.put("extra-keys-style", "none");
        assertEquals("LEFT", read().page1.getMatrix()[0][0].getDisplay());
    }

    @Test
    public void theShippedKeysAreTheOnesTheStripShowedWithNothingWritten() {
        DockExtraKeysSource.Pages shipped = DockExtraKeysSource.shipped();
        assertNotNull(shipped);
        assertEquals("KEYBOARD", shipped.page1.getMatrix()[0][0].getKey());
        // The second page ships empty.
        assertNull(shipped.page2);
    }
}
