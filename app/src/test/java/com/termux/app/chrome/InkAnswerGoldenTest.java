package com.termux.app.chrome;

import android.app.Application;
import android.content.Context;
import android.graphics.Rect;
import android.os.Build;

import androidx.annotation.NonNull;

import com.termux.app.launcher.widget.builtin.BuiltinWidgetStyle;
import com.termux.app.wall.pageswitch.PageBarGlass;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.IOException;
import java.util.Locale;

/**
 * The ink every glass surface is answered today, over a few wallpapers, at two opacities, on night
 * and day glass, with and without the launcher's dim: a popup's, raised glass's, the palette's face, a widget's and a Home card's body,
 * and the page bar's well. Candidate 5 moves these surfaces onto asking their glass place for ink;
 * it must leave every answer here as it is.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class InkAnswerGoldenTest {

    private static final int[] WALLPAPERS = {0xFF202226, 0xFFE8E4DA, 0xFF7A8090, 0xFF3366CC};
    private static final int[] BASES = {0xFF1C1B1F, 0xFFF4F0F7};
    private static final float[] OPACITIES = {0.3f, 0.7f};
    private static final int[] THEME_INKS = {0xFFFFFFFF, 0xFF1C1B1F, 0xFF345CA8};
    /** No window dim, and the launcher's dim over the wallpaper (a popup counts it, raised glass not). */
    private static final int[] DIMS = {0x00000000, 0x80000000};
    private static final Rect RECT = new Rect(40, 300, 500, 700);

    @Test
    public void everySurfacesInkIsWhatItWas() throws IOException {
        StringBuilder out = new StringBuilder();
        for (String mode : new String[] {"notnight", "night"}) {
        RuntimeEnvironment.setQualifiers("+" + mode);
        // The app's DayNight theme: an unthemed context answers the dark roles in both modes.
        Context context = new android.view.ContextThemeWrapper(RuntimeEnvironment.getApplication(),
            com.termux.R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        out.append("#### ").append(mode).append('\n');
        for (int dim : DIMS) {
        for (int base : BASES) {
            for (int wallpaper : WALLPAPERS) {
                out.append(String.format(Locale.ROOT, "== dim %08X base %08X wallpaper %08X%n",
                    dim, base, wallpaper));
                for (float opacity : OPACITIES) {
                    for (int theme : THEME_INKS) {
                        out.append(String.format(Locale.ROOT,
                            "popup %.1f %08X -> %08X%nraised %.1f %08X -> %08X%n",
                            opacity, theme, ink(dim, base, wallpaper).popupInk(new Rect(RECT), opacity,
                                base, theme),
                            opacity, theme, ink(dim, base, wallpaper).raisedInk(new Rect(RECT), opacity,
                                base, theme)));
                    }
                    out.append(String.format(Locale.ROOT, "palette face %.1f -> %08X%n", opacity,
                        ink(dim, base, wallpaper).raisedFace(new Rect(RECT), opacity, base)));
                }
                for (boolean dark : new boolean[] {false, true}) {
                    for (boolean glassWorn : new boolean[] {false, true}) {
                        int tint = OnGlass.withAlpha(base, 77);
                        WidgetBody.Answer card = new WidgetBody.Answer();
                        WidgetBody.solve(source(ink(dim, base, wallpaper)), new Rect(RECT),
                            glassWorn, HomeCardSkin.card(context, dark), tint,
                            BuiltinWidgetStyle.textInkOn(context, dark),
                            BuiltinWidgetStyle.primaryOn(context, dark), card);
                        out.append("home card ").append(dark ? "dark" : "day")
                            .append(glassWorn ? " glass " : " solid ").append(body(card))
                            .append('\n');
                        WidgetBody.Answer wellBody = new WidgetBody.Answer();
                        PageBarGlass.Ink well = new PageBarGlass.Ink();
                        PageBarGlass.solveWell(context, source(ink(dim, base, wallpaper)),
                            new Rect(RECT), glassWorn, tint, 0xFF345CA8, 0.3f, 0.7f, dark,
                            wellBody, well);
                        out.append("page bar ").append(dark ? "floor" : "bare")
                            .append(glassWorn ? " glass " : " solid ").append(well(well))
                            .append(" body ").append(body(wellBody)).append('\n');
                    }
                }
            }
        }
        }
        }
        RuntimeEnvironment.setQualifiers("+notnight");
        GlassProgramGoldenTest.assertGolden("ink-answers.txt", out.toString());
    }

    /** A fresh engine over one wallpaper and glass base: no answer carried from another question. */
    @NonNull
    private static ChromeInk ink(int dim, int base, int wallpaper) {
        FakeChromeSurfaces surfaces = new FakeChromeSurfaces(RuntimeEnvironment.getApplication());
        surfaces.glassBase = base;
        surfaces.dim = dim;
        ChromeInk ink = new ChromeInk(surfaces, new WallpaperBlurCache(surfaces), () -> { });
        ink.backdrops().setSampler(rect -> wallpaper);
        return ink;
    }

    /** What a Home widget's Look hands it: the engine's polarity and answers. */
    @NonNull
    private static WidgetInkSource source(@NonNull ChromeInk ink) {
        return new WidgetInkSource() {
            @NonNull @Override public ChromeInk.Polarity widgetPolarity() {
                return ink.bandPolarity();
            }

            @Override public boolean widgetFrameReady() {
                return true;
            }

            @NonNull @Override public OnGlass.Resolution widgetInk(@NonNull Rect rootRect,
                    int body, int veilColor, int textInk, int graphicInk) {
                return ink.widget(rootRect, body, veilColor, textInk, graphicInk);
            }

            @Override public int widgetWallpaper(@NonNull Rect rootRect) {
                return ink.widgetWallpaper(rootRect);
            }
        };
    }

    @NonNull
    private static String body(@NonNull WidgetBody.Answer a) {
        OnGlass.Resolution r = a.resolution;
        return String.format(Locale.ROOT, "lift %08X body %08X fill %08X%s", a.lift, a.body,
            a.fill, r == null ? "" : String.format(Locale.ROOT,
                " veil %08X surface %08X ink %08X ratio %.3f", r.veil, r.surface, r.ink, r.ratio));
    }

    @NonNull
    private static String well(@NonNull PageBarGlass.Ink w) {
        return String.format(Locale.ROOT,
            "ground %08X veil %08X ink %08X other %08X accent %08X wellDark %b bodyKept %b",
            w.ground, w.veil, w.ink, w.other, w.accent, w.wellDark, w.bodyKept);
    }
}
