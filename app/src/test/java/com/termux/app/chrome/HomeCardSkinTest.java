package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.Build;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.widget.builtin.BuiltinWidgetGlass;
import com.termux.app.terminal.PaneGlassBackdropView;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * The order a Home card's dress is made in, through the module's interface and a fake glass door,
 * so it holds for the widget card and the AI pane alike.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = Application.class)
public class HomeCardSkinTest {

    private Context context;
    private LookGlassStyle look;
    private PaneGlassBackdropView slab;
    private int asked;
    private int dropped;
    private int redresses;
    private HomeCardSkin skin;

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
        slab = new PaneGlassBackdropView(context);
        skin = new HomeCardSkin(() -> redresses++);
        skin.setDoor(new HomeCardSkin.GlassDoor() {
            @Nullable @Override
            public LivePicture wear(@NonNull PaneGlassBackdropView s, int blurDp,
                                    @Nullable Runnable redress) {
                asked++;
                return null;
            }

            @Override public void drop(@NonNull PaneGlassBackdropView s) { dropped++; }
        });
    }

    @Test
    public void theBlurFrameIsHeldOnlyWhileShownAndNoSystemAskPutsTheGlassDown() {
        BuiltinWidgetGlass.SystemAsks none = new BuiltinWidgetGlass.SystemAsks(false, false, false);
        BuiltinWidgetGlass.SystemAsks saver = new BuiltinWidgetGlass.SystemAsks(true, false, false);
        assertTrue(HomeCardSkin.frameWanted(true, true, none));
        assertFalse("hidden", HomeCardSkin.frameWanted(true, false, none));
        assertFalse("detached", HomeCardSkin.frameWanted(false, true, none));
        assertFalse("battery saver", HomeCardSkin.frameWanted(true, true, saver));

        skin.holdFrame(look);
        assertTrue(look.isWorn());
        skin.holdFrame(look);
        assertTrue("a repeat holds the one frame", look.isWorn());
        skin.holdFrame(null);
        assertFalse(look.isWorn());
    }

    @Test
    public void theEntryIsHeldWhileGlassIsWornAndPresentAndGivenBackOtherwise() {
        skin.syncLive(slab, true, true, 20);
        assertEquals(1, asked);
        skin.syncLive(slab, true, true, 20);
        assertEquals("each pass asks again; the door answers idempotently", 2, asked);
        assertEquals(0, dropped);

        // Hidden (a pane held off screen): the entry goes.
        skin.syncLive(slab, true, false, 20);
        assertEquals(1, dropped);
        // Nothing held: nothing more to give back.
        skin.syncLive(slab, true, false, 20);
        assertEquals(1, dropped);

        skin.syncLive(slab, true, true, 20);
        // The glass put down (solid card): the entry goes.
        skin.syncLive(slab, false, true, 20);
        assertEquals(2, dropped);
    }

    @Test
    public void leavingTheWindowPutsTheFrameAndTheEntryDown() {
        skin.holdFrame(look);
        skin.syncLive(slab, true, true, 20);
        skin.release(slab);
        assertFalse(look.isWorn());
        assertEquals(1, dropped);
    }

    @Test
    public void aHiddenSlabAsksForNoEntry() {
        slab.setVisibility(View.GONE);
        skin.syncLive(slab, true, true, 20);
        assertEquals(0, asked);
        assertFalse(HomeCardSkin.liveWanted(Build.VERSION_CODES.R, true, true, true));
        assertTrue(HomeCardSkin.liveWanted(Build.VERSION_CODES.S, true, true, true));
        assertFalse(HomeCardSkin.liveWanted(Build.VERSION_CODES.S, true, true, false));
    }

    @Test
    public void aDoorMadeOnFirstWantIsMadeOnceAndNotBeforeTheSlabWantsIt() {
        HomeCardSkin lazy = new HomeCardSkin(() -> { });
        int[] made = {0};
        lazy.setDoorSource(() -> {
            made[0]++;
            return new HomeCardSkin.GlassDoor() {
                @Nullable @Override
                public LivePicture wear(@NonNull PaneGlassBackdropView s, int blurDp,
                                        @Nullable Runnable redress) { return null; }
                @Override public void drop(@NonNull PaneGlassBackdropView s) { }
            };
        });
        lazy.syncLive(slab, false, true, 20);
        assertEquals(0, made[0]);
        lazy.syncLive(slab, true, true, 20);
        lazy.syncLive(slab, true, true, 20);
        assertEquals(1, made[0]);
    }

    @Test
    public void theSolidCardHasNoFillAndTheRimOnlyWhereItWouldVanish() {
        View view = sized(100, 100);
        int card = 0xFF202020;
        // No ink band (a picker card): the plain card.
        assertFalse(skin.solve(view, null, slab, false, card, Color.TRANSPARENT, 0xFFCCCCCC,
            0xFF88AAFF));
        assertEquals(Color.TRANSPARENT, skin.fill());
        assertFalse(skin.edgeRim());
        assertEquals(card, skin.ground());

        // A wallpaper the card matches: the rim shows; the answer reports the move.
        assertTrue(skin.solve(view, ink(card), slab, false, card, Color.TRANSPARENT, 0xFFCCCCCC,
            0xFF88AAFF));
        assertTrue(skin.edgeRim());
        assertEquals(Color.TRANSPARENT, skin.fill());
        // The same answer again moves nothing.
        assertFalse(skin.solve(view, ink(card), slab, false, card, Color.TRANSPARENT, 0xFFCCCCCC,
            0xFF88AAFF));
        // A wallpaper far from the card: no rim.
        assertTrue(skin.solve(view, ink(0xFFFFFFFF), slab, false, card, Color.TRANSPARENT,
            0xFFCCCCCC, 0xFF88AAFF));
        assertFalse(skin.edgeRim());
    }

    @Test
    public void theCardOnGlassHoldsTheLiftAndVeilAndAnEvenOut() {
        View view = sized(100, 100);
        int card = 0xFF202020;
        int tint = 0x40202020;
        skin.solve(view, ink(0xFFFFFFFF), slab, true, card, tint, 0xFFCCCCCC, 0xFF88AAFF);
        WidgetBody.Answer expect = new WidgetBody.Answer();
        WidgetBody.solve(ink(0xFFFFFFFF), new Rect(0, 0, 100, 100), true, card, tint, 0xFFCCCCCC,
            0xFF88AAFF, expect);
        assertEquals(expect.fill, skin.fill());
        assertFalse(skin.edgeRim());
        // Clearing the card (a Bare widget) reports what it put down.
        assertTrue(skin.clearCard(0xFF123456));
        assertEquals(Color.TRANSPARENT, skin.fill());
        assertEquals(0xFF123456, skin.ground());
        assertFalse(skin.clearCard(0xFF123456));
    }

    @Test
    public void aCardWithNoSizeSolvesNoInk() {
        View view = new View(context);
        assertFalse(skin.place(view));
        assertFalse(skin.solve(view, ink(0xFFFFFFFF), slab, false, 0xFF202020, Color.TRANSPARENT,
            0xFFCCCCCC, 0xFF88AAFF));
        assertFalse(skin.edgeRim());
    }

    @Test
    public void theSystemWatchIsOneAndStopsOnRequest() {
        int[] flips = {0};
        skin.watchSystem(context, () -> flips[0]++);
        skin.watchSystem(context, () -> flips[0]++);
        skin.unwatchSystem();
        skin.unwatchSystem();
        assertEquals(0, flips[0]);
    }

    @NonNull private View sized(int w, int h) {
        View view = new View(context);
        view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, w, h);
        return view;
    }

    @NonNull private static WidgetInkSource ink(int wallpaper) {
        return new WidgetInkSource() {
            @NonNull @Override public ChromeInk.Polarity widgetPolarity() {
                return ChromeInk.Polarity.PALE_INK;
            }
            @Override public boolean widgetFrameReady() { return true; }
            @NonNull @Override public OnGlass.Resolution widgetInk(@NonNull Rect rootRect, int body,
                                                                   int veilColor, int textInk,
                                                                   int graphicInk) {
                return OnGlass.resolveWidget(wallpaper, body, textInk, OnGlass.TARGET_BODY_TEXT,
                    graphicInk, OnGlass.TARGET_LARGE_TEXT, veilColor);
            }
            @Override public int widgetWallpaper(@NonNull Rect rootRect) { return wallpaper; }
        };
    }
}
