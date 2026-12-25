package com.termux.app.tips;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import android.app.Activity;
import android.app.Application;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** Where a hint stands. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class TipCardViewTest {

    /** The keyboard comes up: the bar is laid out over it and rides there from below. */
    @Test public void aHintStandsOverWhereTheBarComesToRest() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        FrameLayout host = new FrameLayout(activity);
        host.setId(R.id.window_layer_chrome);
        activity.setContentView(host);
        View bar = new View(activity);
        host.addView(bar);
        host.layout(0, 0, 1080, 2400);
        bar.layout(0, 1400, 1080, 1700);
        TipCardView card = new TipCardView(activity, new Style(), () -> {}, () -> {});

        card.show(Tip.BUTTON_HOLD, bar);
        int atRest = bottomMargin(card);
        card.close();
        bar.setTranslationY(450f);
        card.show(Tip.BUTTON_HOLD, bar);
        assertEquals("as the bar rides with a keyboard", atRest, bottomMargin(card));

        card.close();
        host.setScaleX(0.5f);
        host.setScaleY(0.5f);
        card.show(Tip.BUTTON_HOLD, bar);
        assertEquals("in edit mode's miniature", atRest, bottomMargin(card));
    }

    /** A frame of words with no glass under them flashed as a hint came. */
    @Test public void aHintsFirstFrameWearsItsGlass() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        FrameLayout host = new FrameLayout(activity);
        host.setId(R.id.window_layer_chrome);
        activity.setContentView(host);
        View bar = new View(activity);
        host.addView(bar);
        host.layout(0, 0, 1080, 2400);
        bar.layout(0, 1400, 1080, 1700);
        TipCardView card = new TipCardView(activity, new Style(), () -> {}, () -> {});
        card.show(Tip.HOME_HOLD, bar);

        host.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY));
        host.layout(0, 0, 1080, 2400);
        host.getViewTreeObserver().dispatchOnPreDraw();
        assertNotNull(card.getChildAt(0).getBackground());
    }

    private static int bottomMargin(@NonNull TipCardView card) {
        return ((ViewGroup.MarginLayoutParams) card.getChildAt(0).getLayoutParams()).bottomMargin;
    }

    private static final class Style implements TipCardView.Style {
        @Nullable @Override public Drawable glass(float radiusPx, @NonNull View anchor) { return null; }
        @Override public float cornerRadiusPx() { return 0f; }
        @Override public int ink() { return 0; }
        @Override public int inkAt(@NonNull View card) { return 0; }
    }

    @Test public void aSituationsHintClearsTheCutoutWhereTheStatusBarIsHidden() {
        assertEquals("immersive: the bar reports nothing, the cutout still stands", 98,
            TipCardView.topClearPx(0, 90, 8));
        assertEquals(71, TipCardView.topClearPx(63, 0, 8));
        assertEquals(98, TipCardView.topClearPx(63, 90, 8));
    }
}
