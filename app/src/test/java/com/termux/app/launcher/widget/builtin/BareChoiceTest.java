package com.termux.app.launcher.widget.builtin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.chrome.ChromeInk;
import com.termux.app.chrome.OnGlass;
import com.termux.app.chrome.WidgetInkSource;
import com.termux.app.terminal.PaneGlassBackdropView;
import com.termux.app.terminal.PaneSurfaceStyle;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Bare as an opt-in for Clock and Weather (ticket #123, spec #101): chosen in each widget's Glass
 * row, off by default, never turned on by the Look's Clear stop, its ink held to the card's
 * contrast, and no Glass row at all on Glance.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class BareChoiceTest {

    private static final BuiltinWidgetServices.Host HOST = new BuiltinWidgetServices.Host() {
        @Override public void requestCalendarPermission() { }
        @Override public boolean openCommandWindow(@NonNull List<String> command,
                                                   String title) { return false; }
        @Override public android.graphics.Typeface monoTypeface() { return null; }
    };

    /** A page that hands out the Look. */
    private static final class Page extends FrameLayout implements BuiltinWidgetView.GlassSource {
        @Nullable PaneSurfaceStyle glass;
        boolean onGlass;

        Page(@NonNull Context context) { super(context); }

        @Nullable @Override public PaneSurfaceStyle widgetGlassStyle() { return glass; }
        @Override public boolean widgetsOnGlass() { return onGlass; }
        @Override public void addGlassWidget(@NonNull BuiltinWidgetView widget) { }
        @Override public void removeGlassWidget(@NonNull BuiltinWidgetView widget) { }
    }

    /** The Look on the wallpaper, with the widget band answering for {@link #wallpaper}. */
    private static final class InkLook implements PaneSurfaceStyle, WidgetInkSource {
        @NonNull ChromeInk.Polarity polarity = ChromeInk.Polarity.PALE_INK;
        int wallpaper = 0xFF101114;
        int tint = 0x4DE1E7F2;
        @NonNull private final Bitmap frame = Bitmap.createBitmap(10, 20, Bitmap.Config.ARGB_8888);

        @NonNull @Override public ChromeInk.Polarity widgetPolarity() { return polarity; }
        @Override public boolean widgetFrameReady() { return true; }
        @NonNull @Override public OnGlass.Resolution widgetInk(@NonNull Rect rootRect, int body,
                                                               int veilColor, int textInk,
                                                               int graphicInk) {
            return OnGlass.resolveWidget(wallpaper, body, textInk, OnGlass.TARGET_BODY_TEXT,
                graphicInk, OnGlass.TARGET_LARGE_TEXT, veilColor);
        }
        @Override public int widgetWallpaper(@NonNull Rect rootRect) { return wallpaper; }

        @Override public boolean isPaneGlassActive() { return true; }
        @Override public int paneGlassBlurDp() { return 0; }
        @Override public Bitmap paneGlassBlurFrame() { return frame; }
        @NonNull @Override public Rect paneGlassBlurFrameRect() { return new Rect(0, 0, 100, 200); }
        @Override public android.graphics.ColorFilter paneGlassFrostFilter() { return null; }
        @Override public int paneGlassTintColor() { return tint; }
        @Override public android.graphics.drawable.Drawable paneGlassGrainLayer() { return null; }
        @Override public int paneGlassGrainStrength() { return 0; }
        @Override public float paneGlassCornerRadiusPx() { return 0f; }
        @Override public int paneCornerRadiusDp() {
            return TERMUX_APP.DEFAULT_SURFACE_GLOBAL_CORNER_RADIUS;
        }
        @Override public int paneGapDp() { return 0; }
    }

    private Context context;
    private BuiltinWidgetServices services;

    @Before public void setUp() {
        context = RuntimeEnvironment.getApplication();
        services = new BuiltinWidgetServices(context, HOST);
    }

    private BuiltinWidgetStyle dayStyle() {
        return BuiltinWidgetStyle.resolve(new android.view.ContextThemeWrapper(context,
                com.google.android.material.R.style.Theme_Material3_Light),
            BuiltinWidgetStyle.Numerals.SANS, false, null);
    }

    private static Bundle bare() {
        Bundle b = new Bundle();
        b.putString(BuiltinWidgetGlass.CONFIG_KEY, BuiltinWidgetGlass.BARE);
        return b;
    }

    private static void live(@NonNull Activity activity, @NonNull InkLook look,
                             @NonNull BuiltinWidgetView view, @Nullable Bundle config) {
        Page page = new Page(activity);
        page.glass = look;
        page.onGlass = true;
        view.bind(config);
        page.addView(view, new FrameLayout.LayoutParams(400, 200));
        activity.setContentView(page);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        view.onGlassStyle(look);
    }

    @Test
    public void bareChosenIsBareWithGlassOff() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        ClockWidgetView clock = new ClockWidgetView(activity, services, dayStyle());
        live(activity, new InkLook(), clock, bare());
        assertTrue(clock.asksBare());
        assertTrue(clock.isBare());
        assertTrue(clock.style().bare);
        assertFalse("a Bare widget wears no glass, though the page's switch is on",
            clock.isGlassOn());

        WeatherWidgetView weather = new WeatherWidgetView(activity, services, dayStyle());
        weather.bind(bare());
        assertTrue(weather.asksBare());
        assertFalse(weather.isGlassOn());
        assertFalse(BuiltinWidgetGlass.resolve(BuiltinWidgetGlass.BARE, true));
        assertTrue(BuiltinWidgetGlass.choseBare(BuiltinWidgetGlass.BARE));
    }

    /**
     * Behind a depth photo's subject a widget stands on the photo with no page to say so: Bare
     * still means no card (it wore the solid card there, 2026-12-20 on the office emulator).
     */
    @Test
    public void behindTheSubjectBareIsWornWithoutAPage() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        ClockWidgetView clock = new ClockWidgetView(activity, services, dayStyle());
        clock.setBehindSubject(true);
        clock.bind(bare());
        FrameLayout stage = new FrameLayout(activity);
        stage.addView(clock, new FrameLayout.LayoutParams(400, 200));
        activity.setContentView(stage);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertTrue(clock.isBare());
        assertTrue(clock.style().bare);
        assertNull("no card fill", clock.findViewById(android.R.id.background).getBackground());
    }

    @Test
    public void bareIsOffByDefaultAndTheClearLookDoesNotTurnItOn() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        InkLook clear = new InkLook();
        clear.tint = 0x1AE1E7F2;
        ClockWidgetView clock = new ClockWidgetView(activity, services, dayStyle());
        live(activity, clear, clock, null);
        assertFalse(clock.asksBare());
        assertFalse(clock.isBare());
        assertFalse(clock.style().bare);
        assertTrue("on the Look's glass", clock.isGlassOn());

        Bundle on = new Bundle();
        on.putString(BuiltinWidgetGlass.CONFIG_KEY, BuiltinWidgetGlass.ON);
        WeatherWidgetView weather = new WeatherWidgetView(activity, services, dayStyle());
        weather.bind(on);
        assertFalse(weather.asksBare());
        weather.bind(new Bundle());
        assertFalse(weather.asksBare());
    }

    @Test
    public void bareInkHoldsTheCardsContrastAtTheWidgetBand() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        InkLook look = new InkLook();
        look.wallpaper = 0xFF606060;
        ClockWidgetView clock = new ClockWidgetView(activity, services, dayStyle());
        live(activity, look, clock, bare());
        assertTrue(clock.isBare());
        BuiltinWidgetStyle pale = dayStyle().onInk(true);
        for (int wallpaper : new int[] {0xFF101114, 0xFF606060, 0xFFB0B0B0, 0xFFFFFFFF}) {
            look.wallpaper = wallpaper;
            clock.onGlassStyle(look);
            OnGlass.Resolution answer = OnGlass.resolveBareWidget(wallpaper, pale.onSurfaceVariant,
                OnGlass.TARGET_BODY_TEXT, pale.primary, OnGlass.TARGET_LARGE_TEXT, pale.card, true);
            int text = OnGlass.bareInk(answer, pale.onSurfaceVariant, OnGlass.TARGET_BODY_TEXT, true);
            int graphic = OnGlass.bareInk(answer, pale.primary, OnGlass.TARGET_LARGE_TEXT, true);
            assertTrue(Integer.toHexString(wallpaper) + " text " + answer,
                OnGlass.ratio(text, answer.surface) >= OnGlass.TARGET_BODY_TEXT);
            assertTrue(Integer.toHexString(wallpaper) + " graphics " + answer,
                OnGlass.ratio(graphic, answer.surface) >= OnGlass.TARGET_LARGE_TEXT);
            assertTrue("never past 35%", Color.alpha(answer.veil) <= OnGlass.BARE_MAX_DIM_255);
        }
    }

    @Test
    public void theGlassRowOffersBareOnEveryWidgetAndNothingOnGlance() {
        List<String> four = Arrays.asList("", "on", "off", "bare");
        for (BuiltinWidgetKind kind : BuiltinWidgetKind.values()) {
            if (kind == BuiltinWidgetKind.GLANCE) continue;
            assertEquals(kind + " offers Page, On, Off and Bare", four,
                Arrays.asList(BuiltinWidgetGlass.choices(kind)));
        }
        assertEquals("Glance is always Bare: no Glass row", 0,
            BuiltinWidgetGlass.choices(BuiltinWidgetKind.GLANCE).length);
        java.util.Map<String, String> values = new java.util.LinkedHashMap<>();
        BuiltinWidgetGlass.write(values, BuiltinWidgetGlass.BARE);
        assertEquals("bare", values.get(BuiltinWidgetGlass.CONFIG_KEY));
    }

    /** What the row offers, the widget wears: Bare chosen on any kind draws it with no card. */
    @Test
    public void everyWidgetChosenBareIsDrawnBare() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        for (BuiltinWidgetKind kind : BuiltinWidgetKind.values()) {
            if (kind == BuiltinWidgetKind.GLANCE) continue;
            BuiltinWidgetView view = BuiltinWidgetFactory.create(activity, kind, services, dayStyle());
            live(activity, new InkLook(), view, bare());
            assertTrue(kind + " is drawn Bare", view.isBare());
            assertFalse(kind + " wears no glass while Bare", view.isGlassOn());

            BuiltinWidgetView card = BuiltinWidgetFactory.create(activity, kind, services, dayStyle());
            live(activity, new InkLook(), card, null);
            assertFalse(kind + " is not Bare until chosen", card.isBare());
        }
    }

    /**
     * The Terminal's outline shows on the ground it lies on: the wallpaper for a Bare one, the
     * terminal's own ground on a card, whose palette may be dark on a light card. It stays a
     * hairline (not the ink at full strength).
     */
    @Test
    public void theTerminalsOutlineShowsOnTheGroundItLiesOn() {
        int ink = dayStyle().onSurfaceVariant;
        for (int surface : new int[] {0xFF101114, 0xFF606060, 0xFFB0B0B0, 0xFFFFFFFF}) {
            for (int pane : new int[] {0, 0xFF000000, 0xFFFFFFFF, 0x80101114, 0x80F0F0F0}) {
                int ground = androidx.core.graphics.ColorUtils.compositeColors(pane, surface);
                int line = TerminalWidgetView.outlineColour(ink, surface, pane);
                int seen = androidx.core.graphics.ColorUtils.compositeColors(line, ground);
                String on = Integer.toHexString(pane) + " over " + Integer.toHexString(surface);
                assertTrue(on + ": the outline shows",
                    OnGlass.ratio(seen, ground) >= TerminalWidgetView.OUTLINE_CONTRAST - 0.05);
                assertTrue(on + ": a hairline, not the ink", Color.alpha(line) < 255);
            }
        }
    }

    /**
     * The Outline switch shows what is drawn: on while Bare and off on a card until it is moved,
     * its own answer on either after that; and moved back to where the background has it, it
     * follows the background again.
     */
    @Test
    public void theTerminalsOutlineFollowsItsBackgroundUntilItsSwitchIsMoved() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        TerminalWidgetView terminal = new TerminalWidgetView(activity, services, dayStyle());
        live(activity, new InkLook(), terminal, null);
        BuiltinWidgetView.ConfigField outline = null;
        for (BuiltinWidgetView.ConfigField field : terminal.configFields()) {
            if (TerminalWidgetView.KEY_OUTLINE.equals(field.key)) outline = field;
        }
        assertNotNull("offered on every phone", outline);

        Bundle card = new Bundle();
        assertOutline(terminal, outline, card, false);
        assertOutline(terminal, outline, bare(), true);

        TerminalWidgetView onStandIn = new TerminalWidgetView(activity, services, dayStyle());
        assertOutline(onStandIn, outline, bare(), true);
        assertFalse("Bare chosen, its stand-in card worn", onStandIn.isBare());

        Bundle cardOn = put(outline, card, true);
        assertOutline(terminal, outline, cardOn, true);
        Bundle bareOff = put(outline, bare(), false);
        assertOutline(terminal, outline, bareOff, false);
        assertOutline(terminal, outline, BuiltinWidgetRows.with(bareOff,
            BuiltinWidgetGlass.CONFIG_KEY, ""), false);

        Bundle cardBack = put(outline, cardOn, false);
        assertOutline(terminal, outline, cardBack, false);
        assertOutline(terminal, outline, BuiltinWidgetRows.with(cardBack,
            BuiltinWidgetGlass.CONFIG_KEY, BuiltinWidgetGlass.BARE), true);
    }

    /**
     * With a CRT on, the outline is a television's case, nearly square whatever the Look's corner; the
     * terminal keeps its rows and columns. No outline, or an effect that is no television, is the card as it was.
     */
    @Test
    @Config(sdk = 33)
    public void anOutlinedTerminalWithACrtOnStandsInACase() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        TerminalWidgetView terminal = new TerminalWidgetView(activity, services, dayStyle());
        live(activity, new InkLook(), terminal, null);
        float card = terminal.cardRadiusPx();
        float clear = terminal.cornerRadiusPx();
        float set = com.termux.app.chrome.RetroCaseSkin.cabinetCornerPx(
            activity.getResources().getDisplayMetrics().density);
        assertTrue("the Look's corner is wider than a set's", card > set);

        for (String[] at : new String[][] {{"crt", "on", "case"}, {"crt", "off", ""}, {"crt_green", "on", "case"},
                {"starfield", "on", ""}, {"none", "on", ""}, {"crt", "on", "case"}, {"none", "off", ""}}) {
            Bundle settings = new Bundle();
            settings.putString(TerminalWidgetView.KEY_EFFECT, at[0]);
            settings.putString(TerminalWidgetView.KEY_OUTLINE, at[1]);
            terminal.bind(settings);
            String on = at[0] + ", outline " + at[1];
            boolean cased = !at[2].isEmpty();
            assertEquals(on, cased, terminal.isCased());
            assertEquals(on + ": the corner", cased ? set : card, terminal.cardRadiusPx(), 0.01f);
            assertEquals(on + ": the terminal keeps its size", clear, terminal.cornerRadiusPx(), 0.01f);
        }
    }

    private static Bundle put(BuiltinWidgetView.ConfigField field, Bundle settings, boolean on) {
        return BuiltinWidgetRows.with(settings, field.key,
            BuiltinWidgetRows.switched(field, on, settings));
    }

    private static void assertOutline(TerminalWidgetView terminal, BuiltinWidgetView.ConfigField field,
                                      Bundle settings, boolean on) {
        terminal.bind(settings);
        assertEquals("drawn with " + settings, on, terminal.isOutlined());
        assertEquals("the switch with " + settings, on ? "on" : "off",
            BuiltinWidgetConfigSheet.startValue(field, settings));
    }

    /**
     * A light page over a dark patch: the measured inks land pale. What the kinds lay on or
     * under that ink (the Media disc's glyph, a reply composer, a ring toned against the card)
     * must follow the wallpaper, not the light card Bare never draws.
     */
    @Test
    public void aBareStyleWhoseInkFlipsKeepsItsGroundsAndDiscReadable() {
        BuiltinWidgetStyle day = dayStyle();
        int ground = 0xFF15171A;
        OnGlass.Resolution answer = OnGlass.resolveBareWidget(ground, day.onSurfaceVariant,
            OnGlass.TARGET_BODY_TEXT, day.primary, OnGlass.TARGET_LARGE_TEXT, day.card, false);
        int ink = OnGlass.bareInk(answer, day.onSurface, OnGlass.TARGET_BODY_TEXT, false);
        int primary = OnGlass.bareInk(answer, day.primary, OnGlass.TARGET_LARGE_TEXT, false);
        BuiltinWidgetStyle bare = day.bare(ink, ink, primary, day.warm, answer.surface);
        assertTrue("the ink flipped pale", OnGlass.ratio(ink, ground) >= OnGlass.TARGET_BODY_TEXT);
        assertTrue("the disc's glyph reads on the measured primary",
            OnGlass.ratio(bare.onPrimary, bare.primary) >= OnGlass.TARGET_LARGE_TEXT);
        assertTrue("text reads on a container",
            OnGlass.ratio(bare.onSurface, bare.containerHigh) >= OnGlass.TARGET_BODY_TEXT);
        assertTrue("what the ink is toned against is the wallpaper, not the light card",
            OnGlass.ratio(bare.onSurface, bare.card) >= OnGlass.TARGET_BODY_TEXT);
    }

    /** A re-dress with the same measurement keeps the same style, so nothing is built again. */
    @Test
    public void aBareStyleAskedTwiceWithTheSameMeasurementIsTheSameStyle() {
        BuiltinWidgetStyle day = dayStyle();
        int ground = 0xFFB0B4BA;
        BuiltinWidgetStyle first = day.bare(day.onSurface, day.onSurfaceVariant, day.primary,
            day.warm, ground);
        assertSame(first, day.bare(day.onSurface, day.onSurfaceVariant, day.primary, day.warm,
            ground));
    }
}
