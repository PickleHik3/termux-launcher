package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.Build;

import androidx.annotation.NonNull;

import com.google.android.material.color.MaterialColors;
import com.termux.app.controlbar.ControlBarLegibility;
import com.termux.app.launcher.drawer.AppDrawerPillGlass;
import com.termux.app.launcher.drawer.AppDrawerSearchPillView;
import com.termux.app.launcher.drawer.AppDrawerSectionSwitchView;
import com.termux.app.launcher.widget.builtin.BuiltinWidgetStyle;
import com.termux.app.look.MemoryLookStore;
import com.termux.app.look.StoredTrmxLookStore;
import com.termux.app.look.TrmxGlass;
import com.termux.app.look.TrmxLookSource;
import com.termux.app.look.TrmxLookStore;
import com.termux.app.look.TrmxLooks;
import com.termux.app.look.Wearer;
import com.termux.app.terminal.inappkeyboard.GlassKeys;
import com.termux.app.terminal.inappkeyboard.InAppKeyboardPaletteFactory;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import juloo.keyboard2.Theme;

/**
 * The text on every kind of glass ({@link Wearer}) reads in every Look, by day and at night, at every Contrast,
 * with Thicker glass behind text off and on, over every wallpaper of one colour. What the text stands on is put
 * together here from the wallpaper and the glass's own numbers, not taken from the answer under test. A new kind
 * of glass has no row in {@link #SURFACES} and fails until it gets one. A window's own text is
 * {@code TerminalTextReadsOnGlassTest}'s.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class EverySurfaceReadsTest {

    private static final int[] WALLPAPERS = {
        Color.BLACK, 0xFF202226, 0xFF5A5F66, 0xFF808080, 0xFF569CC3, 0xFFF0EEE6, Color.WHITE,
    };
    private static final Rect RECT = new Rect(40, 300, 500, 700);

    /** One glass over one wallpaper, and what its text is held to. */
    private static final class Case {
        Context context;
        boolean night;
        int wallpaper;
        TrmxGlass.Worn worn;
        ChromeInk ink;
        GlassSurfaceFactory glass;
        LegibilityLevel level;
        /** The glass's own colour under its tint, opaque. */
        int base;
        String what;

        float opacity() {
            return worn.opacityPercent / 100f;
        }

        int theme(int attr) {
            return MaterialColors.getColor(context, attr, Color.MAGENTA);
        }

        /** The wallpaper under this glass. */
        int ground() {
            return OnGlass.composite(OnGlass.withAlpha(base, Math.round(opacity() * 255f)), wallpaper);
        }
    }

    /** What a surface writes: every pair of an ink and the opaque ground it stands on. */
    private interface Surface {
        void texts(@NonNull Case c, @NonNull Texts out);
    }

    private interface Texts {
        /** {@code most}: the best this text can read there, where that is less than black or white would. */
        void add(@NonNull String text, int ink, int ground, double most);

        default void add(@NonNull String text, int ink, int ground) {
            add(text, ink, ground, 21d);
        }
    }

    private static final Map<Wearer, Surface> SURFACES = new EnumMap<>(Wearer.class);

    static {
        // A window's text is TerminalTextReadsOnGlassTest's; its title is a raised one's below.
        SURFACES.put(Wearer.TILED_WINDOW, (c, out) -> { });
        SURFACES.put(Wearer.FLOAT, EverySurfaceReadsTest::raised);
        SURFACES.put(Wearer.HOME_WIDGET, EverySurfaceReadsTest::widget);
        SURFACES.put(Wearer.DOCK, EverySurfaceReadsTest::dock);
        SURFACES.put(Wearer.DOCKED_KEYBOARD, EverySurfaceReadsTest::keyboard);
        SURFACES.put(Wearer.FLOATING_KEYBOARD, EverySurfaceReadsTest::keyboard);
        SURFACES.put(Wearer.SHEET, EverySurfaceReadsTest::raised);
        SURFACES.put(Wearer.DRAWER, EverySurfaceReadsTest::drawer);
        SURFACES.put(Wearer.EDIT_MODE, EverySurfaceReadsTest::editMode);
    }

    @After
    public void byDay() {
        RuntimeEnvironment.setQualifiers("+notnight");
    }

    @Test
    public void everySurfacesTextReadsInEveryLookByDayAndAtNight() {
        assertEquals("every kind of glass has its text here", Wearer.values().length, SURFACES.size());
        List<String> unread = new ArrayList<>();
        for (boolean night : new boolean[] {false, true}) {
            RuntimeEnvironment.setQualifiers(night ? "+night" : "+notnight");
            Context context = new android.view.ContextThemeWrapper(RuntimeEnvironment.getApplication(),
                com.termux.R.style.Theme_TermuxActivity_DayNight_NoActionBar);
            for (TrmxLookSource.Look look : TrmxLooks.shipped().looks()) {
                for (boolean thicker : new boolean[] {false, true}) {
                    TrmxLookStore looks = new StoredTrmxLookStore(new MemoryLookStore());
                    looks.setReadableGlass(thicker);
                    looks.pick(look.id, true);
                    for (int wallpaper : WALLPAPERS) {
                        for (LegibilityLevel level : LegibilityLevel.values()) {
                            for (Map.Entry<Wearer, Surface> surface : SURFACES.entrySet()) {
                                Case c = over(context, night, looks.wear(surface.getKey()), wallpaper, level);
                                c.what = surface.getKey() + " " + look.id + (night ? " night" : " day")
                                    + (thicker ? " thicker " : " ") + level;
                                surface.getValue().texts(c, (text, ink, ground, most) ->
                                    hold(c, text, ink, ground, most, unread));
                            }
                        }
                    }
                }
            }
        }
        assertTrue(unread.size() + " texts do not read:\n" + String.join("\n", unread), unread.isEmpty());
    }

    /** {@code ink} reads on {@code ground} at the level's target, or as well as black or white can there. */
    private static void hold(Case c, String text, int ink, int ground, double most, List<String> unread) {
        double best = Math.max(OnGlass.ratio(Color.BLACK, ground), OnGlass.ratio(Color.WHITE, ground));
        double least = Math.min(c.level.bodyText, Math.min(best, most)) - 0.1d;
        double reads = OnGlass.ratio(OnGlass.opaque(OnGlass.composite(ink, ground)), ground);
        if (reads < least) unread.add(String.format(Locale.ROOT, "%s, %s: %08X on %08X over wallpaper %08X: %.2f, not %.2f",
            c.what, text, ink, ground, c.wallpaper, reads, least));
    }

    @NonNull
    private static Case over(Context context, boolean night, TrmxGlass.Worn worn, int wallpaper, LegibilityLevel level) {
        Case c = new Case();
        c.context = context;
        c.night = night;
        c.worn = worn;
        c.wallpaper = wallpaper;
        c.level = level;
        FakeChromeSurfaces surfaces = new FakeChromeSurfaces(context);
        surfaces.legibility = level;
        int plain = InAppKeyboardPaletteFactory.resolveDockGlassBaseColor(context);
        c.base = OnGlass.opaque(SheetLook.tinted(worn, context, GlassLook.SCHEME, plain,
            c.theme(androidx.appcompat.R.attr.colorPrimary)));
        surfaces.glassBase = c.base;
        c.ink = new ChromeInk(surfaces, new WallpaperBlurCache(surfaces), () -> { });
        c.ink.backdrops().setSampler(rect -> wallpaper);
        c.glass = new GlassSurfaceFactory(surfaces, c.ink);
        return c;
    }

    /** A menu, a card, the palette, a title bar: the theme's ink, moved where it does not read. */
    private static void raised(Case c, Texts out) {
        int theme = c.theme(com.google.android.material.R.attr.colorOnSurface);
        out.add("menu", c.ink.popupInk(new Rect(RECT), c.opacity(), c.base, theme), c.ground());
        out.add("card", c.ink.raisedInk(new Rect(RECT), c.opacity(), c.base, theme), c.ground());
    }

    private static void drawer(Case c, Texts out) {
        int face = c.ink.drawerFace(new Rect(RECT), c.opacity(), c.base);
        out.add("name", GlassInk.faceInk(face, c.theme(com.google.android.material.R.attr.colorOnSurface),
            c.ink.target(OnGlass.TARGET_BODY_TEXT)), c.ground());
        searchBar(c, out);
    }

    /** "Search apps" with its magnifier, and the two pages' names, each on what lies under it. */
    private static void searchBar(Case c, Texts out) {
        AppDrawerPillGlass.Ink bar = new AppDrawerPillGlass.Ink();
        AppDrawerPillGlass.solveOnGlass(c.context, source(c), new Rect(RECT), true,
            OnGlass.withAlpha(c.base, Math.round(c.opacity() * 255f)),
            c.theme(androidx.appcompat.R.attr.colorPrimary), new WidgetBody.Answer(), bar);
        AppDrawerSearchPillView pill = new AppDrawerSearchPillView(c.context);
        pill.setGlassShown(true);
        pill.setSolvedInk(bar.ink, bar.accent, bar.veil, bar.ground, c.ink.target(OnGlass.TARGET_BODY_TEXT));
        int stands = OnGlass.composite(bar.veil, c.ground());
        out.add("search hint", pill.quietInk(), stands);
        AppDrawerSectionSwitchView pages = new AppDrawerSectionSwitchView(c.context);
        pages.setCapsuleStyle(true);
        pages.setInkSource(pill::inkColor);
        pages.setAccentSource(pill::accentColor);
        pages.setGround(new AppDrawerSectionSwitchView.Ground() {
            @Override public int color() {
                return pill.ground();
            }

            @Override public double target() {
                return pill.target();
            }
        });
        int body = OnGlass.composite(OnGlass.withAlpha(bar.ink, 20), stands);
        out.add("other page", pages.otherInk(), body);
        out.add("chosen page", pages.chosenInk(), OnGlass.composite(OnGlass.withAlpha(pill.accentColor(), 66), body));
    }

    private static void dock(Case c, Texts out) {
        int face = c.ink.faceUnderGlass(GlassBackdropCache.Band.DOCK, new Rect(RECT), 0, 0, c.opacity(), c.base);
        out.add("label", ControlBarLegibility.ink(face, c.theme(com.google.android.material.R.attr.colorOnSurface),
            c.ink.target(OnGlass.TARGET_BODY_TEXT)), c.ground());
    }

    /**
     * A Home widget's weakest text on its card, on the side the Dock's ink takes. The card grows solid for its
     * text and the text keeps its colour, so it can read no better than on the solid card.
     */
    private static void widget(Case c, Texts out) {
        c.ink.setFrontHome(() -> true);
        c.ink.voteDock(c.ink.faceUnderGlass(GlassBackdropCache.Band.DOCK, new Rect(RECT), 0, 0, c.opacity(), c.base));
        boolean dark = c.ink.widgetPolarity() == ChromeInk.Polarity.PALE_INK;
        int tint = OnGlass.withAlpha(c.base, Math.round(c.opacity() * 255f));
        int text = BuiltinWidgetStyle.textInkOn(c.context, dark);
        WidgetBody.Answer card = new WidgetBody.Answer();
        WidgetBody.solve(source(c), new Rect(RECT), true, HomeCardSkin.card(c.context, dark), tint, text,
            BuiltinWidgetStyle.primaryOn(c.context, dark), card);
        out.add("text", text, OnGlass.composite(card.fill, c.ground()),
            OnGlass.ratio(text, OnGlass.opaque(HomeCardSkin.card(c.context, dark))));
    }

    /** The letters, their corner signs and the function keys' names as they are drawn, each on its own key. */
    private static void keyboard(Case c, Texts out) {
        Theme.Palette caps = GlassKeys.palette(c.context, "system");
        c.ink.onFixedInkEitherTone(GlassBackdropCache.Band.KEYBOARD, new Rect(RECT), Color.BLACK, Color.WHITE,
            caps.keyBackground, InAppKeyboardPaletteFactory.secondaryOf(Color.BLACK),
            InAppKeyboardPaletteFactory.secondaryOf(Color.WHITE), caps.functionKeyBackground,
            OnGlass.TARGET_BODY_TEXT);
        c.glass.veilOnlyLayer(GlassBackdropCache.Band.KEYBOARD, c.opacity(), 0f, 1f, false);
        int[] faces = c.ink.bandFaces(GlassBackdropCache.Band.KEYBOARD);
        Theme.Palette keys = InAppKeyboardPaletteFactory.createGlass(InAppKeyboardPaletteFactory.glassInputs(
            c.context, "system", GlassLook.SCHEME, faces, -1, InAppKeyboardPaletteFactory.TONE_ANY,
            InAppKeyboardPaletteFactory.textContrast(c.level)));
        int stands = OnGlass.composite(c.ink.bandVeil(GlassBackdropCache.Band.KEYBOARD), c.ground());
        int key = OnGlass.composite(keys.keyBackground, stands);
        out.add("letter", keys.labelColor, key);
        out.add("corner sign", keys.subLabelColor, key);
        for (int chip : InAppKeyboardPaletteFactory.drawnCapStops(keys.functionKeyBackground,
                keys.keyGradientTopOverlay, keys.keyGradientBottomOverlay)) {
            int cap = OnGlass.composite(chip, stands);
            out.add("function key", InAppKeyboardPaletteFactory.secondaryOf(keys.functionLabelColor), cap,
                Math.max(OnGlass.ratio(InAppKeyboardPaletteFactory.secondaryOf(Color.BLACK), cap),
                    OnGlass.ratio(InAppKeyboardPaletteFactory.secondaryOf(Color.WHITE), cap)));
        }
    }

    /** The widget picker and the Add sheet, counts and other quiet words included. Edit mode's own cards are solid. */
    private static void editMode(Case c, Texts out) {
        int quiet = OnGlass.withAlpha(c.theme(com.google.android.material.R.attr.colorOnSurfaceVariant), 0xB3);
        out.add("title", picker(c, c.theme(com.google.android.material.R.attr.colorOnSurface)), c.ground());
        out.add("name", picker(c, OnGlass.opaque(quiet)), c.ground());
        out.add("count", picker(c, quiet), c.ground());
    }

    private static int picker(Case c, int themeInk) {
        return c.ink.raisedInk(new Rect(RECT), c.opacity(), c.base, themeInk);
    }

    @NonNull
    private static WidgetInkSource source(@NonNull Case c) {
        return new WidgetInkSource() {
            @NonNull @Override public ChromeInk.Polarity widgetPolarity() {
                return c.ink.widgetPolarity();
            }

            @Override public boolean widgetFrameReady() {
                return true;
            }

            @NonNull @Override public OnGlass.Resolution widgetInk(@NonNull Rect rootRect, int body, int veilColor,
                                                                   int textInk, int graphicInk) {
                return c.ink.widget(rootRect, body, veilColor, textInk, graphicInk);
            }

            @Override public int widgetWallpaper(@NonNull Rect rootRect) {
                return c.ink.widgetWallpaper(rootRect);
            }
        };
    }
}
