package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;

/** What a terminal tab says, and how it is fitted (spec section 04). */
public class TabLabelsTest {

    private static final String HOME = "/data/data/com.termux/files/home";
    /** One px a code point. */
    private static final TabLabels.Measure CHARS = text -> text.codePointCount(0, text.length());

    @Test
    public void foldersAreHomeRelative() {
        assertEquals("~", TabLabels.folder(HOME, HOME));
        assertEquals("~", TabLabels.folder(HOME + "/", HOME));
        assertEquals("~/projects/app/src", TabLabels.folder(HOME + "/projects/app/src", HOME));
        assertEquals("/usr/local/bin", TabLabels.folder("/usr/local/bin", HOME));
        assertEquals("/", TabLabels.folder("/", HOME));
        assertEquals(HOME + "x", TabLabels.folder(HOME + "x", HOME));
        assertNull(TabLabels.folder(null, HOME));
        assertNull(TabLabels.folder("", HOME));
        assertEquals("/tmp", TabLabels.folder("/tmp", null));
    }

    @Test
    public void aRunningProgramsTitleWinsOverTheFolder() {
        assertEquals("vim notes.md", TabLabels.label(true, " vim notes.md ", "~", "Terminal"));
        assertEquals("~", TabLabels.label(false, "vim", "~", "Terminal"));
        assertEquals("~", TabLabels.label(true, " ", "~", "Terminal"));
        assertEquals("Terminal", TabLabels.label(false, null, null, "Terminal"));
    }

    @Test
    public void constrainedLabelsDropAncestorsFromTheLeft() {
        assertEquals("~/projects/app/src", TabLabels.fit("~/projects/app/src", 1, 18f, CHARS));
        assertEquals("…/app/src", TabLabels.fit("~/projects/app/src", 1, 12f, CHARS));
        assertEquals("…/src", TabLabels.fit("~/projects/app/src", 1, 7f, CHARS));
        assertEquals("…/bin", TabLabels.fit("/usr/local/bin", 1, 6f, CHARS));
        assertEquals("~", TabLabels.fit("~", 0, 1f, CHARS));
        assertEquals("/", TabLabels.fit("/", 0, 1f, CHARS));
    }

    @Test
    public void unknownIsCutAtItsEnd() {
        assertEquals("Term…", TabLabels.fit("Terminal", 0, 5f, CHARS));
    }

    @Test
    public void aLongBasenameIsCutInTheMiddle() {
        String fitted = TabLabels.fit("~/projects/averyverylongbasename", 1, 12f, CHARS);
        assertTrue(fitted, fitted.startsWith("…/"));
        assertTrue(fitted, fitted.endsWith("e"));
        assertTrue(CHARS.width(fitted) <= 12f);
        assertEquals("…", TabLabels.fit("~/abcdef", 1, 1f, CHARS));
    }

    @Test
    public void unicodeIsCutOnWholeCodePoints() {
        String fitted = TabLabels.fit("~/проекты/😀😀😀😀😀😀😀😀", 1, 7f, CHARS);
        assertTrue(CHARS.width(fitted) <= 7f);
        for (int i = 0; i < fitted.length(); i++) {
            if (Character.isHighSurrogate(fitted.charAt(i))) assertTrue(Character.isLowSurrogate(fitted.charAt(i + 1)));
        }
    }

    @Test
    public void collidingLabelsKeepADistinguishingParent() {
        assertArrayEquals(new int[] {2, 2, 1, 0},
            TabLabels.keeps(Arrays.asList("~/a/src", "~/b/src", "~/c/logs", "vim")));
        assertEquals("…/a/src", TabLabels.fit("~/x/a/src", 2, 7f, CHARS));
        // The same folder twice is no collision: both read the same.
        assertArrayEquals(new int[] {1, 1}, TabLabels.keeps(Arrays.asList("~/src", "~/src")));
    }
}
