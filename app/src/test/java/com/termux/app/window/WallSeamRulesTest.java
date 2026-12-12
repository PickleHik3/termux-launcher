package com.termux.app.window;

import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The wall reaches its pages through {@code Page} and the sibling capabilities ({@code
 * DressedPage}, {@code SurfacePage}), never through a page's concrete class: nothing in {@code
 * wall/} names the Assistant page's view, so a page kind is one implementation, not an edit to
 * the controller.
 */
public class WallSeamRulesTest {

    private static final Pattern CONCRETE_FRAME = Pattern.compile(
        "\\b(?:instanceof|\\(\\s*)(?:com\\.termux\\.app\\.(?:assistant|wayland|x11)\\.)?"
            + "(?:AssistantPageView|LinuxWindowPageView|X11PaneFrame)\\b");
    private static final Pattern ASSISTANT_VIEW = Pattern.compile("\\bAssistantPageView\\b");

    @Test
    public void wallHoldsNoInstanceofOrCastOfAPageFrame() throws IOException {
        Map<String, String> sources = SourceRules.load(root());
        List<String> offenders = new ArrayList<>();
        for (Map.Entry<String, String> e : sources.entrySet()) {
            if (!e.getKey().startsWith("app/wall/")) continue;
            String code = SourceRules.code(e.getValue());
            if (CONCRETE_FRAME.matcher(code).find()) offenders.add(e.getKey() + " casts a page frame");
            if (ASSISTANT_VIEW.matcher(code).find()) offenders.add(e.getKey() + " names AssistantPageView");
        }
        assertTrue("wall/ reaches a page frame by its class: " + offenders, offenders.isEmpty());
    }

    private static Path root() {
        for (String candidate : new String[] {
            "src/main/java/com/termux", "app/src/main/java/com/termux"}) {
            Path path = Paths.get(candidate);
            if (path.toFile().isDirectory()) return path;
        }
        throw new AssertionError("app sources not found from " + Paths.get("").toAbsolutePath());
    }
}
