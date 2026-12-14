package com.termux.app.controlbar;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * The editor's board draws the A-Z item's fold on every frame of the miniature's glide and every
 * drag; the fold allocates, so the draw reads a kept one (review, 2026-12-13).
 */
public class ControlBarAzStageFoldTest {

    @Test public void theBoardDrawsAKeptFold() throws Exception {
        Path file = Paths.get("src/main/java/com/termux/app/controlbar/ControlBarView.java");
        if (!Files.isRegularFile(file)) file = Paths.get("app").resolve(file);
        String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        int draw = text.indexOf("private void drawAzStage(");
        assertTrue(draw > 0);
        String body = text.substring(draw, text.indexOf("\n    }\n", draw));
        assertTrue(body.contains("azStageFold("));
        assertFalse(body.contains("AzFold.plan("));
    }
}
