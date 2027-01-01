package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Rect;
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
public class HomeCardParityTest {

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
            @Override public int paneGlassBlurDp() { return 0; }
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
        assertSame(look, HomeCardSkin.look(wall));
        assertNotSame(wall, HomeCardSkin.look(wall));
        WidgetPaneFrame home = new WidgetPaneFrame(context);
        home.applyStyle(wall);
        assertSame(look, home.widgetGlassStyle());
        assertEquals(null, HomeCardSkin.look(null));
    }

    @Test
    public void glassIsWornAsByACardThatFollowsThePage() {
        BuiltinWidgetGlass.SystemAsks none = new BuiltinWidgetGlass.SystemAsks(false, false, false);
        BuiltinWidgetGlass.SystemAsks saver = new BuiltinWidgetGlass.SystemAsks(true, false, false);
        PaneSurfaceStyle on = terminalStyle(null);
        assertEquals(BuiltinWidgetGlass.glassWorn(true, false, true, true, false, false, false),
            HomeCardSkin.glassWorn(on, true, none));
        assertEquals(false, HomeCardSkin.glassWorn(on, false, none));
        assertEquals(false, HomeCardSkin.glassWorn(on, true, saver));
        assertEquals(false, HomeCardSkin.glassWorn(null, true, none));
        assertEquals(false, HomeCardSkin.frameWanted(true, true, saver));
        assertTrue(HomeCardSkin.frameWanted(true, true, none));
    }

    @Test
    public void theSolidCardIsTheWidgetCardOnEitherSide() {
        BuiltinWidgetStyle widget = BuiltinWidgetStyle.resolve(context,
            BuiltinWidgetStyle.Numerals.SANS, false, null);
        assertEquals(widget.card, HomeCardSkin.card(context, false));
        assertEquals(widget.onInk(true).card, HomeCardSkin.card(context, true));
    }

    @Test
    public void theAssistantsPageHasNoFrameAndTheWidgetCardsColourWhereTheLooksGlassIsNotReady() {
        // The terminal's glass is on, but the Look's frame is not resident (no wallpaper frame): a Home card wears its solid
        // card there, and the page is that colour from one end of the screen to the other.
        Context themed = new android.view.ContextThemeWrapper(context,
            com.google.android.material.R.style.Theme_Material3_DayNight_NoActionBar);
        int[] ground = {0};
        AssistantPageView pane = new AssistantPageView(themed, new com.termux.app.page.PageHost() {
            @Override public void fieldFocusChanged(boolean focused) { }
            @Override public void ground(int colour) { ground[0] = colour; }
        });
        pane.applyStyle(terminalStyle(look));
        assertNull("no card of its own", pane.getBackground());
        assertFalse(pane.framed());
        // The side follows the chrome's ink polarity, as a widget card's does.
        boolean pale = look.widgetPolarity() == ChromeInk.Polarity.PALE_INK;
        assertEquals(HomeCardSkin.card(themed, pale), ground[0]);
    }
}
