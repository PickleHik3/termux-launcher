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

    @Test
    public void whatItSaidLastIsWholeWhileMoreIsWritten() {
        assertEquals("The tests pass.", FirstWords.last("I look at the build.\n\nThe tests pass. Now I wri"));
        assertEquals("nothing whole in the new one yet: the one before stays", "I look at the build.", FirstWords.last("I look at the build.\n\nNow I wri"));
        assertEquals("a line that is over needs no full stop", "Two files left", FirstWords.last("Two files left\n"));
        assertEquals("Version 2.4 is out.", FirstWords.last("Version 2.4 is out. It ha"));
        assertEquals("", FirstWords.last("Now I"));
        assertEquals("Then:", FirstWords.last("Then:\n```sh\nnpm test.\n"));
    }
}
