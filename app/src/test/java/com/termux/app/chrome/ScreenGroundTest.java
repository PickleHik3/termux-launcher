package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.page.PageKind;
import com.termux.app.page.PlaceSide;
import com.termux.app.wall.PaneWallLayout;
import com.termux.app.window.FramePipeline;
import com.termux.app.window.FrameStep;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowChoreographer;
import org.robolectric.shadows.ShadowLooper;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** What stands behind the windows as pages, Workspaces and the window in front change, and when what stands on it reads again. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "mdpi")
public class ScreenGroundTest {

    /** The Workspaces' tint at 40 percent, and Home's at 20. */
    private static final int WORKSPACE = 0x66000000, HOME = 0x33000000;
    private static final long MOVE_MS = 260L;
    private static final Rect ABOVE = new Rect(0, 0, 400, 40);

    private final FakeWindow window = new FakeWindow();
    private final FramePipeline frames = new FramePipeline();
    private final ScreenGround ground = new ScreenGround(window, window, frames);
    private GroundStripView strip;
    private View stack;

    @Before public void setUp() {
        // The animator's clock moves only as the test moves it: a fade can be met half way.
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16));
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        activity.setContentView(root);
        strip = new GroundStripView(activity);
        strip.setVisibility(View.GONE);
        PaneWallLayout wall = new PaneWallLayout(activity);
        wall.setPages(Arrays.asList(PageKind.HOME, PageKind.TERMINAL));
        stack = new View(activity);
        for (View view : new View[] {strip, wall, stack}) root.addView(view);
        for (View view : new View[] {strip, wall}) view.layout(0, 0, 400, 800);
        stack.layout(0, 0, 400, 600);
        ground.attach(strip, wall, new RetroStage(activity, new RetroStageTest.StillWindow()));
        ground.setWorkspaces(stack, into -> 0, Float.NaN);
    }

    private void onWorkspace() {
        ground.dress(true, 0);
        ground.onStackMoved(1f, PlaceSide.BELOW);
        window.heard.clear();
        // And there for a while.
        pass(200);
    }

    private static void pass(long ms) {
        for (long at = 0; at < ms; at += 16) ShadowLooper.idleMainLooper(16, TimeUnit.MILLISECONDS);
    }

    private static void runFade() {
        pass(MOVE_MS * 2);
    }

    @Test public void homeAndTheWorkspacesWearTheirOwnTint() {
        ground.dress(true, 0xFF203040);
        assertEquals(HOME, ground.of(PageKind.HOME));
        assertEquals("the Assistant's page is Home's", HOME, ground.of(PageKind.ASSISTANT));
        assertEquals("glass panes carry the terminal's tint themselves", WORKSPACE, ground.of(PageKind.TERMINAL));
        ground.dress(false, 0xFF203040);
        assertEquals("no glass: it is folded into the ground", 0xFF, Color.alpha(ground.of(PageKind.TERMINAL)));
        assertEquals("and never shows on Home", HOME, ground.of(PageKind.HOME));
    }

    @Test public void withoutAWallpaperThereIsOneGround() {
        assertEquals("before the first dressing", window.base, windowWithout().behindPanes());
        window.wallpaper = false;
        ground.cover(0xFF445566);
        assertEquals(View.GONE, strip.getVisibility());
        for (PageKind page : new PageKind[] {PageKind.HOME, PageKind.TERMINAL}) assertEquals(0xFF445566, ground.of(page));
        assertEquals(0xFF445566, ground.behindPanes());
    }

    private ScreenGround windowWithout() {
        window.wallpaper = false;
        return new ScreenGround(window, window, new FramePipeline());
    }

    @Test public void theTintComesWithTheWorkspaceAndIsReadOnlyAtRest() {
        ground.dress(true, 0);
        assertEquals(HOME, ground.under(ABOVE));
        window.heard.clear();
        ground.onStackMoved(0.5f, PlaceSide.BELOW);
        assertEquals("between two places nothing is read", Collections.emptyList(), window.heard);
        ground.onStackMoved(1f, PlaceSide.BELOW);
        assertEquals(WORKSPACE, ground.under(ABOVE));
        assertEquals(Arrays.asList("changed", "read"), window.heard);
        window.heard.clear();
        ground.onStackMoved(2f, PlaceSide.BELOW);
        assertEquals("every Workspace has the same one", Collections.singletonList("read"), window.heard);
    }

    @Test public void aBareWindowsGroundFadesInAndIsReadOnceThere() {
        onWorkspace();
        ground.setWindow(BareGround.shell(0x80112233, 12), true, MOVE_MS);
        assertTrue(ground.isBare());
        assertEquals("the fade starts from the tint", WORKSPACE, strip.stackGround());
        assertEquals(Collections.singletonList("turned"), window.heard);
        runFade();
        assertEquals(0x80112233, strip.stackGround());
        assertEquals(255, strip.bareGlassAlpha());
        assertEquals(1f, ground.bareAmount(), 0f);
        assertEquals(Arrays.asList("turned", "changed", "read"), window.heard);
    }

    @Test public void aFadeTurnedBackGoesOnFromWhereItStands() {
        onWorkspace();
        ground.setWindow(BareGround.shell(0x80112233, 12), true, MOVE_MS);
        pass(MOVE_MS / 2);
        int half = strip.bareGlassAlpha();
        assertTrue("part way: " + half, half > 0 && half < 255);
        ground.setWindow(BareGround.shell(0x80112233, 12), false, MOVE_MS);
        assertEquals(half, strip.bareGlassAlpha());
        runFade();
        assertEquals(0, strip.bareGlassAlpha());
        assertEquals(WORKSPACE, strip.stackGround());
        assertTrue("the chrome still stands on the window", strip.chromeSeesWindow());
    }

    /** HP office, 01-01: half way in from Home or the Assistant the wallpaper lay bare round the window. */
    @Test public void aBareWindowThatSlidesInWithItsWorkspaceIsWornWholeFromTheStart() {
        ground.dress(true, 0);
        ground.onStackMoved(0f, PlaceSide.RIGHT);
        ground.setWindow(BareGround.shell(0x80112233, 12), true, MOVE_MS);
        for (float at : new float[] {0.1f, 0.5f, 0.9f, 1f}) {
            ground.onStackMoved(at, PlaceSide.RIGHT);
            pass(16);
            assertEquals("its glass at " + at, 255, strip.bareGlassAlpha());
            assertEquals("its ground at " + at, 0x80112233, strip.stackGround());
            assertEquals(1f, ground.bareAmount(), 0f);
        }
        ground.onStackMoved(0.4f, PlaceSide.RIGHT);
        assertEquals("on its way out too", 255, strip.bareGlassAlpha());
        ground.setWindow(null, false, MOVE_MS);
        assertEquals("gone with its last part", 0, strip.bareGlassAlpha());
        assertEquals(WORKSPACE, strip.stackGround());
    }

    /** Gone to without a slide the Workspace fades in, and what its window wears takes as long. */
    @Test public void aBareWindowGoneToWithoutASlideFadesInAsItsWorkspaceDoes() {
        ground.dress(true, 0);
        ground.setWindow(BareGround.shell(0x80112233, 12), true, MOVE_MS);
        ground.onStackMoved(4f, PlaceSide.BELOW);
        assertEquals(0, strip.bareGlassAlpha());
        assertEquals(WORKSPACE, strip.stackGround());
        pass(60);
        int half = strip.bareGlassAlpha();
        assertTrue("part way: " + half, half > 0 && half < 255);
        pass(80);
        assertEquals(255, strip.bareGlassAlpha());
        assertEquals(0x80112233, strip.stackGround());
        assertTrue(strip.chromeSeesWindow());
        ground.onStackMoved(2f, PlaceSide.BELOW);
        assertEquals("another Workspace is no arrival", 255, strip.bareGlassAlpha());
    }

    /**
     * HP office on its side, 01-01: the page of the Workspace gone to was made as it came, so its window told
     * the ground a moment later, and its shell's colour later still: the wallpaper lay bare round it, lighter than
     * before, until the fade to the first colour had ended.
     */
    @Test public void aWindowToldAsItsWorkspaceArrivesFadesInWithItToTheColourItHasByThen() {
        ground.dress(true, 0);
        ground.setWindow(null, false, MOVE_MS);
        ground.onStackMoved(4f, PlaceSide.BELOW);
        pass(10);
        ground.setWindow(BareGround.shell(0, 12), true, MOVE_MS);
        pass(10);
        ground.setWindow(BareGround.shell(0xC0112233, 12), true, MOVE_MS);
        pass(60);
        int alpha = strip.stackGround() >>> 24;
        int glass = strip.bareGlassAlpha();
        assertTrue("its colour comes with its glass: " + alpha + ", " + glass,
            glass > 60 && Math.abs(alpha - (0x66 + glass * (0xC0 - 0x66) / 255)) < 3);
        pass(80);
        assertEquals(255, strip.bareGlassAlpha());
        assertEquals(0xC0112233, strip.stackGround());

        // A busy phone: the window is told later than the whole fade should have taken, with the view still clear.
        ground.onStackMoved(0f, PlaceSide.BELOW);
        ground.setWindow(null, false, MOVE_MS);
        ground.onStackMoved(4f, PlaceSide.BELOW);
        stack.setAlpha(0f);
        pass(130);
        ground.setWindow(BareGround.shell(0xC0112233, 12), true, MOVE_MS);
        pass(140);
        assertEquals("with the Workspace, not after it", 255, strip.bareGlassAlpha());
        stack.setAlpha(1f);

        ground.setWindow(BareGround.shell(0xC0112233, 12), false, MOVE_MS);
        pass(130);
        assertTrue("one framed later takes its own move's time", strip.bareGlassAlpha() > 0);
    }

    @Test public void theWindowsGlassIsBuiltOnceAndAgainWhenItsFrameIsAnother() {
        onWorkspace();
        ground.setWindow(BareGround.shell(0, 12), true, MOVE_MS);
        runFade();
        assertEquals(1, window.built);
        ground.redressGlass();
        ground.setWindow(null, false, MOVE_MS);
        runFade();
        ground.setWindow(BareGround.shell(0, 12), true, MOVE_MS);
        runFade();
        assertEquals("kept while Home was in front", 1, window.built);
        window.frame = newFrame();
        ground.redressGlass();
        assertEquals(2, window.built);
        ground.forgetGlass();
        ground.redressGlass();
        assertEquals("a window wears it: it is not let go", 2, window.built);
        ground.setWindow(null, false, MOVE_MS);
        runFade();
        ground.forgetGlassUnless(frame -> frame == window.frame);
        ground.setWindow(BareGround.shell(0, 12), true, MOVE_MS);
        runFade();
        assertEquals("its frame is held", 2, window.built);
        ground.setWindow(null, false, MOVE_MS);
        runFade();
        ground.forgetGlassUnless(frame -> false);
        ground.setWindow(BareGround.shell(0, 12), true, MOVE_MS);
        assertEquals("its frame went", 3, window.built);
    }

    @Test public void theColourUnderALinuxWindowIsReadByTheBarStandingOnIt() {
        onWorkspace();
        ground.setWindow(BareGround.shell(0, 0), true, MOVE_MS);
        runFade();
        window.heard.clear();
        ground.setUnderWindow(0xFFE0E0E0, 0, 1f, 0f, 0xFFE0E0E0);
        assertEquals(0xFFE0E0E0, ground.underWindow());
        assertEquals("the bar's ink too", Arrays.asList("changed under the bar", "read"), window.heard);
        assertEquals(0, ground.withoutUnderWindow(ground::underWindow));
        ground.onStackMoved(0f, PlaceSide.BELOW);
        assertEquals("not on Home", 0, ground.underWindow());
    }

    @Test public void theHolesAreFollowedOnlyWhileTheTintIsInSight() {
        ground.dress(true, 0);
        assertFalse(frames.isArmed(FrameStep.WORKSPACE_GROUND));
        ground.onStackMoved(1f, PlaceSide.BELOW);
        assertTrue(frames.isArmed(FrameStep.WORKSPACE_GROUND));
        window.wallpaper = false;
        ground.cover(0xFF000000);
        assertFalse(frames.isArmed(FrameStep.WORKSPACE_GROUND));
    }

    @Test public void aGlassOverABlurrierWindowIsTakenAtItsBlur() {
        onWorkspace();
        ground.setWindow(BareGround.shell(0, 20), false, MOVE_MS);
        assertEquals("a split's reaches the chrome", 20, ground.blurUnder(8, true));
        assertEquals("and nothing else", 8, ground.blurUnder(8, false));
        assertEquals(30, ground.blurUnder(30, true));
        ground.onStackMoved(0f, PlaceSide.BELOW);
        assertEquals(8, ground.blurUnder(8, true));
    }

    private static Bitmap newFrame() {
        return Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888);
    }

    private static final class FakeWindow implements ScreenGround.Host, ScreenGround.Glass {
        final List<String> heard = new ArrayList<>();
        final int base = 0xFF101820;
        boolean wallpaper = true;
        Bitmap frame = newFrame();
        int built;

        @Override public boolean wallpaperShows() { return wallpaper; }
        @Override public boolean sampleable() { return wallpaper; }
        @Override public boolean liveBlur() { return false; }
        @Override public int workspaceTintPercent() { return 40; }
        @Override public int homeTintPercent() { return 20; }
        @Override public int baseColour() { return base; }
        @NonNull @Override public Rect wallpaperRect() { return new Rect(0, 0, 400, 800); }
        @Nullable @Override public List<PageKind> cells() { return Collections.singletonList(PageKind.HOME); }
        @Override public int cell() { return 0; }
        @Override public boolean barRect(@NonNull Rect into) {
            into.set(0, 700, 400, 800);
            return true;
        }
        @Nullable @Override public GlassStack.Spec spec(@NonNull BareGround ground) {
            return SheetGlass.trmxSpec(0f, null, ground.blurDp, ground.glassTintPercent, 3, true);
        }
        @Nullable @Override public Bitmap frame(int blurDp) { return frame; }
        @NonNull @Override public Drawable build(@NonNull BareGround ground, @NonNull View anchor, @Nullable Bitmap frame) {
            built++;
            return new ColorDrawable();
        }
        @Override public long arrivalFadeMs() { return 120L; }
        @Override public void onBareTurned() { heard.add("turned"); }
        @Override public void onGroundChanged(boolean underBar) { heard.add(underBar ? "changed under the bar" : "changed"); }
        @Override public void onGroundRead() { heard.add("read"); }
    }
}
