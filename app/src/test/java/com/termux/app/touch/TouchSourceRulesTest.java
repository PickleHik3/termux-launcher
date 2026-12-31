package com.termux.app.touch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.window.SourceRules;

import org.junit.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * A class that follows a finger knows which one: it reads the touch through {@link OneFinger}, or looks at
 * the pointers itself. One that reads only the event's own position hands its drag to whichever finger is
 * left when the first lifts. Those from before the rule stand below, and the list may only shrink.
 * It asks once per file: a second drag in a file that names a pointer anywhere is not seen.
 */
public class TouchSourceRulesTest {

    private static final List<String> FOLLOWS_ANY_FINGER = Arrays.asList(
        "app/AzScrubRowView.java",
        "app/TermuxActivity.java",
        "app/assistant/AssistantAskView.java",
        "app/chrome/GlassPress.java",
        "app/chrome/scene/SceneController.java",
        "app/controlbar/DockFieldHolder.java",
        "app/controlbar/FullScreenHandleView.java",
        "app/controlbar/MinimisedPillsView.java",
        "app/controlbar/QuickReplyView.java",
        "app/controlbar/dock/editor/DockEditorOverlay.java",
        "app/editmode/add/AddSheetController.java",
        "app/help/HelpOverlayView.java",
        "app/launcher/AppShelf.java",
        "app/launcher/drawer/AppDrawerCategoryView.java",
        "app/launcher/drawer/AppDrawerContentView.java",
        "app/launcher/drawer/AppDrawerHorizontalPagerView.java",
        "app/launcher/drawer/AppDrawerPlaneView.java",
        "app/launcher/drawer/AppDrawerRopeColumnView.java",
        "app/launcher/drawer/AppDrawerSectionSwitchView.java",
        "app/launcher/folder/DockFolderPopupDrag.java",
        "app/launcher/widget/GridSizeWheelView.java",
        "app/launcher/widget/HomeFolderPopup.java",
        "app/launcher/widget/WidgetPickerAdapter.java",
        "app/launcher/widget/builtin/FilesWidgetTapRouter.java",
        "app/notice/AppNoticeHostView.java",
        "app/overview/StackOverviewView.java",
        "app/place/BottomInsetFrameLayout.java",
        "app/terminal/CommandPaletteView.java",
        "app/terminal/TerminalPaneController.java",
        "app/terminal/TerminalSheetController.java",
        "app/terminal/inappkeyboard/voice/VoiceListeningIndicator.java",
        "app/terminal/inappkeyboard/voice/VoiceTranscriptPanel.java",
        "app/tiling/desktop/TilingTabStrip.java",
        "app/x11/DisplayScaleRail.java"
    );

    private static final Pattern FOLLOWS = Pattern.compile("MotionEvent\\.ACTION_MOVE\\b");
    private static final Pattern READS_ACTION = Pattern.compile("\\bgetAction(Masked)?\\(\\)");
    private static final Pattern KNOWS_WHICH = Pattern.compile(
        "\\bOneFinger\\b|getPointerId|findPointerIndex|getPointerCount|ACTION_POINTER_|\\bTouchDispatch\\b");

    @Test public void aNewClassThatFollowsAFingerKnowsWhich() throws IOException {
        List<String> found = followsAnyFinger(SourceRules.load(root()));
        List<String> added = new ArrayList<>(found);
        added.removeAll(FOLLOWS_ANY_FINGER);
        assertTrue("read the touch through com.termux.app.touch.OneFinger: " + added, added.isEmpty());
        List<String> stale = new ArrayList<>(FOLLOWS_ANY_FINGER);
        stale.removeAll(found);
        assertTrue("these know their finger now, take them off the list: " + stale, stale.isEmpty());
    }

    @Test public void theRuleSeesADragWithoutAFinger() {
        String drag = "switch (e.getActionMasked()) { case MotionEvent.ACTION_MOVE: x = e.getX(); }";
        assertTrue(followsAnyFinger("class A { " + drag + " }"));
        assertFalse(followsAnyFinger("class A { OneFinger f; " + drag + " }"));
        assertTrue("a comment is no finger", followsAnyFinger("/* OneFinger */ class A { " + drag + " }"));
        assertFalse("making a touch follows none", followsAnyFinger("class A { int a = MotionEvent.ACTION_MOVE; }"));
        assertEquals(1, followsAnyFinger(Map.of("app/A.java", drag, "app/B.java", "class B {}")).size());
    }

    private static List<String> followsAnyFinger(Map<String, String> sources) {
        List<String> found = new ArrayList<>();
        for (Map.Entry<String, String> source : sources.entrySet())
            if (followsAnyFinger(source.getValue())) found.add(source.getKey());
        return found;
    }

    private static boolean followsAnyFinger(String text) {
        String code = SourceRules.code(text);
        return FOLLOWS.matcher(code).find() && READS_ACTION.matcher(code).find() && !KNOWS_WHICH.matcher(code).find();
    }

    private static Path root() {
        Path inModule = Paths.get("src/main/java/com/termux");
        return Files.isDirectory(inModule) ? inModule : Paths.get("app").resolve(inModule);
    }
}
