package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** What a binder wraps, and when. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.TIRAMISU, application = Application.class)
public class RetroEffectBinderTest {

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
}
