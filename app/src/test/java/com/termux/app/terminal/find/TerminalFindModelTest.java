package com.termux.app.terminal.find;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.function.Supplier;
import java.util.stream.Collectors;

public class TerminalFindModelTest {

    @Test public void typingSearchesLiveAndCountsEveryHit() {
        TerminalFindModel model = model("alpha beta", "beta gamma", "nothing here");
        model.typeText("b");
        model.typeText("e");
        model.typeText("t");
        model.typeText("a");

        assertEquals(2, model.matches().size());
        assertEquals("2/2", model.counter());
        // Newest first: the session opens on the last hit, which is where the eye already is.
        assertEquals(1, model.matches().get(model.currentIndex()).row);
    }

    @Test public void matchesCarryTheirExactColumnsSoTheOverlayCanLightThem() {
        TerminalFindModel model = model("xx needle xx");
        model.typeText("needle");

        TerminalFindModel.Match match = model.matches().get(0);
        assertEquals(3, match.startColumn);
        assertEquals(8, match.endColumn);
    }

    @Test public void searchIsCaseInsensitiveAndFindsRepeatsOnOneRow() {
        TerminalFindModel model = model("Log log LOG");
        model.typeText("log");

        assertEquals(3, model.matches().size());
        assertEquals("3/3", model.counter());
    }

    @Test public void aQueryThatMatchesEverywhereKeepsTheMatchesNearestTheScreen() {
        String[] rows = new String[900];
        Arrays.fill(rows, "line");
        TerminalFindModel model = model(rows);
        model.typeText("e");

        assertEquals(TerminalFindModel.MAX_MATCHES, model.matches().size());
        assertEquals("the newest row", 899, model.matches().get(model.currentIndex()).row);
        assertEquals(400, model.matches().get(0).row);
    }

    /** Typed a letter at a time, deleted from or replaced, a query finds what it finds typed whole. */
    @Test public void howAQueryWasTypedDoesNotChangeWhatItFinds() {
        Random random = new Random(5);
        String[] rows = new String[700];
        for (int i = 0; i < rows.length; i++) {
            StringBuilder row = new StringBuilder();
            for (int c = random.nextInt(12); c > 0; c--) row.append("abAB ".charAt(random.nextInt(5)));
            rows[i] = row.toString();
        }
        TerminalFindModel typed = model(rows);
        for (int step = 0; step < 400; step++) {
            if (typed.query().length() > 4) typed.replaceQuery("b".repeat(random.nextInt(2)));
            else if (!typed.query().isEmpty() && random.nextInt(4) == 0) typed.backspace();
            else typed.typeText("abAB".charAt(random.nextInt(4)) + "");
            TerminalFindModel whole = model(rows);
            whole.replaceQuery(typed.query());
            assertEquals("\"" + typed.query() + "\"", places(whole), places(typed));
            assertEquals(whole.counter(), typed.counter());
        }
    }

    private static List<String> places(TerminalFindModel model) {
        return model.matches().stream().map(m -> m.row + ":" + m.startColumn + "-" + m.endColumn)
            .collect(Collectors.toList());
    }

    @Test public void stepWrapsBothWaysLikeVimsNAndShiftN() {
        TerminalFindModel model = model("hit", "hit", "hit");
        model.typeText("hit");
        model.commitQuery();
        assertEquals(2, model.currentIndex());

        model.command('n', false);
        assertEquals(0, model.currentIndex());
        model.command('N', false);
        assertEquals(2, model.currentIndex());
        model.command('N', false);
        assertEquals(1, model.currentIndex());
    }

    @Test public void arrowsWalkMatchesWhileTypingAndTheCursorAfterwards() {
        TerminalFindModel model = model("hit one", "hit two");
        model.typeText("hit");
        // While typing, n and N are still characters; stepping is what the arrows are for.
        assertEquals(TerminalFindModel.Result.IGNORED, model.command('n', false));
        model.step(-1);
        assertEquals(0, model.currentIndex());

        model.commitQuery();
        assertEquals(TerminalFindModel.Mode.NAVIGATE, model.mode());
        assertEquals(0, model.cursorRow());
        assertEquals(0, model.cursorColumn());
    }

    @Test public void motionsMoveTheCopyCursorAndStayInsideTheTranscript() {
        TerminalFindModel model = model("alpha beta", "second row");
        model.typeText("alpha");
        model.commitQuery();

        model.command('l', false);
        assertEquals(1, model.cursorColumn());
        model.command('w', false);
        assertEquals(6, model.cursorColumn());
        model.command('b', false);
        assertEquals(0, model.cursorColumn());
        model.command('$', false);
        assertEquals(9, model.cursorColumn());
        model.command('0', false);
        assertEquals(0, model.cursorColumn());

        model.command('k', false);
        assertEquals(0, model.cursorRow());
        model.command('G', false);
        assertEquals(1, model.cursorRow());
        model.command('g', false);
        model.command('g', false);
        assertEquals(0, model.cursorRow());
    }

    @Test public void charwiseSelectionYanksFromAnchorToCursorAcrossRows() {
        TerminalFindModel model = model("abcdef", "ghijkl");
        model.typeText("abc");
        model.commitQuery();
        model.command('v', false);
        model.command('j', false);
        model.command('l', false);
        model.command('l', false);

        assertEquals(TerminalFindModel.Selection.CHAR, model.selection());
        assertEquals("abcdef\nghi", model.selectedText());
    }

    @Test public void blockSelectionYanksTheSquareAndNothingBesideIt() {
        TerminalFindModel model = model("abcdef", "ghijkl", "mnopqr");
        model.typeText("abc");
        model.commitQuery();
        model.command('l', false);           // cursor at column 1
        model.command('v', true);            // Ctrl-V: block
        model.command('j', false);
        model.command('j', false);
        model.command('l', false);
        model.command('l', false);           // to column 3

        assertEquals(TerminalFindModel.Selection.BLOCK, model.selection());
        assertEquals("bcd\nhij\nnop", model.selectedText());
    }

    @Test public void linewiseSelectionTakesWholeRows() {
        TerminalFindModel model = model("first row", "second row");
        model.typeText("first");
        model.commitQuery();
        model.command('l', false);
        model.command('V', false);
        model.command('j', false);

        assertEquals("first row\nsecond row", model.selectedText());
    }

    @Test public void theSameSelectionKeyTwiceDropsTheSelection() {
        TerminalFindModel model = model("abcdef");
        model.typeText("abc");
        model.commitQuery();
        model.command('v', false);
        assertEquals(TerminalFindModel.Mode.SELECT, model.mode());
        model.command('v', false);
        assertEquals(TerminalFindModel.Selection.NONE, model.selection());
        assertEquals(TerminalFindModel.Mode.NAVIGATE, model.mode());
    }

    @Test public void yankEndsTheSessionAndCarriesTheText() {
        TerminalFindModel model = model("copy me   ", "other");
        model.typeText("copy");
        model.commitQuery();
        model.command('V', false);

        assertEquals(TerminalFindModel.Result.YANKED, model.command('y', false));
        // Trailing cell padding is not part of what the user pointed at.
        assertEquals("copy me", model.yankedText());
    }

    @Test public void backspacingPastAnEmptyQueryClosesTheSession() {
        TerminalFindModel model = model("abc");
        model.typeText("a");
        assertEquals(TerminalFindModel.Result.HANDLED, model.backspace());
        assertEquals("", model.query());
        assertEquals(TerminalFindModel.Result.CLOSED, model.backspace());
    }

    @Test public void slashReturnsToEditingTheQueryWithItIntact() {
        TerminalFindModel model = model("abc");
        model.typeText("ab");
        model.commitQuery();
        model.command('/', false);

        assertEquals(TerminalFindModel.Mode.TYPING, model.mode());
        assertEquals("ab", model.query());
    }

    @Test public void aQueryWithNoHitsCountsZeroAndFocusesNothing() {
        TerminalFindModel model = model("alpha");
        model.typeText("zzz");

        assertEquals("0/0", model.counter());
        assertTrue(model.matches().isEmpty());
        assertNull(model.focusRow());
        // Stepping an empty result set must not throw or move anything.
        assertEquals(TerminalFindModel.Result.HANDLED, model.step(1));
    }

    @Test public void rowsKeepTheirTranscriptCoordinatesIncludingNegativeOnes() {
        List<TerminalFindModel.Line> lines = new ArrayList<>();
        lines.add(new TerminalFindModel.Line(-2, "old hit"));
        lines.add(new TerminalFindModel.Line(-1, "quiet"));
        lines.add(new TerminalFindModel.Line(0, "new hit"));
        TerminalFindModel model = new TerminalFindModel(read(lines));
        model.typeText("hit");

        assertEquals(-2, model.matches().get(0).row);
        assertEquals(0, model.matches().get(1).row);
        assertEquals(Integer.valueOf(0), model.focusRow());
        model.commitQuery();
        model.command('n', false);
        assertEquals(-2, model.cursorRow());
    }

    /**
     * Reading a long history takes long, and the keyboard is still sliding up when a search opens:
     * its rows are read once, by the first letter, as they lie then.
     */
    @Test public void openingASearchAndMakingRoomForItsKeyboardReadNoRows() {
        List<String> reads = new ArrayList<>();
        TerminalFindModel model = new TerminalFindModel(() -> {
            reads.add("before the keyboard");
            return rowsFrom(0, "hit a", "x", "hit b");
        });
        model.rowsMoved(() -> {
            reads.add("beside the keyboard");
            return rowsFrom(-1, "hit a", "x", "hit b");
        });
        model.replaceQuery("");
        assertEquals("", model.counter());
        assertEquals(Collections.emptyList(), reads);

        model.typeText("h");
        model.typeText("i");
        assertEquals(Collections.singletonList("beside the keyboard"), reads);
        assertEquals("2/2", model.counter());
        assertEquals(-1, model.matches().get(0).row);
    }

    @Test public void theCopyModeOfASearchWithNothingTypedStartsOnTheNewestRow() {
        TerminalFindModel model = model("old", "older", "newest");
        model.commitQuery();
        assertEquals(2, model.cursorRow());
        assertEquals(TerminalFindModel.Result.YANKED, model.yank());
        assertEquals("newest", model.yankedText());
    }

    /** The keyboard comes up under a search, or the phone is turned: three rows fewer on screen. */
    @Test public void aTerminalThatChangesSizeKeepsTheSearchOnTheSameText() {
        String[] text = {"hit a", "x", "hit b", "word c", "hit d", "", ""};
        TerminalFindModel model = new TerminalFindModel(read(rowsFrom(0, text)));
        model.typeText("hit");
        model.step(-1);
        assertEquals(2, model.matches().get(model.currentIndex()).row);

        // Two of the three were the blank rows under the text.
        model.rowsMoved(read(rowsFrom(-1, "hit a", "x", "hit b", "word c", "hit d")));
        assertEquals("2/3", model.counter());
        assertEquals(1, model.matches().get(model.currentIndex()).row);

        model.commitQuery();
        model.command('v', false);
        model.command('j', false);
        // The oldest row fell off the top of a full history, and the last line wraps now.
        model.rowsMoved(read(rowsFrom(-3, "x", "hit b", "word c", "hit", " d", "")));
        assertEquals("1/2", model.counter());
        assertEquals("hit b\nw", model.selectedText());
    }

    /** Whatever the width, the cursor and the selection's other end stay on the characters they were on. */
    @Test public void aTerminalThatWrapsElsewhereKeepsTheCursorAndTheSelectionOnTheirText() {
        Random random = new Random(11);
        for (int round = 0; round < 300; round++) {
            List<String> text = new ArrayList<>();
            for (int i = 0; i < 12; i++) {
                StringBuilder line = new StringBuilder();
                for (int c = random.nextInt(4) == 0 ? 0 : 1 + random.nextInt(40); c > 0; c--) line.append((char) ('a' + random.nextInt(26)));
                text.add(line.toString());
            }
            // Half of them end in a prompt with a right side, which the first change of width drops.
            boolean prompt = random.nextBoolean();
            text.add(prompt ? "#" + " ".repeat(random.nextInt(60)) + "#" : "#");
            TerminalFindModel model = new TerminalFindModel(read(wrapped(text, 5 + random.nextInt(30), random.nextInt(3))));
            text.set(12, "#");
            model.typeText("" + (char) ('a' + random.nextInt(26)));
            for (int i = random.nextInt(4); i > 0; i--) model.step(-1);
            model.commitQuery();
            move(model, random);
            model.command('v', false);
            move(model, random);
            for (int turn = 0; turn < 3; turn++) {
                String selected = model.selectedText().replace("\n", "");
                // Blank rows or the prompt, which may be gone: there is no text to stay on.
                if (selected.isEmpty() || prompt && turn == 0 && selected.contains("#")) break;
                String counter = model.counter();
                model.rowsMoved(read(wrapped(text, 5 + random.nextInt(30), random.nextInt(3))));
                assertEquals("round " + round, selected, model.selectedText().replace("\n", ""));
                assertEquals("round " + round, counter, model.counter());
            }
        }
    }

    /** A prompt's right side goes when the width changes, so there is less text below everything. */
    @Test public void aTerminalThatDropsTheEndOfItsTextKeepsTheSearchWhereItWas() {
        List<String> text = new ArrayList<>(Arrays.asList("a hit here", "a hit here", "a hit there", "$         12:34"));
        TerminalFindModel model = new TerminalFindModel(read(wrapped(text, 40, 2)));
        model.typeText("hit");
        model.commitQuery();
        model.command('v', false);
        for (int i = 0; i < 6; i++) model.command('l', false);
        assertEquals("hit the", model.selectedText());

        text.set(3, "$");
        model.rowsMoved(read(wrapped(text, 7, 1)));
        assertEquals("3/3", model.counter());
        assertEquals("hit the", model.selectedText().replace("\n", ""));
    }

    /** Turned, the first line's match is split between two rows and the last line's is whole again. */
    @Test public void aTerminalThatSplitsOneMatchAndJoinsAnotherKeepsTheSearchWhereItWas() {
        List<String> text = Arrays.asList(".".repeat(96) + "error1", ".".repeat(10) + "error2", ".".repeat(43) + "error3");
        TerminalFindModel model = new TerminalFindModel(read(wrapped(text, 45, 1)));
        model.typeText("error");
        assertEquals("2/2", model.counter());
        model.commitQuery();
        model.command('v', false);
        for (int i = 0; i < 5; i++) model.command('l', false);
        assertEquals("error2", model.selectedText());

        model.rowsMoved(read(wrapped(text, 98, 1)));
        assertEquals("1/2", model.counter());
        assertEquals("error2", model.selectedText());
    }

    /** The current match itself is split, and another is whole again: as many as before, not the same. */
    @Test public void aTerminalThatSplitsTheCurrentMatchKeepsTheSelectionOnIt() {
        List<String> text = Arrays.asList(".".repeat(96) + "error1", ".".repeat(43) + "error3");
        TerminalFindModel model = new TerminalFindModel(read(wrapped(text, 45, 1)));
        model.typeText("error");
        model.commitQuery();
        model.command('v', false);
        for (int i = 0; i < 5; i++) model.command('l', false);
        assertEquals("error1", model.selectedText());

        model.rowsMoved(read(wrapped(text, 98, 1)));
        assertEquals("1/1", model.counter());
        assertEquals("error1", model.selectedText().replace("\n", ""));
    }

    /** The same command run twice, then a prompt whose right side the change of width drops. */
    @Test public void aRepeatedOutputKeepsTheSearchOnTheCopyItWasOn() {
        List<String> run = new ArrayList<>(Arrays.asList("$ run"));
        for (int i = 0; i < 9; i++) run.add(("" + (char) ('a' + i)).repeat(30));
        run.add("a hit at the end of the output");
        List<String> text = new ArrayList<>(run);
        text.addAll(run);
        text.add("$" + " ".repeat(60) + "main");
        assertStaysOnMatch(text, "$", 2, 2);

        List<String> equal = new ArrayList<>(Collections.nCopies(30, "one hit in an equal line."));
        equal.add("$" + " ".repeat(74) + "main");
        assertStaysOnMatch(equal, "$", 20, 30);
    }

    private static void assertStaysOnMatch(List<String> text, String prompt, int match, int of) {
        TerminalFindModel model = new TerminalFindModel(read(wrapped(text, 80, 2)));
        model.typeText("hit");
        model.step(match - of);
        assertEquals(match + "/" + of, model.counter());
        List<String> after = new ArrayList<>(text);
        after.set(after.size() - 1, prompt);
        model.rowsMoved(read(wrapped(after, 45, 1)));
        assertEquals(match + "/" + of, model.counter());
    }

    /** A full history: the narrower terminal has no room for the oldest text the selection began on. */
    @Test public void aSelectionWhoseStartIsGoneBeginsAtTheOldestTextLeft() {
        List<String> text = new ArrayList<>();
        for (int i = 0; i < 60; i++) text.add("  CC  kernel/" + (char) ('a' + i % 26) + i + ".o");
        TerminalFindModel model = new TerminalFindModel(read(wrapped(text, 80, 1)));
        model.typeText("CC");
        model.commitQuery();
        model.command('g', false);
        model.command('g', false);
        model.command('v', false);
        model.command('G', false);

        model.rowsMoved(read(wrapped(text.subList(15, 60), 45, 1)));
        assertEquals("  CC  kernel/p15.o", model.selectedText().split("\n")[0]);
    }

    /** A wide character that does not fit a row's last column leaves it blank, at that width only. */
    @Test public void blanksLeftByWideCharactersDoNotMoveTheSearch() {
        List<String> narrow = new ArrayList<>(Arrays.asList("a hit", "a hit"));
        List<String> wide = new ArrayList<>(narrow);
        for (int i = 0; i < 20; i++) {
            narrow.addAll(Arrays.asList("\u5b57\u5b58 ", "\u5b59\u5b5a"));
            wide.add("\u5b57\u5b58\u5b59\u5b5a");
        }
        for (List<String> rows : Arrays.asList(narrow, wide)) rows.addAll(Arrays.asList("a hit", "a hit"));
        for (int match = 1; match <= 4; match++) {
            TerminalFindModel model = new TerminalFindModel(read(rowsFrom(0, narrow.toArray(new String[0]))));
            model.typeText("hit");
            for (int i = 4; i > match; i--) model.step(-1);
            model.rowsMoved(read(rowsFrom(0, wide.toArray(new String[0]))));
            assertEquals(match + "/4", model.counter());
        }
    }

    private static void move(TerminalFindModel model, Random random) {
        for (int i = random.nextInt(12); i > 0; i--) model.command("hjkl".charAt(random.nextInt(4)), false);
    }

    /** {@code text} as a terminal {@code width} wide shows it, over some blank rows. */
    private static List<TerminalFindModel.Line> wrapped(List<String> text, int width, int blank) {
        List<String> rows = new ArrayList<>();
        for (String line : text) {
            int at = 0;
            do {
                rows.add(line.substring(at, Math.min(line.length(), at + width)));
                at += width;
            } while (at < line.length());
        }
        for (int i = 0; i < blank; i++) rows.add("");
        return rowsFrom(7 - rows.size(), rows.toArray(new String[0]));
    }

    private static Supplier<List<TerminalFindModel.Line>> read(List<TerminalFindModel.Line> rows) {
        return () -> rows;
    }

    private static List<TerminalFindModel.Line> rowsFrom(int first, String... rows) {
        List<TerminalFindModel.Line> lines = new ArrayList<>();
        for (String text : rows) lines.add(new TerminalFindModel.Line(first++, text));
        return lines;
    }

    private static TerminalFindModel model(String... rows) {
        List<TerminalFindModel.Line> lines = new ArrayList<>();
        int row = 0;
        for (String text : Arrays.asList(rows)) lines.add(new TerminalFindModel.Line(row++, text));
        return new TerminalFindModel(read(lines));
    }
}
