package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** What a binder wraps, and when. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.TIRAMISU, application = Application.class)
public class RetroEffectBinderTest {

    @After
    public void noSky() {
        StarSkyFeed.setOneSky(false);
    }

    /**
     * A pane's glass hidden (terminal glass off) is not drawn: a page swipe or a pane move while
     * it is hidden wraps no Starfield, and showing it again wraps one, at the place it has then.
     */
    @Test
    public void hiddenGlassDoesNotRebuildStarfield() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        activity.setContentView(root);
        View glass = new View(activity);
        root.addView(glass, new FrameLayout.LayoutParams(200, 300));
        glass.layout(0, 0, 200, 300);
        RetroEffectBinder binder = RetroEffectBinder.glass(glass);
        binder.setStyle(PaneRetroStyle.STARFIELD);
        assertEquals("shown: one effect", 1, binder.mWraps);

        glass.setVisibility(View.GONE);
        for (int x = 10; x <= 50; x += 10) {
            glass.layout(x, 0, x + 200, 300);   // a swipe carries the hidden glass along
            binder.refresh();
        }
        assertEquals("hidden: nothing wrapped", 1, binder.mWraps);

        glass.setVisibility(View.VISIBLE);
        binder.refresh();
        assertEquals("shown again: one effect", 2, binder.mWraps);
        int[] at = new int[2];
        glass.getLocationInWindow(at);
        assertEquals("at the place it has now", at[0], binder.mSkyOnScreen.windowX, 0f);
        binder.refresh();
        assertEquals("at rest: nothing more", 2, binder.mWraps);
    }

    /**
     * A card's binder keeps its effect on while hidden: a CRT pane set while hidden wraps then,
     * and showing it wraps nothing more, so the first frame it draws already has its effect.
     */
    @Test
    public void hiddenCardBinderWrapsOnFirstVisiblePreDraw() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        activity.setContentView(root);
        View card = new View(activity);
        root.addView(card, new FrameLayout.LayoutParams(200, 300));
        card.layout(0, 0, 200, 300);
        RetroEffectBinder binder = RetroEffectBinder.pane(card, new RetroEffectBinder.ScreenShape() {
            @Override public float card(@NonNull View view, @NonNull float[] rect) {
                return RetroEffectBinder.BOUNDS.card(view, rect);
            }

            @Override public float screen(@NonNull View view, @NonNull float[] rect) {
                rect[0] = 0f;
                rect[1] = 0f;
                rect[2] = view.getWidth();
                rect[3] = view.getHeight();
                rect[4] = view.getHeight();
                return 0f;
            }
        });
        card.setVisibility(View.INVISIBLE);
        binder.setStyle(PaneRetroStyle.CRT);
        assertEquals("wrapped while hidden", 1, binder.mWraps);
        card.setVisibility(View.VISIBLE);
        card.getViewTreeObserver().dispatchOnPreDraw();
        assertEquals("one effect, wrapped before it is shown", 1, binder.mWraps);
    }

    /**
     * The glass takes the wallpaper's stars off only while the pane's own sky is on it: under
     * the one sky with a Starfield effect wrapped. Off the one sky, off the Starfield, at zero
     * size, once released or when the program failed to build, the glass keeps its stars; the
     * CRT family and TFT never touch it.
     */
    @Test
    public void starfieldTellsTheGlassStarlessOnlyUnderOneSky() throws Exception {
        FakeGlass glass = shownGlass();
        StarSkyFeed.setOneSky(true);
        RetroEffectBinder binder = RetroEffectBinder.glass(glass);
        binder.setStyle(PaneRetroStyle.STARFIELD);
        assertTrue("one sky, the Starfield on the glass", glass.starless);

        StarSkyFeed.setOneSky(false);
        binder.refresh();
        assertFalse("another wallpaper", glass.starless);
        StarSkyFeed.setOneSky(true);
        binder.refresh();
        assertTrue(glass.starless);

        binder.setStyle(PaneRetroStyle.NONE);
        assertFalse("no look", glass.starless);
        binder.setStyle(PaneRetroStyle.STARFIELD);
        assertTrue(glass.starless);

        glass.layout(0, 0, 0, 0);
        binder.refresh();
        assertFalse("zero size", glass.starless);
        glass.layout(0, 0, 200, 300);
        binder.refresh();
        assertTrue(glass.starless);

        binder.release();
        assertFalse("released", glass.starless);

        for (PaneRetroStyle style : new PaneRetroStyle[] {PaneRetroStyle.CRT, PaneRetroStyle.TFT}) {
            RetroEffectBinder other = RetroEffectBinder.glass(glass);
            other.setStyle(style);
            other.refresh();
            assertFalse(style + " never", glass.starless);
            other.release();
        }

        RetroEffectBinder failed = RetroEffectBinder.glass(glass);
        StarfieldEffect broken = new StarfieldEffect();
        java.lang.reflect.Field brokenFlag = StarfieldEffect.class.getDeclaredField("mFailed");
        brokenFlag.setAccessible(true);
        brokenFlag.setBoolean(broken, true);
        java.lang.reflect.Field stars = RetroEffectBinder.class.getDeclaredField("mStars");
        stars.setAccessible(true);
        stars.set(failed, broken);
        failed.setStyle(PaneRetroStyle.STARFIELD);
        assertFalse("no effect, no pane sky: the glass keeps its stars", glass.starless);
        failed.release();
    }

    /**
     * A glass showing Live blur's picture leaves the one sky: the pane draws its own three
     * layers and the glass keeps what the picture holds; back on the stored frame it rejoins.
     */
    @Test
    public void aGlassShowingTheLivePictureLeavesTheOneSky() {
        FakeGlass glass = shownGlass();
        StarSkyFeed.setOneSky(true);
        RetroEffectBinder binder = RetroEffectBinder.glass(glass);
        binder.setStyle(PaneRetroStyle.STARFIELD);
        assertTrue(glass.starless);
        assertEquals(1f, binder.mSkyOnScreen.oneSky, 0f);

        glass.live = true;
        binder.refresh();
        assertFalse("the live picture keeps its stars", glass.starless);
        assertEquals("the pane draws all three layers", 0f, binder.mSkyOnScreen.oneSky, 0f);

        glass.live = false;
        binder.refresh();
        assertTrue("the stored frame again", glass.starless);
        assertEquals(1f, binder.mSkyOnScreen.oneSky, 0f);
        binder.release();
    }

    @NonNull
    private static FakeGlass shownGlass() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        activity.setContentView(root);
        FakeGlass glass = new FakeGlass(activity);
        root.addView(glass, new FrameLayout.LayoutParams(200, 300));
        glass.layout(0, 0, 200, 300);
        return glass;
    }

    /** A pane glass as the binder sees it: what it was told, and which picture it shows. */
    private static final class FakeGlass extends View implements StarfieldEffect.StarlessGlass {
        boolean starless;
        boolean live;

        FakeGlass(@NonNull Context context) {
            super(context);
        }

        @Override public void setStarlessSky(boolean on) {
            starless = on;
        }

        @Override public boolean showsLivePicture() {
            return live;
        }
    }
}
