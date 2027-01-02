package com.termux.app.controlbar.dock.model;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** What one word of a row line may hold. */
public class DockActTest {

    @Test
    public void aWordIsPlainVisibleCharacters() {
        assertTrue(DockAct.isWord("esc"));
        assertTrue(DockAct.isWord("org.example.app/.Main"));
        assertTrue(DockAct.isWord("é"));
    }

    @Test
    public void controlCharactersAndSpacesAreNotWords() {
        assertFalse(DockAct.isWord(null));
        assertFalse(DockAct.isWord(""));
        assertFalse(DockAct.isWord("a\u0000"));
        assertFalse(DockAct.isWord("\u0001a"));
        assertFalse(DockAct.isWord("a\u007f"));
        assertFalse(DockAct.isWord("a b"));
        assertFalse(DockAct.isWord("a\t"));
        assertFalse(DockAct.isWord("a,b"));
    }
}
