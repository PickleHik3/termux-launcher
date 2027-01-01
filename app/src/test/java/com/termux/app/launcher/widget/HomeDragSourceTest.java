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
 * What a finger carries over Home is kept once: {@link HomeDrag} holds all that is true of it, and the pane's controller holds
 * the drag in one field. Until 1 January 2027 five fields said which of four things was in the hand, and each kind of drag had
 * its own "over the Dock", so a redraw of Home during a drag forgot what the finger held. A new copy fails here. A plain
 * test, so the contract checks before a merge run it.
 */
public class HomeDragSourceTest {

    private static final Pattern OF_A_DRAG = Pattern.compile("m?[lL]astRaw[XY]|m?[oO]ver(?:Dock|Bin|Target)|m?[dD]ropTarget"
        + "|m?[lL]ifted|m?[iI]nOverlay|m?[eE]dgeDirection|m?[cC]reatedPage|m?[mM]ergeTargetId|m?[cC]arry|m?[aA]ppDrop|m?[cC]arried(?:Id|Cell)");

    /** Fields that are named like one, and what they are about. */
    private static Map<String, String> known() {
        Map<String, String> known = new TreeMap<>();
        known.put("WidgetPaneController.inHand", "the drag itself");
        known.put("IconCarry.overDock", "an icon lifted from the Dock or the App menu, before Home is handed it");
        known.put("WidgetCellView.lastRawX", "where the press on a cell is, for the hold that starts a drag");
        known.put("WidgetCellView.lastRawY", "the same press");
        known.put("WidgetPaneView.carry", "who is told of the finger's moves");
        return known;
    }

    /** Fields that hold a drag, and fields named like a part of one. */
    static List<String> ofADrag(String source) {
        List<String> found = new ArrayList<>();
        for (SourceFields.Field field : SourceFields.of(source)) {
            if (field.type.startsWith("HomeDrag") || OF_A_DRAG.matcher(field.name).matches()) found.add(field.name);
        }
        return found;
    }

    @Test
    public void onlyTheDragKnowsWhatTheFingerCarries() throws IOException {
        Map<String, String> known = known();
        Map<String, String> found = new TreeMap<>();
        Path folder = SourceFields.folder("src/main/java/com/termux/app/launcher/widget");
        try (DirectoryStream<Path> files = Files.newDirectoryStream(folder, "*.java")) {
            for (Path file : files) {
                String name = file.getFileName().toString().replace(".java", "");
                if (name.equals("HomeDrag")) continue;
                for (String field : ofADrag(new String(Files.readAllBytes(file), StandardCharsets.UTF_8)))
                    found.put(name + "." + field, known.getOrDefault(name + "." + field, "new: ask WidgetPaneController.inHand"));
            }
        }
        assertEquals("fields about what the finger carries", known, found);
    }

    @Test
    public void theCopiesThatWentWouldBeSeen() {
        assertEquals(Arrays.asList("lastRawX", "lifted", "overDock", "carry", "appDrop", "held"), ofADrag("class Pane {\n"
            + "  static final class EditState { final int id; float lastRawX; boolean lifted; boolean overDock; }\n"
            + "  void move() { boolean lifted = false; HomeDrag.Item drag = null; }\n"
            + "  @Nullable private CarryState carry;\n"
            + "  @Nullable private AppDropState appDrop;\n"
            + "  private HomeDrag.Item held;\n"
            + "}"));
    }
}
