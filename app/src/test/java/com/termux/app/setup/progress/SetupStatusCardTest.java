package com.termux.app.setup.progress;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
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
    private boolean home = true;
    private float rowAlpha;
    private boolean rowLeaves;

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

    /** It was gone as the row began to fade for full screen, and back before the row was. */
    @Test public void inTheTopBarItComesAndGoesWithTheRow() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        host = new FrameLayout(activity);
        host.setId(R.id.window_layer_chrome);
        activity.setContentView(host);
        View bar = new View(activity);
        host.addView(bar, new FrameLayout.LayoutParams(1080, 300, android.view.Gravity.BOTTOM));
        layOutAndDraw();
        away = false;
        home = false;
        rowAlpha = 1f;
        SetupStatusCard card = new SetupStatusCard(activity, new Style(), new Place(bar), s -> { }, s -> { });
        SetupStatus.Parts parts = new SetupStatus.Parts();
        parts.modelsLive = true;
        card.show(SetupStatus.of(parts).get(0));
        View pill = card.getChildAt(0);
        assertTrue(stands(card));

        away = true;
        rowLeaves = true;
        card.placeSoon();
        rowAlpha = 0.4f;
        card.topBarFades();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertTrue("on its way out with the row", stands(card));
        assertEquals(0.4f, pill.getAlpha(), 0.001f);
        rowAlpha = 0f;
        rowLeaves = false;
        card.topBarFades();
        assertFalse(stands(card));

        away = false;
        rowAlpha = 0.1f;
        card.placeSoon();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertTrue(stands(card));
        assertEquals("no sooner than the row", 0.1f, pill.getAlpha(), 0.001f);
        rowAlpha = 1f;
        card.topBarFades();
        assertEquals(1f, pill.getAlpha(), 0f);
    }

    /** A tick and a × with no room for the words said nothing; what stopped is named where it fits. */
    @Test public void inTheTopBarGoodNewsNeedsItsWordsAndWhatStoppedIsNamed() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        host = new FrameLayout(activity);
        host.setId(R.id.window_layer_chrome);
        activity.setContentView(host);
        View bar = new View(activity);
        host.addView(bar, new FrameLayout.LayoutParams(1080, 300, android.view.Gravity.BOTTOM));
        layOutAndDraw();
        away = false;
        home = false;
        rowAlpha = 1f;
        SetupStatusCard card = new SetupStatusCard(activity, new Style(), new Place(bar), s -> { }, s -> { });
        SetupStatus.Parts parts = new SetupStatus.Parts();
        parts.shellReady = true;
        // Room for the sign and its ×, 64 of 62 px between the gaps, and none for words.
        roomRight = 200 + 16 + 64;
        card.show(SetupStatus.of(parts).get(0));
        assertFalse(stands(card));
        roomRight = 900;
        card.show(SetupStatus.of(parts).get(0));
        assertTrue(stands(card));

        SetupStatus.Parts failed = new SetupStatus.Parts();
        failed.fontFailed = true;
        SetupStatus status = SetupStatus.of(failed).get(0);
        card.show(status);
        android.widget.TextView words =
            (android.widget.TextView) ((android.view.ViewGroup) card.getChildAt(0)).getChildAt(1);
        assertEquals(SetupProgress.text(activity, status), words.getText().toString());
        String brief = SetupProgress.shortText(activity, status);
        roomRight = 200 + 16 + 64 + words.getPaddingLeft() + (int) words.getPaint().measureText(brief);
        card.show(status);
        assertEquals(brief, words.getText().toString());
    }

    private int roomRight = 900;

    private static boolean stands(SetupStatusCard card) {
        return card.getParent() != null && card.getChildAt(0).getVisibility() == View.VISIBLE;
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
        @Override public boolean homeInFront() { return home; }
        @Override public boolean away() { return away; }
        @Override public float topAlpha() { return rowAlpha; }
        @Override public boolean topLeaving() { return rowLeaves; }
        @Override public boolean topRoom(@NonNull Rect out) {
            out.set(200, 100, roomRight, 200);
            return !home && !rowLeaves;
        }
    }

    private static final class Style implements TipCardView.Style {
        @Nullable @Override public Drawable glass(float radiusPx, @NonNull View anchor) { return null; }
        @Override public float cornerRadiusPx() { return 0f; }
        @Override public int ink() { return 0; }
        @Override public int inkAt(@NonNull View card) { return 0; }
    }
}
