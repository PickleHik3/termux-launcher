package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;

import com.termux.app.assistant.AssistantPageView;
import com.termux.app.glass.GlassService;
import com.termux.app.launcher.widget.builtin.BuiltinWidgetGlass;
import com.termux.app.page.PageHost;
import com.termux.app.page.Pages;
import com.termux.app.terminal.PaneSurfaceStyle;
import com.termux.app.window.FramePipeline;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * The AI pane joins the glass service as a Home widget card's slab does (ADR 0029 §1): worn
 * glass declares one entry through the AI page, so with Live blur on it draws the same picture
 * as the cards on Home, and the entry goes when the pane leaves the window.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = Application.class)
public class AssistantPaneLiveGlassTest {

    @Test
    public void theWornPaneDeclaresOneEntryThroughItsPageAndGivesItBack() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(com.google.android.material.R.style.Theme_Material3_DayNight_NoActionBar);
        GlassService glass = new GlassService(new FramePipeline());
        Pages pages = new Pages(PageHost.NONE, () -> { });
        pages.setGlass(glass);
        PageHost host = new PageHost() {
            @Override public void fieldFocusChanged(boolean focused) { }
            @Override public DeclaredSlabs glassSlabs() {
                return new DeclaredSlabs(glass, pages::declareGlass);
            }
        };
        FrameLayout root = new FrameLayout(activity);
        activity.setContentView(root, new ViewGroup.LayoutParams(1080, 1800));
        AssistantPageView view = new AssistantPageView(activity, host);
        pages.put(7, view);
        root.addView(view, new FrameLayout.LayoutParams(1080, 1800));

        LookGlassStyle look = look(activity);
        assertTrue("the Look wears glass here", HomeCardSkin.glassWorn(look,
            look.widgetFrameReady(), new BuiltinWidgetGlass.SystemAsks(false, false, false)));
        view.applyStyle(style(look));
        assertEquals(1, glass.size());
        view.applyStyle(style(look));
        assertEquals("a repeat dress keeps the one entry", 1, glass.size());

        root.removeView(view);
        assertEquals(0, glass.size());
    }

    @Test
    public void aPageHeldOffScreenHoldsNoEntryAndNoBlurFrame() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(com.google.android.material.R.style.Theme_Material3_DayNight_NoActionBar);
        GlassService glass = new GlassService(new FramePipeline());
        Pages pages = new Pages(PageHost.NONE, () -> { });
        pages.setGlass(glass);
        PageHost host = new PageHost() {
            @Override public void fieldFocusChanged(boolean focused) { }
            @Override public DeclaredSlabs glassSlabs() {
                return new DeclaredSlabs(glass, pages::declareGlass);
            }
        };
        FrameLayout root = new FrameLayout(activity);
        activity.setContentView(root, new ViewGroup.LayoutParams(1080, 1800));
        AssistantPageView view = new AssistantPageView(activity, host);
        pages.put(7, view);
        root.addView(view, new FrameLayout.LayoutParams(1080, 1800));
        LookGlassStyle look = look(activity);
        view.applyStyle(style(look));
        assertEquals(1, glass.size());
        assertTrue(look.isWorn());

        // The wall hides a page it is not on; the view tree here has no window to aggregate it.
        view.setVisibility(View.INVISIBLE);
        view.onVisibilityAggregated(false);
        assertEquals("off-screen: no entry", 0, glass.size());
        assertFalse("off-screen: no blur frame held", look.isWorn());

        view.setVisibility(View.VISIBLE);
        view.onVisibilityAggregated(true);
        assertEquals("shown again: one entry", 1, glass.size());
        assertTrue(look.isWorn());
    }

    /** The card stands left of Home: it is read there also when it is dressed with Home in front. */
    @Test
    public void theCardIsReadOnTheAssistantsPartOfThePicture() {
        theCardIsReadOnItsPart(new PageHost() {
            @Override public void fieldFocusChanged(boolean focused) { }
            @NonNull @Override public PageEffect effect() { return new PageEffect(com.termux.app.terminal.PaneRetroStyle.CRT_AMBER, 1f, null, null); }
        });
    }

    private static void theCardIsReadOnItsPart(@NonNull PageHost host) {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(com.google.android.material.R.style.Theme_Material3_DayNight_NoActionBar);
        FrameLayout root = new FrameLayout(activity);
        activity.setContentView(root, new ViewGroup.LayoutParams(1080, 1800));
        AssistantPageView view = new AssistantPageView(activity, host);
        root.addView(view, new FrameLayout.LayoutParams(1080, 1800));
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertTrue(view.getWidth() > 0);
        ChromeRenderer chrome = new ChromeRenderer(new FakeChromeSurfaces(activity), null);
        java.util.List<Rect> asked = new java.util.ArrayList<>();
        chrome.ink().backdrops().setSampler(rect -> {
            asked.add(new Rect(rect));
            return 0xFF202226;
        });
        view.applyStyle(style(look(activity, chrome)));
        int[] at = new int[2];
        GlassAnchor.layoutOriginOnScreen(view, at, new int[2]);
        assertFalse(asked.isEmpty());
        for (Rect rect : asked) {
            assertEquals(at[0] - 135, rect.left);
            assertEquals(at[1] + 240, rect.top);
        }
    }

    /** Without a frame the page is a Workspace's window: its ground is that one's, whatever lies on the screen, and no more. */
    @Test
    public void thePageLaysAWindowsGroundAndNothingMore() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(com.google.android.material.R.style.Theme_Material3_DayNight_NoActionBar);
        int[] laid = {0};
        com.termux.app.tiling.desktop.WindowGround[] window = {ground(118, 0xFF7C7873)};
        PageHost host = new PageHost() {
            @Override public void fieldFocusChanged(boolean focused) { }
            @Override public void ground(int colour) { laid[0] = colour; }
            @Override public com.termux.app.tiling.desktop.WindowGround windowGround(@NonNull Rect onScreen, int surface, int onSurface) {
                return window[0];
            }
        };
        FrameLayout root = new FrameLayout(activity);
        activity.setContentView(root, new ViewGroup.LayoutParams(1080, 1800));
        AssistantPageView view = new AssistantPageView(activity, host);
        root.addView(view, new FrameLayout.LayoutParams(1080, 1800));
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        ChromeRenderer chrome = new ChromeRenderer(new FakeChromeSurfaces(activity), null);
        PaneSurfaceStyle style = style(look(activity, chrome));
        view.applyStyle(style);
        assertEquals("as see-through as a window", window[0].colour, laid[0]);
        // No Blur here: the screen's own ground is seen through the glass, so the page lays none over it.
        assertEquals(View.INVISIBLE, view.getChildAt(1).getVisibility());
        view.groundMayHaveMoved();
        assertEquals("asked again, the same", window[0].colour, laid[0]);

        window[0] = ground(200, 0xFF504C48);
        view.groundMayHaveMoved();
        assertEquals("the windows' Opacity moved", window[0].colour, laid[0]);

        window[0] = ground(255, 0xFF101418);
        view.groundMayHaveMoved();
        assertEquals("a window that hides the wallpaper hides it here too", View.VISIBLE, view.getChildAt(1).getVisibility());
    }

    /** A window without Blur stands on the sharp wallpaper in the glass's colours, and the page with it; a widget asks for none. */
    @Test
    public void withoutBlurAWindowsGlassIsClearAndAWidgetsIsBare() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        View wallpaper = new View(activity);
        wallpaper.layout(0, 0, 100, 200);
        ChromeRenderer chrome = new ChromeRenderer(new FakeChromeSurfaces(activity), null);
        LookGlassStyle.Host host = new LookGlassStyle.Host() {
            @Override public TermuxAppSharedPreferences preferences() { return null; }
            @Override public View wallpaperFrame() { return wallpaper; }
            @Override public boolean wallpaperBlurs() { return true; }
            @Override public int glassBaseColor() { return 0xFF1C1B1F; }
            @Override public GlassRefraction.Look refraction() { return null; }
            @Override public WallpaperParallax parallax() { return null; }
            @NonNull @Override public int[] assistantInPicture() { return new int[2]; }
            @Override public LookGlassSpec spec() { return LookGlassSpec.of(true, 0, 40, 0, 20, 24); }
        };
        LookGlassStyle window = new LookGlassStyle(activity, chrome, host, com.termux.app.look.Wearer.TILED_WINDOW);
        assertNull("nothing is held before it is worn", window.paneGlassBlurFrame());
        window.setPaneWorn(true);
        assertSame(chrome.blurCache().obtain(0, wallpaper), window.paneGlassBlurFrame());
        assertNotNull(window.paneGlassBlurFrame());
        LookGlassStyle widget = new LookGlassStyle(activity, chrome, host);
        widget.setPaneWorn(true);
        assertNull(widget.paneGlassBlurFrame());
    }

    private static com.termux.app.tiling.desktop.WindowGround ground(int alpha, int face) {
        GlassService glass = new GlassService(new FramePipeline());
        glass.setInkEngine(new GlassService.InkEngine() {
            @Override public int ink(@NonNull Rect rect, float opacity, int tintRgb, boolean overGround, int themeInk) { return themeInk; }
            @Override public int face(@NonNull Rect rect, float opacity, int tintRgb) { return 0; }
            @Override public int paneGroundAlpha(@NonNull com.termux.app.glass.WindowSpot spot, int lookAlpha, int ground, int foreground) { return alpha; }
            @Override public int behindPane(@NonNull com.termux.app.glass.WindowSpot spot, int foreground) { return face; }
            @Override public int generation() { return 0; }
        });
        com.termux.app.look.TrmxGlass.Worn windows = SheetLook.trmxLook(null).wear(com.termux.app.look.Wearer.TILED_WINDOW);
        return com.termux.app.tiling.desktop.WindowGround.at(new com.termux.app.glass.WindowSpot(new Rect(), com.termux.app.glass.WindowSpot.ASSISTANT, 0),
            glass, new com.termux.app.tiling.desktop.PaneGroundTint(() -> null, (hue, amount, on) -> on), windows, 4.5d, true,
            0xFF101418, 0xFFE3E2E6, 0xFF101418, 0xFFE3E2E6);
    }

    @NonNull private static LookGlassStyle look(@NonNull Activity activity) {
        return look(activity, new ChromeRenderer(new FakeChromeSurfaces(activity), null));
    }

    @NonNull private static LookGlassStyle look(@NonNull Activity activity, @NonNull ChromeRenderer chrome) {
        return new LookGlassStyle(activity, chrome,
            new LookGlassStyle.Host() {
                @Override public TermuxAppSharedPreferences preferences() { return null; }
                @Override public View wallpaperFrame() { return null; }
                @Override public boolean wallpaperBlurs() { return false; }
                @Override public int glassBaseColor() { return 0xFF1C1B1F; }
                @Override public GlassRefraction.Look refraction() { return null; }
                @Override public WallpaperParallax parallax() { return null; }
                @NonNull @Override public int[] assistantInPicture() { return new int[] {-135, 240}; }
                // Glass on with no blur frame to wait for, so the slab is worn at once.
                @Override public LookGlassSpec spec() {
                    return LookGlassSpec.of(true, 0, 40, 0, 20, 24);
                }
            });
    }

    @NonNull private static PaneSurfaceStyle style(@NonNull LookGlassStyle look) {
        return new PaneSurfaceStyle() {
            @Override public boolean isPaneGlassActive() { return true; }
            @Override public int paneGlassBlurDp() { return 0; }
            @Override public Bitmap paneGlassBlurFrame() { return null; }
            @NonNull @Override public Rect paneGlassBlurFrameRect() { return new Rect(); }
            @Override public android.graphics.ColorFilter paneGlassFrostFilter() { return null; }
            @Override public int paneGlassTintColor() { return 0x80FF0000; }
            @Override public android.graphics.drawable.Drawable paneGlassGrainLayer() { return null; }
            @Override public int paneGlassGrainStrength() { return 0; }
            @Override public float paneGlassCornerRadiusPx() { return 0f; }
            @Override public int paneGapDp() { return 0; }
            @Override public LookGlassStyle lookGlass() { return look; }
        };
    }
}
