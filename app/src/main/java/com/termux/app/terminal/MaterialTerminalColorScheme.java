package com.termux.app.terminal;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.view.ContextThemeWrapper;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.content.ContextCompat;

import com.google.android.material.color.MaterialColors;
import com.google.android.material.color.utilities.Hct;
import com.termux.R;
import com.termux.app.chrome.ChromeInk;
import com.termux.app.chrome.OnGlass;
import com.termux.app.theme.templates.PaletteSet;
import com.termux.shared.errors.Error;
import com.termux.shared.file.FileUtils;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.settings.preferences.TerminalContrastLevel;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;

public final class MaterialTerminalColorScheme {

    private static final String LOG_TAG = "MaterialTerminalColorScheme";
    private static final String MATERIAL_COLORS_PROPERTIES_PATH = TermuxConstants.TERMUX_DATA_HOME_DIR_PATH + "/material-colors.properties";
    private static final String MATERIAL_COLORS_SHELL_PATH = TermuxConstants.TERMUX_DATA_HOME_DIR_PATH + "/material-colors.sh";

    /**
     * The two mode files beside them. Same format, same keys, same writers — only {@code mode} is
     * fixed rather than derived, so a tool can source one of these to dress itself for the mode it
     * is about to be in. The two files above stay exactly what they were: the active palette, which
     * is what {@code config.fish} and every older consumer reads.
     */
    private static final String MATERIAL_COLORS_DARK_PROPERTIES_PATH = TermuxConstants.TERMUX_DATA_HOME_DIR_PATH + "/material-colors-dark.properties";
    private static final String MATERIAL_COLORS_DARK_SHELL_PATH = TermuxConstants.TERMUX_DATA_HOME_DIR_PATH + "/material-colors-dark.sh";
    private static final String MATERIAL_COLORS_LIGHT_PROPERTIES_PATH = TermuxConstants.TERMUX_DATA_HOME_DIR_PATH + "/material-colors-light.properties";
    private static final String MATERIAL_COLORS_LIGHT_SHELL_PATH = TermuxConstants.TERMUX_DATA_HOME_DIR_PATH + "/material-colors-light.sh";

    /**
     * Canonical ANSI hues for slots 1–6 — red, green, yellow, blue, magenta, cyan — before
     * harmonization. These are what makes a green read as green; the theme supplies everything else.
     */
    private static final double[] ANSI_HUE_ANCHORS = {25d, 145d, 85d, 255d, 330d, 195d};

    /**
     * How far the palette's chroma may travel. The floor keeps a near-grey wallpaper from producing
     * six indistinguishable slots; the ceiling keeps a vivid one from producing the 2014-accent neon
     * this replaced. Between them the slots are exactly as saturated as the theme is.
     */

    /**
     * How much chroma the neutral slots and the foreground carry.
     *
     * <p>They come off the neutral palette, so left alone they are the surface hue at almost no
     * chroma — a grey ladder on a grey background, which is what the retired
     * {@code material-terminal-white.fish} was painting over on the phone. The floor is the warm
     * nudge itself: a neutral with no chroma cannot lean anywhere. The ceiling keeps it a neutral —
     * above it the ladder starts reading as a seventh accent.
     */
    private static final double NEUTRAL_CHROMA_MIN = 8d;
    private static final double NEUTRAL_CHROMA_MAX = 12d;

    /**
     * Where the neutrals lean: the warm side of the wheel, around parchment. The surface hue is
     * pulled halfway toward it and never further than {@link #NEUTRAL_MAX_ROTATION}, so a theme
     * already warm barely moves and a cold blue one warms without turning yellow. The background is
     * not nudged — it is the chrome's own surface, and the terminal has to sit on it.
     */
    private static final double NEUTRAL_WARM_HUE = 75d;
    private static final double NEUTRAL_MAX_ROTATION = 20d;

    /** Material's {@code Blend.harmonize} ceiling: never rotate a hue more than this far. */
    private static final double HARMONIZE_MAX_ROTATION = 15d;

    private MaterialTerminalColorScheme() {}

    /**
     * Material 3's primary role tones, dark and light. The cursor is the theme's own primary while
     * the palette keeps the theme's polarity; a palette flipped to the other polarity takes the
     * primary's hue and chroma at the other mode's tone, as that mode's theme would.
     */
    private static final double PRIMARY_TONE_DARK = 80d;
    private static final double PRIMARY_TONE_LIGHT = 40d;

    /**
     * How much better the other ink has to read before a polarity that already meets the level's
     * body target gives way. A polarity that falls short gives way at the chrome's own
     * {@link ChromeInk#POLARITY_FLIP_MARGIN}; one that reads well enough holds until the other
     * reads twice as well — pale text at 3.0:1 on a sky wallpaper where dark text reaches 6.9:1.
     */
    @VisibleForTesting
    static final double MARKED_POLARITY_MARGIN = 2.0d;

    /**
     * How coarsely the measured ground enters {@link #signature}, in HCT tone. A pane re-sampled
     * from the same wallpaper moves by a unit or two of RGB and stays inside one step; a wallpaper,
     * dim or opacity change moves it by several.
     */
    private static final double GROUND_TONE_STEP = 5d;

    /**
     * The tones the contrast search may move each kind of colour within ({@link #contrastTone}).
     * Accents stop where HCT still holds most of their chroma, so a green stays green; text — the
     * foreground — stops short of pure black and white; dim text (slot 8) keeps clear of both ends
     * so it never passes for ordinary text or for the ground.
     */
    public static final double ACCENT_TONE_MIN = 20d;
    public static final double ACCENT_TONE_MAX = 90d;
    public static final double TEXT_TONE_MIN = 5d;
    public static final double TEXT_TONE_MAX = 97d;
    public static final double DIM_TONE_MIN = 10d;
    /**
     * The share of its own chroma an accent must keep at a tone for the search to take it. HCT's
     * gamut narrows toward both ends and unevenly by hue — red at tone 90 holds about 15 — so a
     * fixed tone band alone still let red fade to a pink grey.
     */
    static final double ACCENT_CHROMA_KEPT = 0.6d;
    /**
     * How far the cursor may move from the theme's primary to stay findable, and how deep it may
     * go: a cursor is a solid block, not a glyph, so a deep navy still reads as the accent.
     */
    private static final double CURSOR_TONE_REACH = 30d;
    private static final double CURSOR_TONE_MIN = 10d;

    /**
     * Build a palette for an explicit level on the terminal's own background; public so ratio and
     * signature tests are deterministic.
     *
     * <p>Colour keys only. The result goes straight to
     * {@code TerminalColors.COLOR_SCHEME.updateWith()}, which throws {@code IllegalArgumentException}
     * on any key that is not {@code foreground} / {@code background} / {@code cursor} / {@code colorN}
     * — mid-iteration over an unordered map, so a stray key leaves the palette half applied. The
     * contrast level travels beside this palette, not inside it; see
     * {@link #createMaterialRoleProperties}.
     */
    @NonNull
    public static Properties create(@NonNull Context context, @NonNull TerminalContrastLevel level) {
        return create(context, level, Color.TRANSPARENT, null);
    }

    /**
     * As {@link #create(Context, TerminalContrastLevel)}, measured against what the text really
     * stands on.
     *
     * @param ground {@link Color#TRANSPARENT} when the terminal stands on its own opaque
     *     background; otherwise the opaque composite behind a translucent pane — wallpaper, the
     *     launcher's dim and the pane's tint — which the palette's own background never reaches
     * @param current the ink polarity the terminal wears now, so a ground near the crossover keeps
     *     it ({@link #inkPolarity}); null for the theme's own
     */
    @NonNull
    public static Properties create(@NonNull Context context, @NonNull TerminalContrastLevel level,
                                    @ColorInt int ground, @Nullable ChromeInk.Polarity current) {
        return create(context, level, ground, current, false);
    }

    /**
     * As {@link #create(Context, TerminalContrastLevel, int, ChromeInk.Polarity)}, with the ink
     * already decided when {@code decided} is set: the pane band weighs both inks against every
     * pane's shortfall before it hands the palette a ground, and that ground is the band's worst
     * end for the ink it chose. Asking {@link #inkPolarity} again there would judge the chosen ink
     * on its own worst end alone, and on a wallpaper neither ink reads at the level's target that
     * sent the palette to the other side on every pass, each flip moving the worst end with it.
     * A decided {@code current} is worn as it is; a null one is still answered by the ground.
     */
    @NonNull
    public static Properties create(@NonNull Context context, @NonNull TerminalContrastLevel level,
                                    @ColorInt int ground, @Nullable ChromeInk.Polarity current,
                                    boolean decided) {
        // The Black theme puts a dark palette's ground on true black; read here, so the build stays pure.
        return build(Seeds.of(context), level, ground, current, decided,
            com.termux.app.theme.TermuxThemeManager.wearsBlack(
                com.termux.shared.theme.NightMode.getAppNightMode()));
    }

    /** The four theme roles a palette is built from, read once so the build itself is pure. */
    @VisibleForTesting
    static final class Seeds {
        @ColorInt final int surface;
        @ColorInt final int onSurface;
        @ColorInt final int primary;
        /** The theme's error role, or 0 when it carries none. */
        @ColorInt final int error;

        Seeds(@ColorInt int surface, @ColorInt int onSurface, @ColorInt int primary,
              @ColorInt int error) {
            this.surface = surface;
            this.onSurface = onSurface;
            this.primary = primary;
            this.error = error;
        }

        @NonNull
        static Seeds of(@NonNull Context context) {
            // The error role is read raw, not through materialColor: the anchor is only replaced
            // when the theme really carries an error role. An app-resource fallback would be a
            // colour of ours, not one of the theme's, and the whole point of the substitution is
            // to keep red inside the theme's own tonal system.
            return new Seeds(
                materialColor(context, com.google.android.material.R.attr.colorSurface,
                    R.color.termux_surface_base),
                materialColor(context, com.google.android.material.R.attr.colorOnSurface,
                    R.color.termux_on_surface),
                materialColor(context, androidx.appcompat.R.attr.colorPrimary,
                    R.color.termux_primary),
                MaterialColors.getColor(context, androidx.appcompat.R.attr.colorError, 0));
        }
    }

    /**
     * The palette itself, with no {@code Context} in sight.
     *
     * <p>The level owns the text outright: the foreground is the surface's warmed neutral at the
     * level's own tone, so Softer, Default and Harder differ on any ground rather than only where
     * a floor binds. Every floor — foreground, cursor, ANSI — is then measured against what the
     * text stands on: the palette's background when the terminal is opaque, the measured ground
     * when it is glass. Over a ground the theme's ink cannot read on, the palette changes polarity,
     * takes the other mode's recipe and so reports the other mode to programs through its
     * background.
     */
    @NonNull
    @VisibleForTesting
    static Properties build(@NonNull Seeds seeds, @NonNull TerminalContrastLevel level,
                            @ColorInt int ground, @Nullable ChromeInk.Polarity current) {
        return build(seeds, level, ground, current, false);
    }

    /** As {@link #build(Seeds, TerminalContrastLevel, int, ChromeInk.Polarity)}; see {@link #create(Context, TerminalContrastLevel, int, ChromeInk.Polarity, boolean)} for {@code decided}. */
    @NonNull
    @VisibleForTesting
    static Properties build(@NonNull Seeds seeds, @NonNull TerminalContrastLevel level,
                            @ColorInt int ground, @Nullable ChromeInk.Polarity current,
                            boolean decided) {
        return build(seeds, level, ground, current, decided, false);
    }

    /** As above, under the Black theme when {@code black} (a dark palette stands on true black). */
    @NonNull
    @VisibleForTesting
    static Properties build(@NonNull Seeds seeds, @NonNull TerminalContrastLevel level,
                            @ColorInt int ground, @Nullable ChromeInk.Polarity current,
                            boolean decided, boolean black) {
        Properties props = new Properties();
        ChromeInk.Polarity natural = naturalPolarity(seeds.surface);
        boolean glass = Color.alpha(ground) != 0;
        // The glass floors belong to the even-out stage: only over a bounded band are they safe.
        // With the glass floors off (terminal Opacity 0%) the ground is the unbounded mean and today's floors hold.
        boolean glassFloors = glass && sGlassFloors;
        ChromeInk.Polarity ink = !glass ? natural
            : decided && current != null ? current
            : inkPolarity(ground, level.bodyTarget, current != null ? current : natural);
        boolean dark = ink == ChromeInk.Polarity.PALE_INK;
        // Read before the tone move so a surface pushed to tone 2 or 100 — where HCT cannot hold
        // much chroma — still reports the neutral hue the rest of the theme was built from.
        Hct surfaceHct = Hct.fromInt(seeds.surface);
        Hct primaryHct = Hct.fromInt(seeds.primary);

        int background = ground(surfaceTone(seeds.surface, level, dark), dark, black);
        int measuredOn = glass ? OnGlass.opaque(ground) : background;

        // The foreground is a neutral too — the same nudge as slots 0/7/8/15 — at the level's own
        // tone, before the legibility search, which keeps hue and chroma and only moves tone.
        int foreground = Hct.from(warmNeutralHue(surfaceHct.getHue()),
            warmNeutralChroma(Hct.fromInt(seeds.onSurface).getChroma()),
            dark ? level.fgToneDark : level.fgToneLight).toInt();
        foreground = contrastTone(foreground, measuredOn, level.bodyTarget,
            glassFloors ? level.glassToneReach() : level.toneReach,
            TEXT_TONE_MIN, TEXT_TONE_MAX, 0d);
        int cursor = ink == natural ? seeds.primary
            : Hct.from(primaryHct.getHue(), primaryHct.getChroma(),
                dark ? PRIMARY_TONE_DARK : PRIMARY_TONE_LIGHT).toInt();
        // The cursor is where the user is, at every level: it takes its own reach, not the
        // level's, so Softer can soften the text without losing the cursor on a bright wallpaper.
        cursor = contrastTone(cursor, measuredOn, level.cursorRatio, CURSOR_TONE_REACH,
            CURSOR_TONE_MIN, ACCENT_TONE_MAX, ACCENT_CHROMA_KEPT);

        props.setProperty("background", hex(background));
        props.setProperty("foreground", hex(foreground));
        props.setProperty("cursor", hex(cursor));

        props.putAll(ansiSlots(primaryHct.getHue(), primaryHct.getChroma(),
            seeds.error != 0 ? Hct.fromInt(seeds.error).getHue() : ANSI_HUE_ANCHORS[0],
            surfaceHct.getHue(), surfaceHct.getChroma(), dark, level));

        applyAnsiContrastFloor(props, measuredOn, level, glassFloors);

        return props;
    }

    /** The ink a theme's own surface asks for: pale on a dark theme, dark on a light one. */
    @NonNull
    private static ChromeInk.Polarity naturalPolarity(@ColorInt int surface) {
        return perceivedBrightness(surface) < 128
            ? ChromeInk.Polarity.PALE_INK : ChromeInk.Polarity.DARK_INK;
    }

    /**
     * Which ink the terminal's text takes on {@code ground}, like the chrome's own polarity:
     * {@code current} holds unless the other ink beats it by a clear margin. Measured with the
     * extremes, white and black, so the answer is the ground's and not the recipe's.
     *
     * <p>A polarity short of {@code target} gives way when the other reads
     * {@link ChromeInk#POLARITY_FLIP_MARGIN} better; one that meets it holds until the other reads
     * {@link #MARKED_POLARITY_MARGIN} better. Either way the losing side has to win by a factor,
     * so a ground near the crossover — where both inks read about the same — keeps whichever the
     * terminal already wears, and a re-sampled wallpaper cannot flap the palette. The answer is
     * stable: asked again with its own answer as {@code current}, it gives the same one.
     */
    @NonNull
    @VisibleForTesting
    public static ChromeInk.Polarity inkPolarity(@ColorInt int ground, double target,
                                          @NonNull ChromeInk.Polarity current) {
        int surface = OnGlass.opaque(ground);
        double pale = contrastRatio(Color.WHITE, surface);
        double darkInk = contrastRatio(Color.BLACK, surface);
        boolean holdingPale = current == ChromeInk.Polarity.PALE_INK;
        double held = holdingPale ? pale : darkInk;
        double other = holdingPale ? darkInk : pale;
        double margin = held >= target ? MARKED_POLARITY_MARGIN : ChromeInk.POLARITY_FLIP_MARGIN;
        if (other < held * margin) return current;
        return holdingPale ? ChromeInk.Polarity.DARK_INK : ChromeInk.Polarity.PALE_INK;
    }

    /** Whether glass grounds use the glass floors; on while the terminal Opacity evens the panes out, set by the host. */
    private static volatile boolean sGlassFloors = true;

    /**
     * Glass floors (ADR 0014) apply only while the even-out stage is on: they are safe on a
     * bounded band and not on the unbounded mean ground, and the switch exists to compare with
     * today. On by default; the host sets it from the switch before every palette build.
     */
    public static void setGlassFloors(boolean on) {
        sGlassFloors = on;
    }

    /** The theme roles the recipe palettes read, as a comparable key for a cache of ceilings. */
    @NonNull
    public static int[] seedsKey(@NonNull Context context) {
        Seeds seeds = Seeds.of(context);
        return new int[] {seeds.surface, seeds.onSurface, seeds.primary, seeds.error};
    }

    /**
     * The ground limits the even-out stage works to for {@code level}, one per ink polarity
     * (index 0 pale, 1 dark), from the level's recipe palette in each polarity: built on a
     * nominal extreme glass so no wallpaper enters, and never from the band-solved palette, so
     * the palette cannot feed back into the band it is solved against.
     */
    @NonNull
    public static com.termux.app.chrome.EvenOut.Ceiling[] evenOutCeilings(
            @NonNull Context context, @NonNull TerminalContrastLevel level) {
        Seeds seeds = Seeds.of(context);
        return new com.termux.app.chrome.EvenOut.Ceiling[] {
            com.termux.app.chrome.EvenOut.ceiling(build(seeds, level, 0xFF0A0A0A, null),
                ChromeInk.Polarity.PALE_INK, level),
            com.termux.app.chrome.EvenOut.ceiling(build(seeds, level, 0xFFF5F5F5, null),
                ChromeInk.Polarity.DARK_INK, level),
        };
    }

    /** The ink a built palette wears, read off its background the way {@code mode} is. */
    @NonNull
    public static ChromeInk.Polarity polarityOf(@NonNull Properties palette) {
        double tone = Hct.fromInt(Color.parseColor(palette.getProperty("background"))).getTone();
        return tone < 50d ? ChromeInk.Polarity.PALE_INK : ChromeInk.Polarity.DARK_INK;
    }

    /**
     * What the terminal last built against, kept in memory for a rebuild with no activity to
     * measure it, and in a small preferences file of its own so a cold start builds on it too: the
     * first palette after a launch is built before any pane has been sampled, and building it on
     * the nominal glass flipped it one way and then the other, which a program following the
     * mode (2031) saw as two theme switches. A file of its own, not the app's preferences, so the
     * fresh-install test that reads those is not disturbed by it.
     *
     * <p>One for each mode: dark's pale ink, held on after the flip, left light windows a dark
     * palette for good where nothing measures them again (an opaque Look, no wallpaper access).
     */
    private static final class LastGround {
        @ColorInt final int ground;
        @Nullable final ChromeInk.Polarity polarity;

        LastGround(@ColorInt int ground, @Nullable ChromeInk.Polarity polarity) {
            this.ground = ground;
            this.polarity = polarity;
        }
    }

    private static final String GROUND_PREFS = "terminal_ground";
    // Keys end in the mode. Those of older builds do not, and are not read: they may be the other mode's.
    private static final String GROUND_KEY = "ground_";
    private static final String GROUND_POLARITY_KEY = "polarity_";

    /** Null until read from the file or first recorded. */
    @Nullable private static volatile LastGround sLastDayGround;
    @Nullable private static volatile LastGround sLastNightGround;

    /**
     * Records the ground the live palette was built against and the ink it chose, in memory and
     * — when it moved — on disk. The day/night flip rebuilds the export from the application,
     * where no pane can be measured, and a cold start builds before one is; both build on this
     * rather than on the palette's own background or the nominal glass.
     */
    public static void rememberGround(@NonNull Context context, @ColorInt int ground,
                                      @Nullable ChromeInk.Polarity polarity) {
        LastGround previous = lastGround(context);
        if (previous.ground == ground && previous.polarity == polarity) return;
        boolean night = isNight(context);
        keepInMemory(night, new LastGround(ground, polarity));
        try {
            groundPrefs(context).edit()
                .putInt(GROUND_KEY + mode(night), ground)
                .putString(GROUND_POLARITY_KEY + mode(night), polarity == null ? null : polarity.name())
                .apply();
        } catch (RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Cannot store the terminal ground", e);
        }
    }

    /** The ground last recorded, before or since a restart; transparent when none ever was. */
    @ColorInt
    public static int lastGroundColor(@NonNull Context context) {
        return lastGround(context).ground;
    }

    /** The ink last recorded with {@link #lastGroundColor}; null when none ever was. */
    @Nullable
    public static ChromeInk.Polarity lastGroundPolarity(@NonNull Context context) {
        return lastGround(context).polarity;
    }

    /** The last ground in the mode {@code context} is in. */
    @NonNull
    private static LastGround lastGround(@NonNull Context context) {
        boolean night = isNight(context);
        LastGround last = night ? sLastNightGround : sLastDayGround;
        if (last != null) return last;
        last = loadGround(context, mode(night));
        keepInMemory(night, last);
        return last;
    }

    private static void keepInMemory(boolean night, @NonNull LastGround ground) {
        if (night) sLastNightGround = ground;
        else sLastDayGround = ground;
    }

    @NonNull
    private static String mode(boolean night) {
        return night ? "night" : "day";
    }

    private static boolean isNight(@NonNull Context context) {
        return (context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
            == Configuration.UI_MODE_NIGHT_YES;
    }

    @NonNull
    private static LastGround loadGround(@NonNull Context context, @NonNull String mode) {
        try {
            android.content.SharedPreferences prefs = groundPrefs(context);
            ChromeInk.Polarity polarity = null;
            String name = prefs.getString(GROUND_POLARITY_KEY + mode, null);
            if (name != null) {
                try {
                    polarity = ChromeInk.Polarity.valueOf(name);
                } catch (IllegalArgumentException ignored) {
                    // A name from a build that called it something else: no ink to keep.
                }
            }
            return new LastGround(prefs.getInt(GROUND_KEY + mode, Color.TRANSPARENT), polarity);
        } catch (RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Cannot read the terminal ground", e);
            return new LastGround(Color.TRANSPARENT, null);
        }
    }

    @NonNull
    private static android.content.SharedPreferences groundPrefs(@NonNull Context context) {
        Context app = context.getApplicationContext();
        return (app != null ? app : context).getSharedPreferences(GROUND_PREFS,
            Context.MODE_PRIVATE);
    }

    /** Drops the in-memory copy so the next read comes from the file, as after a restart. */
    @VisibleForTesting
    static void forgetGroundInMemory() {
        sLastDayGround = null;
        sLastNightGround = null;
    }

    /**
     * {@link #createPaletteSet(Context, TerminalContrastLevel)} with the active palette built on
     * the last ground {@link #rememberGround} recorded, wearing the ink recorded with it: that
     * ground was the band's worst end for that ink, and judging the ink again there would hand
     * the files the other polarity than the terminal wears. In the dark theme of {@code context}
     * the panes wear pale ink whatever ink was recorded ({@link TerminalSurfacePolicy#trmxWindowInk}),
     * as the activity's own build does.
     */
    @NonNull
    public static PaletteSet createPaletteSetOnLastGround(@NonNull Context context,
                                                          @NonNull TerminalContrastLevel level) {
        LastGround last = lastGround(context);
        ChromeInk.Polarity ink = TerminalSurfacePolicy.trmxWindowInk(isNight(context), last.polarity);
        return createPaletteSet(context, level,
            create(context, level, last.ground, ink, ink != null));
    }

    /**
     * The legibility floor on the background, per slot, read from {@link LegibilityPairs}.
     *
     * <p>Not every ANSI slot is text. Black and white are what a TUI fills a panel with, and a floor
     * that treats them as glyph colours lifts both to the same mid tone as everything else — which is
     * how ANSI black stopped being dark and started matching bright black. So slots 0, 7 and 15 have
     * no background row — bright white is a fill exactly as much as white is, and holding it to a text
     * ratio is what used to drag it down into the dark end of the neutral ladder; they are held
     * against each other instead (the panel rows of the table). Slot 8 is dim text and takes the
     * level's own dim ratio ({@link TerminalContrastLevel#dimRatio}): a fixed 3.0:1 at every level
     * held Softer's and Harder's grey to Default's contrast, so Contrast barely moved it. Its tone
     * ({@link TerminalContrastLevel#dimToneDark}) keeps it from brightening into ordinary text. The
     * rest take the level's ratio.
     */
    @VisibleForTesting
    static double ansiFloor(int slot, @NonNull TerminalContrastLevel level) {
        return LegibilityPairs.backgroundFloor(slot, level);
    }

    /** {@link #ansiFloor(int, TerminalContrastLevel)} on glass or off it. */
    static double ansiFloor(int slot, @NonNull TerminalContrastLevel level, boolean glass) {
        return LegibilityPairs.backgroundFloor(slot, level, glass);
    }

    /**
     * ANSI white's recipe tone on a dark palette. It used to be 80, which left no tone for red and
     * blue that read both on the dark background and on this white; the pass below raises it
     * further where a level's floors ask for it.
     */
    private static final double WHITE_TONE_DARK = 88d;

    /** How far up the ladder ANSI white may rise to leave the panel inks room, in HCT tone. */
    public static final double WHITE_TONE_MAX = 98d;

    /**
     * The pair-table pass over the sixteen slots, in place.
     *
     * <p>Neutrals first. ANSI white starts at its recipe tone and rises only as far as black, red
     * and blue need to read on it at {@link LegibilityPairs#PANEL_INK_FLOOR}: the accents are held
     * to the background at the level's ratio, so on a dark ground they cannot go darker than the
     * background floor allows, and the white they sit on has to go up to meet them. Bright white
     * stays above white. The accents are then searched: red and blue for the tone nearest their
     * recipe tone that satisfies every pair they appear in; the other accents, and the bright
     * ones, only need the background and take the level's ordinary search.
     *
     * <p>When no tone satisfies both pairs the panel wins (ADR 0014): white goes to the top of its
     * range and red and blue take the best background ratio that still reads on it, so a dialog
     * box is never unreadable at any level. When the background floor cannot be reached
     * at all in the window — any accent on a mid-tone wallpaper at 4.5:1 — it drops out of the
     * search and the panel pair is met with the best background ratio left.
     */
    @VisibleForTesting
    static void applyAnsiContrastFloor(@NonNull Properties props, @ColorInt int background,
                                       @NonNull TerminalContrastLevel level) {
        applyAnsiContrastFloor(props, background, level, false);
    }

    /**
     * {@link #applyAnsiContrastFloor(Properties, int, TerminalContrastLevel)} on glass or off it.
     * On glass (ADR 0014) the normal accents hold {@code glassAnsiRatio}, every ink may move
     * {@link TerminalContrastLevel#glassToneReach()} (the ink, not the ground, absorbs the
     * difference), and the grey may rise to {@code glassDimToneMax} (fall to 100 minus it for a
     * dark ink). Red and blue are held by the panel pair first: where both pairs cannot hold the
     * existing fallback gives the ground the best ratio the panel leaves, which is the best
     * effort the decision asks for.
     */
    static void applyAnsiContrastFloor(@NonNull Properties props, @ColorInt int background,
                                       @NonNull TerminalContrastLevel level, boolean glass) {
        double reach = glass ? level.glassToneReach() : level.toneReach;
        Hct white = Hct.fromInt(Color.parseColor(props.getProperty("color7")));
        // No white that fits both pairs: go as high as the ladder allows, which leaves the panel
        // inks the most background contrast they can have while they still read on it.
        int whiteColor = Hct.from(white.getHue(), white.getChroma(),
            Math.max(white.getTone(), WHITE_TONE_MAX)).toInt();
        for (double tone = white.getTone(); tone <= WHITE_TONE_MAX; tone++) {
            int candidate = Hct.from(white.getHue(), white.getChroma(), tone).toInt();
            if (panelAccentsFit(props, background, level, candidate, glass)) {
                whiteColor = candidate;
                break;
            }
        }
        props.setProperty("color7", hex(whiteColor));
        Hct brightWhite = Hct.fromInt(Color.parseColor(props.getProperty("color15")));
        double whiteTone = Hct.fromInt(whiteColor).getTone();
        if (brightWhite.getTone() < whiteTone + 2d) {
            props.setProperty("color15", hex(Hct.from(brightWhite.getHue(), brightWhite.getChroma(),
                Math.min(100d, whiteTone + 2d)).toInt()));
        }

        for (int slot = 1; slot < 16; slot++) {
            double floor = ansiFloor(slot, level, glass);
            if (floor <= 0d) continue;
            String key = "color" + slot;
            int color = Color.parseColor(props.getProperty(key));
            boolean dimText = slot == 8;
            double onWhite = LegibilityPairs.onWhiteFloor(slot);
            if (onWhite > 0d) {
                int fitted = panelTone(color, background, floor, whiteColor, onWhite, reach,
                    false);
                if (fitted != 0) {
                    props.setProperty(key, hex(fitted));
                    continue;
                }
            }
            if (dimText && glass) {
                // The grey's window on glass is its own cap, not the recipe tone plus a reach.
                boolean paleInk = Hct.fromInt(Color.parseColor(props.getProperty("background")))
                    .getTone() < 50d;
                props.setProperty(key, hex(contrastTone(color, background, floor, 100d,
                    paleInk ? DIM_TONE_MIN : Math.max(DIM_TONE_MIN, 100d - level.glassDimToneMax),
                    paleInk ? level.glassDimToneMax : ACCENT_TONE_MAX, 0d)));
                continue;
            }
            props.setProperty(key, hex(contrastTone(color, background, floor, reach,
                dimText ? DIM_TONE_MIN : ACCENT_TONE_MIN, ACCENT_TONE_MAX,
                dimText ? 0d : ACCENT_CHROMA_KEPT)));
        }
    }

    /** Whether every panel ink has a tone satisfying both its pairs with {@code white} as slot 7. */
    private static boolean panelAccentsFit(@NonNull Properties props, @ColorInt int background,
                                           @NonNull TerminalContrastLevel level, @ColorInt int white,
                                           boolean glass) {
        for (int slot = 1; slot <= 6; slot++) {
            double onWhite = LegibilityPairs.onWhiteFloor(slot);
            if (onWhite <= 0d) continue;
            if (panelTone(Color.parseColor(props.getProperty("color" + slot)), background,
                ansiFloor(slot, level, glass), white, onWhite,
                glass ? level.glassToneReach() : level.toneReach, true) == 0) {
                return false;
            }
        }
        return true;
    }

    /**
     * The tone of {@code color}, nearest where it stands, that reads at {@code groundFloor} on the
     * background and at {@code whiteFloor} on {@code white}; 0 (never a valid opaque colour) when
     * none does. Searched in the window {@link #contrastTone} uses. When no tone meets both, the
     * panel wins (ADR 0014): the tone with the best background ratio among those that read on
     * white is taken. Harder over very dark glass is that case — 6:1 on a tone-10 ground and 3:1
     * on white would need a white brighter than white. {@code strict} asks only whether both can
     * be met, for the search that places white, and answers none instead.
     */
    @ColorInt
    private static int panelTone(@ColorInt int color, @ColorInt int background, double groundFloor,
                                 @ColorInt int white, double whiteFloor, double reach,
                                 boolean strict) {
        Hct source = Hct.fromInt(color);
        int from = (int) Math.ceil(Math.max(ACCENT_TONE_MIN, source.getTone() - reach));
        int to = (int) Math.floor(Math.min(ACCENT_TONE_MAX, source.getTone() + reach));
        int best = 0;
        double bestDistance = Double.MAX_VALUE;
        int bestOnGround = 0;
        double bestGroundRatio = 0d;
        boolean groundReachable = false;
        for (int tone = from; tone <= to; tone++) {
            int candidate = Hct.from(source.getHue(), source.getChroma(), tone).toInt();
            if (Hct.fromInt(candidate).getChroma() < source.getChroma() * ACCENT_CHROMA_KEPT) continue;
            double onGround = contrastRatio(candidate, background);
            boolean readsOnWhite = contrastRatio(candidate, white) >= whiteFloor;
            if (onGround >= groundFloor) {
                groundReachable = true;
                if (readsOnWhite) {
                    double distance = Math.abs(tone - source.getTone());
                    if (distance < bestDistance) {
                        bestDistance = distance;
                        best = candidate;
                    }
                }
            } else if (readsOnWhite && onGround > bestGroundRatio) {
                bestGroundRatio = onGround;
                bestOnGround = candidate;
            }
        }
        if (best != 0) return best;
        return strict && groundReachable ? 0 : bestOnGround;
    }

    /**
     * The sixteen ANSI slots as one Material 3 tonal system, with no {@code Context} in sight.
     *
     * <p>Every accent slot is the same colour three ways: the theme's own chroma, a tone band chosen
     * by the background, and a hue that is the canonical ANSI anchor pulled toward the theme. That is
     * what makes the set read as one palette rather than six borrowed accents — the older derivation
     * blended fixed 2014 Material anchors toward the roles, which ignored the wallpaper's chroma
     * entirely and left every terminal with the same neon green.
     *
     * <p>{@code redHue} is passed in rather than taken from {@link #ANSI_HUE_ANCHORS} so a theme that
     * carries an error role can spend it here: red is the one ANSI slot Material already has an
     * opinion about.
     */
    @NonNull
    @VisibleForTesting
    static Properties ansiSlots(double sourceHue, double sourceChroma, double redHue,
                                double neutralHue, double neutralChroma, boolean dark) {
        return ansiSlots(sourceHue, sourceChroma, redHue, neutralHue, neutralChroma, dark,
            TerminalContrastLevel.DEFAULT);
    }

    /** As above, with the accent chroma band and tones the level's recipe asks for. */
    @NonNull
    @VisibleForTesting
    static Properties ansiSlots(double sourceHue, double sourceChroma, double redHue,
                                double neutralHue, double neutralChroma, boolean dark,
                                @NonNull TerminalContrastLevel level) {
        Properties slots = new Properties();
        double chroma = level.accentChroma(sourceChroma);
        double normalTone = dark ? level.normalToneDark : level.normalToneLight;
        double brightTone = dark ? level.brightToneDark : level.brightToneLight;
        for (int slot = 1; slot <= 6; slot++) {
            double hue = harmonizeHue(slot == 1 ? redHue : ANSI_HUE_ANCHORS[slot - 1], sourceHue);
            slots.setProperty("color" + slot, hex(Hct.from(hue, chroma, normalTone).toInt()));
            slots.setProperty("color" + (slot + 8), hex(Hct.from(hue, chroma, brightTone).toInt()));
        }
        // One ladder, both modes: black, bright black, white, bright white climb in tone whichever
        // way round the background is. The light column used to end at tone 10, which made bright
        // white the darkest neutral of the four and collapsed "black on bright white" into one
        // colour; the accent bands above still flip with the background, the neutrals do not.
        //
        // The hue is the surface's, warmed; the chroma is held inside the neutral band. Tones are
        // untouched by either — the ladder is the ladder whatever colour it is made of.
        double warm = warmNeutralHue(neutralHue);
        double neutral = warmNeutralChroma(neutralChroma);
        slots.setProperty("color0", hex(Hct.from(warm, neutral, 25d).toInt()));
        // The dim text follows the level: toward the ground for Softer, toward the text for
        // Harder. Default keeps the 45 and 50 the ladder always had.
        slots.setProperty("color8", hex(Hct.from(warm, neutral,
            dark ? level.dimToneDark : level.dimToneLight).toInt()));
        slots.setProperty("color7", hex(Hct.from(warm, neutral, dark ? WHITE_TONE_DARK : 75d).toInt()));
        slots.setProperty("color15", hex(Hct.from(warm, neutral, dark ? 96d : 92d).toInt()));
        return slots;
    }

    /**
     * {@code surfaceHue} leaning toward {@link #NEUTRAL_WARM_HUE}: halfway there, at most
     * {@link #NEUTRAL_MAX_ROTATION}. A surface already at the warm hue does not move at all.
     */
    @VisibleForTesting
    static double warmNeutralHue(double surfaceHue) {
        return blendHue(surfaceHue, NEUTRAL_WARM_HUE, NEUTRAL_MAX_ROTATION);
    }

    /** {@code chroma} inside the neutral band — raised to the floor, held under the ceiling. */
    @VisibleForTesting
    static double warmNeutralChroma(double chroma) {
        return Math.max(NEUTRAL_CHROMA_MIN, Math.min(NEUTRAL_CHROMA_MAX, chroma));
    }

    /** {@code color} rebuilt as a warm neutral: the nudged hue and band chroma at its own tone. */
    @ColorInt
    private static int warmNeutral(@ColorInt int color, double surfaceHue) {
        Hct source = Hct.fromInt(color);
        return Hct.from(warmNeutralHue(surfaceHue), warmNeutralChroma(source.getChroma()),
            source.getTone()).toInt();
    }

    /**
     * {@code anchor} rotated toward {@code source} by half the angle between them, at most 15°.
     *
     * <p>The rule and both numbers are Material's {@code Blend.harmonize}, applied to the hue alone:
     * the slot keeps the chroma and tone this palette assigns it, and only its hue is pulled into the
     * theme. Halving the distance is what makes the pull proportional — a hue already near the
     * theme's barely moves, a hue on the far side moves the full 15° and no further, so a green stays
     * a green.
     */
    @VisibleForTesting
    static double harmonizeHue(double anchor, double source) {
        return blendHue(anchor, source, HARMONIZE_MAX_ROTATION);
    }

    /** {@code anchor} rotated halfway toward {@code source}, capped at {@code maxRotation}. */
    private static double blendHue(double anchor, double source, double maxRotation) {
        double rotation = Math.min(differenceDegrees(anchor, source) * 0.5d, maxRotation);
        return sanitizeDegrees(anchor + rotation * rotationDirection(anchor, source));
    }

    /** Shortest angle between two hues, 0–180. */
    private static double differenceDegrees(double first, double second) {
        return 180d - Math.abs(Math.abs(first - second) - 180d);
    }

    /** {@code +1} to reach {@code to} by increasing {@code from}, {@code -1} by decreasing it. */
    private static double rotationDirection(double from, double to) {
        return sanitizeDegrees(to - from) <= 180d ? 1d : -1d;
    }

    private static double sanitizeDegrees(double degrees) {
        double wrapped = degrees % 360d;
        return wrapped < 0d ? wrapped + 360d : wrapped;
    }

    /**
     * The whole export: the active palette plus a dark and a light one.
     *
     * <p>Both halves are the same derivation as the opaque active one, run against a configuration context
     * with the {@code UI_MODE_NIGHT_*} bits forced and re-themed with the activity's own DayNight
     * theme — the trick {@code TermuxApplication}'s background refresh already uses. Dynamic colours
     * are pure resource qualifiers ({@code values-v31} / {@code values-night-v31}), so a forced
     * configuration resolves the other mode's roles exactly as the activity would in it; no activity
     * and no recreation is involved. The halves are measured on their own backgrounds: a mode file
     * says what that mode's palette is, so it never takes the polarity a translucent pane's ground
     * gave the active one.
     *
     * <p>The active roles are the caller's theme's, unless the ground flipped the palette to the
     * other polarity: then they are the other mode's roles, from the same forced-mode context, so
     * a file that says {@code mode=light} also hands a tool light roles to pair with the light
     * terminal colours, rather than the dark theme's.
     *
     * <p>Must run on a thread that may resolve theme attributes and resources — in practice the main
     * thread, like every other {@link #create} call.
     */
    @NonNull
    public static PaletteSet createPaletteSet(@NonNull Context context,
                                              @NonNull TerminalContrastLevel level) {
        return createPaletteSet(context, level, create(context, level));
    }

    /**
     * As {@link #createPaletteSet(Context, TerminalContrastLevel)}, for a caller that has already
     * built the active terminal palette and handed it to the terminal — the exported files then
     * describe exactly the colours the sessions took, rather than a second derivation of them.
     */
    @NonNull
    public static PaletteSet createPaletteSet(@NonNull Context context,
                                              @NonNull TerminalContrastLevel level,
                                              @NonNull Properties activeTerminalProps) {
        Properties active = createMaterialRoleProperties(context, activeTerminalProps, level);
        Configuration base = context.getResources().getConfiguration();
        int flippedMode = flippedNightMode(context, activeTerminalProps);
        return PaletteSet.of(
            activeRoles(context, base, level, activeTerminalProps, flippedMode, active),
            paletteForNightMode(context, base, level, Configuration.UI_MODE_NIGHT_YES),
            paletteForNightMode(context, base, level, Configuration.UI_MODE_NIGHT_NO));
    }

    /**
     * As {@link #createPaletteSet(Context, TerminalContrastLevel, Properties)}, split for the UI
     * thread: the active palette, which reads the caller's own theme, is built here; the two
     * forced-mode palettes, which only feed the exported files, are built when the returned source
     * runs on the export thread. They resolve their attributes through a configuration context and
     * theme that the source creates and only that thread ever touches, the way the application's
     * night-flip export already builds all three, from a snapshot of the caller's configuration
     * taken here — so the files say exactly what the single-thread build would have said.
     *
     * <p>A flipped palette's active roles come from a forced-mode context too, so they are built
     * on the export thread with the halves; the theme's own roles are still built here, as the
     * answer if that mode cannot be derived.
     */
    @NonNull
    public static java.util.concurrent.Callable<PaletteSet> paletteSetSource(
        @NonNull Context context, @NonNull TerminalContrastLevel level,
        @NonNull Properties activeTerminalProps) {
        Properties active = createMaterialRoleProperties(context, activeTerminalProps, level);
        Configuration base = new Configuration(context.getResources().getConfiguration());
        Context application = context.getApplicationContext();
        int flippedMode = flippedNightMode(context, activeTerminalProps);
        Properties terminal = new Properties();
        terminal.putAll(activeTerminalProps);
        return () -> PaletteSet.of(
            activeRoles(application, base, level, terminal, flippedMode, active),
            paletteForNightMode(application, base, level, Configuration.UI_MODE_NIGHT_YES),
            paletteForNightMode(application, base, level, Configuration.UI_MODE_NIGHT_NO));
    }

    /**
     * The {@code UI_MODE_NIGHT_*} whose roles describe {@code terminal}, or 0 when it wears the
     * polarity of {@code context}'s theme. Reads the caller's theme, so it runs where the caller
     * does.
     */
    private static int flippedNightMode(@NonNull Context context, @NonNull Properties terminal) {
        ChromeInk.Polarity worn = polarityOf(terminal);
        ChromeInk.Polarity natural = naturalPolarity(materialColor(context,
            com.google.android.material.R.attr.colorSurface, R.color.termux_surface_base));
        if (worn == natural) return 0;
        return worn == ChromeInk.Polarity.PALE_INK
            ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO;
    }

    /**
     * The active role set: {@code ownRoles}, the caller's theme around {@code terminal}, unless the
     * palette flipped ({@code flippedMode} non-zero) — then that mode's roles around the same
     * terminal keys, or {@code ownRoles} again if that mode cannot be derived.
     */
    @NonNull
    private static Properties activeRoles(@NonNull Context context, @NonNull Configuration base,
                                          @NonNull TerminalContrastLevel level,
                                          @NonNull Properties terminal, int flippedMode,
                                          @NonNull Properties ownRoles) {
        if (flippedMode == 0) return ownRoles;
        try {
            return createMaterialRoleProperties(forcedModeContext(context, base, flippedMode),
                terminal, level);
        } catch (RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG,
                "Cannot derive the roles for uiMode night " + flippedMode, e);
            return ownRoles;
        }
    }

    /**
     * {@code context} with {@code nightMode} forced onto {@code base}, in the activity's theme —
     * and in the app-only picture's colours while the activity wears them, which the bare theme
     * would resolve from Android's wallpaper instead.
     */
    @NonNull
    private static Context forcedModeContext(@NonNull Context context,
                                             @NonNull Configuration base, int nightMode) {
        Configuration configuration = new Configuration(base);
        configuration.uiMode = (configuration.uiMode & ~Configuration.UI_MODE_NIGHT_MASK) | nightMode;
        return com.termux.app.theme.AppOnlyWallpaperColors.wrap(new ContextThemeWrapper(
            context.createConfigurationContext(configuration),
            R.style.Theme_TermuxActivity_DayNight_NoActionBar));
    }

    /**
     * The export as it would be with {@code nightMode} forced onto {@code base}, or {@code null} if
     * that failed. The new contexts are confined to the calling thread.
     */
    @Nullable
    private static Properties paletteForNightMode(@NonNull Context context,
                                                  @NonNull Configuration base,
                                                  @NonNull TerminalContrastLevel level,
                                                  int nightMode) {
        try {
            Context themed = forcedModeContext(context, base, nightMode);
            return createMaterialRoleProperties(themed, create(themed, level), level);
        } catch (RuntimeException e) {
            // A palette for the mode the user is not in is worth having, never worth failing the
            // refresh for: the active one is what the terminal is about to wear.
            Logger.logStackTraceWithMessage(LOG_TAG,
                "Cannot derive the palette for uiMode night " + nightMode, e);
            return null;
        }
    }

    /**
     * Role properties around an already-built terminal palette.
     *
     * <p>The palette is passed in rather than rebuilt so the exported files describe exactly the colours
     * the terminal was given, and so the caller pays for one HCT search instead of two.
     *
     * <p>This is where {@code contrast_level} lives. It is a description of the palette, not a colour
     * in it, so it is carried alongside the terminal properties rather than inside them.
     */
    @NonNull
    public static Properties createMaterialRoleProperties(@NonNull Context context,
                                                          @NonNull Properties terminalProps,
                                                          @NonNull TerminalContrastLevel level) {
        Properties props = new Properties();

        putMaterialColor(props, "primary", context, androidx.appcompat.R.attr.colorPrimary,
            R.color.termux_primary);
        putMaterialColor(props, "on_primary", context, com.google.android.material.R.attr.colorOnPrimary,
            R.color.termux_on_primary);
        putMaterialColor(props, "secondary", context, com.google.android.material.R.attr.colorSecondary,
            R.color.termux_secondary);
        putMaterialColor(props, "on_secondary", context, com.google.android.material.R.attr.colorOnSecondary,
            R.color.termux_on_secondary);
        putMaterialColor(props, "tertiary", context, com.google.android.material.R.attr.colorTertiary,
            R.color.termux_primary);
        putMaterialColor(props, "on_tertiary", context, com.google.android.material.R.attr.colorOnTertiary,
            R.color.termux_on_primary);
        putMaterialColor(props, "error", context, androidx.appcompat.R.attr.colorError,
            R.color.termux_error);
        putMaterialColor(props, "on_error", context, com.google.android.material.R.attr.colorOnError,
            R.color.termux_surface_base);
        putMaterialColor(props, "error_container", context, com.google.android.material.R.attr.colorErrorContainer,
            R.color.termux_error_container);
        // The "on-" partner of every container this exports. Without them a theme cannot draw a
        // filled chip with guaranteed contrast — it has to borrow an accent role, which is why the
        // bundled prompt was painting a virtualenv in the error colours.
        putMaterialColor(props, "on_error_container", context,
            com.google.android.material.R.attr.colorOnErrorContainer, R.color.termux_error);
        putMaterialColor(props, "primary_container", context,
            com.google.android.material.R.attr.colorPrimaryContainer, R.color.termux_primary);
        putMaterialColor(props, "on_primary_container", context,
            com.google.android.material.R.attr.colorOnPrimaryContainer, R.color.termux_on_primary);
        putMaterialColor(props, "secondary_container", context,
            com.google.android.material.R.attr.colorSecondaryContainer, R.color.termux_secondary);
        putMaterialColor(props, "on_secondary_container", context,
            com.google.android.material.R.attr.colorOnSecondaryContainer, R.color.termux_on_secondary);
        putMaterialColor(props, "tertiary_container", context,
            com.google.android.material.R.attr.colorTertiaryContainer, R.color.termux_primary);
        putMaterialColor(props, "on_tertiary_container", context,
            com.google.android.material.R.attr.colorOnTertiaryContainer, R.color.termux_on_primary);
        putMaterialColor(props, "outline", context, com.google.android.material.R.attr.colorOutline,
            R.color.termux_on_surface_variant);
        putMaterialColor(props, "surface", context, com.google.android.material.R.attr.colorSurface,
            R.color.termux_surface_base);
        putMaterialColor(props, "surface_variant", context, com.google.android.material.R.attr.colorSurfaceVariant,
            R.color.termux_surface_panel);
        putMaterialColor(props, "surface_container", context, com.google.android.material.R.attr.colorSurfaceContainer,
            R.color.termux_surface_panel);
        putMaterialColor(props, "surface_container_high", context, com.google.android.material.R.attr.colorSurfaceContainerHigh,
            R.color.termux_surface_panel_high);
        putMaterialColor(props, "surface_container_highest", context, com.google.android.material.R.attr.colorSurfaceContainerHighest,
            R.color.termux_surface_panel_highest);
        putMaterialColor(props, "on_surface", context, com.google.android.material.R.attr.colorOnSurface,
            R.color.termux_on_surface);
        putMaterialColor(props, "on_surface_variant", context, com.google.android.material.R.attr.colorOnSurfaceVariant,
            R.color.termux_on_surface_variant);
        putMaterialColor(props, "outline_variant", context, com.google.android.material.R.attr.colorOutlineVariant,
            R.color.termux_outline_variant);

        // The rest of noctalia's 48-role set. Material Components 1.12.0 defines all of these
        // attributes on its own M3 themes, but a theme that does not derive from one of those
        // (or an old dynamic-color theme) can leave any of them unresolved; MaterialColors.getColor
        // then hands back the sentinel below instead of throwing, and we fall back to the nearest
        // role already in this map rather than to a made-up app resource, so the exported file is
        // always complete even off such a theme.
        putRoleColor(props, "primary_fixed", context,
            com.google.android.material.R.attr.colorPrimaryFixed, "primary_container");
        putRoleColor(props, "primary_fixed_dim", context,
            com.google.android.material.R.attr.colorPrimaryFixedDim, "primary");
        putRoleColor(props, "on_primary_fixed", context,
            com.google.android.material.R.attr.colorOnPrimaryFixed, "on_primary_container");
        putRoleColor(props, "on_primary_fixed_variant", context,
            com.google.android.material.R.attr.colorOnPrimaryFixedVariant, "on_primary_container");
        putRoleColor(props, "secondary_fixed", context,
            com.google.android.material.R.attr.colorSecondaryFixed, "secondary_container");
        putRoleColor(props, "secondary_fixed_dim", context,
            com.google.android.material.R.attr.colorSecondaryFixedDim, "secondary");
        putRoleColor(props, "on_secondary_fixed", context,
            com.google.android.material.R.attr.colorOnSecondaryFixed, "on_secondary_container");
        putRoleColor(props, "on_secondary_fixed_variant", context,
            com.google.android.material.R.attr.colorOnSecondaryFixedVariant, "on_secondary_container");
        putRoleColor(props, "tertiary_fixed", context,
            com.google.android.material.R.attr.colorTertiaryFixed, "tertiary_container");
        putRoleColor(props, "tertiary_fixed_dim", context,
            com.google.android.material.R.attr.colorTertiaryFixedDim, "tertiary");
        putRoleColor(props, "on_tertiary_fixed", context,
            com.google.android.material.R.attr.colorOnTertiaryFixed, "on_tertiary_container");
        putRoleColor(props, "on_tertiary_fixed_variant", context,
            com.google.android.material.R.attr.colorOnTertiaryFixedVariant, "on_tertiary_container");
        putRoleColor(props, "surface_dim", context,
            com.google.android.material.R.attr.colorSurfaceDim, "surface");
        putRoleColor(props, "surface_bright", context,
            com.google.android.material.R.attr.colorSurfaceBright, "surface");
        putRoleColor(props, "surface_container_lowest", context,
            com.google.android.material.R.attr.colorSurfaceContainerLowest, "surface");
        putRoleColor(props, "surface_container_low", context,
            com.google.android.material.R.attr.colorSurfaceContainerLow, "surface");
        putRoleColor(props, "background", context,
            android.R.attr.colorBackground, "surface");
        putRoleColor(props, "on_background", context,
            com.google.android.material.R.attr.colorOnBackground, "on_surface");
        putRoleColor(props, "inverse_surface", context,
            com.google.android.material.R.attr.colorSurfaceInverse, "on_surface");
        putRoleColor(props, "inverse_on_surface", context,
            com.google.android.material.R.attr.colorOnSurfaceInverse, "surface");
        putRoleColor(props, "inverse_primary", context,
            com.google.android.material.R.attr.colorPrimaryInverse, "primary");
        // Not theme attributes: noctalia expects a literal black for both regardless of contrast.
        props.setProperty("shadow", "#000000");
        props.setProperty("scrim", "#000000");

        props.setProperty("contrast_level", level.value);
        for (String key : terminalProps.stringPropertyNames()) {
            props.setProperty("terminal_" + key, terminalProps.getProperty(key));
        }

        addDerivedKeys(props);
        return props;
    }

    /**
     * The keys every export carries on top of its roles and {@code terminal_} colours, which must
     * already be in {@code props}: noctalia's names for the terminal palette, and the mode.
     */
    static void addDerivedKeys(@NonNull Properties props) {
        // noctalia's terminal_* names, as byte-identical aliases of the keys already there.
        String[] ansiNames = {"black", "red", "green", "yellow", "blue", "magenta", "cyan", "white"};
        for (int i = 0; i < ansiNames.length; i++) {
            props.setProperty("terminal_normal_" + ansiNames[i], props.getProperty("terminal_color" + i));
            props.setProperty("terminal_bright_" + ansiNames[i], props.getProperty("terminal_color" + (i + 8)));
        }
        props.setProperty("terminal_cursor_text", props.getProperty("terminal_background"));
        props.setProperty("terminal_selection_fg", props.getProperty("on_surface_variant"));
        props.setProperty("terminal_selection_bg", props.getProperty("surface_variant"));

        // dark below tone 50, light at or above it — the same split this class already uses
        // internally via perceivedBrightness, but expressed in HCT tone since that is what the
        // rest of the export is built from.
        double backgroundTone = Hct.fromInt(Color.parseColor(props.getProperty("terminal_background"))).getTone();
        props.setProperty("mode", backgroundTone < 50 ? "dark" : "light");
    }

    /**
     * Write the exported palette files. Takes the finished properties rather than a {@link Context}
     * because this runs on a writer thread: resolving theme attributes and reading resources off the
     * main thread is not safe, so all of that has to have happened before the hand-off.
     *
     * <p>Not a public entry point for a refresh: call
     * {@code ThemeTemplates.exportPaletteAndRunPassAsync}, which owns the one thread these writes and
     * the template pass that follows them share.
     */
    public static void writeMaterialColorFiles(@NonNull Properties props) {
        writeFile(MATERIAL_COLORS_PROPERTIES_PATH, toPropertiesText(props));
        writeFile(MATERIAL_COLORS_SHELL_PATH, toShellExports(props));
    }

    /**
     * The active palette's two files, plus one pair per mode the set actually carries.
     *
     * <p>A set with only an active palette — the from-scheme path, which has one palette by
     * definition — writes only the two active files and leaves any mode files a previous dynamic
     * pass left behind alone: they are stale either way, and deleting a file a user's config may be
     * sourcing is the worse of the two.
     */
    public static void writeMaterialColorFiles(@NonNull PaletteSet palettes) {
        writeMaterialColorFiles(palettes.active());
        if (palettes.hasDark())
            writeModeFiles(MATERIAL_COLORS_DARK_PROPERTIES_PATH, MATERIAL_COLORS_DARK_SHELL_PATH,
                palettes.dark(), PaletteSet.MODE_DARK);
        if (palettes.hasLight())
            writeModeFiles(MATERIAL_COLORS_LIGHT_PROPERTIES_PATH, MATERIAL_COLORS_LIGHT_SHELL_PATH,
                palettes.light(), PaletteSet.MODE_LIGHT);
    }

    private static void writeModeFiles(@NonNull String propertiesPath, @NonNull String shellPath,
                                       @NonNull Properties palette, @NonNull String mode) {
        Properties fixed = withMode(palette, mode);
        writeFile(propertiesPath, toPropertiesText(fixed));
        writeFile(shellPath, toShellExports(fixed));
    }

    /**
     * {@code palette} with {@code mode} stated rather than derived.
     *
     * <p>The mode file says what it is for. The derived value is the same in every ordinary case —
     * the dark palette's background really is dark — but a theme can hand back a light surface under
     * {@code values-night}, and a file named {@code -dark} that says {@code mode=light} is a trap for
     * the config reading it. The palette handed in is not modified: it is the one the caller may
     * still be rendering templates from.
     */
    @NonNull
    @VisibleForTesting
    static Properties withMode(@NonNull Properties palette, @NonNull String mode) {
        Properties copy = new Properties();
        copy.putAll(palette);
        copy.setProperty("mode", mode);
        return copy;
    }

    /**
     * Whether the exported files already say exactly this. Shells watch these files by modification
     * time — the bundled fish config re-sources the palette when it moves — so rewriting identical
     * content is not free: it makes every open shell reload on its next prompt, and re-runs the tmux
     * theme script inside tmux.
     */
    @VisibleForTesting
    static boolean alreadyOnDisk(@NonNull String path, @NonNull String content) {
        java.io.File file = new java.io.File(path);
        byte[] wanted = content.getBytes(StandardCharsets.UTF_8);
        if (!file.isFile() || file.length() != wanted.length) return false;
        // Read raw rather than through FileUtils.readTextFromFile: that joins lines with \n and so
        // drops the trailing newline these files end with, which made every comparison fail and every
        // refresh rewrite identical content.
        try (java.io.InputStream in = new java.io.FileInputStream(file)) {
            byte[] existing = new byte[wanted.length];
            int read = 0;
            while (read < wanted.length) {
                int step = in.read(existing, read, wanted.length - read);
                if (step < 0) return false;
                read += step;
            }
            return in.read() < 0 && java.util.Arrays.equals(existing, wanted);
        } catch (java.io.IOException e) {
            return false;
        }
    }

    /**
     * Every Material role the exported palette is derived from, in a fixed order.
     *
     * <p>The signature has to cover all of them, not just the accents: a wallpaper can move the
     * neutral-variant tones — which is what the bundled prompt fills its slabs with — while leaving
     * primary, secondary and tertiary where they were, and such a change used to read as "unchanged".
     */
    private static final int[] PALETTE_ATTRS = {
        androidx.appcompat.R.attr.colorPrimary,
        com.google.android.material.R.attr.colorOnPrimary,
        com.google.android.material.R.attr.colorPrimaryContainer,
        com.google.android.material.R.attr.colorOnPrimaryContainer,
        com.google.android.material.R.attr.colorSecondary,
        com.google.android.material.R.attr.colorOnSecondary,
        com.google.android.material.R.attr.colorSecondaryContainer,
        com.google.android.material.R.attr.colorOnSecondaryContainer,
        com.google.android.material.R.attr.colorTertiary,
        com.google.android.material.R.attr.colorOnTertiary,
        com.google.android.material.R.attr.colorTertiaryContainer,
        com.google.android.material.R.attr.colorOnTertiaryContainer,
        androidx.appcompat.R.attr.colorError,
        com.google.android.material.R.attr.colorOnError,
        com.google.android.material.R.attr.colorErrorContainer,
        com.google.android.material.R.attr.colorOnErrorContainer,
        com.google.android.material.R.attr.colorSurface,
        com.google.android.material.R.attr.colorSurfaceVariant,
        com.google.android.material.R.attr.colorSurfaceContainer,
        com.google.android.material.R.attr.colorSurfaceContainerHigh,
        com.google.android.material.R.attr.colorSurfaceContainerHighest,
        com.google.android.material.R.attr.colorOnSurface,
        com.google.android.material.R.attr.colorOnSurfaceVariant,
        com.google.android.material.R.attr.colorOutline,
        com.google.android.material.R.attr.colorOutlineVariant,
    };

    /**
     * Cheap fingerprint of the palette this would generate: the resolved role colours plus the
     * contrast level. Attribute lookups only — deliberately not a {@link #create} and a hash of the
     * result, since the point of the fingerprint is to decide whether that work is needed at all.
     */
    public static int signature(@NonNull Context context, @NonNull TerminalContrastLevel level) {
        int result = 17;
        for (int attr : PALETTE_ATTRS) {
            result = 31 * result + MaterialColors.getColor(context, attr, 0);
        }
        // The glass floors follow the terminal Opacity, so crossing 0% must rebuild the palette.
        return 31 * (31 * result + level.ordinal()) + (sGlassFloors ? 1 : 0);
    }

    /**
     * As {@link #signature(Context, TerminalContrastLevel)}, for a palette built on {@code ground}
     * with {@code current} as the ink it wears: the polarity that ground asks for and its tone in
     * {@link #GROUND_TONE_STEP} steps join the fingerprint, so a wallpaper or opacity change that
     * moves what the text stands on rebuilds the palette, and a re-sample of the same wallpaper
     * does not. An opaque ground adds nothing: the palette is measured on its own background.
     */
    public static int signature(@NonNull Context context, @NonNull TerminalContrastLevel level,
                                @ColorInt int ground, @Nullable ChromeInk.Polarity current) {
        return signature(context, level, ground, current, false);
    }

    /**
     * As {@link #signature(Context, TerminalContrastLevel, int, ChromeInk.Polarity)}, with the ink
     * decided by the pane band when {@code decided} is set, as
     * {@link #create(Context, TerminalContrastLevel, int, ChromeInk.Polarity, boolean)} wears it.
     */
    public static int signature(@NonNull Context context, @NonNull TerminalContrastLevel level,
                                @ColorInt int ground, @Nullable ChromeInk.Polarity current,
                                boolean decided) {
        int result = signature(context, level);
        if (Color.alpha(ground) == 0) return result;
        ChromeInk.Polarity natural = naturalPolarity(materialColor(context,
            com.google.android.material.R.attr.colorSurface, R.color.termux_surface_base));
        ChromeInk.Polarity ink = decided && current != null ? current
            : inkPolarity(ground, level.bodyTarget, current != null ? current : natural);
        result = 31 * result + 1 + ink.ordinal();
        return 31 * result + groundToneBucket(ground);
    }

    /** {@code ground}'s tone in {@link #GROUND_TONE_STEP} steps. */
    @VisibleForTesting
    static int groundToneBucket(@ColorInt int ground) {
        return (int) Math.round(Hct.fromInt(OnGlass.opaque(ground)).getTone() / GROUND_TONE_STEP);
    }

    /** WCAG relative-luminance contrast ratio. */
    public static double contrastRatio(@ColorInt int first, @ColorInt int second) {
        double a = luminance(first);
        double b = luminance(second);
        return (Math.max(a, b) + 0.05d) / (Math.min(a, b) + 0.05d);
    }

    /**
     * {@code color} moved along its own HCT tone axis toward {@code target} against
     * {@code surface}, no further than {@code reach} tones from where the recipe put it and never
     * outside {@code [minTone, maxTone]}, and only at tones where it keeps at least
     * {@code minChromaKept} of its own chroma. The nearest tone in that window that meets the target
     * wins; when none does — any colour on a mid-tone wallpaper at 4.5:1 — the one that reads best
     * in the window, and never one that reads worse than the colour already does.
     *
     * <p>The window is what keeps a palette a palette. Chasing an unreachable target all the way
     * ends every colour at tone 0 or 100, where HCT holds no chroma: on a sky wallpaper every ANSI
     * colour came out pure black or pure white. Accents stop where they still hold their colour,
     * text stops short of pure black and white, and the level's reach sets how hard each one tries.
     */
    @ColorInt
    @VisibleForTesting
    static int contrastTone(@ColorInt int color, @ColorInt int surface, double target,
                            double reach, double minTone, double maxTone, double minChromaKept) {
        double ratio = contrastRatio(color, surface);
        if (ratio >= target) return color;
        Hct source = Hct.fromInt(color);
        int from = (int) Math.ceil(Math.max(minTone, source.getTone() - reach));
        int to = (int) Math.floor(Math.min(maxTone, source.getTone() + reach));
        int best = color;
        double bestDistance = Double.MAX_VALUE;
        int strongest = color;
        double strongestRatio = ratio;
        // HCT keeps semantic hue/chroma while tone supplies the requested legibility. Searching both
        // directions is more robust than assuming dark themes always want a lighter glyph.
        for (int tone = from; tone <= to; tone++) {
            int candidate = Hct.from(source.getHue(), source.getChroma(), tone).toInt();
            if (Hct.fromInt(candidate).getChroma() < source.getChroma() * minChromaKept) continue;
            double candidateRatio = contrastRatio(candidate, surface);
            if (candidateRatio > strongestRatio) {
                strongestRatio = candidateRatio;
                strongest = candidate;
            }
            if (candidateRatio < target) continue;
            double distance = Math.abs(tone - source.getTone());
            if (distance < bestDistance) {
                bestDistance = distance;
                best = candidate;
            }
        }
        return bestDistance == Double.MAX_VALUE ? strongest : best;
    }

    /**
     * The colour a terminal pane's glass is tinted from in wallpaper mode.
     *
     * <p>Fixed at Default's background tone and never the palette's own: Terminal contrast moves
     * the text, not the glass under it, and a palette flipped to light by a bright wallpaper must
     * not turn the pane into a light slab. Split out of {@link #create} because the surface colour
     * is all the overlay needs, and a full build costs a 101-tone HCT search per slot every time
     * the terminal surface is restyled.
     */
    @ColorInt
    public static int overlayBaseColor(@NonNull Context context) {
        return overlayBase(materialColor(context, com.google.android.material.R.attr.colorSurface,
            R.color.termux_surface_base));
    }

    @ColorInt
    @VisibleForTesting
    static int overlayBase(@ColorInt int surface) {
        return surfaceTone(surface, TerminalContrastLevel.DEFAULT);
    }

    /** {@code color} at the level's background tone for its own polarity. */
    @ColorInt
    @VisibleForTesting
    static int surfaceTone(@ColorInt int color, @NonNull TerminalContrastLevel level) {
        return surfaceTone(color, level, perceivedBrightness(color) < 128);
    }

    /**
     * The terminal's ground: the level's {@code surfaceTone}, or true black for a dark palette
     * under the Black theme (decided 2026-11-28: windows' ground is black wherever Dark applies).
     */
    @ColorInt
    @VisibleForTesting
    static int ground(@ColorInt int surfaceTone, boolean dark, boolean black) {
        return dark && black ? Color.BLACK : surfaceTone;
    }

    /** {@code color}'s hue and chroma at the level's dark or light background tone. */
    @ColorInt
    @VisibleForTesting
    static int surfaceTone(@ColorInt int color, @NonNull TerminalContrastLevel level,
                           boolean dark) {
        Hct source = Hct.fromInt(color);
        double tone = dark ? level.bgToneDark : level.bgToneLight;
        return Hct.from(source.getHue(), source.getChroma(), tone).toInt();
    }

    private static double luminance(@ColorInt int color) {
        return 0.2126d * linear(Color.red(color) / 255d)
            + 0.7152d * linear(Color.green(color) / 255d)
            + 0.0722d * linear(Color.blue(color) / 255d);
    }

    private static double linear(double channel) {
        return channel <= 0.04045d ? channel / 12.92d
            : Math.pow((channel + 0.055d) / 1.055d, 2.4d);
    }

    @ColorInt
    private static int materialColor(@NonNull Context context, int attr, int fallbackRes) {
        return MaterialColors.getColor(context, attr, ContextCompat.getColor(context, fallbackRes));
    }

    private static void putMaterialColor(@NonNull Properties props, @NonNull String key, @NonNull Context context,
                                         int attr, int fallbackRes) {
        props.setProperty(key, hex(materialColor(context, attr, fallbackRes)));
    }

    /**
     * Like {@link #putMaterialColor}, but for the roles that have no app resource of their own to
     * fall back to: an unresolved attribute copies the value already recorded under
     * {@code fallbackKey} instead. {@code fallbackKey} must already be in {@code props}.
     */
    private static void putRoleColor(@NonNull Properties props, @NonNull String key, @NonNull Context context,
                                     int attr, @NonNull String fallbackKey) {
        int resolved = MaterialColors.getColor(context, attr, 0);
        int value = resolved != 0 ? resolved : Color.parseColor(props.getProperty(fallbackKey));
        props.setProperty(key, hex(value));
    }

    /**
     * Replace the file at {@code path} in one step.
     *
     * <p>Written to a sibling temp file and renamed over the target, because these files are sourced
     * rather than read: a shell that starts while a plain truncating write is half done sources a
     * file cut off mid-line, and the prompt it builds from it is wrong until something rewrites the
     * palette. A rename within the directory swaps the whole file or none of it, so a shell either
     * gets the old palette or the new one.
     */
    @VisibleForTesting
    static void writeFile(@NonNull String path, @NonNull String content) {
        if (alreadyOnDisk(path, content)) return;
        Error error = FileUtils.createParentDirectoryFile(LOG_TAG + " palette file parent", path);
        if (error != null) {
            Logger.logErrorExtended(LOG_TAG, error.toString());
            return;
        }
        java.io.File target = new java.io.File(path);
        java.io.File temp = new java.io.File(target.getParentFile(), target.getName() + ".new");
        try (java.io.OutputStream out = new java.io.FileOutputStream(temp)) {
            out.write(content.getBytes(StandardCharsets.UTF_8));
            out.flush();
        } catch (java.io.IOException e) {
            Logger.logStackTraceWithMessage(LOG_TAG,
                "Cannot write \"" + temp.getAbsolutePath() + "\"", e);
            //noinspection ResultOfMethodCallIgnored
            temp.delete();
            return;
        }
        if (!temp.renameTo(target)) {
            Logger.logError(LOG_TAG, "Cannot move \"" + temp.getAbsolutePath() + "\" onto \""
                + path + "\"");
            //noinspection ResultOfMethodCallIgnored
            temp.delete();
        }
    }

    @VisibleForTesting
    static String toPropertiesText(@NonNull Properties props) {
        StringBuilder builder = new StringBuilder();
        builder.append("# Generated by Termux. Do not edit.\n");
        ArrayList<String> keys = sortedKeys(props);
        for (String key : keys) {
            builder.append(key).append('=').append(props.getProperty(key)).append('\n');
        }
        return builder.toString();
    }

    /**
     * The shell half of the export.
     *
     * <p>Keys are upper-cased against {@link Locale#ROOT}, never the device's. A Turkish locale maps
     * {@code i} to a dotted capital I, so {@code primary} came out as {@code PRİMARY} — not a shell
     * identifier at all, and the whole file stopped sourcing for that user.
     */
    @VisibleForTesting
    static String toShellExports(@NonNull Properties props) {
        StringBuilder builder = new StringBuilder();
        builder.append("# Generated by Termux. Source this file from shell scripts.\n");
        ArrayList<String> keys = sortedKeys(props);
        for (String key : keys) {
            builder.append("export TERMUX_MATERIAL_")
                .append(key.toUpperCase(Locale.ROOT).replace('.', '_').replace('-', '_'))
                .append("='")
                .append(props.getProperty(key))
                .append("'\n");
        }
        return builder.toString();
    }

    @NonNull
    private static ArrayList<String> sortedKeys(@NonNull Properties props) {
        ArrayList<String> keys = new ArrayList<>();
        for (Map.Entry<Object, Object> entry : props.entrySet()) {
            keys.add((String) entry.getKey());
        }
        Collections.sort(keys);
        return keys;
    }

    private static String hex(@ColorInt int color) {
        return String.format("#%06X", color & 0x00FFFFFF);
    }

    private static int perceivedBrightness(@ColorInt int color) {
        return (int) Math.floor(Math.sqrt(
            Math.pow(Color.red(color), 2) * 0.241
                + Math.pow(Color.green(color), 2) * 0.691
                + Math.pow(Color.blue(color), 2) * 0.068
        ));
    }
}
