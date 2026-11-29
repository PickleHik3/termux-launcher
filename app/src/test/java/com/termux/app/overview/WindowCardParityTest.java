package com.termux.app.overview;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/** One card renderer (Terl spec B): Overview builds its window cards through {@link WindowCard}; the Switcher draws pills, never a card. */
public class WindowCardParityTest {

    private static String source(String path) throws Exception {
        Path file = Paths.get("src/main/java/com/termux/app/" + path);
        return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    }

    @Test
    public void overviewAndTheSwitcherBuildCardsThroughWindowCard() throws Exception {
        String overview = source("overview/StackOverviewView.java");
        String switcher = source("controlbar/SwitcherView.java");
        assertTrue(overview.contains("new WindowCard("));
        // The Switcher's window pills are pills, not cards (thumb switcher, 11-29): never a second card renderer.
        assertFalse("the Switcher draws no card of its own", switcher.contains("new CardView("));
        assertFalse("Overview's window tile is not built by hand", overview.contains("CardView mark = new CardView("));
    }
}
