package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** An answer's last words, as one plain line for the Dock. */
public class FirstWordsTest {

    @Test
    public void itIsTheFirstLineWithWords() {
        assertEquals("The build runs, and 40 tests pass.", FirstWords.of("\n\nThe build runs, and 40 tests pass.\nMore of it."));
        assertEquals("", FirstWords.of(""));
    }

    @Test
    public void theMarksOfItsTextAreNotRead() {
        assertEquals("Done: 3 files", FirstWords.of("## **Done**: 3 files"));
        assertEquals("Open site.js and look", FirstWords.of("- Open [site.js](/x/site.js) and `look`"));
        assertEquals("First", FirstWords.of("1. First"));
        assertEquals("my_file_name.txt is there", FirstWords.of("my_file_name.txt is there"));
    }

    @Test
    public void codeRulesAndTablesAreNoWords() {
        assertEquals("It works.", FirstWords.of("```sh\nnpm test\n```\n---\n| a | b |\n|---|---|\nIt works."));
    }
}
