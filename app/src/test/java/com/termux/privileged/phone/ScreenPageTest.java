package com.termux.privileged.phone;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.privileged.phone.ScreenPage.Window;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

/** Whose windows are read, and when a screen still is the one the user was asked about. */
public class ScreenPageTest {
    private static final String OWN = "com.termux";

    private static Window app(String owner, boolean active) {
        return new Window(false, owner, active, active);
    }

    private static Window system(boolean active) {
        return new Window(true, "com.android.systemui", active, active);
    }

    private static String read(Window... windows) {
        List<Window> all = Arrays.asList(windows);
        Window front = ScreenPage.front(all);
        StringBuilder out = new StringBuilder();
        for (Window each : all) if (ScreenPage.isRead(each, front, OWN)) out.append(each.owner).append(' ');
        return out.toString().trim();
    }

    /** A video in a small window, or the other half of a split screen. */
    @Test
    public void aWindowAboveTheAppInFrontIsNotRead() {
        assertEquals("org.chat", read(system(false), app("org.video", false), app("org.chat", true), app("org.notes", false)));
        assertEquals("org.chat org.chat", read(app("org.chat", false), app("org.chat", true)));
    }

    @Test
    public void theLaunchersWindowsAndAndroidsBarsAreNotRead() {
        assertEquals("", read(app(OWN, true), app("org.chat", false)));
        assertEquals("Stop above the app", "org.chat", read(new Window(true, OWN, false, false), system(false), app("org.chat", true)));
        assertEquals("the shade over an app", "com.android.systemui", read(system(true), app("org.chat", false)));
    }

    @Test
    public void whereNoWindowIsInFrontNothingIsRead() {
        assertNull(ScreenPage.front(Arrays.asList(system(false), app("org.chat", false))));
        assertEquals("", read(system(false), app("org.chat", false)));
        assertEquals("the focus says it too", "org.chat", read(system(false), new Window(false, "org.chat", false, true)));
    }

    /** Elements as "words", with "[" before what holds others, "~" for one that scrolls, "#" for a field, and "]" to close. */
    private static ScreenPage page(String... elements) {
        ScreenPage page = new ScreenPage();
        java.util.ArrayDeque<Integer> open = new java.util.ArrayDeque<>();
        for (String each : elements) {
            if (each.equals("]")) {
                page.ended(open.pop());
                continue;
            }
            boolean holds = each.startsWith("[");
            String words = holds ? each.substring(1) : each;
            int number = page.add(new ScreenPage.Element(words + "\n", words.startsWith("#"), words.startsWith("~"), false, 0, 0, 0, 0, 0));
            if (holds) open.push(number);
            else page.ended(number);
        }
        return page;
    }

    @Test
    public void aCounterThatRunsIsTheSameUnlessItWasAskedAbout() {
        ScreenPage was = page("Send 3 files"), is = page("Send 4 files");
        assertTrue(was.same(0, is, 0, false));
        assertFalse(was.same(0, is, 0, true));
        assertFalse(was.same(0, page("Delete 3 files"), 0, false));
    }

    /** "Remove" says the same in every row. */
    @Test
    public void theRowAroundWhatWasAskedAboutHasToBeTheSame() {
        ScreenPage was = page("Title", "[~list", "[row", "Anna", "Remove", "]", "[row", "Ben", "Remove", "]", "]");
        assertTrue(was.same(4, page("Other title", "[~list", "[row", "Anna", "Remove", "]", "[row", "Cy", "Remove", "]", "]"), 4, true));
        ScreenPage moved = page("Title", "[~list", "[row", "Ben", "Remove", "]", "[row", "Cy", "Remove", "]", "]");
        assertFalse(was.same(4, moved, 4, true));
        assertTrue("where nobody was asked, the button alone counts", was.same(4, moved, 4, false));
        assertTrue("found at another place", was.same(7, moved, 4, true));
    }

    /** A list that is moved fills the same row with another alarm. */
    @Test
    public void rowsThatDifferOnlyInFiguresAreNotTheSame() {
        ScreenPage was = page("[~list", "[row", "07:00", "Delete", "]", "]"), is = page("[~list", "[row", "08:30", "Delete", "]", "]");
        assertFalse(was.same(3, is, 3, true));
        assertTrue(was.same(3, is, 3, false));
    }

    private static ScreenPage.Element at(String words, boolean presses, int window, int left, int top, int right, int bottom) {
        return new ScreenPage.Element(words, false, false, presses, window, left, top, right, bottom);
    }

    @Test
    public void whatAPressAtAPointIsForIsTheButtonAroundIt() {
        ScreenPage page = new ScreenPage();
        int all = page.add(at("", false, 0, 0, 0, 100, 100)), button = page.add(at("", true, 0, 0, 0, 100, 50)), text = page.add(at("Pay", false, 0, 10, 10, 40, 40));
        page.ended(text);
        page.ended(button);
        int other = page.add(at("Total", false, 0, 0, 60, 100, 90));
        page.ended(other);
        page.ended(all);
        assertEquals(button, page.at(20, 20));
        assertEquals(button, page.at(90, 45));
        assertEquals(other, page.at(5, 70));
        assertEquals(all, page.at(5, 95));
        assertEquals(-1, page.at(200, 5));
    }

    /** The small thing under a menu is not what is pressed. */
    @Test
    public void whatLiesUnderAnotherWindowIsNotAtThatPoint() {
        ScreenPage page = new ScreenPage();
        int menu = page.add(at("Delete", true, 0, 0, 0, 100, 50));
        page.ended(menu);
        int below = page.add(at("Hi", true, 1, 10, 10, 20, 20));
        page.ended(below);
        assertEquals(menu, page.at(15, 15));
    }

    /** What is written is what a press on Send sends. */
    @Test
    public void aDraftThatChangedIsNotWhatTheUserSaidYesTo() {
        ScreenPage was = page("Anna", "[~messages", "Hello", "]", "#Meet at 5", "Send");
        assertTrue("a new message changes nothing of it", was.same(4, page("Anna", "[~messages", "Hello", "Hi", "]", "#Meet at 5", "Send"), 5, true));
        assertFalse(was.same(4, page("Anna", "[~messages", "Hello", "]", "#Meet at 6", "Send"), 4, true));
        assertFalse(was.same(page("Anna", "[~messages", "Hello", "]", "#Meet at 6", "Send")));
    }

    @Test
    public void theWholeScreenIsTheSameButForItsFigures() {
        ScreenPage was = page("Anna", "Seen 12:01", "Call");
        assertTrue(was.same(page("Anna", "Seen 12:02", "Call")));
        assertFalse(was.same(page("Ben", "Seen 12:01", "Call")));
        assertFalse(was.same(page("Anna", "Seen 12:01", "Call", "Block")));
    }

    /** Two pictures are of one screen when they come out the same size: most screens do not divide evenly. */
    @Test
    public void aSmallPictureHasOneSizeForOneScreen() {
        assertArrayEquals(new int[] {573, 1280}, ScreenPage.small(1080, 2412, 1280));
        assertArrayEquals(new int[] {1280, 573}, ScreenPage.small(2412, 1080, 1280));
        assertArrayEquals(new int[] {720, 1280}, ScreenPage.small(720, 1280, 1280));
    }
}
