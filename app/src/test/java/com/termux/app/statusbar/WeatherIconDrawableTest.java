package com.termux.app.statusbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.color.utilities.Hct;
import com.termux.app.theme.SchemeTone;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.util.ArrayList;
import java.util.List;

/**
 * The two-layer drawable on stand-in layers that record the tint they are given and whether they
 * were drawn, so the test needs no resources and no rendering.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class WeatherIconDrawableTest {
    private static final int INK = 0xFF112233;
    private static final int ACCENT = 0xFFAA5500;

    private static final class Recording extends Drawable {
        final int res;
        int tint;
        int draws;

        Recording(int res) { this.res = res; }

        @Override public void setTint(int tintColor) { tint = tintColor; }
        @Override public void draw(@NonNull Canvas canvas) { draws++; }
        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(@Nullable ColorFilter colorFilter) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    private final List<Recording> loaded = new ArrayList<>();

    private WeatherIconDrawable drawable() {
        return new WeatherIconDrawable(res -> {
            Recording layer = new Recording(res);
            loaded.add(layer);
            return layer;
        });
    }

    private static Recording rec(Drawable layer) { return (Recording) layer; }

    private static WeatherPalette quiet(int ink) {
        return WeatherPalette.of(WeatherPalette.Mode.QUIET, ACCENT, ink, ACCENT);
    }

    @Test
    public void eachLayerTakesItsRolesColour() {
        WeatherIconDrawable drawable = drawable();
        WeatherIcons.Icon icon = WeatherIcons.forCode(95, true);
        WeatherPalette palette = WeatherPalette.of(WeatherPalette.Mode.FULL, ACCENT, INK, ACCENT);
        drawable.set(icon, palette);
        for (int role = 0; role < WeatherIcons.ROLE_COUNT; role++) {
            Drawable layer = drawable.layerOf(role);
            if (icon.layer(role) == 0) {
                assertNull(layer);
                continue;
            }
            assertEquals(icon.layer(role), rec(layer).res);
            assertEquals(palette.color(role), rec(layer).tint);
        }
    }

    @Test
    public void aNewPaletteRetintsWithoutReloadingTheLayers() {
        WeatherIconDrawable drawable = drawable();
        WeatherIcons.Icon icon = WeatherIcons.forCode(95, false);
        drawable.set(icon, quiet(INK));
        Drawable neutral = drawable.layerOf(WeatherIcons.NEUTRAL);
        int loads = loaded.size();
        drawable.set(icon, quiet(0xFFEEEEEE));
        assertSame(neutral, drawable.layerOf(WeatherIcons.NEUTRAL));
        assertEquals(loads, loaded.size());
        assertEquals(0xFFEEEEEE, rec(neutral).tint);
        assertEquals(quiet(0xFFEEEEEE).color(WeatherIcons.BOLT),
            rec(drawable.layerOf(WeatherIcons.BOLT)).tint);
    }

    @Test
    public void aChangeOfSetReloadsTheLayers() {
        WeatherIconDrawable drawable = drawable();
        WeatherIcons.Icon icon = WeatherIcons.forCode(95, true);
        drawable.set(icon, WeatherIcons.Set.LINE, quiet(INK));
        assertEquals(icon.layer(WeatherIcons.Set.LINE, WeatherIcons.NEUTRAL),
            rec(drawable.layerOf(WeatherIcons.NEUTRAL)).res);
        drawable.set(icon, WeatherIcons.Set.FILLED, quiet(INK));
        assertEquals(icon.layer(WeatherIcons.Set.FILLED, WeatherIcons.NEUTRAL),
            rec(drawable.layerOf(WeatherIcons.NEUTRAL)).res);
        assertEquals(INK, rec(drawable.layerOf(WeatherIcons.NEUTRAL)).tint);
    }

    @Test
    public void aMovingInkRetintsOnlyThePartsThatWearIt() {
        WeatherIconDrawable drawable = drawable();
        WeatherIcons.Icon icon = WeatherIcons.forCode(95, true);
        WeatherPalette palette = WeatherPalette.of(WeatherPalette.Mode.FULL, ACCENT, INK, ACCENT);
        drawable.set(icon, WeatherIcons.Set.FILLED, palette);
        int loads = loaded.size();

        drawable.setInk(0xFF123456);

        assertEquals(0xFF123456, rec(drawable.layerOf(WeatherIcons.NEUTRAL)).tint);
        assertEquals(palette.color(WeatherIcons.BOLT), rec(drawable.layerOf(WeatherIcons.BOLT)).tint);
        assertEquals(palette.color(WeatherIcons.SUN), rec(drawable.layerOf(WeatherIcons.SUN)).tint);
        assertEquals("nothing is loaded again", loads, loaded.size());
    }

    @Test
    public void aMissingLayerIsSkippedAndTheOthersAreDrawn() {
        WeatherIconDrawable drawable = drawable();
        drawable.set(WeatherIcons.CLEAR_DAY, quiet(INK));
        assertNull(drawable.layerOf(WeatherIcons.NEUTRAL));
        assertEquals(WeatherIconDrawable.legibleAccent(ACCENT, INK),
            rec(drawable.layerOf(WeatherIcons.SUN)).tint);
        drawable.set(WeatherIcons.WIND, quiet(INK));
        assertNull(drawable.layerOf(WeatherIcons.SUN));
        assertEquals(INK, rec(drawable.layerOf(WeatherIcons.NEUTRAL)).tint);
    }

    @Test
    public void everyLayerIsDrawnWhenTheIconHasThem() {
        WeatherIconDrawable drawable = drawable();
        WeatherIcons.Icon icon = WeatherIcons.forCode(80, true);
        drawable.set(icon, quiet(INK));
        drawable.draw(new Canvas());
        for (int role = 0; role < WeatherIcons.ROLE_COUNT; role++) {
            if (icon.layer(role) != 0) assertEquals(1, rec(drawable.layerOf(role)).draws);
        }
    }

    @Test
    public void aViewsOwnSingleTintCannotFlattenTheLayers() {
        WeatherIconDrawable drawable = drawable();
        drawable.set(WeatherIcons.forCode(80, true), quiet(INK));
        drawable.setTintList(ColorStateList.valueOf(0xFF00FF00));
        assertEquals(INK, rec(drawable.layerOf(WeatherIcons.NEUTRAL)).tint);
        assertEquals(WeatherIconDrawable.legibleAccent(ACCENT, INK),
            rec(drawable.layerOf(WeatherIcons.SUN)).tint);
        assertTrue(drawable.getOpacity() == PixelFormat.TRANSLUCENT);
    }

    private static final int DARK_PURPLE = 0xFF4A3B7C;
    private static final int LIGHT_PEACH = 0xFFF2D9C4;

    /** The crescent and the "24" as the emulator drew them over a teal/blue wallpaper. */
    private static final int CRESCENT = 0xFF67548E;
    private static final int NEAR_WHITE_INK = 0xFFDED3EC;

    @Test
    public void theEmulatorsDimCrescentBesideItsNearWhiteInkIsClearlyLighter() {
        int out = WeatherIconDrawable.legibleAccent(CRESCENT, NEAR_WHITE_INK);
        assertTrue(String.format("%08X", out), SchemeTone.tone(out) >= 79d);
        assertTrue(SchemeTone.tone(CRESCENT) < 50d);
        assertHueKept(CRESCENT, out);
    }

    @Test
    public void aDarkAccentBesideLightInkIsRaisedToTheLightTone() {
        int out = WeatherIconDrawable.legibleAccent(DARK_PURPLE, 0xFFF5F5F5);
        assertTrue(SchemeTone.tone(out) >= WeatherIconDrawable.ACCENT_TONE_ON_LIGHT_INK - 1d);
        assertHueKept(DARK_PURPLE, out);
    }

    @Test
    public void aLightAccentBesideDarkInkIsLoweredToTheDarkTone() {
        int out = WeatherIconDrawable.legibleAccent(LIGHT_PEACH, 0xFF101010);
        assertTrue(SchemeTone.tone(out) <= WeatherIconDrawable.ACCENT_TONE_ON_DARK_INK + 1d);
        assertHueKept(LIGHT_PEACH, out);
    }

    @Test
    public void anAccentAlreadyOnTheInksSideIsReturnedUnchanged() {
        assertEquals(0xFFFFD180, WeatherIconDrawable.legibleAccent(0xFFFFD180, 0xFFF5F5F5));
        assertEquals(0xFF5E35B1, WeatherIconDrawable.legibleAccent(0xFF5E35B1, 0xFF101010));
    }

    private static void assertHueKept(int before, int after) {
        double gap = Math.abs(Hct.fromInt(after).getHue() - Hct.fromInt(before).getHue());
        assertTrue("hue " + gap, Math.min(gap, 360 - gap) < 25);
    }

    @Test
    public void theDrawnAccentIsTheLegibleOneAndKeepsItsAlpha() {
        WeatherIconDrawable drawable = drawable();
        drawable.set(WeatherIcons.CLEAR_NIGHT,
            WeatherPalette.of(WeatherPalette.Mode.QUIET, DARK_PURPLE, 0xFFF5F5F5, DARK_PURPLE));
        assertEquals(WeatherIconDrawable.legibleAccent(DARK_PURPLE, 0xFFF5F5F5),
            rec(drawable.layerOf(WeatherIcons.MOON)).tint);
        assertEquals(0x80, WeatherIconDrawable.legibleAccent(0x804A3B7C, 0xFFF5F5F5) >>> 24);
    }
}
