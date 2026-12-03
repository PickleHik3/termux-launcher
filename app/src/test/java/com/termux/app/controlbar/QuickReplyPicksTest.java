package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Which notifications the quick reply offers, newest first, one per conversation. */
public class QuickReplyPicksTest {

    private static QuickReplyPicks.Conversation c(String key, String pkg, long time, boolean reply,
                                                  boolean summary, String conversation) {
        return new QuickReplyPicks.Conversation(key, pkg, "Ana", null,
            Arrays.<CharSequence>asList("hi"), time, reply, summary, conversation);
    }

    @Test
    public void keepsOnlyReplyableNonSummariesNewestFirst() {
        List<QuickReplyPicks.Conversation> all = new ArrayList<>();
        all.add(c("a", "wa", 10, true, false, "ana"));
        all.add(c("b", "sig", 30, true, false, "bo"));
        all.add(c("c", "mail", 50, false, false, "news"));
        all.add(c("d", "wa", 40, true, true, "summary"));
        all.add(null);
        List<QuickReplyPicks.Conversation> picks = QuickReplyPicks.order(all);
        assertEquals(Arrays.asList("b", "a"), keys(picks));
    }

    @Test
    public void oneCardPerConversationItsNewest() {
        List<QuickReplyPicks.Conversation> picks = QuickReplyPicks.order(Arrays.asList(
            c("old", "wa", 10, true, false, "ana"),
            c("new", "wa", 20, true, false, "ana"),
            c("other", "sig", 15, true, false, "ana")));
        assertEquals(Arrays.asList("new", "other"), keys(picks));
    }

    @Test
    public void tiesAreStableByKey() {
        List<QuickReplyPicks.Conversation> picks = QuickReplyPicks.order(Arrays.asList(
            c("z", "wa", 10, true, false, "1"), c("a", "wa", 10, true, false, "2")));
        assertEquals(Arrays.asList("a", "z"), keys(picks));
    }

    @Test
    public void nullFieldsAreTolerated() {
        QuickReplyPicks.Conversation bare = new QuickReplyPicks.Conversation(
            "k", null, null, null, null, 0L, true, false, null);
        assertEquals("", bare.packageName);
        assertNull(bare.sender);
        assertTrue(bare.lines.isEmpty());
        assertEquals(1, QuickReplyPicks.order(Arrays.asList(bare)).size());
        // A notification with no key cannot be answered later: left out.
        assertTrue(QuickReplyPicks.order(Arrays.asList(new QuickReplyPicks.Conversation(
            null, "p", null, null, null, 0L, true, false, null))).isEmpty());
        assertTrue(QuickReplyPicks.order(null).isEmpty());
    }

    @Test
    public void keepsTheLastFewLines() {
        QuickReplyPicks.Conversation many = new QuickReplyPicks.Conversation("k", "p", "Ana", null,
            Arrays.<CharSequence>asList("1", "", "2", null, "3", "4", "5"), 0L, true, false, null);
        assertEquals(Arrays.<CharSequence>asList("2", "3", "4", "5"), many.lines);
    }

    @Test
    public void stepsStopAtTheEnds() {
        assertEquals(1, QuickReplyPicks.step(0, 1, 3));
        assertEquals(2, QuickReplyPicks.step(2, 1, 3));
        assertEquals(0, QuickReplyPicks.step(0, -1, 3));
        assertEquals(-1, QuickReplyPicks.step(0, 1, 0));
    }

    @Test
    public void findsACardAgainAfterTheListChanged() {
        List<QuickReplyPicks.Conversation> picks = QuickReplyPicks.order(Arrays.asList(
            c("a", "wa", 10, true, false, "1"), c("b", "wa", 20, true, false, "2")));
        assertEquals(1, QuickReplyPicks.indexOf(picks, "a"));
        assertEquals(0, QuickReplyPicks.indexOf(picks, "gone"));
    }

    private static final List<QuickReplyPicks.Conversation> MIXED = Arrays.asList(
        c("w", "wa", 30, true, false, "1"),
        c("s", "sig", 20, true, false, "2"),
        c("m", "mail", 50, false, false, "3"),
        c("t", "tg", 40, true, false, "4"));

    @Test
    public void dockWithNoDottedIconDoesNotClaim() {
        assertTrue(QuickReplyPicks.forDock(MIXED, Collections.<String>emptySet(), null).isEmpty());
        assertTrue(QuickReplyPicks.forDock(MIXED, null, "wa").isEmpty());
    }

    @Test
    public void dockDottedAppWithoutReplyableDoesNotClaim() {
        assertTrue(QuickReplyPicks.forDock(MIXED, Collections.singleton("mail"), "mail").isEmpty());
        assertTrue(QuickReplyPicks.forDock(MIXED, Collections.singleton("other"), null).isEmpty());
        assertTrue(QuickReplyPicks.forDock(null, Collections.singleton("wa"), null).isEmpty());
    }

    @Test
    public void dockKeepsToDottedAppsNewestFirst() {
        Set<String> dotted = new HashSet<>(Arrays.asList("wa", "sig", "mail"));
        assertEquals(Arrays.asList("w", "s"), keys(QuickReplyPicks.forDock(MIXED, dotted, null)));
    }

    @Test
    public void dockStartAppComesFirst() {
        Set<String> dotted = new HashSet<>(Arrays.asList("wa", "sig"));
        assertEquals(Arrays.asList("s", "w"), keys(QuickReplyPicks.forDock(MIXED, dotted, "sig")));
        // A start that is not dotted changes nothing.
        assertEquals(Arrays.asList("w", "s"), keys(QuickReplyPicks.forDock(MIXED, dotted, "tg")));
    }

    @Test
    public void aCardOpensOnlyWhileTheStartAppStillLeads() {
        Set<String> dotted = new HashSet<>(Arrays.asList("wa", "sig"));
        assertTrue(QuickReplyPicks.leadsWith(QuickReplyPicks.forDock(MIXED, dotted, "sig"), "sig"));
        // The start app's replyable notification went while another app's stays.
        List<QuickReplyPicks.Conversation> gone = QuickReplyPicks.forDock(
            Arrays.asList(MIXED.get(0)), dotted, "sig");
        assertTrue(!gone.isEmpty() && !QuickReplyPicks.leadsWith(gone, "sig"));
        assertTrue(!QuickReplyPicks.leadsWith(Collections.<QuickReplyPicks.Conversation>emptyList(), "sig"));
    }

    private static List<String> keys(List<QuickReplyPicks.Conversation> picks) {
        List<String> out = new ArrayList<>();
        for (QuickReplyPicks.Conversation p : picks) out.add(p.key);
        return out;
    }
}
