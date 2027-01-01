package com.termux.app.launcher.widget;

import static org.junit.Assert.assertEquals;

import com.termux.app.launcher.home.SourceFields;

import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * Facts about Home that are asked of their owner each time: how many pages there are (the store's list of them), which widget
 * is being edited and how many changes the edit holds (the pane's controller), whether edit mode is open (its journal is
 * lent), whether the layout is locked and how tightly a folder packs (the settings). Until 1 January 2027 the pane, the edit
 * frame and the controller each kept some of these and were corrected by hand. A new copy fails here. A plain test, so the
 * contract checks before a merge run it.
 */
public class HomeFactsSourceTest {

    private static final Pattern ASKED_EACH_TIME = Pattern.compile("m?[pP]ageCount|m?[hH]omePageCount|m?\\w*[lL]ayoutLocked"
        + "|m?[lL]ocked|m?[fF]older(?:Density|Style)|m?[eE]ditMode(?:Visit|Open|OwnsTouch)|m?[tT]ouchOwnedElsewhere"
        + "|m?[wW]idgetEdit(?:Selection|SelectionHasSettings|Changes)|m?[eE]ditedWidget(?:Id)?");

    /** Fields that are named like one, and what they are about. */
    private static Map<String, String> known() {
        Map<String, String> known = new TreeMap<>();
        known.put("HomeFolderPopup.locked", "one opening of a folder, which shows what it was opened with until it closes");
        return known;
    }

    static List<String> copies(String source) {
        List<String> found = new ArrayList<>();
        for (SourceFields.Field field : SourceFields.of(source)) {
            if (!field.isFinal && ASKED_EACH_TIME.matcher(field.name).matches()) found.add(field.name);
        }
        return found;
    }

    private static void look(Path folder, Map<String, String> known, Map<String, String> found) throws IOException {
        try (DirectoryStream<Path> files = Files.newDirectoryStream(folder, "*.java")) {
            for (Path file : files) {
                String name = file.getFileName().toString().replace(".java", "");
                for (String field : copies(new String(Files.readAllBytes(file), StandardCharsets.UTF_8)))
                    found.put(name + "." + field, known.getOrDefault(name + "." + field, "new: ask its owner"));
            }
        }
    }

    @Test
    public void nobodyKeepsWhatItCanAsk() throws IOException {
        Map<String, String> found = new TreeMap<>();
        look(SourceFields.folder("src/main/java/com/termux/app/launcher/widget"), known(), found);
        look(SourceFields.folder("src/main/java/com/termux/app/launcher/home"), known(), found);
        look(SourceFields.folder("src/main/java/com/termux/app/launcher/pin"), known(), found);
        look(SourceFields.folder("src/main/java/com/termux/app/wall"), known(), found);
        assertEquals("fields that repeat what Home can be asked", known(), found);
    }

    @Test
    public void theCopiesThatWentWouldBeSeen() {
        assertEquals(Arrays.asList("pageCount", "layoutLocked", "folderDensity", "editModeVisit", "touchOwnedElsewhere",
            "widgetEditSelection", "widgetEditChanges"), copies("class Pane {\n"
            + "  private int pageCount = 1;\n"
            + "  private boolean layoutLocked;\n"
            + "  void draw() { int pageCount = 1; boolean layoutLocked = ask(); }\n"
            + "  @NonNull private HomeFolderDensity folderDensity = HomeFolderDensity.DEFAULT;\n"
            + "  private boolean editModeVisit, touchOwnedElsewhere;\n"
            + "  private int widgetEditSelection = NO_SELECTION;\n"
            + "  private int widgetEditChanges;\n"
            + "  static final class Snapshot { final int pageCount; Snapshot(int count) { pageCount = count; } }\n"
            + "}"));
    }
}
