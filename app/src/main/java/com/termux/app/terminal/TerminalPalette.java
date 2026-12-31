package com.termux.app.terminal;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.app.theme.LauncherSchemeTheme;
import com.termux.app.theme.LauncherThemeTokens;
import com.termux.app.theme.SchemeColors;
import com.termux.app.theme.templates.PaletteSet;
import com.termux.app.theme.templates.ThemeTemplates;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TerminalContrastLevel;
import com.termux.shared.termux.shell.TermuxShellManager;
import com.termux.shared.termux.shell.command.runner.terminal.TermuxSession;
import com.termux.terminal.TerminalColorScheme;
import com.termux.terminal.TerminalColors;
import com.termux.terminal.TerminalSession;
import com.termux.terminal.TextStyle;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Properties;
import java.util.function.Supplier;

/**
 * The one palette every shell of the app wears: built from the wallpaper's colours or from
 * {@code colors.properties}, held to the contrast level on what the text stands on, handed to every
 * running shell and written out for the tools that read it.
 *
 * <p>There is one, and there can be several activities, each with its own glass. So one of them
 * decides: the launcher opened last, or, while no launcher is open, the terminal that is. The
 * others wear what it decided, and hold their own text to its contrast as they draw it. Main
 * thread only.
 */
public final class TerminalPalette {

    /** An activity whose terminals wear the palette. */
    public interface Wearer {
        /** In the activity's theme, for its colours. */
        @NonNull Context context();

        @Nullable TermuxAppSharedPreferences preferences();

        /** What its text stands on: see {@link TerminalHost#terminalTextGround()}. */
        int textGround();

        /** See {@link TerminalHost#terminalBandPolarity()}. */
        @Nullable com.termux.app.chrome.ChromeInk.Polarity bandPolarity();

        /** Whether it is the launcher, whose glass the palette is measured on before anything else. */
        boolean isLauncher();

        boolean isVisible();

        /** The palette is another: draw again. */
        void onPaletteChanged();
    }

    private static final String LOG_TAG = "TerminalPalette";

    private static final TerminalPalette SHARED = new TerminalPalette(TerminalPalette::runningShells);

    @NonNull private final Supplier<List<TerminalSession>> mShells;

    /** The activities open now, the last opened at the end; held weakly, should one never say it closed. */
    private final List<WeakReference<Wearer>> mWearers = new ArrayList<>();

    /** The one whose first palette is still to be built. */
    @NonNull private WeakReference<Wearer> mOpening = new WeakReference<>(null);

    private int mMaterialSignature;
    /** The ink the live palette wears, so the next build keeps it near the crossover. */
    @Nullable private com.termux.app.chrome.ChromeInk.Polarity mInk;
    /**
     * {@link #schemeSignature} at the last non-dynamic apply: the contrast level, the
     * colors.properties stamp and the ground. {@code Long.MIN_VALUE} while the wallpaper palette
     * is on, so turning it off always reloads the scheme.
     */
    private long mSchemeSignature = Long.MIN_VALUE;

    @VisibleForTesting
    TerminalPalette(@NonNull Supplier<List<TerminalSession>> shells) {
        mShells = shells;
    }

    @NonNull
    public static TerminalPalette shared() {
        return SHARED;
    }

    /** Copied: a shell that dies while its colours are being reset must not take the loop with it. */
    @NonNull
    private static List<TerminalSession> runningShells() {
        List<TerminalSession> shells = new ArrayList<>();
        TermuxShellManager manager = TermuxShellManager.getShellManager();
        if (manager == null) return shells;
        for (TermuxSession each : manager.mTermuxSessions)
            if (each != null && each.getTerminalSession() != null) shells.add(each.getTerminalSession());
        return shells;
    }

    // --- Who decides ---

    /** {@code wearer} opened, or is on top again. */
    public void open(@NonNull Wearer wearer) {
        boolean known = open().contains(wearer);
        forget(wearer);
        mWearers.add(new WeakReference<>(wearer));
        // Until a pane is sampled, the text stands on the ground the last run measured, and keeps
        // the ink it wore there: the first palette of a launch is then the one the first sample
        // confirms, not one it flips.
        if (known) return;
        mOpening = new WeakReference<>(wearer);
        if (decider() == wearer) mInk = MaterialTerminalColorScheme.lastGroundPolarity(wearer.context());
    }

    public void close(@NonNull Wearer wearer) {
        forget(wearer);
    }

    private void forget(@Nullable Wearer wearer) {
        mWearers.removeIf(each -> each.get() == null || each.get() == wearer);
    }

    @NonNull
    private List<Wearer> open() {
        List<Wearer> open = new ArrayList<>();
        for (WeakReference<Wearer> each : mWearers) if (each.get() != null) open.add(each.get());
        return open;
    }

    /** Whether the palette is {@code wearer}'s to build; one never opened opens here. */
    private boolean decides(@NonNull Wearer wearer) {
        if (!open().contains(wearer)) open(wearer);
        return decider() == wearer;
    }

    /** A launcher before any other, then one in sight, then the last opened. */
    @Nullable
    private Wearer decider() {
        Wearer found = null;
        for (Wearer each : open()) if (found == null || rank(each) >= rank(found)) found = each;
        return found;
    }

    private static int rank(@NonNull Wearer wearer) {
        return (wearer.isLauncher() ? 2 : 0) + (wearer.isVisible() ? 1 : 0);
    }

    // --- Building it ---

    /**
     * Builds the palette on what {@code asker} stands on and hands it to every shell. When another
     * decides it, that one looks whether anything moved instead.
     */
    public void apply(@NonNull Wearer asker) {
        boolean decides = decides(asker);
        boolean opening = mOpening.get() == asker;
        mOpening.clear();
        if (!decides) {
            refresh(asker);
            return;
        }
        int[] worn = TerminalColors.COLOR_SCHEME.mDefaultColors.clone();
        TermuxAppSharedPreferences preferences = asker.preferences();
        Context context = asker.context();
        try {
            boolean dynamic = preferences != null && preferences.isTerminalDynamicColorsEnabled();
            final Properties props;
            if (dynamic) {
                TerminalContrastLevel level =
                    com.termux.app.chrome.LegibilityLevel.terminalContrast(preferences);
                // What the text stands on: the palette's own background while the terminal is
                // opaque, the measured glass ground while it is translucent.
                int ground = asker.textGround();
                // The pane band's own verdict, when it has one: the ground is its worst end for
                // that ink, and judging the ink again there flips it (see decidedInk).
                com.termux.app.chrome.ChromeInk.Polarity band = asker.bandPolarity();
                com.termux.app.chrome.ChromeInk.Polarity leaning = decidedInk(asker, band, ground);
                // The glass floors are on while the panes are evened out, set before the build.
                MaterialTerminalColorScheme.setGlassFloors(true);
                props = MaterialTerminalColorScheme.create(context, level, ground, leaning,
                    inkIsDecided(context, band));
                mInk = MaterialTerminalColorScheme.polarityOf(props);
                // The next launch starts on it, so only the launcher's own glass is worth keeping.
                if (asker.isLauncher()) MaterialTerminalColorScheme.rememberGround(context, ground, mInk);
                mMaterialSignature = MaterialTerminalColorScheme.signature(
                    context, level, ground, leaning, inkIsDecided(context, band));
                mSchemeSignature = Long.MIN_VALUE;
                // The active roles are built here, on the main thread, from the activity's theme, so
                // the files describe the same palette the terminal just took. The dark and light
                // halves, which only the files and templates use, are derived on the writer thread
                // off forced-mode contexts that only it touches, so the templates can dress a tool
                // for the mode the phone is not in without costing this thread two theme builds.
                ThemeTemplates.exportPaletteAndRunPassAsync(context,
                    MaterialTerminalColorScheme.paletteSetSource(context, level, props));
            } else {
                Properties loaded = new Properties();
                mMaterialSignature = 0;
                File colorsFile = TermuxConstants.TERMUX_COLOR_PROPERTIES_FILE;
                if (colorsFile.isFile()) {
                    try (InputStream in = new FileInputStream(colorsFile)) {
                        loaded.load(in);
                    }
                }
                // The Contrast row moves a fixed scheme too: its foreground and ANSI colours, on
                // the same ground the wallpaper palette is measured against. Default is the scheme
                // as loaded.
                TerminalContrastLevel level =
                    com.termux.app.chrome.LegibilityLevel.terminalContrast(preferences);
                // The ground is this scheme's own background over the wallpaper: worn first, so it
                // is not measured on the colours being replaced.
                TerminalColors.COLOR_SCHEME.updateWith(colorKeysOnly(loaded));
                int ground = asker.textGround();
                props = SchemeContrast.apply(loaded, ground, level);
                // With or without a custom theme: rewrite the material-colors files from the scheme
                // so shells do not keep the old wallpaper palette.
                exportSchemeColorFiles(context, props);
            }
            TerminalColors.COLOR_SCHEME.updateWith(colorKeysOnly(props));
            // Signed on the ground these colours give, which is what the next refresh reads.
            if (!dynamic) mSchemeSignature = schemeSignature(
                com.termux.app.chrome.LegibilityLevel.terminalContrast(preferences),
                asker.textGround());
            // Colours a program set are its own: an activity that opens on the same palette leaves them.
            if (!opening || !Arrays.equals(worn, TerminalColors.COLOR_SCHEME.mDefaultColors)) resetShells();
            // A reset repaints nothing by itself: the emulator's onColorsChanged only reaches the
            // window background. Most doors here redraw the window anyway; edit mode's Legibility
            // does not, so each activity is told, whoever asked.
            for (Wearer wearer : open()) wearer.onPaletteChanged();
        } catch (Exception e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Error in apply()", e);
        }
    }

    /**
     * {@link #apply} only if the Material roles, the contrast level or the ground the text
     * stands on actually moved. This is the path for resume, configuration changes, wallpaper-colour
     * callbacks and the pane band's measured ground settling: they fire whether or not
     * anything changed, and the work behind them is a full HCT palette build, a recolour and repaint of
     * every session, and two file writes that open shells watch.
     */
    public void refresh(@NonNull Wearer asker) {
        // A setting changed in any of them is seen by the one that decides.
        if (!decides(asker)) asker = decider();
        TermuxAppSharedPreferences preferences = asker == null ? null : asker.preferences();
        if (preferences == null) return;
        Context context = asker.context();
        if (!preferences.isTerminalDynamicColorsEnabled()) {
            // A fixed scheme is re-read and re-contrasted only when the file, the level or (away
            // from Default) the ground moved.
            long signature = schemeSignature(
                com.termux.app.chrome.LegibilityLevel.terminalContrast(preferences),
                asker.textGround());
            if (signature != mSchemeSignature) apply(asker);
            return;
        }
        int ground = asker.textGround();
        com.termux.app.chrome.ChromeInk.Polarity band = asker.bandPolarity();
        int signature = MaterialTerminalColorScheme.signature(context,
            com.termux.app.chrome.LegibilityLevel.terminalContrast(preferences),
            ground, decidedInk(asker, band, ground), inkIsDecided(context, band));
        if (signature == mMaterialSignature) return;
        apply(asker);
    }

    /**
     * Export the scheme-derived roles to {@code material-colors.properties} / {@code .sh}.
     *
     * <p>The wallpaper path already writes those files, and the bundled fish, tmux and Neovim
     * configs read them — so a scheme that only reached the terminal left every one of those
     * consumers describing a palette the user had just replaced. Same file, same key names, one
     * source of truth whichever way the colours were chosen.
     */
    private static void exportSchemeColorFiles(@NonNull Context context, @NonNull Properties terminalProps) {
        // Unlike the wallpaper export, every input here is a file and some arithmetic — no theme
        // attributes, no resources — so the whole thing including the derivation runs on the writer
        // thread rather than costing the activity two stats and a palette build during onCreate.
        final Properties snapshot = new Properties();
        snapshot.putAll(terminalProps);
        ThemeTemplates.exportPaletteAndRunPassAsync(context, () -> {
            Properties exported = schemeExport(LauncherSchemeTheme.tokens(), snapshot);
            // One palette, and honestly so: a scheme file is a scheme file whatever the phone's
            // night setting says, so there is no second mode to derive and no mode file to write.
            return PaletteSet.of(exported);
        });
    }

    /**
     * The exported role file for a terminal wearing {@code terminalProps}, with the colours those
     * leave out filled in the way the terminal fills them. Without a scheme ({@code tokens} null)
     * the terminal is on Termux's default colours, so the roles come from those: leaving the files
     * alone would keep describing the wallpaper palette just turned off.
     */
    @NonNull
    @VisibleForTesting
    static Properties schemeExport(@Nullable LinkedHashMap<String, Integer> tokens,
                                   @NonNull Properties terminalProps) {
        Properties terminal = colorKeysOnly(terminalProps);
        TerminalColorScheme resolved = new TerminalColorScheme();
        resolved.updateWith(terminal);
        int[] colors = resolved.mDefaultColors;
        terminal.setProperty("background", SchemeColors.hex(colors[TextStyle.COLOR_INDEX_BACKGROUND]));
        terminal.setProperty("foreground", SchemeColors.hex(colors[TextStyle.COLOR_INDEX_FOREGROUND]));
        terminal.setProperty("cursor", SchemeColors.hex(colors[TextStyle.COLOR_INDEX_CURSOR]));
        for (int i = 0; i < 16; i++) terminal.setProperty("color" + i, SchemeColors.hex(colors[i]));

        if (tokens == null) tokens = LauncherThemeTokens.derive(SchemeColors.from(terminal));
        Properties exported = LauncherSchemeTheme.exportProperties(tokens);
        exported.setProperty("background", exported.getProperty("surface"));
        exported.setProperty("on_background", exported.getProperty("on_surface"));
        for (String key : terminal.stringPropertyNames()) {
            exported.setProperty("terminal_" + key, terminal.getProperty(key));
        }
        MaterialTerminalColorScheme.addDerivedKeys(exported);
        return exported;
    }

    /**
     * The terminal palette inside an exported role file: the {@code terminal_}-prefixed keys, with
     * the prefix taken off and everything that is not a palette key dropped.
     *
     * <p>The export also carries noctalia's aliases — {@code terminal_normal_black} and friends,
     * and {@code terminal_selection_bg} — which are descriptions of the palette rather than slots in
     * it. {@code TerminalColorScheme.updateWith()} throws on the first of those, mid-iteration, so
     * they are dropped here rather than half applied there.
     */
    @NonNull
    @VisibleForTesting
    static Properties terminalColorsOf(@NonNull Properties exported) {
        Properties terminal = new Properties();
        String prefix = "terminal_";
        for (String key : exported.stringPropertyNames()) {
            if (!key.startsWith(prefix)) continue;
            String name = key.substring(prefix.length());
            if (isTerminalColorKey(name)) terminal.setProperty(name, exported.getProperty(key));
        }
        return terminal;
    }

    /**
     * The colour entries of {@code props}, with everything else dropped and logged.
     *
     * <p>{@code TerminalColorScheme.updateWith()} throws on the first key or colour it cannot read, and it
     * throws while iterating an unordered map — so one stray line in a hand-written
     * {@code colors.properties} does not merely get ignored, it leaves the palette partially applied
     * and skips the session reset and the background update that follow. Filtering here keeps a bad
     * line cosmetic.
     */
    @VisibleForTesting
    static Properties colorKeysOnly(@NonNull Properties props) {
        Properties filtered = new Properties();
        for (String key : props.stringPropertyNames()) {
            String value = props.getProperty(key).trim();
            if (isTerminalColorKey(key) && TerminalColors.parse(value) != 0) {
                filtered.setProperty(key, value);
            } else {
                Logger.logWarn(LOG_TAG, "Ignoring terminal palette property '" + key + "': '" + value + "'");
            }
        }
        return filtered;
    }

    private static boolean isTerminalColorKey(@NonNull String key) {
        switch (key) {
            case "foreground":
            case "background":
            case "cursor":
                return true;
            default:
                break;
        }
        if (!key.startsWith("color")) return false;
        String index = key.substring("color".length());
        if (index.isEmpty()) return false;
        for (int i = 0; i < index.length(); i++) {
            if (!Character.isDigit(index.charAt(i))) return false;
        }
        return index.length() <= 3 && Integer.parseInt(index) < TextStyle.NUM_INDEXED_COLORS;
    }

    private static long colorsFileStamp() {
        File f = TermuxConstants.TERMUX_COLOR_PROPERTIES_FILE;
        if (!f.isFile()) return -1L;
        return f.lastModified() * 31L + f.length();
    }

    /**
     * What a fixed scheme's palette depends on: the colors.properties stamp, the contrast level
     * and, away from Default, the ground's tone bucket (the same buckets the wallpaper palette's
     * signature uses), so a ground that merely wobbles does not rebuild it.
     */
    @VisibleForTesting
    static long schemeSignature(@NonNull TerminalContrastLevel level, int ground) {
        long groundKey = level == TerminalContrastLevel.DEFAULT ? 0L
            : android.graphics.Color.alpha(ground) == 0 ? -1L
            : 1L + MaterialTerminalColorScheme.groundToneBucket(ground);
        return ((colorsFileStamp() * 31L) + level.ordinal()) * 31L + groundKey;
    }

    /**
     * The ink the palette is built with on {@code ground}: the pane band's verdict ({@code band})
     * when it has one, else the leaning the glass gives ({@link #inkLeaning}). The band weighs
     * both inks against every pane's shortfall and hands the palette its worst end for the ink it
     * chose; asked again on that end alone, the palette sent the ink to the other side, the band
     * then re-measured for that ink and moved the worst end with it, and on a wallpaper neither
     * ink reads at the level's target the two flipped each other on every pass (Harder, the
     * screen recording of 2026-10-29). The signature asks here too, so a verdict that moves
     * rebuilds the palette and one that stands leaves it alone.
     */
    @Nullable
    private com.termux.app.chrome.ChromeInk.Polarity decidedInk(
            @NonNull Wearer asker, @Nullable com.termux.app.chrome.ChromeInk.Polarity band, int ground) {
        com.termux.app.chrome.ChromeInk.Polarity decided = band != null ? band : inkLeaning(asker, ground);
        return TerminalSurfacePolicy.trmxWindowInk(isNightTheme(asker.context()), decided);
    }

    /**
     * Whether {@link #decidedInk} is a verdict the palette takes as it is: the band's, or the
     * dark theme's windows ({@link TerminalSurfacePolicy#trmxWindowInk}), which the
     * ground must not weigh over again.
     */
    private static boolean inkIsDecided(@NonNull Context context, @Nullable com.termux.app.chrome.ChromeInk.Polarity band) {
        return band != null || isNightTheme(context);
    }

    /** Whether the activity wears its dark theme (the app's night mode, pinned or the system's). */
    private static boolean isNightTheme(@NonNull Context context) {
        return (context.getResources().getConfiguration().uiMode
            & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
            == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }

    /**
     * The ink the palette is built leaning to on {@code ground}: the glass's, not the theme's
     * ({@link TerminalSurfacePolicy#inkLeaning}). The build and the signature both ask here, so an
     * opacity that crosses the line rebuilds the palette, and one that does not leaves it alone.
     */
    @Nullable
    private com.termux.app.chrome.ChromeInk.Polarity inkLeaning(@NonNull Wearer asker, int ground) {
        TermuxAppSharedPreferences preferences = asker.preferences();
        int opacity = preferences != null ? preferences.getTerminalBackgroundOpacity() : 100;
        return TerminalSurfacePolicy.inkLeaning(android.graphics.Color.alpha(ground) != 0,
            opacity, mInk);
    }

    /**
     * The contrast the user's Terminal contrast level asks normal text to hold: Softer 3:1,
     * Default 4.5:1, Harder 7:1, with wallpaper colours or a fixed scheme alike
     * ({@link SchemeContrast} moves a fixed scheme to the same targets).
     */
    public static double contrastFloor(
            @Nullable com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences preferences) {
        if (preferences == null && !com.termux.app.chrome.AndroidReading.highContrastText())
            return com.termux.view.ContrastFloor.TEXT;
        return com.termux.app.chrome.LegibilityLevel.terminalContrast(preferences).bodyTarget;
    }

    /**
     * Reload the palette in every live session.
     *
     * <p>Through {@code resetColorsToScheme} rather than {@code mColors.reset()} directly: that is
     * the emulator's own door, and it repaints and then reports the flip to a program that asked for
     * mode 2031 ({@code CSI ?997;1|2 n}). The report is per class change — see
     * {@code TerminalEmulator.notifyColorPreferenceIfChanged}, which keeps {@code mLastReportedDark}
     * and returns without writing when the new background is the same dark-or-light as the last one
     * reported — so the activity's own recreate reaching here after the background refresh already
     * pushed the same palette is a repaint and nothing more, not a second ping.
     */
    private void resetShells() {
        for (TerminalSession shell : mShells.get())
            if (shell.getEmulator() != null) shell.getEmulator().resetColorsToScheme();
    }

    /**
     * Push an exported palette into every live session with no activity in sight.
     *
     * <p>The background day/night refresh (D2) has no session client and no service binding of its
     * own — it is the application object reacting to a configuration change while the activity is
     * merely stopped. The sessions are still there though, in the shell manager the service keeps
     * them in, and a shell whose colours moved has to be told: without this the terminal kept the
     * palette the wallpaper wore before the flip until the user reopened the launcher, however
     * fresh the exported files beside it were.
     *
     * <p>Must run on the main thread: the session list is the one an activity's adapter observes.
     */
    public void wearExported(@NonNull Properties exported) {
        Properties terminal = terminalColorsOf(exported);
        if (terminal.isEmpty()) return;
        TerminalColors.COLOR_SCHEME.updateWith(terminal);
        resetShells();
    }
}
