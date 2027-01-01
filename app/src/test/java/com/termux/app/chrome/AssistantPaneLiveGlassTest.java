package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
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
        theCardIsReadOnItsPart(PageHost.NONE);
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
