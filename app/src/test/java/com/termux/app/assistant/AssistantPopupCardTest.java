package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.RectF;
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
import org.robolectric.shadows.ShadowLooper;

/** The page knows where its card lies, so that the chat's words are not read through the card's glass. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, qualifiers = "w400dp-h800dp-mdpi")
public class AssistantPopupCardTest {

    @Nullable private RectF lies;
    private float corner;

    @Test
    public void thePageHearsWhereTheCardLiesUntilItIsGone() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(com.google.android.material.R.style.Theme_Material3_DayNight_NoActionBar);
        FrameLayout root = new FrameLayout(activity);
        root.setId(R.id.window_layers_root);
        FrameLayout sheets = new FrameLayout(activity), page = new FrameLayout(activity);
        sheets.setId(R.id.window_layer_sheets);
        page.setId(R.id.activity_termux_root_relative_layout);
        root.addView(page);
        root.addView(sheets);
        View button = new View(activity);
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(48, 48);
        at.topMargin = 700;
        at.leftMargin = 12;
        page.addView(button, at);
        activity.setContentView(root, new ViewGroup.LayoutParams(400, 800));
        ShadowLooper.idleMainLooper();
        AssistantPopupCard card = new AssistantPopupCard(page, new AssistantPopupCard.Under() {
            @NonNull @Override public AssistantGlass.Body body() { return AssistantGlass.Body.CARD; }
            @Override public void onCard() { }
            @Override public void cardLies(@Nullable RectF place, float cornerPx) {
                lies = place == null ? null : new RectF(place);
                corner = cornerPx;
            }
        });
        View content = new View(activity);
        content.setMinimumHeight(200);
        card.show(content, AssistantPopupCard.Anchor.of(button), 300f, "Models", AssistantUi.Palette.read(page), null);
        ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS);
        assertNotNull(lies);
        assertEquals("grown, it is as wide as it was asked for", 300f, lies.width(), .5f);
        assertTrue("over the button", lies.bottom <= 700f);
        assertEquals(32f, corner, .5f);
        card.dismiss();
        ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS);
        assertNull(lies);
    }
}
