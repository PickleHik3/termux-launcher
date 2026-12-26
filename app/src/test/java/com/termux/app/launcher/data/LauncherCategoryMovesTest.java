package com.termux.app.launcher.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.launcher.data.LauncherCategoryMoves.Move;
import com.termux.app.launcher.drawer.AppDrawerCategoryList;
import com.termux.app.launcher.data.LauncherCategoryMoves.Reason;
import com.termux.app.launcher.data.LauncherCategoryMoves.Review;

import org.junit.Test;

import java.io.StringReader;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class LauncherCategoryMovesTest {

    private static final AppDrawerCategoryList LIST = AppDrawerCategoryList.defaults()
        .withCategory("Audio", null, null).list.renamed("information_reading", "Kuwait services");

    private static Map<String, String> map(String... pairs) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) map.put(pairs[i], pairs[i + 1]);
        return map;
    }

    @Test public void onlyAnswersThatChangeAnUnplacedAppBecomeMoves() {
        Map<String, String> now = map("com.fiio.control", "entertainment", "com.whatsapp", "social",
            "com.ibasso.volume", "utilities");
        Map<String, String> answers = map("com.fiio.control", "audio", "com.whatsapp", "social",
            "com.ibasso.volume", "audio");
        Map<String, String> labels = map("com.fiio.control", "FiiO Control", "com.ibasso.volume", "iBasso");

        List<Move> moves = LauncherCategoryMoves.plan(now, answers, labels,
            Collections.singleton("com.ibasso.volume"), LIST, map());

        assertEquals(Collections.singletonList(
            new Move("com.fiio.control", "FiiO Control", "entertainment", "audio")), moves);
    }

    @Test public void anAcceptedMoveLeavesItsOldSectionAndJoinsItsNewOne() throws Exception {
        LauncherCategoryFile file = LauncherCategoryFile.parse(new StringReader(
            "[entertainment]\ncom.fiio.control\ncom.stremio.one\n[utilities]\ncom.ibasso.volume\n"));

        LinkedHashMap<String, List<String>> sections = LauncherCategoryMoves.applied(file, Arrays.asList(
            new Move("com.fiio.control", "FiiO", "entertainment", "audio"),
            new Move("com.ibasso.volume", "iBasso", "utilities", "audio")));

        assertEquals(Collections.singletonList("com.stremio.one"), sections.get("entertainment"));
        assertNull(sections.get("utilities"));
        assertEquals(Arrays.asList("com.fiio.control", "com.ibasso.volume"), sections.get("audio"));
    }

    @Test public void aStoredReviewReadsBackTheSame() {
        Review review = new Review(Reason.FILL, "audio", Arrays.asList(
            new Move("com.fiio.control", "FiiO Control", "entertainment", "audio"),
            new Move("com.example.dialer", "Phone", "social", "productivity", true)));

        Review read = LauncherCategoryMoves.decode(LauncherCategoryMoves.encode(review));

        assertEquals(Reason.FILL, read.reason);
        assertEquals("audio", read.categorySlug);
        assertEquals(review.moves, read.moves);
        assertNull(LauncherCategoryMoves.decode("{not json"));
    }

    @Test public void anAnswerOfOtherIsNoMove() {
        assertTrue(LauncherCategoryMoves.plan(map("com.example.tool", "utilities"),
            map("com.example.tool", "other"), map(), Collections.emptySet(), LIST, map()).isEmpty());
    }

    /** The rules know the categories the app ships, and nothing of one the person made or renamed. */
    @Test public void anAnswerAgainstWhatTheRulesAreSureOfIsDoubtful() {
        Map<String, String> now = map("dialer", "social", "fiio", "utilities", "gmail", "utilities", "zain", "productivity",
            "maps", "travel");
        Map<String, String> answers = map("dialer", "productivity", "fiio", "audio", "gmail", "productivity", "zain", "utilities",
            "maps", "information_reading");
        Map<String, String> sure = map("dialer", "social", "fiio", "utilities", "gmail", "productivity",
            "maps", "travel");

        assertEquals(Arrays.asList(
            new Move("dialer", "dialer", "social", "productivity", true),
            new Move("fiio", "fiio", "utilities", "audio"),
            new Move("gmail", "gmail", "utilities", "productivity"),
            new Move("maps", "maps", "travel", "information_reading"),
            new Move("zain", "zain", "productivity", "utilities")),
            LauncherCategoryMoves.plan(now, answers, map(), Collections.emptySet(), LIST, sure));
    }
}
