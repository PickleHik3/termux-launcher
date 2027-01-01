package com.termux.app.window;

import static org.junit.Assert.assertTrue;

import org.junit.BeforeClass;
import org.junit.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * What text on glass stands on, how far it must stand out, and who is told, each have one owner (#564, part 2).
 * These lists hold who else asks today, and why. They may only shrink. Day or night has its own check, NightModeSourceTest.
 */
public class ColourSourceRulesTest {

    /** Entries are {@code path:N}, N sites in the file. Paths are relative to {@code com/termux}. */
    private static final List<String> CONTRAST = Arrays.asList(
        "app/chrome/LegibilityLevel.java:1", // the owner: adds Android's High contrast text
        // these show the stored choice, they hold no text to it
        "app/TermuxActivity.java:1",
        "app/fragments/settings/termux/TermuxStylePreferencesDataStore.java:1",
        "app/setup/GlassResetNudgeCard.java:1");

    private static final List<String> KEEP_TEXT_READABLE = Arrays.asList(
        "app/chrome/ChromeRenderer.java:1", // hands it to ChromeInk, which measures
        "app/TermuxActivity.java:1"); // edit mode shows the stored choice

    /** Android's own words on its wallpaper. A guess read there and saved coloured the terminals until 31 December 2026. */
    private static final List<String> ANDROIDS_WORD = Arrays.asList(
        "app/TermuxActivity.java:2", // only while the phone's own wallpaper shows, which the launcher may not read
        "app/chrome/scene/SceneLayerView.java:1"); // a colour to show until a scene has drawn

    private static final List<String> BEHIND_A_WINDOW = Arrays.asList(
        "app/chrome/WindowWallpaper.java:1"); // the owner

    /** Files that weigh two colours themselves. Something new on glass asks ChromeInk or OnGlass for its ink. */
    private static final List<String> WEIGHS_COLOURS = Arrays.asList(
        "app/activities/SettingsActivity.java",
        "app/assistant/AssistantComposer.java", // the count of waiting questions, on its own solid dot
        "app/assistant/AssistantDiffView.java",
        "app/assistant/AssistantGlass.java", // whether its own palette is the dark one
        "app/assistant/AssistantInk.java",
        "app/assistant/AssistantUi.java",
        "app/assistant/TerminalStep.java",
        "app/azrail/AzRailView.java",
        "app/chrome/ChromeInk.java",
        "app/chrome/ChromeShade.java",
        "app/chrome/GlassInk.java",
        "app/chrome/GlassLightModel.java",
        "app/chrome/PageMarkInk.java",
        "app/chrome/RetroCase.java", // a screen effect's own plastic under its own printed letters
        "app/chrome/StatusIcons.java",
        "app/controlbar/BarDrawKit.java",
        "app/controlbar/ControlBarTint.java",
        "app/controlbar/DockAssistantDrawer.java",
        "app/controlbar/DockButtonDrawer.java",
        "app/controlbar/DockClockArt.java",
        "app/controlbar/dock/editor/DockEditorOverlay.java",
        "app/controlbar/DockScenePainter.java",
        "app/controlbar/PlacePill.java",
        "app/controlbar/ReadingPill.java",
        "app/editmode/add/DockShelfFlow.java",
        "app/editmode/EditModeController.java",
        "app/editmode/LegibilityMeter.java",
        "app/help/HelpActivity.java",
        "app/launcher/drawer/AppDrawerPillGlass.java",
        "app/launcher/widget/builtin/BuiltinWidgetStyle.java",
        "app/launcher/widget/builtin/CalendarInk.java",
        "app/overview/WindowCard.java",
        "app/overview/WindowShapeView.java",
        "app/statusbar/WeatherPalette.java",
        "app/terminal/ClockFaceRenderer.java",
        "app/terminal/inappkeyboard/InAppKeyboardPaletteFactory.java",
        "app/terminal/keybind/TrmxHintCardView.java",
        "app/terminal/PaneContentFrame.java",
        "app/terminal/TerminalSampleTile.java",
        "app/TermuxActivity.java",
        "app/tiling/desktop/TilingTabStrip.java",
        "app/tiling/desktop/TitleBarJoin.java");

    /** Calls by hand in TermuxActivity that pass a change of colour on. Something new listens: ScreenRefresh, the Look store. */
    private static final int PASSED_ON_BY_HAND = 33;

    private static Map<String, String> sSources;

    @BeforeClass
    public static void read() throws IOException {
        Path root = Paths.get("src/main/java/com/termux");
        if (!Files.isDirectory(root)) root = Paths.get("app/src/main/java/com/termux");
        sSources = SourceRules.load(root);
        assertTrue("too few sources read: " + sSources.size(), sSources.size() > 500);
    }

    @Test
    public void contrastIsAskedOfLegibilityLevel() {
        holds("Contrast", "\\bgetTerminalContrastLevel\\s*\\(", CONTRAST);
    }

    @Test
    public void keepTextReadableIsAskedOfTheChrome() {
        holds("Keep text readable", "\\bisAdaptiveLegibility\\s*\\(\\s*\\)", KEEP_TEXT_READABLE);
    }

    @Test
    public void theWallpaperIsMeasuredNotAskedOfAndroid() {
        holds("Android's word on the wallpaper", "\\b(getWallpaperColors|getColorHints)\\s*\\(", ANDROIDS_WORD);
    }

    @Test
    public void whatLiesBehindAWindowIsAskedOfWindowWallpaper() {
        holds("the wallpaper behind a window", "\\.windowWallpaper\\s*\\(", BEHIND_A_WINDOW);
    }

    @Test
    public void nothingNewWeighsColoursItself() {
        List<String> found = SourceRules.compareSet("weighs colours itself",
            SourceRules.counts(sSources, Pattern.compile("\\b(calculateContrast|calculateLuminance)\\s*\\(|\\bOnGlass\\.ratio\\s*\\(")).keySet(),
            WEIGHS_COLOURS);
        assertTrue(String.join("\n", found), found.isEmpty());
    }

    @Test
    public void nothingNewIsToldByHand() {
        holds("passes a change of colour on by hand",
            "(?<!void )\\b((redress|restyle)\\w*|refreshMaterialTerminalColorsIfNeeded|floorMoved|syncAzJoinedRowInk|syncStatusIcons|inkOnPicture|inkHomeOnWallpaper|inkHomeWhereItStands)\\s*\\(",
            Arrays.asList("app/TermuxActivity.java:" + PASSED_ON_BY_HAND), "app/TermuxActivity.java");
    }

    private static void holds(String rule, String pattern, List<String> allowed, String... only) {
        Map<String, Integer> found = SourceRules.counts(sSources, Pattern.compile(pattern));
        if (only.length > 0) found.keySet().retainAll(Arrays.asList(only));
        List<String> problems = SourceRules.compare(rule, found, allowed);
        assertTrue(String.join("\n", problems), problems.isEmpty());
    }
}
