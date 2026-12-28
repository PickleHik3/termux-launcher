package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.Color;
import android.os.Build;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.termux.R;
import com.termux.app.launcher.AppShelf;
import com.termux.app.launcher.drawer.AppDrawerContentView;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A Look that wears no blur (Prism) still dresses the drawer in glass: the card, the search field
 * and the section switch show the wallpaper itself with the Look's light, as the dock does, and
 * never drop to the solid fallback (pong, 2026-12-17).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class DrawerClearGlassTest {

    private FakeChromeSurfaces surfaces;
    private ChromeRenderer chrome;
    private FrameLayout root;

    @Before
    public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        root = new FrameLayout(activity);
        activity.setContentView(root);
        surfaces = new FakeChromeSurfaces(activity);
        surfaces.views.put(R.id.activity_termux_root_view, root);
        // Prism: the drawer's sheet look wears 0 dp of blur.
        surfaces.dockBlurRadiusDp = 0;
        chrome = new ChromeRenderer(surfaces, null);
    }

    @Test
    public void theDrawerCardWearsGlassUnderALookWithNoBlur() {
        ImageView frost = new ImageView(root.getContext());
        frost.setVisibility(View.GONE);
        root.addView(frost, new FrameLayout.LayoutParams(100, 200));
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        assertTrue(chrome.frost().applyAppDrawer(frost));
        assertEquals(View.VISIBLE, frost.getVisibility());
    }

    @Test
    public void theSearchFieldAndSwitchWearGlassUnderALookWithNoBlur() {
        DrawerCardGlassStyle style = cardStyle(true);
        style.setWanted(true);
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        assertNotNull("a glass frame, not the solid fallback", style.paneGlassBlurFrame());
        assertTrue(style.isPaneGlassActive());
    }

    /**
     * A radius of 0 also means the wallpaper is the ROM's default picture nobody chose: there the
     * drawer keeps its plain tint and never shows that picture sharp.
     */
    @Test
    public void theDrawerCardWearsNoGlassOverAWallpaperItMayNotRead() {
        surfaces.wallpaperSampleable = false;
        ImageView frost = new ImageView(root.getContext());
        root.addView(frost, new FrameLayout.LayoutParams(100, 200));
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        assertFalse(chrome.frost().applyAppDrawer(frost));
    }

    @Test
    public void theSearchFieldAndSwitchWearNoGlassOverAWallpaperTheyMayNotRead() {
        DrawerCardGlassStyle style = cardStyle(false);
        style.setWanted(true);
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        assertNull(style.paneGlassBlurFrame());
        assertFalse(style.isPaneGlassActive());
    }

    /** A pale veil over a dark card asks for dark text, whatever reads on the card itself. */
    @Test
    public void theInkOnAVeilIsSolvedWithTheVeilOverTheCard() {
        AppShelf shelf = new AppShelf(root);
        shelf.setDrawerCardInk(Color.BLACK, Color.WHITE, Color.WHITE);
        DrawerCardGlassStyle style = cardStyle(true);
        assertTrue(ColorUtils.calculateLuminance(style.inkOver(shelf, 0x99FFFFFF)) < 0.1);
        assertTrue(ColorUtils.calculateLuminance(style.inkOver(shelf, 0x99000000)) > 0.5);
    }

    /** Turned on its side with the drawer open, the search bar's glass is as wide as the bar. */
    @Test
    public void theSearchBarsGlassFollowsTheBarsWidthWhenThePhoneTurns() {
        DrawerCardGlassStyle style = cardStyle(true);
        AppDrawerContentView drawer = new AppDrawerContentView(root.getContext());
        drawer.setCapsule(true);
        root.addView(drawer, new FrameLayout.LayoutParams(400, 800));
        drawer.setSwitchGlassSource(wanted -> {
            style.setWanted(wanted);
            return wanted ? style : null;
        });
        drawer.setDrawerOpenForGlass(true);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertGlassFillsTheBar(drawer);

        for (int[] size : new int[][] {{800, 400}, {400, 800}}) {
            drawer.setLayoutParams(new FrameLayout.LayoutParams(size[0], size[1]));
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertGlassFillsTheBar(drawer);
        }
    }

    private static void assertGlassFillsTheBar(AppDrawerContentView drawer) {
        View bar = drawer.getSearchPill();
        View glass = drawer.getChildAt(drawer.indexOfChild(bar) - 1);
        assertTrue(glass instanceof com.termux.app.terminal.PaneGlassBackdropView);
        assertEquals(View.VISIBLE, glass.getVisibility());
        android.graphics.Outline outline = new android.graphics.Outline();
        glass.getOutlineProvider().getOutline(glass, outline);
        android.graphics.Rect drawn = new android.graphics.Rect();
        assertTrue(outline.getRect(drawn));
        assertEquals(new android.graphics.Rect(0, 0, bar.getWidth(), bar.getHeight()), drawn);
    }

    /**
     * A drawer that is only ready to open, before a pull or just after a close, stands on the
     * stored picture: a Live slot is taken from what is on screen, so only an open drawer asks.
     */
    @Test
    public void onlyAnOpenDrawerAsksForLiveGlass() {
        DrawerCardGlassStyle style = cardStyle(true);
        AppDrawerContentView drawer = new AppDrawerContentView(root.getContext());
        root.addView(drawer, new FrameLayout.LayoutParams(400, 800));
        List<String> asked = new ArrayList<>();
        drawer.setSwitchGlassSource(wanted -> {
            style.setWanted(wanted);
            return wanted ? style : null;
        });
        drawer.setSearchGlassHost(new AppDrawerContentView.SearchGlassHost() {
            @Nullable @Override public LivePicture wear(@NonNull View slab, int blurDp,
                                                        @Nullable Runnable redress) {
                asked.add("live");
                return null;
            }
            @Override public void drop(@NonNull View slab) { asked.add("drop"); }
            @Override public int blurDp() { return 0; }
        });
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        drawer.keepGlassReady(true);
        assertFalse("dressed ahead", asked.contains("live"));
        asked.clear();
        drawer.setDrawerOpenForGlass(true);
        assertEquals("open", Collections.singletonList("live"), asked);
        asked.clear();
        drawer.setDrawerOpenForGlass(false);
        assertEquals("closed, still dressed", Collections.singletonList("drop"), asked);
        assertNotNull(style.paneGlassBlurFrame());
        drawer.keepGlassReady(false);
        assertFalse("let go", style.isPaneGlassActive());
    }

    private DrawerCardGlassStyle cardStyle(boolean sampleable) {
        return new DrawerCardGlassStyle(root.getContext(), chrome,
            new DrawerCardGlassStyle.Host() {
                @Nullable @Override public TermuxAppSharedPreferences preferences() { return null; }
                @Override public View wallpaperFrame() { return root; }
                @Override public boolean wallpaperPassthrough() { return true; }
                @Override public int cardBlurDp() { return 0; }
                @Override public boolean wallpaperSampleable() { return sampleable; }
                @Override public int glassBaseColor() { return 0xFF202020; }
                @Nullable @Override public GlassRefraction.Look refraction() { return null; }
                @Nullable @Override public WallpaperParallax parallax() { return null; }
            });
    }
}
