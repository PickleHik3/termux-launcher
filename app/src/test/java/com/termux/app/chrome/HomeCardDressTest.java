package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.AssistantPageView;
import com.termux.app.launcher.widget.builtin.BuiltinWidgetGlass;
import com.termux.app.launcher.widget.builtin.BuiltinWidgetStyle;
import com.termux.app.terminal.PaneSurfaceStyle;
import com.termux.app.wall.WidgetPaneFrame;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * The AI page's pane is dressed from the same source as a Home widget card (ADR 0025, amended
 * 2026-12-06): the Look's glass, not the terminal's, and the widget card where a card is solid.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class HomeCardDressTest {

    private Context context;
    private LookGlassStyle look;

    @Before public void setUp() {
        context = RuntimeEnvironment.getApplication();
        look = new LookGlassStyle(context,
            new ChromeRenderer(new FakeChromeSurfaces(context), null),
            new LookGlassStyle.Host() {
                @Override public TermuxAppSharedPreferences preferences() { return null; }
                @Override public View wallpaperFrame() { return null; }
                @Override public boolean wallpaperBlurs() { return false; }
                @Override public int glassBaseColor() { return 0xFF1C1B1F; }
                @Override public GlassRefraction.Look refraction() { return null; }
                @Override public WallpaperParallax parallax() { return null; }
            });
    }

    /** The terminal's own glass, on: what the pane wore before, and must not wear now. */
    @NonNull private PaneSurfaceStyle terminalStyle(@Nullable LookGlassStyle lookGlass) {
        return new PaneSurfaceStyle() {
            @Override public boolean isPaneGlassActive() { return true; }
            @Override public Bitmap paneGlassBlurFrame() {
                return Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888);
            }
            @NonNull @Override public Rect paneGlassBlurFrameRect() { return new Rect(0, 0, 100, 200); }
            @Override public android.graphics.ColorFilter paneGlassFrostFilter() { return null; }
            @Override public int paneGlassTintColor() { return 0x80FF0000; }
            @Override public android.graphics.drawable.Drawable paneGlassGrainLayer() { return null; }
            @Override public int paneGlassGrainStrength() { return 0; }
            @Override public float paneGlassCornerRadiusPx() { return 0f; }
            @Override public int paneGapDp() { return 0; }
            @Override public LookGlassStyle lookGlass() { return lookGlass; }
        };
    }

    @Test
    public void aHomeCardAndTheAiPaneReadTheLooksGlassNotTheTerminals() {
        PaneSurfaceStyle wall = terminalStyle(look);
        assertSame(look, HomeCardDress.look(wall));
        assertNotSame(wall, HomeCardDress.look(wall));
        WidgetPaneFrame home = new WidgetPaneFrame(context);
        home.applyStyle(wall);
        assertSame(look, home.widgetGlassStyle());
        assertEquals(null, HomeCardDress.look(null));
    }

    @Test
    public void glassIsWornAsByACardThatFollowsThePage() {
        BuiltinWidgetGlass.SystemAsks none = new BuiltinWidgetGlass.SystemAsks(false, false, false);
        BuiltinWidgetGlass.SystemAsks saver = new BuiltinWidgetGlass.SystemAsks(true, false, false);
        PaneSurfaceStyle on = terminalStyle(null);
        assertEquals(BuiltinWidgetGlass.glassWorn(true, false, true, true, false, false, false),
            HomeCardDress.glassWorn(on, true, none));
        assertEquals(false, HomeCardDress.glassWorn(on, false, none));
        assertEquals(false, HomeCardDress.glassWorn(on, true, saver));
        assertEquals(false, HomeCardDress.glassWorn(null, true, none));
        assertEquals(false, HomeCardDress.holdsFrame(saver));
        assertTrue(HomeCardDress.holdsFrame(none));
    }

    @Test
    public void theSolidCardIsTheWidgetCardOnEitherSide() {
        BuiltinWidgetStyle widget = BuiltinWidgetStyle.resolve(context,
            BuiltinWidgetStyle.Numerals.SANS, false, null);
        assertEquals(widget.card, HomeCardDress.card(context, false));
        assertEquals(widget.onInk(true).card, HomeCardDress.card(context, true));
    }

    @Test
    public void theCardOnGlassLaysTheWidgetsLiftAndVeil() {
        WidgetInkSource ink = new WidgetInkSource() {
            @NonNull @Override public ChromeInk.Polarity widgetPolarity() {
                return ChromeInk.Polarity.PALE_INK;
            }
            @Override public boolean widgetFrameReady() { return true; }
            @NonNull @Override public OnGlass.Resolution widgetInk(@NonNull Rect rootRect, int body,
                                                                   int veilColor, int textInk,
                                                                   int graphicInk) {
                return OnGlass.resolveWidget(0xFFFFFFFF, body, textInk,
                    OnGlass.TARGET_BODY_TEXT, graphicInk, OnGlass.TARGET_LARGE_TEXT, veilColor);
            }
            @Override public int widgetWallpaper(@NonNull Rect rootRect) { return 0xFFFFFFFF; }
        };
        Rect rect = new Rect(0, 0, 100, 100);
        int tint = 0x40202020;
        BuiltinWidgetStyle widget = BuiltinWidgetStyle.resolve(context,
            BuiltinWidgetStyle.Numerals.SANS, true, null).onInk(true);
        WidgetBody.Answer card = new WidgetBody.Answer();
        WidgetBody.solve(ink, rect, true, widget.card, tint, widget.onSurfaceVariant,
            widget.primary, card);
        WidgetBody.Answer pane = new WidgetBody.Answer();
        HomeCardDress.solve(context, ink, rect, true, true, tint, pane);
        assertEquals(card.fill, pane.fill);
        assertEquals(card.body, pane.body);
    }

    @Test
    public void theAiPaneWearsTheWidgetCardWhereTheLooksGlassIsNotReady() {
        // The terminal's glass is on, but the Look's frame is not resident (no wallpaper frame):
        // a Home card wears its solid card there, and so does the pane.
        Context themed = new android.view.ContextThemeWrapper(context,
            com.google.android.material.R.style.Theme_Material3_DayNight_NoActionBar);
        AssistantPageView pane = new AssistantPageView(themed);
        pane.applyStyle(terminalStyle(look));
        assertTrue(pane.getBackground() instanceof GradientDrawable);
        GradientDrawable ground = (GradientDrawable) pane.getBackground();
        assertNotNull(ground.getColor());
        // The side follows the chrome's ink polarity, as a widget card's does.
        boolean pale = look.widgetPolarity() == ChromeInk.Polarity.PALE_INK;
        assertEquals(HomeCardDress.card(themed, pale), ground.getColor().getDefaultColor());
    }
}
