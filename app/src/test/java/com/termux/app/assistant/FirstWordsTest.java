package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** An answer's last words, as one plain line for the Dock. */
public class FirstWordsTest {

    @Test
    public void whatItSaidBeforeItsLastStepIsNoEnd() {
        String text = "I look at the build first.\n\nThe build runs, and 40 tests pass.\nMore of it.";
        assertEquals("The build runs, and 40 tests pass.", FirstWords.of(text, "I look at the build first.".length()));
        assertEquals("I look at the build first.", FirstWords.of(text, 0));
        assertEquals("it said nothing after it", "", FirstWords.of(text, text.length()));
        assertEquals("", FirstWords.of("", 12));
    }

    @Test
    public void theMarksOfItsTextAreNotRead() {
        assertEquals("Done: 3 files", FirstWords.of("## **Done**: 3 files", 0));
        assertEquals("Open site.js and look", FirstWords.of("- Open [site.js](/x/site.js) and `look`", 0));
        assertEquals("First", FirstWords.of("1. First", 0));
        assertEquals("my_file_name.txt is there", FirstWords.of("my_file_name.txt is there", 0));
    }

    @Test
    public void codeRulesAndTablesAreNoWords() {
        assertEquals("It works.", FirstWords.of("```sh\nnpm test\n```\n---\n| a | b |\n|---|---|\nIt works.", 0));
    }
}
