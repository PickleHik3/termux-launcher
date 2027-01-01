package com.termux.app.page;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Every field that remembers a page or a place, with what it is for. Until 1 January 2027 the activity kept five of
 * its own for one question, and a page that arrived had to be told to each. A new one fails here: ask
 * {@link InFront} for what the user sees, {@link RestingPage} for the page the wall last came to rest on, or
 * {@code PaneWallLayout} for the page it is on. A plain test, so the contract checks before a merge run it.
 *
 * <p>It sees fields of these three types only. A page remembered as a boolean ("on Home") or a number (a level, a page
 * id) passes unseen: {@code TilingDesktop.mLevelInFront}, the level before a change, is one.
 */
public class RememberedPageSourceTest {

    private static final Pattern FIELD = Pattern.compile(
        "^\\s*((?:@\\w+\\s+|private |protected |public |static |volatile |final )*)"
            + "(?:\\w+\\.)*(?:PageKind|PageRef|Place)\\s+(m[A-Z]\\w*)\\s*(?:=|;)", Pattern.MULTILINE);

    private static Map<String, String> known() {
        Map<String, String> known = new TreeMap<>();
        known.put("PaneWallLayout.mCurrent", "the owner: the page the wall is on");
        known.put("RestingPage.mKind", "the owner: the page the wall last came to rest on");
        known.put("Pages.mCommittedKind", "the page whose own code runs next");
        known.put("Pages.mFrontKind", "the page whose own code runs now");
        known.put("LandedFrameSettle.mPending", "a rest whose work waits for the next frame");
        known.put("KeyboardTravel.mBroughtUpFor", "the page a slide brings the keyboard up for");
        known.put("DockKeyTarget.mTarget", "where the keys went last, to drop a held Ctrl when that changes");
        known.put("LayeredPhotoWallpaper.mKind", "the page its layers were last drawn for");
        known.put("ControlBar.mPlaceSeen", "the place the bar last drew, to see that it changed");
        known.put("TitleLineView.mPlace", "what the line shows");
        known.put("LandingRest.mUnder", "the place under a landing");
        known.put("TilingDesktop.mFrontFoldTabsPlace", "the place a kept list of tabs was made for");
        return known;
    }

    @Test
    public void nothingNewRemembersAPage() throws IOException {
        Path root = Paths.get("..", "app", "src/main/java");
        if (!Files.isDirectory(root)) root = Paths.get("app", "src/main/java");
        assertTrue("no sources", Files.isDirectory(root));
        Map<String, String> known = known();
        Map<String, String> found = new TreeMap<>();
        try (Stream<Path> files = Files.walk(root)) {
            for (Path file : (Iterable<Path>) files.filter(f -> f.toString().endsWith(".java"))::iterator) {
                String name = file.getFileName().toString().replace(".java", "");
                Matcher field = FIELD.matcher(new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
                while (field.find()) {
                    if (field.group(1).contains("final")) continue;
                    String key = name + "." + field.group(2);
                    found.put(key, known.getOrDefault(key, "new: ask InFront, RestingPage or the wall instead"));
                }
            }
        }
        assertEquals("fields that remember a page or a place", known, found);
    }
}
