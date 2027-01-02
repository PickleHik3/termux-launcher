package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The written Back order is the source (project-docs/reference/launcher/back-order.md): its
 * numbered list is {@link TrmxBackPolicy#ORDER}, the registrations tagged {@code // terl-back:
 * NAME} in {@code createOverlayRegistry} read top to bottom are that list, and the key route's
 * own Back step takes the keyboard before a popup, both before any window hears the key.
 */
public class TrmxBackOrderSourceTest {

    private static Path find(String fromApp, String fromRepo) {
        Path root = Paths.get(System.getProperty("user.dir"));
        Path file = root.resolve(fromApp);
        if (!Files.isRegularFile(file)) file = root.resolve(fromRepo);
        assertTrue("not found: " + fromRepo, Files.isRegularFile(file));
        return file;
    }

    private static String activity() throws IOException {
        return new String(Files.readAllBytes(find("src/main/java/com/termux/app/TermuxActivity.java",
            "app/src/main/java/com/termux/app/TermuxActivity.java")), StandardCharsets.UTF_8);
    }

    private static List<String> policyNames() {
        List<String> names = new ArrayList<>();
        for (TrmxBackPolicy.Surface s : TrmxBackPolicy.ORDER) names.add(s.name());
        return names;
    }

    @Test
    public void theWrittenOrderIsThePolicyOrder() throws IOException {
        String doc = new String(Files.readAllBytes(find("../project-docs/reference/launcher/back-order.md",
            "project-docs/reference/launcher/back-order.md")), StandardCharsets.UTF_8);
        Matcher m = Pattern.compile("(?m)^\\d+\\. \\*\\*[^*]+\\*\\* \\(`([A-Z_]+)`\\)").matcher(doc);
        List<String> written = new ArrayList<>();
        while (m.find()) written.add(m.group(1));
        assertEquals(policyNames(), written);
    }

    @Test
    public void theKeyRouteTakesTheKeyboardThenAPopupBeforeAnyWindow() throws IOException {
        String text = activity();
        int step = text.indexOf("private boolean takeBackBeforeWindows(");
        int keyboard = text.indexOf("// terl-back-key: KEYBOARD", step);
        int popup = text.indexOf("// terl-back-key: POPUP", step);
        assertTrue(step > 0 && keyboard > step && popup > keyboard);
        // The activity's route: the step runs before a Linux window is offered the key.
        int dispatch = text.indexOf("public boolean dispatchKeyEvent(KeyEvent event) {");
        int asked = text.indexOf("if (takeBackBeforeWindows(event)) return true;", dispatch);
        int linux = text.indexOf("if (routeKeyToTrmxLinuxWindow(event)) return true;", dispatch);
        assertTrue(dispatch > 0 && asked > dispatch && linux > asked);
        // The Display view's route, which may read keys before the activity: before the Display's Back.
        int display = text.indexOf("private boolean consumeDisplayWindowKey(");
        int displayAsked = text.indexOf("if (takeBackBeforeWindows(event)) return true;", display);
        int displayBack = text.indexOf("mDisplayPages.consumeBack(event)", display);
        assertTrue(display > 0 && displayAsked > display && displayBack > displayAsked);
    }

    /** Under the terminal's menu and the wallpaper picker no keyboard is seen: Back closes what covers it. */
    @Test
    public void aCoveredKeyboardDoesNotTakeBack() throws IOException {
        String text = activity();
        int step = text.indexOf("private boolean closeKeyboardForBack() {");
        int covered = text.indexOf("boolean covered = mPicker.isOpen()\n"
            + "            || mSheets.terminalActionsSheetIfBuilt() != null && mSheets.terminalActionsSheetIfBuilt().isOpen();", step);
        int passed = text.indexOf("if (covered ||", step);
        assertTrue(step > 0 && covered > step && passed > covered
            && text.indexOf("hideKeyboardByHand();", step) > passed);
    }

    /** Edit mode draws the keyboard in its miniature: Back is the edit page's, not that keyboard's. */
    @Test
    public void inEditModeTheKeyboardDoesNotTakeBack() throws IOException {
        String text = activity();
        int step = text.indexOf("private boolean closeKeyboardForBack() {");
        int passed = text.indexOf("if (covered || mEditMode.isOpen() && !settingHeight) return false;", step);
        int lowered = text.indexOf("hideKeyboardByHand();", step);
        assertTrue(step > 0 && passed > step && lowered > passed);
    }

    @Test
    public void registrationOrderIsThePolicyOrder() throws IOException {
        String text = activity();
        int start = text.indexOf("createOverlayRegistry() {");
        int end = text.indexOf("return registry;", start);
        assertTrue(start > 0 && end > start);
        Matcher m = Pattern.compile("// terl-back: ([A-Z_]+)\\s*\\n(?:\\s*//[^\\n]*\\n)*\\s*registry\\.register\\(")
            .matcher(text.substring(start, end));
        List<String> found = new ArrayList<>();
        while (m.find()) found.add(m.group(1));
        assertEquals(policyNames(), found);
    }

    @Test
    public void theDockEditorIsRegisteredAheadOfEditMode() throws IOException {
        String text = activity();
        int start = text.indexOf("createOverlayRegistry() {");
        int dock = text.indexOf("// terl-back: DOCK_EDITOR", start);
        int edit = text.indexOf("// terl-back: EDIT_MODE", start);
        assertTrue(dock > start && edit > dock);
        assertTrue(TrmxBackPolicy.Surface.DOCK_EDITOR.ordinal() < TrmxBackPolicy.Surface.EDIT_MODE.ordinal());
    }

    /** The page under edit mode still has the keys while no field of its own is focused: they stop here. */
    @Test
    public void editModeHoldsWhatIsTyped() throws IOException {
        String text = activity();
        int edit = text.indexOf("// terl-back: EDIT_MODE");
        String step = text.substring(edit, text.indexOf("// terl-back: QUICK_REPLY", edit));
        assertTrue(Pattern.compile("boolean holdsTyping\\(\\) \\{\\s*return mEditMode\\.isOpen\\(\\);").matcher(step).find());
    }

    /**
     * Home edited in place (a held widget) is in the sheets' step only with Home in front, after
     * the bar's sheet and a dock folder, and a Workspace coming in front ends it: nothing hidden
     * spends that Workspace's Back (review 2026-12-13).
     */
    @Test
    public void homeEditedInPlaceTakesBackOnlyOnHomeAndEndsWhenAWorkspaceComesInFront() throws IOException {
        String text = activity();
        int sheet = text.indexOf("// terl-back: SHEET");
        int next = text.indexOf("registry.register(", text.indexOf("registry.register(", sheet) + 1);
        String step = text.substring(sheet, next);
        assertTrue("the sheets' step asks for it", step.contains("homeEditedInPlace()"));
        assertTrue("after the bar's sheet and a dock folder",
            step.indexOf("homeEditedInPlace()") > step.indexOf("closeFolderPopup()"));
        assertTrue("a close from outside ends it", step.contains("closeInPlaceEditNow()"));
        int guard = text.indexOf("private boolean homeEditedInPlace()");
        assertTrue(guard >= 0);
        assertTrue("only with Home in front",
            text.substring(guard, text.indexOf("}", guard)).contains("isWorkspaceInFront()"));
        int front = text.indexOf("private void onFrontCommitted(");
        int end = text.indexOf("\n    }\n", front);
        assertTrue("a Workspace in front ends it",
            text.substring(front, end).contains("if (!home && mWidgetPaneController != null) mWidgetPaneController.closeInPlaceEditNow();"));
    }

    /**
     * The page step asks the AI page in front for its own steps (the Chats list, then the
     * composer's focus) before Back does nothing: with Classic gone it returned at once and the
     * Chats list stayed open (emulator, 2026-12-13).
     */
    @Test
    public void thePageStepLetsTheAiPageCloseItsChatsList() throws IOException {
        String text = activity();
        int page = text.indexOf("// terl-back: PAGE");
        int end = text.indexOf("return registry;", page);
        assertTrue(page > 0 && end > page);
        String step = text.substring(page, end);
        assertTrue("asked only with the AI page in front", step.contains("aiPagePlace().inFront()"));
        // InFront.assistant() is false behind a Workspace (InFrontTest); this is that it is the one asked.
        String place = new String(Files.readAllBytes(find("src/main/java/com/termux/app/AiPagePlaceHost.java",
            "app/src/main/java/com/termux/app/AiPagePlaceHost.java")), StandardCharsets.UTF_8);
        assertTrue("not when a Workspace covers the AI page",
            place.contains("@Override public boolean inFront() { return mActivity.mInFront.assistant(); }"));
        assertTrue("the page's own Back runs", step.contains(".handleBack()"));
        assertTrue("then it goes back to the Workspace it stands beside",
            step.indexOf("goBeyond(") > step.indexOf(".handleBack()"));
        assertTrue("then Back is spent", step.indexOf("return true;") > step.indexOf("goBeyond("));
    }
}
