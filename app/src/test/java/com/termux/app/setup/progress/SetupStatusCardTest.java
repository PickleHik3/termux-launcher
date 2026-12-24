package com.termux.app.setup.progress;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.tips.TipCardView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

/** The setup card as it comes on screen. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class SetupStatusCardTest {

    private FrameLayout host;
    private boolean away = true;

    /** Setup began under the AI page or full screen: the card's first frame on Home, later, wears its glass. */
    @Test public void aCardThatHadNoRoomAtFirstComesWithItsGlass() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        host = new FrameLayout(activity);
        host.setId(R.id.window_layer_chrome);
        activity.setContentView(host);
        View bar = new View(activity);
        host.addView(bar, new FrameLayout.LayoutParams(1080, 300, android.view.Gravity.BOTTOM));
        layOutAndDraw();
        SetupStatusCard card = new SetupStatusCard(activity, new Style(), new Place(bar), s -> { }, s -> { });
        SetupStatus.Parts parts = new SetupStatus.Parts();
        parts.modelsLive = true;
        card.show(SetupStatus.of(parts).get(0));
        layOutAndDraw();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertTrue("a hint waits while the card makes way", card.hasStatus());

        away = false;
        card.show(SetupStatus.of(parts).get(0));
        layOutAndDraw();
        assertNotNull(card.getChildAt(0).getBackground());
    }

    private void layOutAndDraw() {
        host.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY));
        host.layout(0, 0, 1080, 2400);
        host.getViewTreeObserver().dispatchOnPreDraw();
    }

    private final class Place implements SetupStatusCard.Place {
        private final View mBar;

        Place(@NonNull View bar) { mBar = bar; }

        @NonNull @Override public View bar() { return mBar; }
        @Override public boolean homeInFront() { return true; }
        @Override public boolean away() { return away; }
        @Override public boolean topRoom(@NonNull Rect out) { return false; }
    }

    private static final class Style implements TipCardView.Style {
        @Nullable @Override public Drawable glass(float radiusPx, @NonNull View anchor) { return null; }
        @Override public float cornerRadiusPx() { return 0f; }
        @Override public int ink() { return 0; }
        @Override public int inkAt(@NonNull View card) { return 0; }
    }
}
