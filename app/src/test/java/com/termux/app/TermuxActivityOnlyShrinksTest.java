package com.termux.app;

import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * {@code TermuxActivity} only gets shorter. New behaviour goes in a module behind a Host interface
 * (AGENTS.md, "Code"); the activity keeps the wiring. Raising {@link #LIMIT} is the developer's call.
 */
public class TermuxActivityOnlyShrinksTest {

    /** The file's length, rounded up to a {@link #STEP}, and at most one more. */
    private static final int LIMIT = 34_750;

    /** Slack for the wiring a change needs, and how far the file may shrink before the limit follows. */
    private static final int STEP = 250;

    @Test public void theActivityStaysUnderItsLimitAndTheLimitFollowsItDown() throws IOException {
        int lines = Files.readAllLines(source(), StandardCharsets.UTF_8).size();
        assertTrue("TermuxActivity.java is " + lines + " lines, over its limit of " + LIMIT
            + ". Move behaviour into a module behind a Host interface and leave the wiring here.",
            lines <= LIMIT);
        int next = (lines / STEP + 2) * STEP;
        assertTrue("TermuxActivity.java shrank to " + lines + " lines: lower LIMIT to " + next + ".",
            LIMIT <= next);
    }

    private static Path source() {
        for (String base : new String[]{"src/main/java", "app/src/main/java"}) {
            Path p = Paths.get(base, "com/termux/app/TermuxActivity.java");
            if (Files.isRegularFile(p)) return p;
        }
        throw new AssertionError("TermuxActivity.java not found");
    }
}
