package com.termux.app.window;

import static org.junit.Assert.assertTrue;

import org.junit.BeforeClass;
import org.junit.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * What text on glass stands on, how far it must stand out, and who is told, each have one owner (#564, part 2).
 * These lists hold who else asks today. They may only shrink. Day or night has its own check, NightModeSourceTest, and
 * what lies behind a window has TerminalTextGroundSourceTest.
 */
public class ColourSourceRulesTest {

    /** Entries are {@code path:N}, N sites in the file. Paths are relative to {@code com/termux}. */
    private static final List<String> CONTRAST = Arrays.asList(
        "app/chrome/LegibilityLevel.java:1", // the owner: adds Android's High contrast text
        // these read the stored choice to show it or to see whether it was changed; they hold no text to it
        "app/TermuxActivity.java:1",
        "app/fragments/settings/termux/TermuxStylePreferencesDataStore.java:1",
        "app/setup/GlassResetNudgeCard.java:1");

    private static final List<String> KEEP_TEXT_READABLE = Arrays.asList(
        "app/chrome/ChromeRenderer.java:1", // hands it to ChromeInk, which measures
        "app/TermuxActivity.java:1"); // edit mode shows the stored choice

    /** Android's own words on its wallpaper. A guess read there and saved coloured the terminals until 31 December 2026. */
    private static final List<String> ANDROIDS_WORD = Arrays.asList(
        "app/TermuxActivity.java:4", // only while the phone's own wallpaper shows, which the launcher may not read
        "app/chrome/scene/SceneLayerView.java:2"); // a colour to show until a scene has drawn

    /** Who weighs two colours. Something new on glass asks ChromeInk or OnGlass for its ink. */
    private static final List<String> WEIGHS_COLOURS = Arrays.asList(
        // the shared answers: the inks on glass, the theme's colours, the terminal's palette
        "app/chrome/ChromeInk.java:7",
        "app/chrome/ChromeShade.java:4",
        "app/chrome/GlassInk.java:6",
        "app/chrome/OnGlass.java:1",
        "app/terminal/LegibilityPairs.java:1",
        "app/terminal/MaterialTerminalColorScheme.java:8",
        "app/terminal/SchemeContrast.java:3",
        "app/theme/LauncherThemeTokens.java:3",
        "app/theme/SchemeTone.java:7",
        // these still choose for themselves
        "app/TermuxActivity.java:3",
        "app/activities/SettingsActivity.java:1",
        "app/assistant/AssistantComposer.java:1", // the count of waiting questions, on its own solid dot
        "app/assistant/AssistantDiffView.java:1",
        "app/assistant/AssistantGlass.java:1", // whether its own palette is the dark one
        "app/assistant/AssistantInk.java:3",
        "app/assistant/AssistantUi.java:1",
        "app/assistant/TerminalStep.java:2",
        "app/azrail/AzRailView.java:1",
        "app/chrome/GlassLightModel.java:1",
        "app/chrome/GlassRefraction.java:1", // the weights alone, for its shader
        "app/chrome/PageMarkInk.java:1",
        "app/chrome/RetroCase.java:2", // a screen effect's own plastic under its own printed letters
        "app/chrome/StatusIcons.java:1",
        "app/controlbar/BarDrawKit.java:1",
        "app/controlbar/BarSign.java:1",
        "app/controlbar/ControlBarTint.java:3",
        "app/controlbar/DockAssistantDrawer.java:1",
        "app/controlbar/DockButtonDrawer.java:2",
        "app/controlbar/DockClockArt.java:1",
        "app/controlbar/DockScenePainter.java:1",
        "app/controlbar/PlacePill.java:2",
        "app/controlbar/ReadingPill.java:3",
        "app/controlbar/WindowPips.java:1",
        "app/controlbar/dock/editor/DockEditorOverlay.java:1",
        "app/editmode/EditModeController.java:2",
        "app/editmode/LegibilityMeter.java:1",
        "app/editmode/add/DockShelfFlow.java:2",
        "app/help/HelpActivity.java:1",
        "app/launcher/drawer/AppDrawerPillGlass.java:1",
        "app/launcher/popup/AppMenuShades.java:1",
        "app/launcher/widget/builtin/BuiltinWidgetStyle.java:6",
        "app/launcher/widget/builtin/CalendarInk.java:1",
        "app/launcher/widget/builtin/CalendarTodayDiscPolicy.java:1",
        "app/launcher/widget/builtin/NotificationsLayoutPlanner.java:1",
        "app/overview/WindowCard.java:1",
        "app/overview/WindowShapeView.java:1",
        "app/statusbar/WeatherPalette.java:1",
        "app/terminal/ClockFaceRenderer.java:1",
        "app/terminal/PaneContentFrame.java:1",
        "app/terminal/TerminalSampleTile.java:1",
        "app/terminal/inappkeyboard/InAppKeyboardPaletteFactory.java:11",
        "app/terminal/keybind/TrmxHintCardView.java:1",
        "app/tiling/desktop/TilingTabStrip.java:2",
        "app/tiling/desktop/TitleBarJoin.java:1");

    /** Calls by hand in TermuxActivity and its hosts that pass a change of colour on. Something new listens: ScreenRefresh, the Look store. */
    private static final int PASSED_ON_BY_HAND = 50;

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
        holds("Android's word on the wallpaper", "\\b(getWallpaperColors|getColorHints|getPrimaryColor|addOnColorsChangedListener)\\s*\\(", ANDROIDS_WORD);
    }

    @Test
    public void nothingNewWeighsColoursItself() {
        // 0.7152 is green's share of a colour's lightness: the formula written out by hand.
        holds("weighs colours itself (ask ChromeInk or OnGlass for the ink)",
            "\\b(calculateContrast|calculateLuminance|contrastRatio)\\s*\\(|\\bOnGlass\\.ratio\\s*\\(|\\b0\\.7152", WEIGHS_COLOURS);
    }

    @Test
    public void nothingNewIsToldByHand() {
        // Left out: the keyboard's shape (redressKeys…, redressKeyboardForStyle) and the one call after the first layout.
        holds("passes a change of colour on by hand (listen instead: ScreenRefresh, the Look store, ScreenGround)",
            "(?<!void )\\b(?!redressKeysBesideDock|redressKeyboardForStyle|redressChromeAfterFirstLayout)"
                + "((redress|restyle)\\w*|refreshMaterialTerminalColorsIfNeeded|floorMoved|syncAzJoinedRowInk|syncStatusIcons"
                + "|syncNavigationIcons|syncAzScrubLettersAndTint|rejudgeKeyboardGlassFaces|reink|onLookChanged"
                + "|inkOnPicture|inkHomeOnWallpaper|inkHomeWhereItStands)\\s*\\("
                + "|::(?!redressKeysBesideDock)(redress|restyle)\\w*",
            Arrays.asList("app/TermuxActivity.java:" + PASSED_ON_BY_HAND),
            Collections.singletonMap("app/TermuxActivity.java", SourceRules.activityWithItsHosts(sSources)));
    }

    private static void holds(String rule, String pattern, List<String> allowed) { holds(rule, pattern, allowed, sSources); }

    private static void holds(String rule, String pattern, List<String> allowed, Map<String, String> sources) {
        Map<String, Integer> found = SourceRules.counts(sources, Pattern.compile(pattern));
        List<String> problems = SourceRules.compare(rule, found, allowed);
        assertTrue(String.join("\n", problems), problems.isEmpty());
    }
}
