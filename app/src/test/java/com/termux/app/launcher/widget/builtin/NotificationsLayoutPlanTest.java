package com.termux.app.launcher.widget.builtin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import androidx.annotation.NonNull;

import com.termux.app.launcher.widget.builtin.NotificationsLayoutPlanner.SwipeAction;
import com.termux.app.launcher.widget.builtin.NotificationsWidgetData.Group;
import com.termux.app.launcher.widget.builtin.WidgetLayoutPlan.Part;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Notifications, design N1 (the icon-led list): at every span, at the design size, the platform's
 * minimum and a 1×1's logical size, at font scales 1.0, 1.3 and 2.0, with a typical list, long
 * words and a notice: no part overlaps another, every part and every row sits inside the card's
 * padding, no text is under 11 sp. At 178×314 dp the card is the header and four whole rows, as
 * the design draws it; the swipe's numbers are the plan's.
 */
public class NotificationsLayoutPlanTest {
    private static final float[] FONT_SCALES = { 1.0f, 1.3f, 2.0f };

    private static final WidgetLayoutPlan.Measure MEASURE = (text, role, numeric, size) -> {
        float em = 0f;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            em += Character.isDigit(c) ? 0.57f : c == ' ' ? 0.28f : 0.55f;
        }
        return em * size;
    };

    private static final NotificationsLayoutPlanner.Words WORDS = new NotificationsLayoutPlanner.Words() {
        @NonNull @Override public String headerMessages() { return "Messages"; }
        @NonNull @Override public String headerNotifications() { return "Notifications"; }
        @NonNull @Override public String clear() { return "Clear"; }
        @NonNull @Override public String count(int count) { return String.valueOf(count); }
        @NonNull @Override public String time(@NonNull NotificationsWidgetData.Item item) { return "2m"; }
    };

    private static NotificationsWidgetData.Item item(String key, String app, String who, String text,
                                                     boolean person) {
        return new NotificationsWidgetData.Item(key, "pkg." + app, app, who, text, 1L, null, 0, person);
    }

    /** The design's list: Ahmed with four unread, an Arabic message, a long mail subject, then more. */
    private static List<Group> design(boolean longWords) {
        String ahmed = longWords ? "Supercalifragilisticexpialidocious_message_without_any_spaces"
            : "Perfect";
        return NotificationsWidgetData.group(Arrays.asList(
            item("1", "WhatsApp", longWords ? "Bartholomew-Maximilian-Fitzgerald" : "Ahmed", ahmed, true),
            item("2", "WhatsApp", "Ahmed", "See you", true),
            item("3", "WhatsApp", "Ahmed", "Call me", true),
            item("4", "WhatsApp", "Ahmed", "Hello", true),
            item("5", "WhatsApp", "Abdulrahman", "بإذن الله · الحين راح نبل", true),
            item("6", "WhatsApp", "Yunus", "Points to discuss with the team before the meeting", true),
            item("7", "Gmail", "Request for Quotations", "Re: E-Resources · [first line of the email]", false),
            item("8", "GitHub", "dependabot", "Bump gradle", false)));
    }

    private static WidgetLayoutPlan plan(BuiltinWidgetSpan span, float w, float h, float scale,
                                         List<Group> groups, NotificationsLayoutPlanner.Notice notice) {
        return NotificationsLayoutPlanner.plan(span, w, h, scale, groups, notice, true, WORDS, MEASURE);
    }

    private static List<float[]> sizes(BuiltinWidgetSpan span) {
        List<float[]> out = new ArrayList<>();
        if (span == BuiltinWidgetSpan.ONE_BY_ONE) {
            out.add(new float[] { 88f, 92f });
            out.add(new float[] { 57f, 57f });
            return out;
        }
        out.add(new float[] { span.widthDp, span.heightDp });
        out.add(new float[] { span.minWidthDp, span.minHeightDp });
        if (span.isTall()) out.add(new float[] { span.widthDp, 314f });
        return out;
    }

    private static int rows(WidgetLayoutPlan p) {
        int n = 0;
        while (p.has("r." + n + ".box")) n++;
        return n;
    }

    private static void check(WidgetLayoutPlan plan, String label) {
        List<Part> drawn = new ArrayList<>();
        for (Part part : plan.parts) {
            if (part.type == WidgetLayoutPlan.Type.TOUCH) {
                if (part.id.startsWith("r.") && part.id.endsWith(".box")) {
                    assertTrue(label + " whole row inside the padding: " + part,
                        plan.inset.contains(part.box));
                }
                continue;
            }
            drawn.add(part);
            assertTrue(label + " inside inset: " + part, plan.inset.contains(part.box));
            if (part.role != null) {
                assertTrue(label + " floor: " + part, part.sizeDp >= WidgetTokens.TEXT_FLOOR_SP);
            }
        }
        for (int i = 0; i < drawn.size(); i++) {
            for (int j = i + 1; j < drawn.size(); j++) {
                if (drawn.get(i).box.overlaps(drawn.get(j).box)) {
                    fail(label + " overlap: " + drawn.get(i) + " " + drawn.get(j));
                }
            }
        }
        // Rows stand apart: whole, in order, none over another.
        for (int n = 1; plan.has("r." + n + ".box"); n++) {
            assertTrue(label + " rows in order", plan.part("r." + n + ".box").box.top
                >= plan.part("r." + (n - 1) + ".box").box.bottom() - 1e-3f);
        }
        Part card = plan.part("touch");
        assertNotNull(card);
        assertTrue(label, card.box.width >= 48f && card.box.height >= 48f);
    }

    @Test public void everySpanFontScaleAndContentKeepsTheRules() {
        NotificationsLayoutPlanner.Notice denied = new NotificationsLayoutPlanner.Notice(
            "Allow notification access", "See your notifications here");
        for (BuiltinWidgetSpan span : BuiltinWidgetSpan.values()) {
            for (float[] size : sizes(span)) {
                for (float scale : FONT_SCALES) {
                    for (int content = 0; content < 4; content++) {
                        List<Group> groups = content == 0 ? design(false) : content == 1
                            ? design(true) : Collections.<Group>emptyList();
                        WidgetLayoutPlan p = plan(span, size[0], size[1], scale, groups,
                            content == 3 ? denied : null);
                        check(p, span + " " + size[0] + "x" + size[1] + " @" + scale + " c" + content);
                        if (content < 2 && span != BuiltinWidgetSpan.ONE_BY_ONE) {
                            assertTrue(p.has("r.0.box"));
                        }
                    }
                }
            }
        }
    }

    // ----- the design's card ------------------------------------------------------------------

    @Test public void theDesignCardIsTheHeaderAndFourWholeRows() {
        WidgetLayoutPlan p = plan(BuiltinWidgetSpan.TWO_BY_TWO, 178f, 314f, 1f, design(false), null);
        assertEquals("Messages", p.part("header.title").text);
        assertEquals(4, rows(p));
        // Padding 10 above, 8 at the sides and below.
        assertEquals(8f, p.inset.left, 1e-3f);
        assertEquals(10f, p.inset.top, 1e-3f);
        assertEquals(314f - 8f, p.inset.bottom(), 1e-3f);
        // The first row's tile: 28 dp, 7 + 2 below the row's top, 6 in from its side.
        Part tile = p.part("r.0.icon");
        assertEquals(28f, tile.box.width, 1e-3f);
        assertEquals(28f, tile.box.height, 1e-3f);
        assertEquals(p.part("r.0.box").box.top + 9f, tile.box.top, 1e-3f);
        assertEquals(8f + 6f, tile.box.left, 1e-3f);
        // The text column starts 9 dp after the tile, and the sizes are the design's.
        assertEquals(tile.box.right() + 9f, p.part("r.0.sender").box.left, 1e-3f);
        assertEquals(12.5f, p.part("r.0.body").sizeDp, 1e-3f);
        assertEquals(14f, p.part("r.0.sender").sizeDp, 1e-3f);
        assertEquals(11f, p.part("r.0.time").sizeDp, 1e-3f);
        // The time ends at the text column's end, 6 dp in from the card's padding.
        assertEquals(p.inset.right() - 6f, p.part("r.0.time").box.right(), 1e-3f);
    }

    @Test public void theHeaderCountIsTheSumOfEveryGroupsUnread() {
        List<Group> groups = design(false);
        int sum = 0;
        for (Group g : groups) sum += g.count;
        assertTrue(sum > groups.size());
        WidgetLayoutPlan p = plan(BuiltinWidgetSpan.TWO_BY_TWO, 178f, 314f, 1f, groups, null);
        assertEquals(String.valueOf(sum), p.part("header.count").text);
        assertTrue(p.has("header.pill"));
        assertTrue(p.part("header.pill").box.height >= 18f);
    }

    @Test public void theCountHidesAtZero() {
        List<Group> none = Collections.singletonList(
            new Group(item("1", "Chat", "Mum", "Hello", true), 0));
        WidgetLayoutPlan p = plan(BuiltinWidgetSpan.TWO_BY_TWO, 178f, 314f, 1f, none, null);
        assertTrue(p.has("header.title"));
        assertFalse(p.has("header.pill"));
        assertFalse(p.has("header.count"));
    }

    @Test public void clearIsSmallInTheAccentAndTouchesFortyEightDpTall() {
        WidgetLayoutPlan p = plan(BuiltinWidgetSpan.TWO_BY_TWO, 178f, 314f, 1f, design(false), null);
        Part clear = p.part("clear");
        assertEquals("Clear", clear.text);
        assertEquals(WidgetLayoutPlan.Ink.MOON, clear.ink);
        assertEquals(12f, clear.sizeDp, 1e-3f);
        assertTrue(p.part("clear.touch").box.height >= 48f);
        assertTrue(p.part("clear.touch").box.width >= 48f);
        WidgetLayoutPlan none = NotificationsLayoutPlanner.plan(BuiltinWidgetSpan.TWO_BY_TWO, 178f,
            314f, 1f, design(false), null, false, WORDS, MEASURE);
        assertFalse(none.has("clear"));
        assertFalse(none.has("clear.touch"));
    }

    @Test public void aBadgeIsOnlyWhereAConversationHasMoreThanOneUnread() {
        WidgetLayoutPlan p = plan(BuiltinWidgetSpan.TWO_BY_TWO, 178f, 314f, 1f, design(false), null);
        assertEquals("4", p.part("r.0.count").text);
        Part badge = p.part("r.0.badge");
        Part tile = p.part("r.0.icon");
        assertTrue(badge.box.width >= 17f && badge.box.height >= 17f);
        assertEquals("sits past the tile's end", tile.box.right() + 7f, badge.box.right(), 1e-3f);
        assertEquals("and above its top", tile.box.top - 6f, badge.box.top, 1e-3f);
        assertTrue("overlapping its corner", badge.box.overlaps(tile.box));
        assertFalse("a single message has none", p.has("r.1.badge"));
        assertFalse(p.has("r.1.count"));
    }

    @Test public void aRowTakesTwoLinesOfTextAtMost() {
        WidgetLayoutPlan p = plan(BuiltinWidgetSpan.TWO_BY_TWO, 178f, 314f, 1f, design(false), null);
        assertEquals("two lines of 16 dp", 32f, p.part("r.2.body").box.height, 1e-3f);
        assertEquals("one line of 16 dp", 16f, p.part("r.0.body").box.height, 1e-3f);
    }

    @Test public void aLongSenderKeepsTheTimeAndIsCutBeforeIt() {
        WidgetLayoutPlan p = plan(BuiltinWidgetSpan.TWO_BY_TWO, 178f, 314f, 1f, design(true), null);
        Part sender = p.part("r.0.sender");
        Part time = p.part("r.0.time");
        assertTrue(sender.box.right() + 6f <= time.box.left + 1e-3f);
        assertTrue(time.box.width > 0f);
    }

    @Test public void aTallerCardListsMoreWholeRowsAndALargerFontFewer() {
        int tall = rows(plan(BuiltinWidgetSpan.TWO_BY_TWO, 178f, 314f, 1f, design(false), null));
        int taller = rows(plan(BuiltinWidgetSpan.TWO_BY_TWO, 178f, 420f, 1f, design(false), null));
        int large = rows(plan(BuiltinWidgetSpan.TWO_BY_TWO, 178f, 314f, 1.3f, design(false), null));
        assertTrue(taller > tall);
        assertTrue("fewer rows at 1.3, none cut", large < tall && large >= 1);
        WidgetLayoutPlan p = plan(BuiltinWidgetSpan.TWO_BY_TWO, 178f, 314f, 1.3f, design(false), null);
        for (int n = 0; n < large; n++) {
            assertTrue(p.inset.contains(p.part("r." + n + ".box").box));
        }
        // The text's line grows with the scale, so a row grows by whole lines.
        assertEquals(16f * 1.3f, p.part("r.0.body").box.height, 1e-3f);
    }

    @Test public void twoByTwoDrawsTheHeaderAndAsManyRowsAsFit() {
        WidgetLayoutPlan p = plan(BuiltinWidgetSpan.TWO_BY_TWO, 184f, 192f, 1f, design(false), null);
        assertTrue(p.has("header.title"));
        assertEquals(2, rows(p));
    }

    @Test public void fourByTwoIsTheSameRowWider() {
        WidgetLayoutPlan p = plan(BuiltinWidgetSpan.FOUR_BY_TWO, 376f, 192f, 1f, design(false), null);
        assertTrue(p.has("header.title"));
        assertTrue(p.has("clear"));
        assertEquals(p.inset.width, p.part("r.0.box").box.width, 1e-3f);
        assertEquals(14f, p.part("r.0.sender").sizeDp, 1e-3f);
    }

    @Test public void oneRowSpansDrawOneRowAndNoHeader() {
        for (BuiltinWidgetSpan span : new BuiltinWidgetSpan[] {
                BuiltinWidgetSpan.TWO_BY_ONE, BuiltinWidgetSpan.FOUR_BY_ONE }) {
            WidgetLayoutPlan p = plan(span, span.widthDp, span.heightDp, 1f, design(false), null);
            assertFalse(span + " header", p.has("header.title"));
            assertFalse(span + " clear", p.has("clear"));
            assertEquals(span.toString(), 1, rows(p));
        }
    }

    @Test public void aShortOneRowCardCutsTheSecondLineBeforeTheSender() {
        WidgetLayoutPlan p = plan(BuiltinWidgetSpan.TWO_BY_ONE, 184f, 76f, 1.3f, design(false), null);
        check(p, "short");
        Part body = p.part("r.0.body");
        if (body != null) assertEquals(1, Math.round(body.box.height / (16f * 1.3f)));
    }

    @Test public void aNarrowCardDropsTheTileAndKeepsTheText() {
        WidgetLayoutPlan p = plan(BuiltinWidgetSpan.TWO_BY_ONE, 109f, 92f, 1f, design(false), null);
        assertFalse(p.has("r.0.icon"));
        assertFalse(p.has("r.0.badge"));
        assertTrue(p.has("r.0.sender"));
    }

    @Test public void oneByOneIsABellWithTheCountAndTheTopSendersName() {
        WidgetLayoutPlan p = plan(BuiltinWidgetSpan.ONE_BY_ONE, 88f, 92f, 1f, design(false), null);
        assertTrue(p.has("glyph"));
        assertEquals("Ahmed", p.part("title.0").text);
        assertFalse(p.has("r.0.box"));
    }

    @Test public void noGroupsDrawsTheNoticeNotRows() {
        WidgetLayoutPlan p = plan(BuiltinWidgetSpan.TWO_BY_TWO, 184f, 192f, 1f,
            Collections.<Group>emptyList(), new NotificationsLayoutPlanner.Notice("All clear", ""));
        assertTrue(p.has("glyph"));
        assertEquals("All clear", p.part("message.0").text);
        assertFalse(p.has("r.0.box"));
    }

    @Test public void everyPartOfARowCarriesTheRowPrefixSoTheRowDrawsThem() {
        // The plan view skips "r." parts and the row view draws them, so the sender, time, text
        // and count move together when swiped; nothing else uses the prefix.
        WidgetLayoutPlan p = plan(BuiltinWidgetSpan.TWO_BY_TWO, 178f, 314f, 1f, design(false), null);
        for (Part part : p.parts) {
            assertEquals(part.id, part.id.startsWith(NotificationsLayoutPlanner.ROW),
                part.id.matches("r\\.\\d+\\..*"));
        }
    }

    @Test public void theSwipesMarksSitAtTheRowsEndsInsideIt() {
        WidgetLayoutPlan p = plan(BuiltinWidgetSpan.TWO_BY_TWO, 178f, 314f, 1f, design(false), null);
        Part row = p.part("r.0.box");
        Part reply = p.part("r.0.reply");
        Part dismiss = p.part("r.0.dismiss");
        assertEquals(18f, reply.box.width, 1e-3f);
        assertEquals(16f, row.box.right() - reply.box.right(), 1e-3f);
        assertEquals(16f, dismiss.box.left - row.box.left, 1e-3f);
        assertEquals(row.box.centerY(), reply.box.centerY(), 1e-3f);
        assertTrue(row.box.contains(reply.box) && row.box.contains(dismiss.box));
    }

    @Test public void aRowIsAsTallAsItsTextNeedsWithTheTileAsItsFloor() {
        WidgetLayoutPlan p = plan(BuiltinWidgetSpan.TWO_BY_TWO, 178f, 314f, 1f, design(false), null);
        float oneLine = p.part("r.0.box").box.height;
        float twoLines = p.part("r.2.box").box.height;
        assertEquals(2f * 7f + 16.8f + 16f, oneLine, 1e-3f);
        assertEquals(oneLine + 16f, twoLines, 1e-3f);
        // No blank band: the next row starts a row gap after this one ends.
        assertEquals(p.part("r.0.box").box.bottom() + 2f, p.part("r.1.box").box.top, 1e-3f);
        // A message with no text is as tall as the tile asks.
        List<Group> bare = Collections.singletonList(new Group(item("1", "Chat", "Mum", "", true), 1));
        WidgetLayoutPlan b = plan(BuiltinWidgetSpan.TWO_BY_TWO, 178f, 314f, 1f, bare, null);
        assertEquals(2f * 7f + 30f, b.part("r.0.box").box.height, 1e-3f);
    }

    @Test public void shortMessagesLetMoreRowsIn() {
        List<NotificationsWidgetData.Item> shortOnes = new ArrayList<>();
        List<NotificationsWidgetData.Item> longOnes = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            shortOnes.add(item("s" + i, "App" + i, "Who" + i, "Hi", true));
            longOnes.add(item("l" + i, "App" + i, "Who" + i,
                "A message long enough to need two lines in this narrow card", true));
        }
        int few = rows(plan(BuiltinWidgetSpan.TWO_BY_TWO, 178f, 314f, 1f,
            NotificationsWidgetData.group(longOnes), null));
        int many = rows(plan(BuiltinWidgetSpan.TWO_BY_TWO, 178f, 314f, 1f,
            NotificationsWidgetData.group(shortOnes), null));
        assertTrue(many > few);
    }

    @Test public void maxRowsCoversWhatTheCardCanShow() {
        List<NotificationsWidgetData.Item> items = new ArrayList<>();
        for (int i = 0; i < 30; i++) items.add(item("k" + i, "App" + i, "Who" + i, "", true));
        List<Group> many = NotificationsWidgetData.group(items);
        for (float h = 100f; h <= 700f; h += 7f) {
            int most = NotificationsLayoutPlanner.maxRows(h);
            for (float scale : FONT_SCALES) {
                assertTrue("h=" + h, rows(plan(BuiltinWidgetSpan.TWO_BY_TWO, 178f, h, scale,
                    many, null)) <= most);
            }
        }
    }

    @Test public void theInkOnAnAccentReadsOnLightAndDarkAccents() {
        int lavender = 0xFFD0BCFF, deep = 0xFF4F378B, white = 0xFFFFFFFF, black = 0xFF000000;
        // White does not read on the pale accent: the ink goes dark.
        int onLight = NotificationsLayoutPlanner.inkOn(lavender, white);
        assertTrue(NotificationsLayoutPlanner.contrast(onLight, lavender) >= 4.5);
        assertTrue(NotificationsLayoutPlanner.contrast(white, onLight) > 4.5);
        // A dark accent gets a light ink even when the scheme offers a dark one.
        int onDark = NotificationsLayoutPlanner.inkOn(deep, black);
        assertTrue(NotificationsLayoutPlanner.contrast(onDark, deep) >= 4.5);
        assertTrue(NotificationsLayoutPlanner.contrast(onDark, white) < 2.0);
        // The scheme's own on-colour is kept where it already reads.
        assertEquals(0xFF381E72, NotificationsLayoutPlanner.inkOn(lavender, 0xFF381E72));
    }

    // ----- the swipe --------------------------------------------------------------------------

    @Test public void aRowFollowsTheFingerToTheArmThenGivesWay() {
        float arm = NotificationsLayoutPlanner.SWIPE_ARM_DP;
        assertEquals(0f, NotificationsLayoutPlanner.swipeTravel(0f, true), 0f);
        assertEquals(20f, NotificationsLayoutPlanner.swipeTravel(20f, true), 1e-4f);
        assertEquals(arm, NotificationsLayoutPlanner.swipeTravel(arm, true), 1e-4f);
        float past = NotificationsLayoutPlanner.swipeTravel(arm + 40f, true);
        assertTrue(past > arm && past < arm + 40f);
        assertEquals(NotificationsLayoutPlanner.SWIPE_MAX_DP,
            NotificationsLayoutPlanner.swipeTravel(1000f, true), 1e-4f);
        assertEquals("toward the start it is signed", -20f,
            NotificationsLayoutPlanner.swipeTravel(-20f, true), 1e-4f);
        float last = 0f;
        for (float d = 0f; d <= 300f; d += 1f) {
            float t = NotificationsLayoutPlanner.swipeTravel(d, true);
            assertTrue("monotonic at " + d, t >= last);
            last = t;
        }
    }

    @Test public void aRowThatTakesNoReplyOnlyGivesALittleToTheEnd() {
        assertEquals(NotificationsLayoutPlanner.SWIPE_GIVE_DP,
            NotificationsLayoutPlanner.swipeTravel(1000f, false), 1e-4f);
        assertTrue(NotificationsLayoutPlanner.swipeTravel(20f, false) < 12f);
        assertEquals("toward the start it dismisses as before",
            -NotificationsLayoutPlanner.SWIPE_ARM_DP,
            NotificationsLayoutPlanner.swipeTravel(-NotificationsLayoutPlanner.SWIPE_ARM_DP, false),
            1e-4f);
    }

    @Test public void letGoPastTheArmRepliesOrDismissesAndOtherwiseSpringsBack() {
        float arm = NotificationsLayoutPlanner.SWIPE_ARM_DP;
        assertEquals(SwipeAction.NONE, NotificationsLayoutPlanner.swipeRelease(arm - 1f, true));
        assertEquals(SwipeAction.REPLY, NotificationsLayoutPlanner.swipeRelease(arm, true));
        assertEquals(SwipeAction.NONE, NotificationsLayoutPlanner.swipeRelease(arm + 80f, false));
        assertEquals(SwipeAction.DISMISS, NotificationsLayoutPlanner.swipeRelease(-arm, false));
        assertEquals(SwipeAction.DISMISS, NotificationsLayoutPlanner.swipeRelease(-arm - 30f, true));
        assertEquals(SwipeAction.NONE, NotificationsLayoutPlanner.swipeRelease(-arm + 1f, true));
        assertEquals(SwipeAction.NONE, NotificationsLayoutPlanner.swipeRelease(0f, true));
    }

    @Test public void theArmIsTheDistanceTheDesignDrawsARowSlid() {
        assertEquals(50f, NotificationsLayoutPlanner.SWIPE_ARM_DP, 0f);
        assertTrue(NotificationsLayoutPlanner.SWIPE_MAX_DP > NotificationsLayoutPlanner.SWIPE_ARM_DP);
        assertEquals(14f, NotificationsLayoutPlanner.SWIPE_RADIUS_DP, 0f);
    }
}
