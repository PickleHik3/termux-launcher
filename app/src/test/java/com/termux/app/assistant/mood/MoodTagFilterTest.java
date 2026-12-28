package com.termux.app.assistant.mood;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class MoodTagFilterTest {

    private static final String TAG = "[[mood: happiness 0.6, calm 0.3]]";

    /** Feeds the pieces and returns everything shown after flush. */
    private static String run(MoodTagFilter filter, String... chunks) {
        StringBuilder out = new StringBuilder();
        for (String chunk : chunks) {
            filter.feed(chunk, out);
        }
        filter.flush(out);
        return out.toString();
    }

    private static String[] chars(String s) {
        String[] parts = new String[s.length()];
        for (int i = 0; i < parts.length; i++) parts[i] = s.substring(i, i + 1);
        return parts;
    }

    private static void assertSameWhateverTheSplit(String expected, String input) {
        assertEquals(expected, run(new MoodTagFilter(), input));
        assertEquals(expected, run(new MoodTagFilter(), chars(input)));
        for (int i = 0; i <= input.length(); i++) {
            assertEquals("split at " + i, expected,
                run(new MoodTagFilter(), input.substring(0, i), input.substring(i)));
        }
    }

    @Test
    public void aTagAtTheEndIsStrippedWithTheNewlineBeforeIt() {
        assertSameWhateverTheSplit("Hello there.", "Hello there.\n" + TAG);
        assertSameWhateverTheSplit("Hello there.", "Hello there.\n" + TAG + "\n");
        assertSameWhateverTheSplit("Hello there.", "Hello there. " + TAG);
        assertSameWhateverTheSplit("", TAG);
    }

    /** Seen from Qwen: it copied the backticks of the instruction, and "``" stood under the answer. */
    @Test
    public void backticksAroundTheTagGoWithIt() {
        assertSameWhateverTheSplit("Hello there.", "Hello there.\n\n`" + TAG + "`");
        assertSameWhateverTheSplit("Run `ls`", "Run `ls`\n`" + TAG + "`\n");
        assertSameWhateverTheSplit("```\nhi\n```", "```\nhi\n```\n" + TAG);
        assertSameWhateverTheSplit("Hello there.", "Hello there.\n**" + TAG + "**");
        assertSameWhateverTheSplit("Hello there.", "Hello there.\n" + TAG + ".");
        assertSameWhateverTheSplit("**Hello** there, **you**", "**Hello** there, **you**");
        assertSameWhateverTheSplit("Run `ls` or `a[0]`", "Run `ls` or `a[0]`");
        MoodTagFilter filter = new MoodTagFilter();
        run(filter, "Hi\n`" + TAG + "`");
        assertEquals("\n" + TAG, filter.rawTag());
    }

    @Test
    public void theTagIsParsedAtTheFlush() {
        MoodTagFilter filter = new MoodTagFilter();
        run(filter, "Hi\n", TAG, "\n");
        assertEquals(2, filter.tag().count);
        assertEquals("\n" + TAG + "\n", filter.rawTag());
    }

    @Test
    public void theTagNeverFlashesWhileItArrives() {
        StringBuilder out = new StringBuilder();
        MoodTagFilter filter = new MoodTagFilter();
        String input = "Fine.\n\n" + TAG;
        for (int i = 0; i < input.length(); i++) {
            filter.feed(input.substring(i, i + 1), out);
            String shown = out.toString();
            assertFalse(shown, shown.contains("["));
            assertFalse(shown, shown.contains("mood"));
        }
        filter.flush(out);
        assertEquals("Fine.", out.toString());
    }

    @Test
    public void noTagReleasesTheTextInFull() {
        assertSameWhateverTheSplit("Just words, no tag.", "Just words, no tag.");
        assertSameWhateverTheSplit("Two\n\nparagraphs", "Two\n\nparagraphs");
    }

    @Test
    public void malformedTagsAreNotDelivered() {
        MoodTagFilter empty = new MoodTagFilter();
        assertEquals("A", run(empty, "A\n[[mood: ]]"));
        assertTrue(empty.tag().isEmpty());
        assertEquals("[[mood: ]]", empty.rawTag().trim());

        // No colon: not a candidate, shown as written.
        assertSameWhateverTheSplit("A\n[[mood happiness]]", "A\n[[mood happiness]]");
        // Cut off: dropped.
        assertSameWhateverTheSplit("A", "A\n[[mood: hap");
        assertSameWhateverTheSplit("A", "A\n[[m");
    }

    @Test
    public void lookalikesAreReleasedAsWrittenInOrder() {
        String[] samples = {
            "use [[mood: calm 0.5]] in the config file",
            "see [1] and [2]",
            "a [[wiki]] link",
            "a [link](https://example.com) here",
            "a [[[triple",
            "x [[[mood: calm]]]",
            "a [[mood: calm\nnext line",
        };
        for (String sample : samples) assertSameWhateverTheSplit(sample, sample);
    }

    @Test
    public void aLongCandidateIsReleased() {
        StringBuilder b = new StringBuilder("A\n[[mood: calm");
        for (int i = 0; i < 90; i++) b.append(' ');
        b.append("0.5]]");
        // Past 80 characters it stops being a tag: shown as written, nothing lost.
        assertSameWhateverTheSplit(b.toString(), b.toString());
    }

    @Test
    public void aCompleteTagFollowedByMoreTextIsText() {
        assertSameWhateverTheSplit(TAG + " and then more", TAG + " and then more");
        assertSameWhateverTheSplit("go\n" + TAG + "\nmore", "go\n" + TAG + "\nmore");
    }

    @Test
    public void whitespaceBeforeTheTagIsHeldAndDropped() {
        assertSameWhateverTheSplit("end", "end \n\n  " + TAG + "  \n ");
        assertSameWhateverTheSplit("end", "end \n ");
    }

    @Test
    public void flushAfterAStopDropsACutTagAndReleasesLoneBrackets() {
        MoodTagFilter cut = new MoodTagFilter();
        assertEquals("A", run(cut, "A\n[[mo"));
        assertEquals("A\n[", run(new MoodTagFilter(), "A\n["));
        assertEquals("A\n[[", run(new MoodTagFilter(), "A\n[["));
        assertTrue(cut.tag().isEmpty());
    }

    @Test
    public void aTagBeforeTheEndOfTheTextIsNotAMood() {
        MoodTagFilter filter = new MoodTagFilter();
        run(filter, "x " + TAG + " y");
        assertTrue(filter.tag().isEmpty());
        assertEquals("", filter.rawTag());
    }
}
