package com.termux.app.launcher.home;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Every field that holds the number or the id of a Home page, with what it is for. Until 1 January 2027 the widget
 * grid, the wall and each drag kept the page in front for themselves and corrected it by hand, and a page added,
 * moved or removed left them on different ones. A new one fails here: ask {@link HomePageInFront}. A plain test, so
 * the contract checks before a merge run it.
 *
 * <p>It goes by the field's name, in nested classes too: a drag's own {@code page} was one of those copies. The wall's
 * own page ({@code PaneWallLayout.mCurrentId}) and the memo of {@code HomePagesKeyboard} are called something else and
 * pass unseen.
 */
public class HomePageSourceTest {

    private static final Pattern FIELD = Pattern.compile(
        "(?:@\\w+ |private |protected |public |static |volatile )*(?:int|Integer) (\\w+)(?:[ ,=].*)?");
    private static final Pattern NAMED_LIKE_ONE = Pattern.compile("m?[pP]age(?:Id)?"
        + "|\\w*(?:[hH]omePage(?!s)|[hH]ome\\w*PageId|[cC]urrentPage|[dD]rawnPage|[fF]rontPage|[pP]ageInFront|[hH]omeIndex)\\w*");
    private static final Pattern NOT_CODE = Pattern.compile(
        "/\\*(?s:.*?)\\*/|//[^\\n]*|\"(?:\\\\.|[^\"\\\\\\n])*\"|'(?:\\\\.|[^'\\\\])*'");
    private static final Pattern CLASS_HEAD = Pattern.compile(
        "\\b(?:class|interface|enum)\\s+\\w+|\\bnew\\s+[\\w.<>, ?]+\\([^;]*\\)\\s*$");

    /** The names of a source's fields that can change and are named like a page, nested classes included. */
    static List<String> pageFields(String source) {
        String code = NOT_CODE.matcher(source).replaceAll(" ");
        List<String> found = new ArrayList<>();
        Deque<Boolean> inClass = new ArrayDeque<>();
        int start = 0;
        for (int at = 0; at < code.length(); at++) {
            char c = code.charAt(at);
            if (c != '{' && c != '}' && c != ';') continue;
            String statement = code.substring(start, at).trim().replaceAll("\\s+", " ");
            start = at + 1;
            if (c == '{') inClass.push(CLASS_HEAD.matcher(statement).find());
            else if (c == '}') inClass.poll();
            else if (Boolean.TRUE.equals(inClass.peek())) {
                Matcher field = FIELD.matcher(statement);
                if (field.matches() && NAMED_LIKE_ONE.matcher(field.group(1)).matches()) found.add(field.group(1));
            }
        }
        return found;
    }

    private static Map<String, String> known() {
        Map<String, String> known = new TreeMap<>();
        known.put("WidgetPaneView.drawnPage", "the page last drawn, which a swipe goes on from");
        known.put("TilingStack.homePage", "the page whose Floats the desktop shows, told of every change, behind a Workspace too");
        known.put("TermuxActivity.mHomeKeyboardPageId", "the page whose keyboard is on screen");
        known.put("TermuxActivity.mHomeTerminalPageId", "the page an answer was worked out for");
        // Pages of other things.
        known.put("DockEditorOverlay.mPageInFront", "a page of the Dock editor");
        known.put("DockEditorController.mPage", "a page of the Dock editor");
        known.put("DeckDropModel.page", "a page of the Dock's apps");
        known.put("FrequentDeck.mPage", "a page of the Dock's frequent apps");
        known.put("LinuxWindowsController.frontPageId", "a Linux window's page");
        known.put("TilingDesktop.mBareFrontPage", "the Workspace whose lone window has no frame");
        return known;
    }

    @Test
    public void nothingNewHoldsAHomePage() throws IOException {
        Path root = Paths.get("..", "app", "src/main/java");
        if (!Files.isDirectory(root)) root = Paths.get("app", "src/main/java");
        assertTrue("no sources", Files.isDirectory(root));
        Map<String, String> known = known();
        Map<String, String> found = new TreeMap<>();
        try (Stream<Path> files = Files.walk(root)) {
            for (Path file : (Iterable<Path>) files.filter(f -> f.toString().endsWith(".java"))::iterator) {
                String name = file.getFileName().toString().replace(".java", "");
                for (String field : pageFields(new String(Files.readAllBytes(file), StandardCharsets.UTF_8))) {
                    String key = name + "." + field;
                    found.put(key, known.getOrDefault(key, "new: ask HomePageInFront instead"));
                }
            }
        }
        assertEquals("fields that hold a Home page", known, found);
    }

    @Test
    public void theCopiesThatWentWouldBeSeen() {
        assertEquals(Arrays.asList("currentPage", "page", "mPage"), pageFields("class Grid { // { a note\n"
            + "  private int currentPage;\n"
            + "  void turn() { int page = 1; String s = \"{ int page;\"; }\n"
            + "  static final class PageTurn { int page; final int createdPage; PageTurn() { page = 0; } }\n"
            + "  private int mPage = -1, other;\n"
            + "}"));
    }
}
