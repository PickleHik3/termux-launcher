package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.view.View;
import android.widget.FrameLayout;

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
}
